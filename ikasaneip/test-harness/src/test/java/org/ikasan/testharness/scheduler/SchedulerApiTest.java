package org.ikasan.testharness.scheduler;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.ServerSocket;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * What SchedulerApi#submitJob sends a command job's agent: the initiation event the dashboard's submission dialog
 * builds (InternalEventDrivenJobSubmissionDialog), from the live instance as GET /rest/contextMachine/{id}/context
 * gives it. Nothing is started.
 */
class SchedulerApiTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** A live instance: top-level parameters, a child plan with a nested child, a command job in each. */
    private static final String INSTANCE = """
        {"id": "inst-1", "name": "PLAN",
         "contextParameters": [{"name": "DAY", "value": "7", "defaultValue": "1"}],
         "contexts": [
           {"name": "PLAN-1",
            "scheduledJobs": [
              {"agentName": "agent-a", "jobName": "load", "identifier": "agent-a-load", "contextName": "PLAN",
               "childContextName": "PLAN-1", "childContextNames": ["PLAN-1", "PLAN-2"], "targetResidingContextOnly": true,
               "commandLine": "echo load", "contextParameters": [{"name": "DAY", "defaultValue": "1"},
                 {"name": "REGION", "defaultValue": "EU"}]}],
            "contexts": [
              {"name": "PLAN-1-A",
               "scheduledJobs": [
                 {"agentName": "agent-a", "jobName": "load", "identifier": "agent-a-load", "contextName": "PLAN",
                  "childContextName": "PLAN-1-A", "childContextNames": ["PLAN-1-A", "PLAN-2"],
                  "targetResidingContextOnly": false, "commandLine": "echo nested"}]}]}]}
        """;

    @Test
    void aJobIsFoundInItsOwnChildPlanAtAnyDepth()
    {
        JsonNode instance = JSON.readTree(INSTANCE);

        assertThat(SchedulerApi.job(instance, "PLAN-1", "agent-a-load").path("commandLine").asString()).isEqualTo("echo load");
        assertThat(SchedulerApi.job(instance, "PLAN-1-A", "agent-a-load").path("commandLine").asString())
            .as("the same job in another child plan is another row").isEqualTo("echo nested");
        assertThatThrownBy(() -> SchedulerApi.job(instance, "PLAN-9", "agent-a-load")).hasMessageContaining("no child plan PLAN-9");
        assertThatThrownBy(() -> SchedulerApi.job(instance, "PLAN-1", "agent-a-other"))
            .hasMessageContaining("no job agent-a-other in PLAN-1 of instance inst-1");
    }

    /**
     * As the dialog: each parameter the job takes is the instance's of that name, else the job's default; a job that
     * targets its residing context only is sent with that one child plan; the job itself goes as it is.
     */
    @Test
    void theInitiationEventIsTheOneTheSubmissionDialogBuilds()
    {
        JsonNode instance = JSON.readTree(INSTANCE);

        JsonNode event = JSON.readTree(SchedulerApi.initiationEvent(instance, SchedulerApi.job(instance, "PLAN-1", "agent-a-load"),
            "http://agent-a:8080/scheduler-agent"));
        assertThat(event.path("agentName").asString()).isEqualTo("agent-a");
        assertThat(event.path("jobName").asString()).isEqualTo("load");
        assertThat(event.path("contextName").asString()).isEqualTo("PLAN");
        assertThat(event.path("contextInstanceId").asString()).isEqualTo("inst-1");
        assertThat(event.path("agentUrl").asString()).isEqualTo("http://agent-a:8080/scheduler-agent");
        assertThat(event.path("contextParameters").toString())
            .isEqualTo(JSON.readTree("[{\"name\":\"DAY\",\"value\":\"7\",\"defaultValue\":\"1\"},{\"name\":\"REGION\",\"value\":\"EU\"}]").toString());
        assertThat(event.path("childContextNames").toString()).isEqualTo("[\"PLAN-1\"]");
        assertThat(event.path("internalEventDrivenJob").path("commandLine").asString()).isEqualTo("echo load");

        JsonNode nested = JSON.readTree(SchedulerApi.initiationEvent(instance, SchedulerApi.job(instance, "PLAN-1-A", "agent-a-load"),
            "http://agent-a:8080/scheduler-agent"));
        assertThat(nested.path("childContextNames").toString()).as("not only its residing context")
            .isEqualTo("[\"PLAN-1-A\",\"PLAN-2\"]");
        assertThat(nested.path("contextParameters").isEmpty()).as("the job takes no parameters").isTrue();
    }

    @Test
    void submittingNeedsAWayToTheAgents()
    {
        assertThatThrownBy(() -> new SchedulerApi(null).submitJob("inst-1", "PLAN-1", "agent-a-load", PlanBundle.COMMAND))
            .hasMessageContaining("no way to reach the agents");
    }

    /**
     * A live instance after Hold All on its child plan PLAN-1: the dashboard has put the child plan's name in the
     * contextName of that plan's jobs (SchedulerJobInstanceServiceImpl enriches the child plan's jobs as if it were
     * the top-level plan). PLAN-2's jobs still have the plan's name.
     */
    private static final String HELD = """
        {"id": "inst-1", "name": "PLAN",
         "contexts": [
           {"name": "PLAN-1",
            "scheduledJobs": [
              {"agentName": "agent-a", "jobName": "trigger", "identifier": "agent-a-trigger", "contextName": "PLAN-1",
               "childContextName": "PLAN-1"},
              {"agentName": "agent-a", "jobName": "watch", "identifier": "agent-a-watch", "contextName": "PLAN-1",
               "childContextName": "PLAN-1"},
              {"agentName": "agent-a", "jobName": "load", "identifier": "agent-a-load", "contextName": "PLAN-1",
               "childContextName": "PLAN-1", "commandLine": "echo load"}]},
           {"name": "PLAN-2",
            "scheduledJobs": [
              {"agentName": "agent-a", "jobName": "trigger", "identifier": "agent-a-trigger", "contextName": "PLAN",
               "childContextName": "PLAN-2"}]}]}
        """;

    /** The agent registers a scheduled or file job's flow as jobName_<top-level plan>, whatever child plan it is in. */
    @Test
    void aJobsFlowIsNamedAfterTheTopLevelPlanEvenAfterHoldAll()
    {
        JsonNode instance = JSON.readTree(HELD);

        assertThat(SchedulerApi.flowName(instance, SchedulerApi.job(instance, "PLAN-1", "agent-a-trigger")))
            .as("held: the job's contextName is PLAN-1").isEqualTo("trigger_PLAN");
        assertThat(SchedulerApi.flowName(instance, SchedulerApi.job(instance, "PLAN-2", "agent-a-trigger")))
            .isEqualTo("trigger_PLAN");
        assertThat(SchedulerApi.flowName(instance, SchedulerApi.job(JSON.readTree(INSTANCE), "PLAN-1-A", "agent-a-load")))
            .as("nested child plan").isEqualTo("load_PLAN");
        assertThat(SchedulerApi.flowName(JSON.readTree("{\"id\": \"inst-1\"}"),
            JSON.readTree("{\"jobName\": \"trigger\", \"contextName\": \"PLAN\"}")))
            .as("only an instance without a name falls back to the job's").isEqualTo("trigger_PLAN");
    }

    /** A command job's event names the top-level plan, in the event and in the job it carries. */
    @Test
    void theInitiationEventAfterHoldAllNamesTheTopLevelPlan()
    {
        JsonNode instance = JSON.readTree(HELD);
        JsonNode job = SchedulerApi.job(instance, "PLAN-1", "agent-a-load");

        JsonNode event = JSON.readTree(SchedulerApi.initiationEvent(instance, job, "http://agent-a:8080/scheduler-agent"));
        assertThat(event.path("contextName").asString()).isEqualTo("PLAN");
        assertThat(event.path("internalEventDrivenJob").path("contextName").asString()).isEqualTo("PLAN");
        assertThat(event.path("internalEventDrivenJob").path("childContextName").asString()).isEqualTo("PLAN-1");
        assertThat(event.path("internalEventDrivenJob").path("commandLine").asString()).isEqualTo("echo load");
        assertThat(job.path("contextName").asString()).as("the live instance read is not changed").isEqualTo("PLAN-1");
    }

    /** submitJob end to end, on the fake agent: the held instance's scheduled and file jobs fire the plan's flows. */
    @Test
    void submittingAJobOfAHeldChildPlanFiresThePlansFlow() throws Exception
    {
        int port;
        try (ServerSocket socket = new ServerSocket(0))
        {
            port = socket.getLocalPort();
        }
        String url = "http://localhost:" + port + "/scheduler-agent";
        SchedulerApi api = new SchedulerApi(null)
        {
            @Override
            public JsonNode context(String contextInstanceId)
            {
                return JSON.readTree(HELD);
            }

            @Override
            public String registeredUrl(String name)
            {
                return url;
            }
        };
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("agent-a", port, "admin", "admin", null).start())
        {
            api.reachAgents(name -> new AgentRest(url, "admin", "admin"));

            api.submitJob("inst-1", "PLAN-1", "agent-a-trigger", PlanBundle.SCHEDULED);
            assertThat(agent.calls("GET", "/rest/scheduler/agent-a/trigger_PLAN/inst-1")).hasSize(1);

            api.submitJob("inst-1", "PLAN-1", "agent-a-watch", PlanBundle.FILE);
            assertThat(agent.calls("PUT", "/rest/dryRun/jobmode")).first()
                .satisfies(c -> assertThat(c.body()).contains("\"jobName\":\"watch_PLAN\"").contains("\"isDryRun\":true"));
            assertThat(agent.calls("GET", "/rest/scheduler/agent-a/watch_PLAN/inst-1")).hasSize(1);

            assertThat(agent.calls()).as("no flow named after the child plan")
                .noneSatisfy(c -> assertThat(c.path() + " " + c.body()).contains("_PLAN-1"));
        }
    }
    /** A plan run scenario's instance has finished (JobPlanRunIT goes on) once it is ENDED or COMPLETE, or gone. */
    @Test
    void anInstanceHasFinishedOnceEndedCompleteOrNoLongerLive()
    {
        assertThat(SchedulerApi.finished(java.util.Optional.empty())).as("no longer live").isTrue();
        assertThat(SchedulerApi.finished(java.util.Optional.of("ENDED"))).isTrue();
        assertThat(SchedulerApi.finished(java.util.Optional.of("COMPLETE"))).isTrue();
        for (String going : java.util.List.of("WAITING", "RUNNING", "ERROR", "ON_HOLD"))
        {
            assertThat(SchedulerApi.finished(java.util.Optional.of(going))).as(going).isFalse();
        }
    }
}
