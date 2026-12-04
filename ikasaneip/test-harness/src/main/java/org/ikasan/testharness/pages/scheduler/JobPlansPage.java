package org.ikasan.testharness.pages.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.scheduler.JobPlans;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Timeouts;
import org.ikasan.testharness.support.Vaadin;

import java.nio.file.Path;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/** The Scheduler view's Job Plans tab (ContextTemplateWidget): the job plan grid and its actions. */
public class JobPlansPage
{
    /** Row action icons, by their title (IconDecorator tooltips). */
    public static final String DELETE = "Delete Job Plan";
    public static final String CREATE_INSTANCE = "Create a new instance of the job plan.";
    public static final String OPEN_IN_NEW_WINDOW = "Open in new window";
    public static final String EXPORT = "Export jobs and associated artifacts";
    public static final String EXPORT_WITH_TOKENS = "Export jobs and associated artifacts with tokens";

    private final Page page;

    public JobPlansPage(Page page)
    {
        this.page = page;
    }

    public Page page()
    {
        return page;
    }

    public JobPlansPage open()
    {
        Vaadin.gotoRoute(page, "scheduler");
        page.locator("#contextTemplateTab").click();
        Vaadin.waitForVaadin(page);
        assertThat(page.locator("#jobPlanGrid")).isAttached();
        grid().waitForLoaded();
        return this;
    }

    public Grid grid()
    {
        return new Grid(page.locator("#jobPlanGrid"));
    }

    public void refresh()
    {
        page.locator("#refreshJobPlanGridButton").click();
        Vaadin.waitForVaadin(page);
        grid().waitForLoaded();
    }

    /** Upload a job plan fixture (data/jobplans/&lt;plan&gt;) and confirm provisioning. */
    public void upload(String plan)
    {
        // on the docker stack's real agent every job runs on its one container, whatever agents the plan names;
        // an installed dashboard's plans keep their agents (scheduler.planAgents)
        org.ikasan.testharness.config.HarnessConfig.Scheduler scheduler =
            org.ikasan.testharness.junit.HarnessSession.current().config().scheduler();
        upload(JobPlans.zip(plan, scheduler.uploadAgent()), "Successfully provisioned context!");
        grid().waitForText(plan);
    }

    /** Upload a file and expect the given notification (success or error). */
    public void upload(Path file, String expectedNotification)
    {
        Locator dialog = openUploadDialog();
        dialog.locator("#jobPlanUpload input[type=file]").setInputFiles(file);
        // the upload completes when the file entry is marked complete
        assertThat(dialog.locator("vaadin-upload-file[complete]").first()).isAttached();
        page.locator("#jobPlanUploadSaveButton").click();
        Vaadin.waitForVaadin(page);
        // Save asks "provision?" (ContextImportFileDialog), or answers at once when there is no file. The question can
        // open a moment after the click (seen on a loaded Solr run): wait for one or the other rather than look once,
        // or the upload is never confirmed - nothing is provisioned, and its dialogs stay open over the page.
        page.waitForFunction("() => document.querySelector('vaadin-confirm-dialog[opened]')"
                + " || (window.__harnessNotifications || []).length > 0", null,
            new Page.WaitForFunctionOptions().setTimeout(Timeouts.millis(15_000)));
        if (page.locator("vaadin-confirm-dialog[opened]").count() > 0)
        {
            Vaadin.confirm(page);
        }
        Vaadin.expectNotification(page, expectedNotification);
    }

    public Locator openUploadDialog()
    {
        page.locator("#uploadJobPlanButton").click();
        return Vaadin.dialog(page, "Upload Job Plan");
    }

    /** Upload the fixture unless a plan of that name already exists. */
    public void ensureUploaded(String plan, SchedulerApi api)
    {
        if (!api.planExists(plan))
        {
            upload(plan);
        }
    }

