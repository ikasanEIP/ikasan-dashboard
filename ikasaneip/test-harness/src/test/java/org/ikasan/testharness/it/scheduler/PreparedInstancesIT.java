package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.pages.scheduler.MonitoringPage;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The monitoring view's Prepared Future Job Plan Instances tab. An enabled plan has a prepared instance waiting for
 * its next time window (here the next 1 January): disabling the plan removes it, enabling the plan prepares a new
 * one. Uses its own plan (E2E-PREPARED), which it disables and enables.
 * <p>
 * An operator may skip, disable and reinstate the jobs of a prepared instance before it starts: the instance must stay
 * PREPARED. Those tests use E2E-FUTURE-NESTED, whose second child plan holds two command jobs in a row.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class PreparedInstancesIT
{
    private static final String PLAN = "E2E-PREPARED";
    private static final String NESTED = "E2E-FUTURE-NESTED";
    private static final String NESTED_2 = "E2E-FUTURE-NESTED-STEP-2";
    private static final String TIMESTAMP = "\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} \\[.+ - .+\\]";

    /** The plan's prepared instance id, as the REST API reports it. */
    private static Optional<String> preparedId(SchedulerApi api)
    {
        return preparedId(api, PLAN);
    }

    private static Optional<String> preparedId(SchedulerApi api, String plan)
    {
        return api.instances(true).stream()
            .filter(i -> plan.equals(i.contextName()) && "PREPARED".equals(i.instanceStatus()))
            .map(SchedulerApi.Instance::contextInstanceId).findFirst();
    }

    private static String awaitPrepared(SchedulerApi api)
    {
        return awaitPrepared(api, PLAN);
    }

    private static String awaitPrepared(SchedulerApi api, String plan)
    {
        return preparedWithin(api, plan, Instances.WAIT)
            .orElseThrow(() -> new AssertionError("no prepared instance of " + plan));
    }

    /** The plan's prepared instance id, once the REST API reports one; empty if none comes within the timeout. */
    private static Optional<String> preparedWithin(SchedulerApi api, String plan, Duration timeout)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        Optional<String> id = preparedId(api, plan);
        while (id.isEmpty() && System.nanoTime() < deadline)
        {
            Instances.sleep(500);
            id = preparedId(api, plan);
        }
        return id;
    }

    private static List<Map<String, String>> preparedRows(Page page)
    {
        return preparedRows(page, PLAN);
    }

    private static List<Map<String, String>> preparedRows(Page page, String plan)
    {
        Grid grid = new MonitoringPage(page).open().prepared();
        return grid.rows().stream().filter(r -> plan.equals(r.get("Job Plan Name"))).toList();
    }

    /**
     * The prepared instance of E2E-FUTURE-NESTED, with its jobs waiting. The plan is uploaded and enabled if need be.
     * When it has no prepared instance (an earlier test in this run failed and left it WAITING), the plan is disabled,
     * which ends that instance, and enabled again, which prepares a new one.
     */
    private static String preparedNestedInstance(JobPlansPage jobPlans, SchedulerApi api)
    {
        jobPlans.open().ensureUploaded(NESTED, api);
        if (!jobPlans.isEnabled(NESTED))
        {
            jobPlans.setEnabled(NESTED, true);
        }
        if (preparedWithin(api, NESTED, Duration.ofSeconds(15)).isEmpty())
        {
            jobPlans.open().setEnabled(NESTED, false);
            jobPlans.open().setEnabled(NESTED, true);
        }
        String prepared = awaitPrepared(api, NESTED);
        for (String job : List.of("futureSecondJob", "futureThirdJob"))
        {
            assertThat(api.jobStatus(prepared, NESTED_2, Instances.job(job))).as("precondition: " + job)
                .contains("WAITING");
        }
        return prepared;
    }

    /** Act on a job of the prepared instance in its Job Instances grid, and wait until the job has the status. */
    private static void act(ContextInstancePage instance, SchedulerApi api, String jobName, String icon, String status)
    {
        String job = Instances.job(jobName);
        instance.jobAction(NESTED_2, jobName, icon,
            () -> api.jobStatus(instance.id(), NESTED_2, job).orElse("<not live>"));
        api.waitForJob(instance.id(), NESTED_2, job, status, Instances.WAIT);
    }

    /** The instance is still PREPARED on the context machine, and still listed on the Prepared tab. */
    private static void assertStillPrepared(Page page, SchedulerApi api, String prepared, String after)
    {
        assertThat(api.instanceStatus(prepared)).as("instance status after " + after).contains("PREPARED");
        assertThat(preparedRows(page, NESTED)).as("Prepared tab after " + after)
            .extracting(r -> r.get("Job Plan Instance Id")).containsExactly(prepared);
    }

    @Test
    void preparedInstanceFollowsThePlansEnabledState(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        jobPlans.open().ensureUploaded(PLAN, api);
        // an earlier, failed run may have left the plan disabled (its Enabled button is then the clickable one)
        if (jobPlans.grid().inRowWithCell(PLAN, "vaadin-button", "Enabled").isEnabled())
        {
            jobPlans.setEnabled(PLAN, true);
        }
        String prepared = awaitPrepared(api);

        Grid grid = new MonitoringPage(page).open().prepared();
        assertThat(grid.headerTexts()).containsSubsequence("Job Plan Name", "Job Plan Instance Id",
            "Context Instance Start Date/Time");
        List<Map<String, String>> rows = preparedRows(page);
        assertThat(rows).as("prepared instances of " + PLAN).hasSize(1);
        assertThat(rows.get(0)).containsEntry("Job Plan Instance Id", prepared);
        assertThat(rows.get(0).get("Context Instance Start Date/Time")).matches(TIMESTAMP);

        jobPlans.open().setEnabled(PLAN, false);
        assertThat(preparedId(api)).as("prepared instance once the plan is disabled").isEmpty();
        assertThat(preparedRows(page)).as("prepared rows once the plan is disabled").isEmpty();

        jobPlans.open().setEnabled(PLAN, true);
        String again = awaitPrepared(api);
        assertThat(again).as("a new prepared instance").isNotEqualTo(prepared);
        assertThat(preparedRows(page)).extracting(r -> r.get("Job Plan Instance Id")).containsExactly(again);
    }

    /**
     * Skipping a job of a prepared instance, and enabling it again, leave the instance PREPARED. The job skipped,
     * futureThirdJob, waits on another command job, in the second child plan under the root: skipping it makes the
     * dashboard work out which jobs could run next, which re-evaluates the root after the first child plan, and that
     * used to move the instance to WAITING. (In the first child plan, the same skip stops before the root is reached.)
     */
    @Test
    void preparedInstanceStaysPreparedWhenAJobIsSkippedAndEnabled(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        String prepared = preparedNestedInstance(jobPlans, api);

        ContextInstancePage instance = ContextInstancePage.open(page, prepared);
        act(instance, api, "futureThirdJob", ContextInstancePage.SKIP, "SKIPPED");
        assertStillPrepared(page, api, prepared, "skipping futureThirdJob");

        instance = ContextInstancePage.open(page, prepared);
        act(instance, api, "futureThirdJob", ContextInstancePage.ENABLE, "WAITING");
        assertStillPrepared(page, api, prepared, "enabling futureThirdJob again");
    }

    /**
     * Disabling a job of a prepared instance, and reinstating it, leave the instance PREPARED. Both used to set the
     * instance to WAITING outright.
     */
    @Test
    void preparedInstanceStaysPreparedWhenAJobIsDisabledAndReinstated(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        String prepared = preparedNestedInstance(jobPlans, api);

        ContextInstancePage instance = ContextInstancePage.open(page, prepared);
        act(instance, api, "futureThirdJob", ContextInstancePage.DISABLE, "DISABLED");
        assertStillPrepared(page, api, prepared, "disabling futureThirdJob");

        instance = ContextInstancePage.open(page, prepared);
        act(instance, api, "futureThirdJob", ContextInstancePage.REINSTATE, "WAITING");
        assertStillPrepared(page, api, prepared, "reinstating futureThirdJob");
    }
}
