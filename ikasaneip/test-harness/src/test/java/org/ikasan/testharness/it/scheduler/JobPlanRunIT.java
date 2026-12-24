package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.PlanBundle;
import org.ikasan.testharness.scheduler.PlanRun;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Timeouts;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A project's own job plans (data/jobplans: folders, or the zips a dashboard exports), run as its scenarios say
 * (expectations/scheduler/plan-runs/*.yaml; the format is {@link PlanRun}'s). Nothing here names a plan or a job.
 * <ul>
 *     <li>every plan uploads through the Job Plans grid, and its jobs are provisioned to their agents</li>
 *     <li>each scenario creates an instance of its plan, takes its steps (jobs fired, operator actions, outcomes) and
 *     checks what happened: statuses, the order jobs were sent to the agent, jobs that must not run</li>
 * </ul>
 * With the fake agent (the default) no command runs: the scenario decides how jobs end, so this tests the plan.
 * With a real agent the commands run, and scenarios that decide outcomes are skipped (with run.reportSkipped: false,
 * left out: {@link PlanRun#cannotRunHere}).
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
@Tag(Scenarios.PORTABLE)
class JobPlanRunIT
{
    static Stream<String> plans()
    {
        HarnessSession session = HarnessSession.current();
        // scheduler.checkEveryPlan: false leaves the plans to the tests that use them (this repository's own fixtures)
        return session.config().scheduler().checkEveryPlan() ? PlanBundle.plans().stream() : Stream.empty();
    }

    static Stream<Scenario> runs()
    {
        HarnessSession session = HarnessSession.current();
        // run.reportSkipped: false leaves out the scenarios this agent cannot run, instead of skipping them below
        return Scenarios.loadDir("scheduler/plan-runs",
            s -> PlanRun.cannotRunHere(s, session.config().scheduler(), session.fakeAgent().isPresent()),
            "scheduler", "mutating", Scenarios.PORTABLE);
    }

    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("plans")
    void jobPlanUploadsAndIsProvisioned(String plan, JobPlansPage jobPlans, SchedulerApi api, HarnessSession session)
    {
        PlanBundle bundle = bundle(plan, session);
        FakeSchedulerAgent agent = session.fakeAgent().orElse(null);
        int callsBefore = agent == null ? 0 : agent.calls("PUT", "/rest/jobProvision").size();
        boolean uploaded = !api.planExists(plan);

        jobPlans.open().ensureUploaded(plan, api);

        assertThat(api.planExists(plan)).as("job plan " + plan + " is stored").isTrue();
        assertThat(jobPlans.grid().rows()).extracting(r -> r.get("Job Plan Name")).as("the Job Plans grid").contains(plan);
        if (agent != null && uploaded)
        {
            List<FakeSchedulerAgent.Call> calls = agent.calls("PUT", "/rest/jobProvision");
            String provisioned = String.join("\n", calls.subList(callsBefore, calls.size()).stream()
                .map(FakeSchedulerAgent.Call::body).toList());
            for (PlanBundle.Job job : bundle.jobs())
            {
                if (!PlanBundle.GLOBAL.equals(job.type()))
                {
                    assertThat(provisioned).as("jobs of " + plan + " provisioned to their agents").contains("\"" + job.name() + "\"");
                }
            }
        }
    }

    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("runs")
    void planRun(Scenario scenario, JobPlansPage jobPlans, SchedulerApi api, HarnessSession session)
    {
        Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        String plan = PlanRun.planOf(scenario);
        assertThat(plan).as("input.plan of scenario '" + scenario.name() + "'").isNotNull();
        PlanRun run = PlanRun.parse(scenario, bundle(plan, session));
        assertThat(run.problems()).as("problems in scenario '" + scenario.name() + "'").isEmpty();

        FakeSchedulerAgent agent = session.fakeAgent().orElse(null);
        Assumptions.assumeTrue(agent != null || session.config().scheduler().real(), PlanRun.NEEDS_AN_AGENT);
        Assumptions.assumeTrue(agent != null || !run.scriptsOutcomes(), PlanRun.NEEDS_THE_FAKE_AGENT);

        jobPlans.open().ensureUploaded(plan, api);
        ContextInstancePage instance = run.parameters().isEmpty() ? jobPlans.createInstance(plan, false)
            : jobPlans.createInstanceWithParameters(plan, run.parameters());
        try
        {
            api.waitForInstance(instance.id(), "WAITING", session.config().run().planRunTimeout());
            run.execute(instance.id(), api, agent, ui(instance, api));
        }
        finally
        {
            end(instance, api);
            if (agent == null)
            {
                settle(instance.id(), api, session);
            }
        }
    }

    /**
     * On a real agent, before the next scenario: wait until this scenario's instance has finished (ENDED or COMPLETE,
     * or no longer live), up to run.planRunTimeoutSeconds, then scheduler.settleSeconds more, so that its backlog on a
     * busy dashboard or agent does not land on the next scenario. An instance still going at the end is logged, not
     * failed: the scenario's own checks have decided it.
     */
    private static void settle(String instanceId, SchedulerApi api, HarnessSession session)
    {
        java.time.Duration timeout = session.config().run().planRunTimeout();
        if (!api.awaitInstanceFinished(instanceId, timeout))
        {
            System.err.println("[harness] WARN instance " + instanceId + " had not finished " + timeout
                + " after its scenario (last status: " + api.instanceStatus(instanceId).orElse("<not live>")
                + "); going on with the next scenario");
        }
        java.time.Duration settle = session.config().scheduler().settle();
        if (!settle.isZero())
        {
            Instances.sleep(settle.toMillis());
        }
    }

    /**
     * The plan's bundle as it is uploaded: on the docker stack's real agent every job is moved to its one container;
     * otherwise each agent the plan names becomes the one it runs as here (scheduler.agents).
     */
    private static PlanBundle bundle(String plan, HarnessSession session)
    {
        return PlanBundle.read(plan).asUploaded(session.config().scheduler());
    }

    private static PlanRun.Ui ui(ContextInstancePage instance, SchedulerApi api)
    {
        return new PlanRun.Ui()
        {
            @Override
            public void submit(PlanBundle.JobRef job)
            {
                // from the row of the job's own child plan (a shared job has one in each), judged by its status
                instance.submitJob(job.child(), job.job().name(), PlanBundle.COMMAND.equals(job.job().type()),
                    () -> api.jobStatus(instance.id(), job.child(), job.job().identifier()).orElse("<not live>"));
            }

            @Override
            public Map<String, String> statuses()
            {
                Map<String, String> statuses = new LinkedHashMap<>();
                instance.jobRows().forEach(r -> statuses.put(r.get("Child Job Plan Name") + "/" + r.get("Job Name"),
                    String.valueOf(r.get("Status")).replace(' ', '_')));
                return statuses;
            }
        };
    }

    /** End an instance that is still live, so the next scenario of the plan starts from nothing. */
    private static void end(ContextInstancePage instance, SchedulerApi api)
    {
        // a plan that ends upon completion does so a moment after its last job: give it that moment
        long deadline = System.nanoTime() + Timeouts.seconds(3).toNanos();
        while (api.instanceStatus(instance.id()).isPresent() && System.nanoTime() < deadline
            && api.instanceStatus(instance.id()).filter("COMPLETE"::equals).isPresent())
        {
            try
            {
                Thread.sleep(250);
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                return;
            }
        }
        if (api.instanceStatus(instance.id()).isEmpty())
        {
            return;
        }
        try
        {
            Page page = instance.page();
            if (page.locator("vaadin-dialog-overlay, vaadin-confirm-dialog[opened]").count() > 0)
            {
                page.keyboard().press("Escape");
            }
            instance.end();
            api.waitForInstance(instance.id(), "ENDED", Timeouts.seconds(30));
        }
        catch (RuntimeException | AssertionError e)
        {
            System.err.println("[harness] could not end instance " + instance.id() + ": " + e.getMessage());
        }
    }
}
