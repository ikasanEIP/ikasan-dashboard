package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.DesignerPage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Adding a child job plan from the management view's visualisation (Add Job Plan): the form's validation, the new
 * child drawn and saved into the plan straight away, and a name already used within the plan refused. Uses its own
 * plan (E2E-CHILDREN), deleted and uploaded again first.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobPlanChildIT
{
    private static final String PLAN = "E2E-CHILDREN";
    private static final String CHILD = PLAN + "-2";

    private static void openManagement(Page page)
    {
        Vaadin.gotoRoute(page, "contextTemplateManagement/" + PLAN);
        page.locator("#jobPlanVisualisationTab").click();
        Vaadin.waitForVaadin(page);
    }

    private static Locator openAddDialog(Page page)
    {
        Vaadin.button(page.locator("body"), "Add Job Plan").click();
        return Vaadin.dialog(page, "Add Child Job Plan");
    }

    private static String rawJson(Page page)
    {
        page.locator("#jobPlanRawContextTab").click();
        Vaadin.waitForVaadin(page);
        return String.valueOf(page.locator("lit-ace").first().evaluate(
            "e => e.value || (e.editor && e.editor.getValue && e.editor.getValue())"
                + " || (e.shadowRoot && e.shadowRoot.textContent) || e.textContent"));
    }

    @Test
    void childJobPlanIsValidatedDrawnAndSaved(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        if (api.planExists(PLAN))
        {
            jobPlans.open().delete(PLAN);
        }
        jobPlans.open().upload(PLAN);
        openManagement(page);

        Locator dialog = openAddDialog(page);
        Vaadin.button(dialog, "Add").click();
        Vaadin.waitForVaadin(page);
        assertThat(dialog.getByText("Job Plan name is required").first()).isVisible();
        assertThat(dialog.getByText("A context description is required").first()).isVisible();

        Vaadin.fillField(Vaadin.field(dialog, "Job Plan Name"), CHILD);
        Vaadin.fillField(Vaadin.field(dialog, "Job Plan description"), "Added by the test harness");
        Vaadin.button(dialog, "Add").click();
        Vaadin.waitForVaadin(page);
        assertThat(dialog).isHidden();

        DesignerPage canvas = new DesignerPage(page).onCurrentPage();
        canvas.awaitFigure(CHILD);

        // saved with the plan: there after the view is opened again
        openManagement(page);
        assertThat(rawJson(page)).as("the plan as stored").contains("\"" + CHILD + "\"");
    }

    @Test
    void childJobPlanNameMustBeUniqueWithinThePlan(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        jobPlans.open().ensureUploaded(PLAN, api);
        openManagement(page);
        String before = rawJson(page);
        page.locator("#jobPlanVisualisationTab").click();
        Vaadin.waitForVaadin(page);

        Locator dialog = openAddDialog(page);
        Vaadin.fillField(Vaadin.field(dialog, "Job Plan Name"), PLAN + "-1");
        Vaadin.fillField(Vaadin.field(dialog, "Job Plan description"), "A second E2E-CHILDREN-1");
        Vaadin.button(dialog, "Add").click();
        Vaadin.waitForVaadin(page);

        // the confirm dialog's header is its aria-label; its body is the host's own (light DOM) content
        Locator error = page.locator("vaadin-confirm-dialog[opened]").last();
        assertThat(error).hasAttribute("aria-label", "Cannot add new job plan!");
        assertThat(error).containsText("A context of this name already exists.");
        Vaadin.confirm(page);

        openManagement(page);
        assertThat(rawJson(page)).as("the plan as stored").isEqualTo(before);
    }
}
