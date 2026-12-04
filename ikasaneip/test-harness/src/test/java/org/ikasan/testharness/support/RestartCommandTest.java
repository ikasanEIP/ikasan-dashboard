package org.ikasan.testharness.support;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The restart of an installed dashboard: it counts once health has left UP and come back. The commands are small
 * shell programs; health is a stand-in that answers from a script of states.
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

    private void restart(List<String> command, Duration timeout, Duration stopGrace, Supplier<String> health)
    {
        Path log = dir.resolve("restart.log");
        RestartCommand.restart("dashboard", () -> HostCommand.startHere(command, log), command, timeout, stopGrace, health, log);
    }

    /** A stop then start, each a command in this machine's shell, with or without a status ("running"). */
    private void stopThenStart(String stop, String start, Duration timeout, java.util.function.BooleanSupplier stopped,
                               java.util.function.BooleanSupplier up, java.util.function.BooleanSupplier running)
    {
        Path log = dir.resolve("restart.log");
        RestartCommand.stopThenStart("dashboard", () -> HostCommand.startHere(List.of("sh", "-c", stop), log),
            () -> HostCommand.startHere(List.of("sh", "-c", start), log), timeout, Duration.ofSeconds(1), stopped, up,
            running, log);
    }

    @Test
    void aCommandThatReturnsAtOnceCountsOnceTheDashboardWasDownAndIsBack()
    {
        Supplier<String> health = downFor(3);
        restart(List.of("true"), Duration.ofSeconds(20), Duration.ofSeconds(5), health);
        assertThat(health.get()).isEqualTo(DashboardApi.UP);
    }

    @Test
    void aCommandThatWaitsUntilTheDashboardIsBackWorksToo()
    {
        restart(List.of("sh", "-c", "sleep 1"), Duration.ofSeconds(20), Duration.ofSeconds(5), downFor(2));
    }

    @Test
    void aCommandThatDoesNotRestartTheDashboardFails()
    {
        assertThatThrownBy(() -> restart(List.of("sh", "-c", "echo did nothing"), Duration.ofSeconds(20),
            Duration.ofSeconds(1), () -> DashboardApi.UP))
            .hasMessageContaining("never stopped answering").hasMessageContaining("did nothing");
    }

    @Test
    void aFailingCommandFailsWithItsOutput()
    {
        assertThatThrownBy(() -> restart(List.of("sh", "-c", "echo no permission; exit 4"), Duration.ofSeconds(20),
            Duration.ofSeconds(5), downFor(100)))
            .hasMessageContaining("exit code 4").hasMessageContaining("no permission");
    }

    @Test
    void aDashboardThatDoesNotComeBackFails()
    {
        assertThatThrownBy(() -> restart(List.of("true"), Duration.ofSeconds(2), Duration.ofSeconds(5), () -> "HTTP 503"))
            .hasMessageContaining("it stopped, but did not come back").hasMessageContaining("HTTP 503");
    }

    @Test
    void aCommandThatCannotRunSaysSo()
    {
        assertThatThrownBy(() -> restart(List.of("no-such-program-for-the-harness"), Duration.ofSeconds(2),
            Duration.ofSeconds(1), () -> DashboardApi.UP))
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
        stopThenStart("echo stopping", "echo start >> " + starts + "; [ $(wc -l < " + starts + ") -ge 2 ] && touch " + up
            + "; true", Duration.ofSeconds(30), () -> true, () -> Files.exists(up), null);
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
        stopThenStart("(sleep 1; rm " + process + ") &", "echo start >> " + starts + "; echo running > " + process,
            Duration.ofSeconds(30), () -> !Files.exists(process), () -> Files.exists(starts), () -> Files.exists(process));
        assertThat(Files.readAllLines(starts)).as("started once").hasSize(1);
        assertThat(process).as("started after the old process had gone, so its file is the new one").exists();
    }

    @Test
    void withAStatusAProcessThatDiesWhileStartingFailsAtOnce()
    {
        long started = System.nanoTime();
        assertThatThrownBy(() -> stopThenStart("true", "echo started", Duration.ofSeconds(60), () -> true, () -> false,
            () -> false))
            .hasMessageContaining("process is not running after its start command").hasMessageContaining("started");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).as("not the whole timeout").isLessThan(Duration.ofSeconds(20));
    }

    @Test
    void aStartThatFailsFailsWithItsOutput()
    {
        assertThatThrownBy(() -> stopThenStart("true", "echo ikasan.sh: no such file; exit 127", Duration.ofSeconds(10),
            () -> true, () -> false, null))
            .hasMessageContaining("start command").hasMessageContaining("exit code 127").hasMessageContaining("no such file");
    }

    @Test
    void aStopThatFailsFailsBeforeAnyStart()
    {
        assertThatThrownBy(() -> stopThenStart("echo denied; exit 1", "echo must not run", Duration.ofSeconds(10),
            () -> true, () -> false, null))
            .hasMessageContaining("stop command").hasMessageContaining("denied").hasMessageNotContaining("must not run");
    }

    @Test
    void aDashboardThatKeepsAnsweringAfterItsStopFails()
    {
        assertThatThrownBy(() -> stopThenStart("true", "true", Duration.ofSeconds(2), () -> false, () -> true, null))
            .hasMessageContaining("still answering").hasMessageContaining("was not stopped");
    }

    /** A status command is not run more than once per interval. */
    @Test
    void aStatusIsAskedAtMostOncePerInterval()
    {
        AtomicInteger asked = new AtomicInteger();
        java.util.function.BooleanSupplier status = RestartCommand.every(Duration.ofSeconds(60), () -> asked.incrementAndGet() > 0);
        for (int i = 0; i < 10; i++)
        {
            assertThat(status.getAsBoolean()).isTrue();
        }
        assertThat(asked).hasValue(1);
    }
}
