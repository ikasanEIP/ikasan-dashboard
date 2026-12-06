package org.ikasan.testharness.support;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Commands run in this machine's shell ({@code sh -c}, or {@code cmd /s /c} on Windows). The commands are written to
 * mean the same in both shells, so this runs unchanged on Windows and Unix.
 */
class HostCommandTest
{
    @Test
    void aCommandsOutputAndExitCodeComeBack()
    {
        HostCommand.Result result = HostCommand.runHere("echo stopping && exit 3", Duration.ofSeconds(20));
        assertThat(result.exitCode()).isEqualTo(3);
        assertThat(result.output()).contains("stopping");
    }

    /** A status command is often a pipe with a quoted argument, as in: ikasan.sh ps | grep "dashboard". */
    @Test
    void quotesAndPipesReachTheShellAsWritten()
    {
        HostCommand.Result result = HostCommand.runHere("echo dashboard running| " + (HostCommand.windows()
            ? "findstr \"running\"" : "grep \"running\""), Duration.ofSeconds(20));
        assertThat(result.exitCode()).isZero();
        assertThat(result.output()).contains("dashboard running");
    }

    @Test
    void theShellIsThePlatformsOwn()
    {
        assertThat(HostCommand.shell("ikasan.sh ps")).isEqualTo(HostCommand.windows()
            ? java.util.List.of("cmd", "/s", "/c", "\"ikasan.sh ps\"") : java.util.List.of("sh", "-c", "ikasan.sh ps"));
    }
}
