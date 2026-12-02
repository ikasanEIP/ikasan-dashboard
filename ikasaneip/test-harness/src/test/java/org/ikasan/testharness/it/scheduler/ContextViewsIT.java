package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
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
 * Job plan views (context profiles): a child plan saved as a view from the visual editor ("Add As Context View", a new
 * profile, its name required) is listed under the plan's Job Plan Views &gt; My Views, and choosing it draws that
 * child plan. Uses E2E-NESTED and a uniquely named profile.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class ContextViewsIT
{
    private static final String PLAN = "E2E-NESTED";
    private static final String CHILD = PLAN + "-STEP-2";

    @Test
    void childPlanSavedAsAViewIsListedUnderMyViewsAndOpensThatChild(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        jobPlans.open().ensureUploaded(PLAN, api);
        new DesignerPage(page).openJobPlan(PLAN, CHILD, "scheduler-agent-step2Job");

        Vaadin.button(page.locator("body"), "Add As Context View").click();
        Locator dialog = Vaadin.dialog(page, "Job Plan Profile Management");
        Vaadin.button(dialog, "New Profile").click();
        Vaadin.waitForVaadin(page);
        Vaadin.button(dialog, "Save").click();
        Vaadin.waitForVaadin(page);
        assertThat(dialog.getByText("Profile name is required!").first()).isVisible();

        String profile = "harness-view-" + System.nanoTime();
        Vaadin.fillField(Vaadin.field(dialog, "Profile Name"), profile);
        Vaadin.button(dialog, "Save").click();
        Vaadin.expectNotification(page, "Job Plan Profile successfully saved!");
        Vaadin.closeDialog(page, dialog);

        Vaadin.gotoRoute(page, "contextTemplateManagement/" + PLAN);
        page.locator("#jobPlanVisualisationTab").click();
        Vaadin.waitForVaadin(page);
        page.locator("#contextViewMenuBar").getByText("Job Plan Views").first().click();
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName("My Views").setExact(true)).click();
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(CHILD).setExact(true)).first().click();
        Vaadin.waitForVaadin(page);

        // the view draws the chosen child plan on its own (its figure and label), not the rest of the plan
        DesignerPage canvas = new DesignerPage(page).onCurrentPage();
        canvas.awaitFigure(CHILD);
        assertThat(canvas.figures()).extracting(DesignerPage.Figure::id).as("figures once the view is chosen")
            .contains(CHILD).doesNotContain(PLAN + "-STEP-1");
    }
}
