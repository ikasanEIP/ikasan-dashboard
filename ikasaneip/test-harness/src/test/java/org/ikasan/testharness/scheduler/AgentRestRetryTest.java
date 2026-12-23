package org.ikasan.testharness.scheduler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.SocketException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * An agent that has just registered with the dashboard may refuse connections for some seconds: a call that cannot
 * reach it is tried again (scheduler.agentRetrySeconds), and after an agent restart the harness waits until its url
 * answers. A call the agent answered is never tried again. Checked against the fake agent, started late.
 * <p>
 * Nothing here may wait without a limit: the late agent has its own thread and every wait for it is bounded, the
 * errors' text is not relied on (a refused connection has no message on macOS, and one on Linux), and each test is
 * cut off after a minute.
 */
@Timeout(value = 60, unit = TimeUnit.SECONDS)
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
     * The fake agent, started on its own thread the delay after {@link #open}: what a test checks before it opens the
     * gate sees no agent, however slow the machine. Closing it stops the thread, whether or not the gate was opened.
     */
    private static final class LateAgent implements AutoCloseable
    {
        private final CountDownLatch gate = new CountDownLatch(1);
        private final CountDownLatch started = new CountDownLatch(1);
        private final AtomicReference<FakeSchedulerAgent> agent = new AtomicReference<>();
        private final Thread thread;

        LateAgent(int port, long delayMillis)
        {
            thread = new Thread(() -> {
                try
                {
                    gate.await();
                    Thread.sleep(delayMillis);
                    agent.set(new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start());
                    started.countDown();
                }
                catch (InterruptedException e)
                {
                    Thread.currentThread().interrupt();
                }
            }, "late-fake-agent");
            thread.setDaemon(true);
            thread.start();
        }

        void open()
        {
            gate.countDown();
        }

        FakeSchedulerAgent agent() throws InterruptedException
        {
            assertThat(started.await(20, TimeUnit.SECONDS)).as("the late fake agent started").isTrue();
            return agent.get();
        }

        @Override
        public void close() throws InterruptedException
        {
            thread.interrupt();
            thread.join(5000);
            FakeSchedulerAgent a = agent.get();
            if (a != null)
            {
                a.close();
            }
        }
    }

    @Test
    void aCallToAnAgentNotYetListeningIsTriedAgainUntilItIs() throws Exception
    {
        int port = freePort();
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false,
            Duration.ofSeconds(30), EVERY);
        try (LateAgent later = new LateAgent(port, 1500))
        {
            assertThat(rest.whyNotAnswering()).as("no agent yet").isNotNull();
            later.open();
            rest.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1");
            assertThat(later.agent().awaitFireNow("trigger", "instance-1", Duration.ofSeconds(5)).path())
                .endsWith("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");
            assertThat(later.agent().calls("GET", "/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1"))
                .as("sent once it listened, and only once").hasSize(1);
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
            .hasMessageContaining("the agent cannot be reached: ")
            .hasMessageMatching("(?s).*\\(\\d+ attempts\\).*");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).as("gave up once the retry was over")
            .isGreaterThanOrEqualTo(Duration.ofMillis(600)).isLessThan(Duration.ofSeconds(30));

        AgentRest once = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        assertThat(once.retry()).as("no retry unless given").isZero();
        assertThatThrownBy(() -> once.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
                .hasMessageContaining("the agent cannot be reached: ").hasMessageNotContaining("attempts");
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
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        try (LateAgent later = new LateAgent(port, 1500))
        {
            assertThat(rest.whyNotAnswering()).as("no agent yet").isNotNull();
            later.open();
            rest.awaitAnswering(Duration.ofSeconds(30), EVERY, Duration.ofMillis(200));
            assertThat(rest.whyNotAnswering()).as("any HTTP status counts as an answer").isNull();
        }
    }

    @Test
    void anAgentThatNeverAnswersFailsTheWaitWithTheLastError() throws Exception
    {
        int port = freePort();
        AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin", false);
        assertThatThrownBy(() -> rest.awaitAnswering(Duration.ofSeconds(1), EVERY, Duration.ZERO))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageStartingWith("the scheduler agent at http://localhost:" + port + "/scheduler-agent did not"
                + " answer within 1 s of its restart: ")
            .satisfies(e -> assertThat(e.getMessage()).as("with the last error").doesNotEndWith(": "));
    }
}
