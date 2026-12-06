package org.ikasan.testharness.support;

import org.ikasan.testharness.config.HarnessConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * Restarts a dashboard or scheduler agent the harness does not run itself (the {@code remote-*} environments: an
 * installed dashboard, its datastore and its agent, without docker), with the project's own commands, run on the host
 * by {@link HostCommand} (over ssh when {@code ssh.host} is set). Two ways:
 * <ul>
 *     <li><b>stop, then start</b> ({@code dashboard.stopCommand} / {@code startCommand}, and the agent's), e.g.
 *     {@code cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard}. The stop may return before the process has gone
 *     (ikasan.sh only signals it), and a start while it is still there is refused. With a status command
 *     ({@code statusCommand} and {@code runningPattern}, e.g. {@code ./ikasan.sh ps}), the harness waits after the stop
 *     until the process has gone, starts it once, and fails at once if the process dies before it is up. Without one,
 *     it waits until the dashboard stops answering, and runs the start again every {@link #START_AGAIN_EVERY} until
 *     it is up (the agent: until it has registered).</li>
 *     <li><b>one restart command</b> ({@code dashboard.restartCommand}, {@code scheduler.agentRestartCommand}): a
 *     program and its arguments, run on this machine without a shell. A dashboard restart counts once
 *     {@code /actuator/health} has stopped reporting UP and reports UP again.</li>
 * </ul>
 * A command still running once its work is done (an ssh session kept open by a process it started) is left running.
 * What the commands print goes to {@code target/restart-<what>.log}, and its last lines into the message when one fails.
 */
public final class RestartCommand
{
    private static final Logger logger = LoggerFactory.getLogger(RestartCommand.class);

    /** How long, after the command has ended, the dashboard may take to stop answering before it counts as not restarted. */
    static final Duration STOP_GRACE = Duration.ofSeconds(60);

    /** How often a start command is run again while what it starts is not up (without a status command). */
    static final Duration START_AGAIN_EVERY = Duration.ofSeconds(20);

    /** How often a status command is run while waiting. */
    static final Duration STATUS_EVERY = Duration.ofSeconds(3);

    private static final long POLL_MILLIS = 250;

    private RestartCommand()
    {
    }

    /** The setting is needed: an installed dashboard is seeded, and nothing else restarts it. */
    public static String missingDashboardCommand(HarnessConfig config)
    {
        return "the dashboard at " + config.dashboard().url() + " is not run by the harness (environment '"
            + config.env() + "'), so after seeding it must be restarted to reload what it keeps in memory, and neither "
            + "dashboard.stopCommand with dashboard.startCommand nor dashboard.restartCommand is set. Set them in "
            + "config/harness.yaml, or in the environment, e.g. HARNESS_DASHBOARD_STOPCOMMAND='cd /opt/ikasan/dashboard "
            + "&& ./ikasan.sh stop-dashboard' and HARNESS_DASHBOARD_STARTCOMMAND (with ssh.host and ssh.user). "
            + "Nothing was wiped.";
    }

    /** Restart the dashboard and wait until it is back. */
    public static void restartDashboard(HarnessConfig config)
    {
        HarnessConfig.Dashboard dashboard = config.dashboard();
        Duration timeout = Timeouts.seconds(dashboard.restartTimeoutSeconds());
        Path log = Path.of("target", "restart-dashboard.log");
        Supplier<String> health = () -> DashboardApi.health(config);
        if (dashboard.stopsAndStarts())
        {
            logger.info("restarting the dashboard{}: {}, then {}", where(config), dashboard.stopCommand(), dashboard.startCommand());
            BooleanSupplier running = dashboard.hasStatus()
                ? every(STATUS_EVERY, () -> running(config, dashboard.statusCommand(), dashboard.runningPattern())) : null;
            BooleanSupplier answering = () -> DashboardApi.UP.equals(health.get());
            stopThenStart("dashboard", () -> HostCommand.start(config, dashboard.stopCommand(), log),
                () -> HostCommand.start(config, dashboard.startCommand(), log), timeout, Timeouts.of(START_AGAIN_EVERY),
                running == null ? () -> !answering.getAsBoolean() : () -> !answering.getAsBoolean() && !running.getAsBoolean(),
                answering, running, log);
        }
        else if (!dashboard.restartCommand().isEmpty())
        {
            logger.info("restarting the dashboard: {}", dashboard.restartCommand());
            restart("dashboard", () -> HostCommand.startHere(dashboard.restartCommand(), log), dashboard.restartCommand(),
                timeout, Timeouts.of(STOP_GRACE), health, log);
        }
        else
        {
            throw new IllegalStateException(missingDashboardCommand(config));
        }
        logger.info("the dashboard was restarted and is up");
    }

    /**
     * Restart the agent, if a way is set, and wait until {@code registered}: the wipe removed the agents'
     * registrations, and an agent registers itself when it starts. Without a way, nothing is done here.
     */
    public static void restartAgent(HarnessConfig config, BooleanSupplier registered)
    {
        HarnessConfig.Scheduler scheduler = config.scheduler();
        Duration timeout = Timeouts.seconds(config.dashboard().restartTimeoutSeconds());
        Path log = Path.of("target", "restart-agent.log");
        if (scheduler.agentStopsAndStarts())
        {
            logger.info("restarting the scheduler agent{}: {}, then {}", where(config), scheduler.agentStopCommand(),
                scheduler.agentStartCommand());
            // the agent's health is not reachable from here: its process (with a status command) or nothing is waited for
            BooleanSupplier running = scheduler.agentHasStatus()
                ? every(STATUS_EVERY, () -> running(config, scheduler.agentStatusCommand(), scheduler.agentRunningPattern()))
                : null;
            stopThenStart("agent", () -> HostCommand.start(config, scheduler.agentStopCommand(), log),
                () -> HostCommand.start(config, scheduler.agentStartCommand(), log), timeout,
                Timeouts.of(START_AGAIN_EVERY), running == null ? () -> true : () -> !running.getAsBoolean(), registered,
                running, log);
            logger.info("the scheduler agent was restarted and has registered");
        }
        else if (!scheduler.agentRestartCommand().isEmpty())
        {
            logger.info("restarting the scheduler agent: {}", scheduler.agentRestartCommand());
            truncate(log);
            HostCommand.Running process = HostCommand.startHere(scheduler.agentRestartCommand(), log);
            long deadline = System.nanoTime() + timeout.toNanos();
            while (process.isAlive() && System.nanoTime() < deadline)
            {
                pause(POLL_MILLIS);
            }
            if (process.isAlive())
            {
                logger.info("the agent's restart command is still running (it may run the agent itself); going on");
            }
            else if (process.exitValue() != 0)
            {
                throw new IllegalStateException("the agent's restart command " + scheduler.agentRestartCommand()
                    + " failed with exit code " + process.exitValue() + "; its output ends:\n" + tail(log));
            }
        }
    }

    /** Whether the status command's output shows the process running: the pattern is found in it. */
    public static boolean running(HarnessConfig config, String statusCommand, String runningPattern)
    {
        return Pattern.compile(runningPattern).matcher(status(config, statusCommand)).find();
    }

    /** What the status command prints. */
    public static String status(HarnessConfig config, String statusCommand)
    {
        return HostCommand.run(config, statusCommand, Timeouts.seconds(60)).output();
    }

    private static String where(HarnessConfig config)
    {
        return config.ssh().enabled() ? " on " + config.ssh().destination() + " (ssh)" : "";
    }

    /** The supplier, asked at most once per interval: a status command over ssh is not run four times a second. */
    static BooleanSupplier every(Duration interval, BooleanSupplier supplier)
    {
        long[] last = {Long.MIN_VALUE};
        boolean[] value = {false};
        return () -> {
            long now = System.nanoTime();
            if (last[0] == Long.MIN_VALUE || now - last[0] >= interval.toNanos())
            {
                value[0] = supplier.getAsBoolean();
                last[0] = System.nanoTime();
            }
            return value[0];
        };
    }

    /**
     * Run the stop command to its end, wait until {@code stopped}, then run the start command and wait until
     * {@code up}. With {@code running} (a status command): the start runs once, and the restart fails as soon as the
     * process is not running. Without: the start runs again every {@code startAgainEvery} while it has ended and
     * {@code up} is not yet true.
     */
    static void stopThenStart(String what, Supplier<HostCommand.Running> stop, Supplier<HostCommand.Running> start,
                              Duration timeout, Duration startAgainEvery, BooleanSupplier stopped, BooleanSupplier up,
                              BooleanSupplier running, Path log)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        truncate(log);
        HostCommand.Running stopping = stop.get();
        while (stopping.isAlive() && System.nanoTime() < deadline)
        {
            pause(POLL_MILLIS);
        }
        if (stopping.isAlive())
        {
            stopping.destroy();
            throw new IllegalStateException("the " + what + "'s stop command did not end within " + timeout.toSeconds()
                + "s; its output ends:\n" + tail(log));
        }
        if (stopping.exitValue() != 0)
        {
            throw new IllegalStateException("the " + what + "'s stop command failed with exit code "
                + stopping.exitValue() + "; its output ends:\n" + tail(log));
        }
        while (!stopped.getAsBoolean())
        {
            if (System.nanoTime() >= deadline)
            {
                throw new IllegalStateException("the " + what + " is still " + (running != null ? "running" : "answering")
                    + " " + timeout.toSeconds() + "s after its stop command ended: it was not stopped. The command's "
                    + "output ends:\n" + tail(log));
            }
            pause(POLL_MILLIS);
        }
        HostCommand.Running starting = start.get();
        long startedAt = System.nanoTime();
        int starts = 1;
        while (System.nanoTime() < deadline)
        {
            if (up.getAsBoolean())
            {
                if (starting.isAlive())
                {
                    logger.info("the {}'s start command is still running (a process it started keeps it open); going on", what);
                }
                return;
            }
            if (!starting.isAlive())
            {
                if (starting.exitValue() != 0)
                {
                    throw new IllegalStateException("the " + what + "'s start command failed with exit code "
                        + starting.exitValue() + "; its output ends:\n" + tail(log));
                }
                if (running != null)
                {
                    // give the process a moment to appear, then it must keep running until it is up
                    if (System.nanoTime() - startedAt >= Duration.ofSeconds(5).toNanos() && !running.getAsBoolean())
                    {
                        throw new IllegalStateException("the " + what + "'s process is not running after its start "
                            + "command: it did not start, or died while starting. Look at its own log on its host. "
                            + "The commands' output ends:\n" + tail(log));
                    }
                }
                else if (System.nanoTime() - startedAt >= startAgainEvery.toNanos())
                {
                    // the old process may still have been there, and the start refused: try again
                    logger.info("the {} is not up yet: running its start command again", what);
                    starting = start.get();
                    startedAt = System.nanoTime();
                    starts++;
                }
            }
            pause(POLL_MILLIS);
        }
        starting.destroy();
        throw new IllegalStateException("the " + what + " was not up " + timeout.toSeconds() + "s after its stop "
            + "command ran (its start command ran " + starts + " time(s)). The commands' output ends:\n" + tail(log));
    }

    /**
     * Run the command and wait until {@code health} has left {@link DashboardApi#UP} and come back to it.
     *
     * @param what      what is restarted, for messages
     * @param timeout   for the whole restart
     * @param stopGrace how long after the command has ended health may still report UP before the restart counts as
     *                  not having happened
     * @param health    one health check: {@link DashboardApi#UP} or what was seen instead
     * @param log       where the command's output is written
     */
    static void restart(String what, Supplier<HostCommand.Running> command, List<String> named, Duration timeout,
                        Duration stopGrace, Supplier<String> health, Path log)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        truncate(log);
        HostCommand.Running process = command.get();
        boolean wentDown = false;
        Long endedAt = null;
        String last = "";
        while (System.nanoTime() < deadline)
        {
            if (endedAt == null && !process.isAlive())
            {
                endedAt = System.nanoTime();
                if (process.exitValue() != 0)
                {
                    throw new IllegalStateException("the " + what + "'s restart command " + named
                        + " failed with exit code " + process.exitValue() + "; its output ends:\n" + tail(log));
                }
            }
            last = health.get();
            boolean up = DashboardApi.UP.equals(last);
            if (!up)
            {
                wentDown = true;
            }
            else if (wentDown)
            {
                if (process.isAlive())
                {
                    logger.info("the {}'s restart command is still running (it may run the {} itself); going on", what, what);
                }
                return;
            }
            else if (endedAt != null && System.nanoTime() - endedAt > stopGrace.toNanos())
            {
                throw new IllegalStateException("the " + what + "'s restart command " + named + " ended, but the "
                    + what + " never stopped answering: it was not restarted, and still holds what was wiped. Its "
                    + "output ends:\n" + tail(log));
            }
            pause(POLL_MILLIS);
        }
        process.destroy();
        throw new IllegalStateException("the " + what + " was not back " + timeout.toSeconds() + "s after its restart "
            + "command " + named + " started (" + (wentDown ? "it stopped, but did not come back" : "it never stopped")
            + "); last seen: " + last + "; the command's output ends:\n" + tail(log));
    }

    /**
     * Whether ssh logs in to the host and runs a command there ({@code true}): for {@code check}, which restarts
     * nothing. Empty when it does, what went wrong otherwise.
     */
    public static String sshProblem(HarnessConfig config)
    {
        try
        {
            // echo: the same in a Unix shell, cmd and PowerShell, whichever the host's user logs in to
            HostCommand.Result result = HostCommand.run(config, "echo ikasan-harness", Duration.ofSeconds(60));
            return result.exitCode() == 0 ? "" : "ssh to " + config.ssh().destination() + " logged in, but 'echo' "
                + "ended with exit code " + result.exitCode() + ": " + result.output().strip();
        }
        catch (IllegalStateException e)
        {
            return e.getMessage();
        }
    }

    private static void truncate(Path log)
    {
        try
        {
            Files.deleteIfExists(log);
        }
        catch (IOException e)
        {
            logger.warn("cannot empty {}", log, e);
        }
    }

    private static String tail(Path log)
    {
        try
        {
            List<String> lines = Files.readAllLines(log);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 40), lines.size()));
        }
        catch (IOException e)
        {
            return "(no output: " + e.getMessage() + ")";
        }
    }

    private static void pause(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
