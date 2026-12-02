package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.pages.scheduler.SchedulerPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What the scheduler shows about what has happened: an instance's and a job's system events (the operator actions
 * recorded against them, or "No System Events"), a job's execution history, and the Scheduler view's job search.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobHistoryIT
{
    private static final String FAILURE = "E2E-FAILURE";
    private static final String FAILURE_CHILD = FAILURE + "-1";

    /** E2E-FAILURE after its trigger completed and failJob failed: live, with history. */
    private static ContextInstancePage failedInstance(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, FAILURE);
        agent.fireJob(FAILURE, instance.id(), "trigger", List.of(FAILURE_CHILD), FakeSchedulerAgent.Outcome.succeed());
        Instances.waitForJob(api, instance, FAILURE_CHILD, "failJob", "ERROR");
        return ContextInstancePage.open(instance.page(), instance.id());
    }

    /**
     * Open a System Events dialog with {@code opener} and return its grid. System events are found by a search that
     * can trail the write by a moment (Mongo Atlas Search indexes about a second later), so while the dashboard
     * still answers "No System Events" the dialog is closed and opened again.
     */
    private static Grid systemEvents(Page page, Runnable opener)
    {
        return openHistory(page, opener, "systemEventHistoryGrid", "No System Events");
    }

    /**
     * Open a history dialog with {@code opener} and return its grid ({@code gridId}). History is found by a search that
     * can trail the write (on Mongo, Atlas Search indexes about a second later): while the dashboard still answers with
     * its "nothing yet" confirm ({@code noneHeader}), that is closed and the dialog opened again, for up to 30s.
     */
    private static Grid openHistory(Page page, Runnable opener, String gridId, String noneHeader)
    {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
        while (true)
        {
            opener.run();
            Vaadin.waitForVaadin(page);
            Locator grid = page.locator("#" + gridId);
            Locator none = page.locator("vaadin-confirm-dialog[opened]");
            page.waitForFunction("id => document.getElementById(id) || document.querySelector('vaadin-confirm-dialog[opened]')",
                gridId);
            if (grid.count() > 0)
            {
                Grid found = new Grid(grid);
                found.waitForLoaded();
                return found;
            }
            assertThat(none.last()).hasAttribute("aria-label", noneHeader);
            Vaadin.confirm(page);
            if (System.nanoTime() > deadline)
            {
                throw new AssertionError("still '" + noneHeader + "' after 30s");
            }
            Instances.sleep(1000);
        }
    }

    /**
     * The rows of a System Events dialog once they satisfy {@code complete}: events that were just written can be
     * missing for a moment (the search trails the writes), so until then the dialog is closed and opened again.
     */
    private static List<Map<String, String>> systemEventsUntil(Page page, Runnable opener,
                                                               java.util.function.Predicate<List<Map<String, String>>> complete)
    {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(30).toNanos();
        while (true)
        {
            List<Map<String, String>> rows = systemEvents(page, opener).rows();
            if (complete.test(rows) || System.nanoTime() > deadline)
            {
                return rows;
            }
            page.keyboard().press("Escape");
            Vaadin.waitForVaadin(page);
            Instances.sleep(1000);
        }
    }

    /** At least two events (the hold and the release) mention the job. */
    private static boolean heldAndReleased(List<Map<String, String>> rows, String job)
    {
        return rows.stream().filter(r -> String.join(" ", r.values()).contains(job)).count() >= 2;
    }

    private static String allText(List<Map<String, String>> rows)
    {
        return rows.stream().map(Map::values).flatMap(java.util.Collection::stream)
            .reduce("", (a, b) -> a + "\n" + b);
    }

    /**
     * A new instance's only system event is its creation (creating it from the Job Plans grid is recorded), and a job
     * nobody has acted on has none: "No System Events".
     */
    @Test
    void newInstanceListsOnlyItsCreationAndAnUntouchedJobHasNoSystemEvents(JobPlansPage jobPlans, SchedulerApi api)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, "E2E-CHAIN");
        Page page = instance.page();

        List<Map<String, String>> events = systemEventsUntil(page,
            () -> page.locator("#contextInstanceSystemEventsButton").click(), rows -> !rows.isEmpty());
        assertThat(events).as("system events of a new instance").isNotEmpty()
            .allSatisfy(r -> assertThat(String.join(" ", r.values())).contains("Manually Created"));
        page.keyboard().press("Escape");
        Vaadin.waitForVaadin(page);

        instance.jobs().inRow("okB", "vaadin-button[title='System Events']").click();
        Vaadin.waitForVaadin(page);
        Locator none = page.locator("vaadin-confirm-dialog[opened]").last();
        assertThat(none).hasAttribute("aria-label", "No System Events");
        Vaadin.confirm(page);
    }

    @Test
    void operatorActionsAreListedForTheInstanceAndTheJob(JobPlansPage jobPlans, SchedulerApi api)
    {
        String plan = "E2E-CHAIN";
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);
        Page page = instance.page();
        instance.jobAction("okA", ContextInstancePage.HOLD);
        Instances.waitForJob(api, instance, plan + "-1", "okA", "ON_HOLD");
        instance.jobAction("okA", ContextInstancePage.RELEASE);
        Instances.waitForJob(api, instance, plan + "-1", "okA", "WAITING");

        List<Map<String, String>> instanceEvents = systemEventsUntil(page,
            () -> page.locator("#contextInstanceSystemEventsButton").click(), rows -> heldAndReleased(rows, "okA"));
        assertThat(instanceEvents).as("system events of the instance").hasSizeGreaterThanOrEqualTo(2);
        assertThat(allText(instanceEvents)).as("system events of the instance").contains("okA");
        page.keyboard().press("Escape");
        Vaadin.waitForVaadin(page);

        Grid jobs = instance.jobs();
        List<Map<String, String>> jobEvents = systemEventsUntil(page,
            () -> jobs.inRow("okA", "vaadin-button[title='System Events']").click(), rows -> heldAndReleased(rows, "okA"));
        assertThat(jobEvents).as("system events of okA").hasSizeGreaterThanOrEqualTo(2);
        assertThat(allText(jobEvents)).as("system events of okA").contains("okA").doesNotContain("okB");
        page.keyboard().press("Escape");
    }

    @Test
    void jobExecutionHistoryListsEachRunWithItsStatus(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        ContextInstancePage instance = failedInstance(jobPlans, api, agent);
        Page page = instance.page();

        Grid jobs = instance.jobs();
        Grid history = openHistory(page,
            () -> jobs.inRow("failJob", "vaadin-icon[title='View job execution history']").click(),
            "jobExecutionHistoryGrid", "No Job Execution History");

        assertThat(history.headerTexts()).containsSubsequence("Fire Time", "Completion Time", "Status");
        List<Map<String, String>> runs = history.rows();
        assertThat(runs).as("runs of failJob").hasSize(1);
        assertThat(runs.get(0).get("Status")).isEqualTo("ERROR");
        page.keyboard().press("Escape");
    }

    @Test
    @Tag("smoke")
    void jobSearchFindsJobsByNameAcrossPlans(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        jobPlans.open().ensureUploaded(FAILURE, api);
        new SchedulerPage(page).open();

        Locator field = page.locator("#jobSearchField");
        page.locator("#jobSearchButton").click();
        Vaadin.waitForVaadin(page);
        assertThat(field).hasAttribute("invalid", "");

        Vaadin.fillField(field, "failJob");
        page.locator("#jobSearchButton").click();
        Vaadin.waitForVaadin(page);
        Grid found = new Grid(page.locator("#jobSearchGrid"));
        found.waitForLoaded();
        assertThat(found.headerTexts()).containsSubsequence("Job Name", "Job Type", "Job Plan");
        assertThat(found.rows()).as("jobs named failJob")
            .anySatisfy(r -> assertThat(r).containsEntry("Job Name", "failJob").containsEntry("Job Plan", FAILURE));
        page.keyboard().press("Escape");
        Vaadin.waitForVaadin(page);

        Vaadin.fillField(field, "noSuchJob-" + System.nanoTime());
        page.locator("#jobSearchButton").click();
        Vaadin.expectNotification(page, "No jobs found!");
    }
}