    /**
     * Click a row action icon of a plan by its title. The grid is not filtered first: on Mongo the name filter goes
     * through Atlas Search, whose index lags a just-uploaded plan. The plans no longer all fit on screen, so the row is
     * found by scrolling the grid (Grid#inRowWithCell), matching the name cell exactly: another row's description may
     * mention the plan. A plan just uploaded may need a refresh of the grid before it is listed.
     */
    public void rowAction(String plan, String iconTitle)
    {
        String icon = "vaadin-icon[title='" + iconTitle + "']";
        long deadline = System.nanoTime() + Timeouts.seconds(30).toNanos();
        while (true)
        {
            try
            {
                grid().inRowWithCell(plan, icon).click();
                break;
            }
            catch (IllegalStateException notListed)
            {
                if (System.nanoTime() > deadline)
                {
                    throw new AssertionError("job plan " + plan + " is not in the Job Plans grid", notListed);
                }
                refresh();
            }
        }
        Vaadin.waitForVaadin(page);
    }

    /**
     * Create a new instance of the plan with the grid's + action. The dashboard opens the instance in a new tab;
     * that tab is returned as a page object.
     *
     * @param updateParameters tick "Update Parameters Prior to Initiating New Job Plan Instance"
     */
    public ContextInstancePage createInstance(String plan, boolean updateParameters)
    {
        rowAction(plan, CREATE_INSTANCE);
        if (updateParameters)
        {
            page.locator("vaadin-confirm-dialog[opened] vaadin-checkbox").first().click();
        }
        Page instance = page.context().waitForPage(() -> Vaadin.confirm(page));
        instance.waitForLoadState();
        Vaadin.waitForVaadin(instance);
        return new ContextInstancePage(instance, ContextInstancePage.idFromUrl(instance.url()));
    }

    /**
     * Create an instance with "update parameters prior to initiating" ticked: confirming opens the parameters dialog
     * (instance values), and saving it opens the new instance in its own tab.
     */
    public ContextInstancePage createInstanceWithParameters(String plan, java.util.Map<String, String> values)
    {
        rowAction(plan, CREATE_INSTANCE);
        Vaadin.setChecked(page.locator("vaadin-confirm-dialog[opened] vaadin-checkbox").first(), true);
        Vaadin.confirm(page);
        ParametersDialog parameters = ParametersDialog.open(page);
        values.forEach(parameters::setValue);
        Page instance = page.context().waitForPage(() -> parameters.submit("Save"));
        instance.waitForLoadState();
        Vaadin.waitForVaadin(instance);
        return new ContextInstancePage(instance, ContextInstancePage.idFromUrl(instance.url()));
    }

    /** Enable or disable the plan with its Enabled/Disabled buttons (confirm, then the progress dialog). */
    public void setEnabled(String plan, boolean enabled)
    {
        // the plan's own row, wherever it is in the grid (see rowAction)
        grid().inRowWithCell(plan, "vaadin-button", enabled ? "Enabled" : "Disabled").click();
        Vaadin.confirm(page);
        Vaadin.waitForVaadin(page);
        assertThat(page.locator("#pblbl")).hasCount(0);
    }

    /** Delete the plan (confirm, progress) and wait for the success notification. */
    public void delete(String plan)
    {
        rowAction(plan, DELETE);
        Vaadin.confirm(page);
        Vaadin.expectNotification(page, "The context template has been deleted successfully.");
    }

    /** Open a plan's export dialog (with or without tokens) and download one of its bundles by link text. */
    public com.microsoft.playwright.Download export(String plan, boolean withTokens, String linkText)
    {
        rowAction(plan, withTokens ? EXPORT_WITH_TOKENS : EXPORT);
        Locator dialog = Vaadin.dialog(page, linkText);
        com.microsoft.playwright.Download download = page.waitForDownload(() ->
            dialog.locator("a").filter(new Locator.FilterOptions().setHasText(linkText)).first().click());
        Vaadin.closeDialog(page, dialog);
        return download;
    }

    /** Open the New Job Plan dialog. */
    public Locator openNewPlanDialog()
    {
        page.locator("#newJobPlanButton").click();
        return Vaadin.dialog(page, "New Job Plan Template");
    }
}
