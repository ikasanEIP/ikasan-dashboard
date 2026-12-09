package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.DesignerPage;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Objects;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The tabs of a job plan instance other than Job Instances (covered by JobInstanceActionsIT): Job Plan Tree, Job Plan
 * Visualisation, DAG View, Job Plan Raw JSON, Audit and Dead Letter Queue; and the management view's Job Plan
 * Instances tab. Scenarios: expectations/scheduler/instance-tabs.yaml.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class ContextInstanceTabsIT
{
    /** The plan's instance after its trigger completed and failJob failed: live, with jobs in three states. */
    private static ContextInstancePage failedInstance(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent,
                                                      String plan)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);
        agent.fireJob(plan, instance.id(), "trigger", List.of(plan + "-1"), FakeSchedulerAgent.Outcome.succeed());
        Instances.waitForJob(api, instance, plan + "-1", "failJob", "ERROR");
        return ContextInstancePage.open(instance.page(), instance.id());
    }

    /** The plan's instance run to the end: it has no context machine any more. */
    private static ContextInstancePage endedInstance(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent,
                                                     String plan)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);
        agent.fireJob(plan, instance.id(), "trigger", List.of(plan + "-1"), FakeSchedulerAgent.Outcome.succeed());
        api.waitForInstance(instance.id(), "ENDED", Instances.WAIT);
        return instance;
    }

    private static List<Map<String, Object>> dagNodes(ContextInstancePage instance)
    {
        return tools.jackson.databind.json.JsonMapper.builder().build()
            .readValue(instance.dagNodesJson(), new tools.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
    }

    private static String plan(Scenario s)
    {
        return String.valueOf(s.input().get("plan"));
    }

    /** The row whose name cell is the job (by name, or by identifier when display names are off). */
    private static Map<String, String> treeRow(List<Map<String, String>> rows, String job)
    {
        return rows.stream().filter(r -> {
                String name = Objects.toString(r.get("Job Plan Name/Job Name"), "");
                return name.equals(job) || name.equals(Instances.job(job));
            }).findFirst()
            .orElseThrow(() -> new AssertionError("no tree row for job " + job + " in " + rows));
    }

    @Test
    @Tag("smoke")
    @SuppressWarnings("unchecked")
    void instanceOffersItsTabs(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "instance tabs");
        ContextInstancePage instance = failedInstance(jobPlans, api, agent, plan(s));

        assertThat(instance.tabLabels()).containsExactlyElementsOf((List<String>) s.expect().get("tabs"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void treeShowsEachJobUnderItsChildPlanWithItsStatus(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "tree");
        ContextInstancePage instance = failedInstance(jobPlans, api, agent, plan(s));

        Grid tree = instance.tree();
        assertThat(tree.headerTexts()).containsSubsequence((List<String>) s.expect().get("headers"));
        List<Map<String, String>> rows = tree.rows();
        assertThat(rows).extracting(r -> r.get("Job Plan Name/Job Name"))
            .as("tree rows").contains(String.valueOf(s.input().get("child")));
        ((Map<String, String>) s.expect().get("jobs")).forEach((job, status) ->
            assertThat(treeRow(rows, job).get("Status")).as("tree status of " + job).isEqualTo(status));
    }

    /**
     * Hold all and Release all in the tree row of a child plan with no jobs of its own act on the jobs of the plan
     * nested in it. Release all used to count only the child plan's own held jobs, so it found none to release.
     */
    @Test
    void treeHoldsAndReleasesTheJobsOfNestedChildPlans(JobPlansPage jobPlans, SchedulerApi api)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "tree hold and release all nested jobs");
        String child = String.valueOf(s.input().get("child"));
        String nested = String.valueOf(s.input().get("nested"));
        String job = String.valueOf(s.input().get("job"));
        ContextInstancePage instance = Instances.start(jobPlans, api, plan(s));
        Page page = instance.page();

        instance.treeAction(child, ContextInstancePage.HOLD_ALL_NESTED);
        Vaadin.confirm(page);
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("held")));
        Instances.waitForJob(api, instance, nested, job, "ON_HOLD");
        assertThat(api.jobStatus(instance.id(), nested, Instances.job(String.valueOf(s.input().get("scheduled")))))
            .as("scheduled job not held").contains("WAITING");

        instance.treeAction(child, ContextInstancePage.RELEASE_ALL_NESTED);
        Locator confirm = page.locator("vaadin-confirm-dialog[opened]").last();
        assertThat(confirm).containsText(String.valueOf(s.expect().get("confirm")));
        Vaadin.confirm(page);
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("released")));
        Instances.waitForJob(api, instance, nested, job, "WAITING");
    }

    /** Release all in a child plan's tree row, when no job of the instance is held, says so and asks nothing. */
    @Test
    void treeReleaseAllWithNothingHeldSaysThereIsNothingToRelease(JobPlansPage jobPlans, SchedulerApi api)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "tree release all with nothing held");
        ContextInstancePage instance = Instances.start(jobPlans, api, plan(s));
        Page page = instance.page();

        instance.treeAction(String.valueOf(s.input().get("child")), ContextInstancePage.RELEASE_ALL_NESTED);
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("notification")));
        assertThat(page.locator("vaadin-confirm-dialog[opened]")).hasCount(0);
        assertThat(api.jobStatus(instance.id(), String.valueOf(s.input().get("nested")),
            Instances.job(String.valueOf(s.input().get("job"))))).as("job left as it was").contains("WAITING");
    }

    @Test
    @SuppressWarnings("unchecked")
    void visualisationDagAndRawJsonShowTheInstance(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "visualisation and dag");
        ContextInstancePage instance = failedInstance(jobPlans, api, agent, plan(s));
        // the instance opens in its own browser tab
        Page page = instance.page();
        List<String> jobs = (List<String>) s.expect().get("jobs");

        instance.tab("instanceVisualisationTab");
        DesignerPage canvas = new DesignerPage(page).onCurrentPage();
        canvas.awaitAnyFigure();
        assertThat(canvas.figures()).extracting(DesignerPage.Figure::id).as("figures of the instance visualisation")
            .contains(((List<String>) s.expect().get("figures")).toArray(String[]::new));

        // the child plan's state (the DAG node's colour) follows its job's ERROR a moment later, and the DAG is drawn
        // once per opening of the view: open it again until it has caught up
        Map<String, Object> node = (Map<String, Object>) s.expect().get("dag");
        List<Map<String, Object>> dag = dagNodes(instance);
        long deadline = System.nanoTime() + Instances.WAIT.toNanos();
        while (dag.stream().noneMatch(n -> n.entrySet().containsAll(node.entrySet())) && System.nanoTime() < deadline)
        {
            Instances.sleep(1000);
            instance = ContextInstancePage.open(page, instance.id());
            dag = dagNodes(instance);
        }
        assertThat(dag).as("DAG nodes")
            .anySatisfy(n -> assertThat(n).containsAllEntriesOf(node));

        instance.tab("instanceRawContextTab");
        String json = String.valueOf(page.locator("lit-ace").first().evaluate(
            "e => e.value || (e.editor && e.editor.getValue && e.editor.getValue())"
                + " || (e.shadowRoot && e.shadowRoot.textContent) || e.textContent"));
        assertThat(json).as("raw JSON of the instance").contains(instance.id()).contains(jobs);
    }

    @Test
    @SuppressWarnings("unchecked")
    void auditRecordsEachEventAndTheJobsItRaised(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "audit");
        ContextInstancePage instance = failedInstance(jobPlans, api, agent, plan(s));

        Map<String, String> raisedBy = (Map<String, String>) s.expect().get("raised");
        Grid audit = instance.audit();
        assertThat(audit.headerTexts()).containsSubsequence((List<String>) s.expect().get("headers"));
        // audit records are found by a search that can trail the writes: refresh until every source event is there
        List<Map<String, String>> rows = audit.rows();
        long deadline = System.nanoTime() + Instances.WAIT.toNanos();
        while (!rows.stream().map(r -> r.get("Source Event")).toList().containsAll(raisedBy.keySet())
            && System.nanoTime() < deadline)
        {
            Instances.sleep(1000);
            rows = instance.audit().rows();
        }
        final List<Map<String, String>> found = rows;
        raisedBy.forEach((source, raised) -> {
            Map<String, String> row = found.stream().filter(r -> source.equals(r.get("Source Event"))).findFirst()
                .orElseThrow(() -> new AssertionError("no audit row for " + source + " in " + found));
            assertThat(row.get("Job Raise Event/s")).as("jobs raised by " + source).isEqualTo(raised);
            assertThat(row.get("Created Date/Time")).as("created of " + source).isNotBlank();
        });
    }

    @Test
    @SuppressWarnings("unchecked")
    void deadLetterQueueIsManagedOnlyWhileTheInstanceIsLive(JobPlansPage jobPlans, SchedulerApi api,
                                                            FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "dead letter queue");

        ContextInstancePage live = failedInstance(jobPlans, api, agent, String.valueOf(s.input().get("live")));
        Locator queue = live.deadLetterQueue();
        assertThat(queue).hasId("instanceDlqGrid");
        Grid grid = new Grid(queue);
        assertThat(grid.headerTexts()).containsSubsequence((List<String>) s.expect().get("headers"));
        assertThat(grid.rows()).as("dead letters of a healthy instance").isEmpty();

        // an ended instance's context machine leaves the cache a moment after it ends: open it again until it has
        String endedId = endedInstance(jobPlans, api, agent, String.valueOf(s.input().get("ended"))).id();
        Locator unavailable = ContextInstancePage.open(live.page(), endedId).deadLetterQueue();
        long deadline = System.nanoTime() + Instances.WAIT.toNanos();
        while (!"instanceDlqUnavailable".equals(unavailable.getAttribute("id")) && System.nanoTime() < deadline)
        {
            Instances.sleep(1000);
            unavailable = ContextInstancePage.open(live.page(), endedId).deadLetterQueue();
        }
        assertThat(unavailable).hasId("instanceDlqUnavailable");
        assertThat(unavailable).hasText(String.valueOf(s.expect().get("unavailable")));
    }

    @Test
    void managementViewListsThePlansInstances(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent, Page page)
    {
        Scenario s = Scenarios.one("scheduler/instance-tabs", "job plan instances tab");
        ContextInstancePage instance = endedInstance(jobPlans, api, agent, plan(s));

        Vaadin.gotoRoute(page, "contextTemplateManagement/" + plan(s));
        page.locator("#jobPlanContextInstancesTab").click();
        Vaadin.waitForVaadin(page);
        Grid grid = new Grid(page.locator("#jobPlanInstanceGrid"));
        grid.waitForText(instance.id());
        Map<String, String> row = grid.rows().stream().filter(r -> r.containsValue(instance.id())).findFirst()
            .orElseThrow(() -> new AssertionError("no row for instance " + instance.id()));
        assertThat(row.get("Status")).isEqualTo(String.valueOf(s.expect().get("status")));
    }
}
