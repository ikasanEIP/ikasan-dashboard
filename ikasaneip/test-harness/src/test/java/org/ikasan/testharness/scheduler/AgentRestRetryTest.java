package org.ikasan.testharness.scheduler;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An agent that has just registered with the dashboard may refuse connections for some seconds: a call that cannot
 * reach it is tried again (scheduler.agentRetrySeconds), and after an agent restart the harness waits until its url
 * answers. A call the agent answered is never tried again. Checked against the fake agent, started late.
 */
class AgentRestRetryTest
{
    private static final Duration EVERY = Duration.ofMillis(300);

    private static int freePort() throws Exception
    {
        try (ServerSocket socket = new ServerSocket(0))
        {
            return socket.getLocalPort();
        }
    }

    /**
     * The fake agent, started on the port the delay after the gate opens: what the test checks before it opens the
     * gate sees no agent, however slow the machine.
     */
    private static CompletableFuture<FakeSchedulerAgent> agentLater(int port, CountDownLatch gate, long delayMillis)
    {
        return CompletableFuture.supplyAsync(() -> {
            try
            {
                gate.await();
                Thread.sleep(delayMillis);
            }
            catch (InterruptedException e)
            {
                throw new IllegalStateException(e);
            }
            return new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start();
        });
    }

    @Test
    void aCallToAnAgentNotYetListeningIsTriedAgainUntilItIs() throws Exception
    {
        int port = freePort();
        CountDownLatch gate = new CountDownLatch(1);
        CompletableFuture<FakeSchedulerAgent> later = agentLater(port, gate, 1500);
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false,
            Duration.ofSeconds(30), EVERY);
        try
        {
            assertThat(rest.whyNotAnswering()).as("no agent yet").isEqualTo("ConnectException");
            gate.countDown();
            rest.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1");
            assertThat(later.get().awaitFireNow("trigger", "instance-1", Duration.ofSeconds(5)).path())
                .endsWith("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");
            assertThat(later.get().calls("GET", "/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1"))
                .as("sent once it listened, and only once").hasSize(1);
        }
        finally
        {
            later.get().close();
        }
    }

    @Test
    void aCallStillUnreachableAfterTheRetryFailsSayingHowOftenItWasTried() throws Exception
    {
        int port = freePort();
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false,
            Duration.ofSeconds(1), EVERY);
        long start = System.nanoTime();
        assertThatThrownBy(() -> rest.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("the agent cannot be reached: ConnectException")
            .hasMessageMatching("(?s).*\\(\\d+ attempts\\).*");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).as("gave up once the retry was over")
            .isGreaterThanOrEqualTo(Duration.ofMillis(600)).isLessThan(Duration.ofSeconds(30));

        AgentRest once = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        assertThat(once.retry()).as("no retry unless given").isZero();
        assertThatThrownBy(() -> once.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
            .hasMessageEndingWith("the agent cannot be reached: ConnectException");
    }

    @Test
    void aCallTheAgentAnsweredIsNotTriedAgainWhateverItsStatus() throws Exception
    {
        int port = freePort();
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start())
        {
            AgentRest wrong = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "nope", false,
                Duration.ofSeconds(20), EVERY);
            assertThatThrownBy(() -> wrong.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
                .hasMessageContaining("HTTP 401").hasMessageNotContaining("attempts");
            assertThat(agent.calls("GET", "/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1"))
                .as("sent once, not again").hasSize(1);
        }
    }

    @Test
    void onlyAnAgentThatDidNotAnswerCountsAsUnreachable()
    {
        assertThat(AgentRest.unreachable(new ConnectException())).isTrue();
        assertThat(AgentRest.unreachable(new IOException("wrapped", new ConnectException("Connection refused")))).isTrue();
        assertThat(AgentRest.unreachable(new HttpConnectTimeoutException("HTTP connect timed out"))).isTrue();
        assertThat(AgentRest.unreachable(new HttpTimeoutException("request timed out"))).isTrue();
        assertThat(AgentRest.unreachable(new SocketException("Connection reset"))).isTrue();
        assertThat(AgentRest.unreachable(new IOException("Connection reset by peer"))).isTrue();
        assertThat(AgentRest.unreachable(new javax.net.ssl.SSLHandshakeException("PKIX path building failed")))
            .as("a certificate refused does not get better").isFalse();
        assertThat(AgentRest.unreachable(new IOException("something else"))).isFalse();
    }

    @Test
    void afterARestartTheHarnessWaitsUntilTheAgentAnswers() throws Exception
    {
        int port = freePort();
        CountDownLatch gate = new CountDownLatch(1);
        CompletableFuture<FakeSchedulerAgent> later = agentLater(port, gate, 1500);
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        try
        {
            assertThat(rest.whyNotAnswering()).as("no agent yet").isEqualTo("ConnectException");
            gate.countDown();
            rest.awaitAnswering(Duration.ofSeconds(30), EVERY, Duration.ofMillis(200));
            assertThat(rest.whyNotAnswering()).as("any HTTP status counts as an answer").isNull();
        }
        finally
        {
            later.get().close();
        }
    }

    @Test
    void anAgentThatNeverAnswersFailsTheWaitWithTheLastError() throws Exception
    {
        int port = freePort();
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        assertThatThrownBy(() -> rest.awaitAnswering(Duration.ofSeconds(1), EVERY, Duration.ZERO))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("the scheduler agent at http://localhost:" + port + "/scheduler-agent did not answer within 1 s"
                + " of its restart: ConnectException");
    }
}
