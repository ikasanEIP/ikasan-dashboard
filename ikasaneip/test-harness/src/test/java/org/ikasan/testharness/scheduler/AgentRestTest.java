package org.ikasan.testharness.scheduler;

import org.junit.jupiter.api.Test;

import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The harness calls an agent's REST endpoints as the dashboard's Submit Job does: checked against the fake agent,
 * which records what it is sent and accepts only the dashboard's credentials (HTTP Basic).
 */
class AgentRestTest
{
    private static int freePort() throws Exception
    {
        try (ServerSocket socket = new ServerSocket(0))
        {
            return socket.getLocalPort();
        }
    }

    @Test
    void submitsReachTheAgentsEndpointsWithBasicAuth() throws Exception
    {
        int port = freePort();
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start())
        {
            AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent/", "admin", "admin");
            assertThat(rest.url()).as("no trailing slash").isEqualTo("http://localhost:" + port + "/scheduler-agent");

            rest.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1");
            assertThat(agent.awaitFireNow("trigger", "instance-1", Duration.ofSeconds(5)).path())
                .endsWith("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");

            rest.dryRun("watch_E2E-FILE", true);
            assertThat(agent.calls("PUT", "/rest/dryRun/jobmode")).singleElement()
                .satisfies(c -> assertThat(c.body()).contains("\"jobName\":\"watch_E2E-FILE\"").contains("\"isDryRun\":true"));

            rest.initiate("{\"agentName\":\"scheduler-agent\",\"jobName\":\"okB\",\"contextName\":\"E2E-CHAIN\","
                + "\"contextInstanceId\":\"instance-1\",\"internalEventDrivenJob\":{\"jobName\":\"okB\",\"commandLine\":\"echo ok\"}}");
            assertThat(agent.initiations("instance-1")).singleElement()
                .satisfies(i -> assertThat(i).containsEntry("jobName", "okB"));
        }
    }

    @Test
    void anAgentThatRefusesSaysWhy() throws Exception
    {
        int port = freePort();
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start())
        {
            AgentRest wrong = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "nope");
            assertThatThrownBy(() -> wrong.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("HTTP 401")
                .hasMessageContaining("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");
        }
        AgentRest gone = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin");
        assertThatThrownBy(() -> gone.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot be reached");
    }
}
