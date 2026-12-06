package org.ikasan.testharness.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The restart of an installed dashboard: it counts once health has left UP and come back. The commands are stand-ins
 * that run in this JVM (so the tests are the same on Windows and Unix): each takes a while, does something, prints a
 * line and ends with an exit code. Health is a stand-in that answers from a script of states.
 */
class RestartCommandTest
{
    @TempDir
    Path dir;

    /** Health that reports UP, then the given number of checks not UP, then UP again. */
    private static Supplier<String> downFor(int checks)
    {
        AtomicInteger seen = new AtomicInteger();
        return () -> {
            int n = seen.getAndIncrement();
            return n >= 1 && n <= checks ? "java.net.ConnectException" : DashboardApi.UP;
        };
    }

    private Path log()
    {
        return dir.resolve("restart.log");
    }

    /** A command that, after {@code takes}, does {@code effect}, prints {@code output} and ends with {@code exit}. */
    private Supplier<HostCommand.Running> command(Duration takes, Runnable effect, String output, int exit)
    {
        return () -> {
            Thread thread = Thread.ofVirtual().start(() -> {
                try
                {
                    Thread.sleep(takes);
                    effect.run();
                    Files.writeString(log(), output + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                }
                catch (InterruptedException | IOException e)
                {
                    // stopped, or the test has ended and its folder is gone
                }
            });
            return new HostCommand.Running()
            {
                @Override
                public boolean isAlive()
                {
                    return thread.isAlive();
                }

                @Override
                public int exitValue()
                {
                    return exit;
                }

                @Override
                public void destroy()
                {
                    thread.interrupt();
                }
            };
        };
    }

    private Supplier<HostCommand.Running> command(String output, int exit)
    {
        return command(Duration.ZERO, () -> {}, output, exit);
    }

    private void restart(Supplier<HostCommand.Running> command, Duration timeout, Duration stopGrace, Supplier<String> health)
    {
        RestartCommand.restart("dashboard", command, List.of("restart-it"), timeout, stopGrace, health, log());
    }

    /** A stop then start, with or without a status ("running"). */
    private void stopThenStart(Supplier<HostCommand.Running> stop, Supplier<HostCommand.Running> start, Duration timeout,
                               BooleanSupplier stopped, BooleanSupplier up, BooleanSupplier running)
    {
        RestartCommand.stopThenStart("dashboard", stop, start, timeout, Duration.ofSeconds(1), stopped, up, running, log());
    }

    private static void append(Path file, String line)
    {
        try
        {
            Files.writeString(file, line + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        catch (IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    private static int lines(Path file)
    {
        try
        {
            return Files.exists(file) ? Files.readAllLines(file).size() : 0;
        }
        catch (IOException e)
        {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void aCommandThatReturnsAtOnceCountsOnceTheDashboardWasDownAndIsBack()
    {
        Supplier<String> health = downFor(3);
        restart(command("", 0), Duration.ofSeconds(20), Duration.ofSeconds(5), health);
        assertThat(health.get()).isEqualTo(DashboardApi.UP);
    }

    @Test
    void aCommandThatWaitsUntilTheDashboardIsBackWorksToo()
    {
        restart(command(Duration.ofSeconds(1), () -> {}, "", 0), Duration.ofSeconds(20), Duration.ofSeconds(5), downFor(2));
    }

    @Test
    void aCommandThatDoesNotRestartTheDashboardFails()
    {
        assertThatThrownBy(() -> restart(command("did nothing", 0), Duration.ofSeconds(20),
            Duration.ofSeconds(1), () -> DashboardApi.UP))
            .hasMessageContaining("never stopped answering").hasMessageContaining("did nothing");
    }

    @Test
    void aFailingCommandFailsWithItsOutput()
    {
        assertThatThrownBy(() -> restart(command("no permission", 4), Duration.ofSeconds(20),
            Duration.ofSeconds(5), downFor(100)))
            .hasMessageContaining("exit code 4").hasMessageContaining("no permission");
    }

    @Test
    void aDashboardThatDoesNotComeBackFails()
    {
        assertThatThrownBy(() -> restart(command("", 0), Duration.ofSeconds(2), Duration.ofSeconds(5), () -> "HTTP 503"))
            .hasMessageContaining("it stopped, but did not come back").hasMessageContaining("HTTP 503");
    }

    @Test
    void aCommandThatCannotRunSaysSo()
    {
        assertThatThrownBy(() -> restart(() -> HostCommand.startHere(List.of("no-such-program-for-the-harness"), log()),
            Duration.ofSeconds(2), Duration.ofSeconds(1), () -> DashboardApi.UP))
            .hasMessageContaining("cannot run the command");
    }

    /**
     * ikasan.sh's stop only signals the process and returns; a start while it is still there is refused. Here the
     * first start "is refused" (does nothing) and the second starts it: without a status command the harness runs
     * the start again until it is up.
     */
    @Test
    void withoutAStatusARefusedStartIsRunAgain() throws Exception
    {
        Path starts = dir.resolve("starts");
        Path up = dir.resolve("up");
        stopThenStart(command("stopping", 0), command(Duration.ZERO, () -> {
            append(starts, "start");
            if (lines(starts) >= 2)
            {
                append(up, "up");
            }
        }, "", 0), Duration.ofSeconds(30), () -> true, () -> Files.exists(up), null);
        assertThat(Files.readAllLines(starts)).hasSize(2);
        assertThat(Files.readString(dir.resolve("restart.log"))).contains("stopping");
    }

    /**
     * With a status command the harness waits after the stop until the process has gone (here: until the stop's
     * "process" file is removed, a second later), then starts once.
     */
    @Test
    void withAStatusTheStartWaitsUntilTheProcessHasGoneAndRunsOnce() throws Exception
    {
        Path process = dir.resolve("process");
        Path starts = dir.resolve("starts");
        Files.writeString(process, "running");
        // the stop only signals: it returns at once, and the process goes a second later
        Supplier<HostCommand.Running> stop = () -> {
            Thread.ofVirtual().start(() -> {
                try
                {
                    Thread.sleep(1000);
                    Files.delete(process);
                }
                catch (InterruptedException | IOException e)
                {
                    throw new IllegalStateException(e);
                }
            });
            return command("", 0).get();
        };
        stopThenStart(stop, command(Duration.ZERO, () -> {
            append(starts, "start");
            append(process, "running");
        }, "", 0), Duration.ofSeconds(30), () -> !Files.exists(process), () -> Files.exists(starts), () -> Files.exists(process));
        assertThat(Files.readAllLines(starts)).as("started once").hasSize(1);
        assertThat(process).as("started after the old process had gone, so its file is the new one").exists();
    }

    @Test
    void withAStatusAProcessThatDiesWhileStartingFailsAtOnce()
    {
        long started = System.nanoTime();
        assertThatThrownBy(() -> stopThenStart(command("", 0), command("started", 0), Duration.ofSeconds(60), () -> true, () -> false,
            () -> false))
            .hasMessageContaining("process is not running after its start command").hasMessageContaining("started");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).as("not the whole timeout").isLessThan(Duration.ofSeconds(20));
    }

    @Test
    void aStartThatFailsFailsWithItsOutput()
    {
        assertThatThrownBy(() -> stopThenStart(command("", 0), command("ikasan.sh: no such file", 127), Duration.ofSeconds(10),
            () -> true, () -> false, null))
            .hasMessageContaining("start command").hasMessageContaining("exit code 127").hasMessageContaining("no such file");
    }

    @Test
    void aStopThatFailsFailsBeforeAnyStart()
    {
        assertThatThrownBy(() -> stopThenStart(command("denied", 1), command("must not run", 0), Duration.ofSeconds(10),
            () -> true, () -> false, null))
            .hasMessageContaining("stop command").hasMessageContaining("denied").hasMessageNotContaining("must not run");
    }

    @Test
    void aDashboardThatKeepsAnsweringAfterItsStopFails()
    {
        assertThatThrownBy(() -> stopThenStart(command("", 0), command("", 0), Duration.ofSeconds(2), () -> false, () -> true, null))
            .hasMessageContaining("still answering").hasMessageContaining("was not stopped");
    }

    /** A status command is not run more than once per interval. */
    @Test
    void aStatusIsAskedAtMostOncePerInterval()
    {
        AtomicInteger asked = new AtomicInteger();
        BooleanSupplier status = RestartCommand.every(Duration.ofSeconds(60), () -> asked.incrementAndGet() > 0);
        for (int i = 0; i < 10; i++)
        {
            assertThat(status.getAsBoolean()).isTrue();
        }
        assertThat(asked).hasValue(1);
    }
}
