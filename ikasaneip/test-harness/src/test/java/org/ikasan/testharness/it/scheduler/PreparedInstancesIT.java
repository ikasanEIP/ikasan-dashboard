package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.pages.scheduler.MonitoringPage;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The monitoring view's Prepared Future Job Plan Instances tab. An enabled plan has a prepared instance waiting for
 * its next time window (here the next 1 January): disabling the plan removes it, enabling the plan prepares a new
 * one. Uses its own plan (E2E-PREPARED), which it disables and enables.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class PreparedInstancesIT
{
    private static final String PLAN = "E2E-PREPARED";
    private static final String TIMESTAMP = "\\d{2}/\\d{2}/\\d{4} \\d{2}:\\d{2}:\\d{2}\\.\\d{3} \\[.+ - .+\\]";

    /** The plan's prepared instance id, as the REST API reports it. */
    private static Optional<String> preparedId(SchedulerApi api)
    {
        return api.instances(true).stream()
            .filter(i -> PLAN.equals(i.contextName()) && "PREPARED".equals(i.instanceStatus()))
            .map(SchedulerApi.Instance::contextInstanceId).findFirst();
    }

    private static String awaitPrepared(SchedulerApi api)
    {
        long deadline = System.nanoTime() + Instances.WAIT.toNanos();
        Optional<String> id = preparedId(api);
        while (id.isEmpty() && System.nanoTime() < deadline)
        {
            Instances.sleep(500);
            id = preparedId(api);
        }
        return id.orElseThrow(() -> new AssertionError("no prepared instance of " + PLAN));
    }

    private static List<Map<String, String>> preparedRows(Page page)
    {
        Grid grid = new MonitoringPage(page).open().prepared();
        return grid.rows().stream().filter(r -> PLAN.equals(r.get("Job Plan Name"))).toList();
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
}
