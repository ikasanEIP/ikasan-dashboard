package org.ikasan.testharness.scheduler;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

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
}
