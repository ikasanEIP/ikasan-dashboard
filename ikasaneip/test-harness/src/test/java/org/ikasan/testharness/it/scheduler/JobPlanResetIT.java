package org.ikasan.testharness.it.scheduler;

import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Reset Job Plan (instance Actions popup): the instance ends and a fresh one replaces it, opened in a new tab. Its
 * options: hold every command job of the new instance, initiate it with the same parameters, or set its parameters
 * first.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobPlanResetIT
{
    private static final String PARAMS_PLAN = "E2E-PARAMEDIT";

    private static void fireTrigger(FakeSchedulerAgent agent, String plan, ContextInstancePage instance)
    {
        agent.fireJob(plan, instance.id(), "trigger", List.of(plan + "-1"), FakeSchedulerAgent.Outcome.succeed());
    }

    @Test
    @Tag("smoke")
    void resetEndsTheInstanceAndAFreshOneRunsAgain(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        String plan = "E2E-FAILURE";
        String child = plan + "-1";
        ContextInstancePage failed = Instances.start(jobPlans, api, plan);
        fireTrigger(agent, plan, failed);
        Instances.waitForJob(api, failed, child, "failJob", "ERROR");

        ContextInstancePage replacement = failed.reset(false, false, null);

        assertThat(replacement.id()).as("replacement instance").isNotEqualTo(failed.id());
        api.waitForInstance(failed.id(), "ENDED", Instances.WAIT);
        api.waitForInstance(replacement.id(), "WAITING", Instances.WAIT);
        for (String job : List.of("trigger", "failJob", "after"))
        {
            assertThat(api.jobStatus(replacement.id(), child, Instances.job(job))).as(job + " after the reset")
                .contains("WAITING");
        }

        fireTrigger(agent, plan, replacement);
        Instances.waitForJob(api, replacement, child, "failJob", "ERROR");
        assertThat(Instances.initiated(agent, replacement)).as("jobs sent to the agent").contains("failJob");
    }

    @Test
    void resetCanHoldEveryCommandJob(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        String plan = "E2E-CHAIN";
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);

        ContextInstancePage replacement = instance.reset(true, false, null);
        api.waitForInstance(replacement.id(), "WAITING", Instances.WAIT);
        fireTrigger(agent, plan, replacement);

        Instances.waitForJob(api, replacement, plan + "-1", "okA", "ON_HOLD");
        Instances.assertNotInitiated(agent, replacement, "okA");
    }

    @Test
    void resetKeepsTheInstanceParametersWhenAsked(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        jobPlans.open().ensureUploaded(PARAMS_PLAN, api);
        ContextInstancePage instance = jobPlans.createInstanceWithParameters(PARAMS_PLAN, Map.of("GREETING", "bonjour"));
        api.waitForInstance(instance.id(), "WAITING", Instances.WAIT);

        ContextInstancePage replacement = instance.reset(false, true, null);
        api.waitForInstance(replacement.id(), "WAITING", Instances.WAIT);
        fireTrigger(agent, PARAMS_PLAN, replacement);

        assertThat(agent.awaitInitiation(replacement.id(), "paramJob", Instances.WAIT).toString())
            .as("initiation of paramJob").contains("GREETING").contains("bonjour");
        api.waitForInstance(replacement.id(), "ENDED", Instances.WAIT);
    }

    @Test
    void resetCanSetNewParameters(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, PARAMS_PLAN);

        ContextInstancePage replacement = instance.reset(false, false, Map.of("GREETING", "ciao"));
        api.waitForInstance(replacement.id(), "WAITING", Instances.WAIT);
        fireTrigger(agent, PARAMS_PLAN, replacement);

        assertThat(agent.awaitInitiation(replacement.id(), "paramJob", Instances.WAIT).toString())
            .as("initiation of paramJob").contains("GREETING").contains("ciao");
        api.waitForInstance(replacement.id(), "ENDED", Instances.WAIT);
    }
}
