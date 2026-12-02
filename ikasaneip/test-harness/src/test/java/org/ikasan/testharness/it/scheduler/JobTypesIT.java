package org.ikasan.testharness.it.scheduler;

import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Job types beyond command and quartz jobs, on E2E-JOBTYPES: a file watcher job (the agent watches and fires it) and
 * a local event job, raised when the file job completes in one child plan and releasing a job in a sibling child
 * plan. The command job's days of week and successful return codes are the agent's to apply, so the test checks
 * they are provisioned to it.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobTypesIT
{
    private static final String PLAN = "E2E-JOBTYPES";
    private static final String FILE_CHILD = PLAN + "-FILE";
    private static final String WAIT_CHILD = PLAN + "-WAIT";

    private static boolean uploaded;

    /** Upload the fixture afresh once per run: the agent then sees it provisioned, and an older copy is replaced. */
    private static void freshPlan(JobPlansPage jobPlans, SchedulerApi api)
    {
        if (!uploaded)
        {
            if (api.planExists(PLAN))
            {
                jobPlans.open().delete(PLAN);
            }
            jobPlans.open().upload(PLAN);
            uploaded = true;
        }
    }

    @Test
    void fileJobAndCommandJobSettingsAreProvisionedToTheAgent(JobPlansPage jobPlans, SchedulerApi api,
                                                              FakeSchedulerAgent agent)
    {
        // always upload here: the provisioning this test reads happens on upload (a rerun keeps the static flag)
        uploaded = false;
        // only what this upload provisions: the agent has every provisioning call of the run
        int before = agent.calls("PUT", "/rest/jobProvision").size();
        freshPlan(jobPlans, api);

        List<FakeSchedulerAgent.Call> calls = agent.calls("PUT", "/rest/jobProvision");
        String provisioned = calls.subList(before, calls.size()).stream().map(FakeSchedulerAgent.Call::body)
            .collect(Collectors.joining("\n"));
        assertThat(provisioned).as("file watcher job provisioned")
            .contains("\"fileJob\"", "/tmp/harness/inbound", "e2e-.*\\\\.csv");
        assertThat(provisioned).as("command job's settings provisioned")
            // lists go with their type, e.g. "daysOfWeekToRun":["java.util.concurrent.CopyOnWriteArrayList",[1,2,3,4,5]]
            .contains("\"waiter\"")
            .containsPattern("\"daysOfWeekToRun\":\\[(\"[\\w.$]+\",)?\\[1,2,3,4,5]]")
            .containsPattern("\"successfulReturnCodes\":\\[(\"[\\w.$]+\",)?\\[\"0\",\"3\"]]");
        assertThat(provisioned).as("local event jobs stay with the dashboard").doesNotContain("\"fileSeen\"");
    }

    @Test
    @Tag("smoke")
    void fileJobsLocalEventReleasesTheJobWaitingInASiblingChildPlan(JobPlansPage jobPlans, SchedulerApi api,
                                                                     FakeSchedulerAgent agent)
    {
        freshPlan(jobPlans, api);
        ContextInstancePage instance = Instances.start(jobPlans, api, PLAN);

        agent.fireJob(PLAN, instance.id(), "trigger", List.of(WAIT_CHILD), FakeSchedulerAgent.Outcome.succeed());
        Instances.waitForJob(api, instance, WAIT_CHILD, "trigger", "COMPLETE");
        Instances.assertNotInitiated(agent, instance, "waiter");

        agent.fireJob(PLAN, instance.id(), "fileJob", List.of(FILE_CHILD), FakeSchedulerAgent.Outcome.succeed());
        agent.awaitInitiation(instance.id(), "afterFile", Instances.WAIT);
        agent.awaitInitiation(instance.id(), "waiter", Instances.WAIT);

        api.waitForInstance(instance.id(), "ENDED", Instances.WAIT);
        assertThat(Instances.initiated(agent, instance)).as("jobs sent to the agent")
            .containsExactlyInAnyOrder("afterFile", "waiter");
    }
}
