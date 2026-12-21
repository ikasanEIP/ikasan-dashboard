package org.ikasan.testharness.pages.scheduler;

import org.ikasan.testharness.support.Timeouts;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * A job plan instance (route {@code contextInstance/<id>_scheduledContextInstance}, ContextInstanceWidget):
 * header, tabs, the Job Instances grid with its per-job actions, and the instance-level Actions popup.
 */
public class ContextInstancePage
{
    private static final Logger logger = LoggerFactory.getLogger(ContextInstancePage.class);

    /** How long after clicking a job's action icon the browser has to send the click to the dashboard. */
    private static final Duration CLICK_SENT = Duration.ofSeconds(5);

    /** How many times a job's action icon is clicked before the harness gives up. */
    private static final int CLICK_ATTEMPTS = 3;

    /** How long a job action waits for open notifications to close before it clicks (a notification lasts 5 s). */
    private static final Duration NOTIFICATIONS_CLOSE = Duration.ofSeconds(6);

    /** Per-job action icons in the Job Instances grid, by title. */
    public static final String SKIP = "Skip Job";
    public static final String ENABLE = "Enable Job";
    public static final String HOLD = "Hold Job";
    public static final String RELEASE = "Release Job";
    public static final String DISABLE = "Disable Job";
    public static final String REINSTATE = "Reinstate Disabled Job";
    public static final String SUBMIT = "Submit Job";
    public static final String RESET = "Reset Job";
    public static final String ACKNOWLEDGE_ERROR = "Acknowledge Error";

    /** Action icons of a child plan's row in the Job Plan Tree tab, by title. */
    public static final String HOLD_ALL_NESTED = "Hold all nested command execution jobs";
    public static final String RELEASE_ALL_NESTED = "Release all nested command execution jobs";

    private final Page page;
    private final String id;
    private int lastClickAttempts;

    public ContextInstancePage(Page page, String contextInstanceId)
    {
        this.page = page;
        this.id = contextInstanceId;
    }

    /** contextInstance/&lt;id&gt;_scheduledContextInstance[/...] -> id */
    public static String idFromUrl(String url)
    {
        return url.replaceAll(".*/contextInstance/(job/)?", "").replaceAll("_scheduledContextInstance.*", "");
    }

    public static ContextInstancePage open(Page page, String contextInstanceId)
    {
        Vaadin.gotoRoute(page, "contextInstance/" + contextInstanceId + "_scheduledContextInstance");
        return new ContextInstancePage(page, contextInstanceId);
    }

    public Page page()
    {
        return page;
    }

    public String id()
    {
        return id;
    }

    // ------------------------------------------------------------------------------------------------- tabs

    public void tab(String tabId)
    {
        page.locator("#" + tabId).click();
        Vaadin.waitForVaadin(page);
    }

    /** The Job Instances tab's grid, refreshed. */
    public Grid jobs()
    {
        tab("instanceJobsTab");
        page.locator("#jobInstanceGridRefreshButton").click();
        Vaadin.waitForVaadin(page);
        Grid grid = new Grid(page.locator("#jobInstanceGrid"));
        grid.waitForLoaded();
        return grid;
    }

    /** Tab labels, in order. */
    public List<String> tabLabels()
    {
        return page.locator("vaadin-tab[id^='instance']").allTextContents().stream().map(String::trim).toList();
    }

    /** The Job Plan Tree tab's tree grid, refreshed and fully expanded (child plans open). */
    public Grid tree()
    {
        tab("instanceTreeTab");
        page.locator("#instanceTreeRefreshButton").click();
        Vaadin.waitForVaadin(page);
        Grid grid = new Grid(page.locator("#instanceTreeGrid"));
        grid.waitForLoaded();
        Locator collapsed = grid.root().locator("vaadin-grid-tree-toggle:not([expanded]):not([leaf])");
        for (int i = 0; i < 20 && collapsed.count() > 0; i++)
        {
            int toggles = grid.root().locator("vaadin-grid-tree-toggle").count();
            collapsed.first().click();
            Vaadin.waitForVaadin(page);
            grid.waitForLoaded();
            // the children are rendered a moment after the grid reports it has loaded: reading the rows before then
            // finds the plan and its child plan but none of the jobs
            try
            {
                page.waitForFunction("([grid, before]) => grid.querySelectorAll('vaadin-grid-tree-toggle').length > before",
                    new Object[]{grid.root().elementHandle(), toggles},
                    new Page.WaitForFunctionOptions().setTimeout(Timeouts.millis(5000)));
            }
            catch (com.microsoft.playwright.TimeoutError noChildren)
            {
                // an empty child plan has no rows to add
            }
        }
        return grid;
    }

    /**
     * Click an action icon in a child plan's row of the Job Plan Tree tab (refreshed and opened first). The row is the
     * one whose name cell is exactly the child plan, not that of a nested plan whose name starts with it. Whatever the
     * click opens (a confirmation, a notification) is left to the caller.
     */
    public void treeAction(String childPlan, String iconTitle)
    {
        tree().inRowWithCell(childPlan, "vaadin-icon[title='" + iconTitle + "']").click();
        Vaadin.waitForVaadin(page);
    }

    /** The Audit tab's grid (one row per scheduled process event), refreshed. */
    public Grid audit()
    {
        tab("instanceAuditTab");
        page.locator("#instanceAuditRefreshButton").click();
        Vaadin.waitForVaadin(page);
        Grid grid = new Grid(page.locator("#instanceAuditGrid"));
        grid.waitForLoaded();
        return grid;
    }

    /**
     * The Dead Letter Queue tab: its grid while the instance is live, or the "not available" message once it has
     * ended (its context machine is gone).
     */
    public Locator deadLetterQueue()
    {
        tab("instanceDlqTab");
        return page.locator("#instanceDlqGrid, #instanceDlqUnavailable").first();
    }

    /**
     * The DAG View tab's nodes as the server handed them to the dag-chart element (its {@code dagNodes} JSON).
     */
    public String dagNodesJson()
    {
        tab("instanceDagTab");
        Locator dag = page.locator("dag-chart").first();
        dag.waitFor();
        page.waitForFunction("() => { const d = document.querySelector('dag-chart'); return d && d.dagNodes; }");
        return String.valueOf(dag.evaluate("d => typeof d.dagNodes === 'string' ? d.dagNodes : JSON.stringify(d.dagNodes)"));
    }

    /** All rows of the Job Instances grid (refreshed first). */
    public List<Map<String, String>> jobRows()
    {
        return jobs().rows();
    }

    /** Status shown for a job in the Job Instances grid. */
    public String jobStatus(String jobName)
    {
        return jobRows().stream().filter(r -> jobName.equals(r.get("Job Name"))).map(r -> r.get("Status"))
            .findFirst().orElseThrow(() -> new AssertionError("No job " + jobName + " in instance " + id));
    }

    /**
     * Click a job's action icon in the Job Instances grid; confirms when a confirmation is asked. vaadin-grid only
     * renders the rows in view, and a large instance (hundreds of jobs) does not fit, so the row is found by scrolling
     * the grid (Grid#inRowWithCell), matching the job name cell exactly. The row, or the icon, may take a moment to
     * appear (the instance is still loading, or the job's state is still changing), so it is tried again for 15 s.
     */
    public void jobAction(String jobName, String iconTitle)
    {
        jobAction(null, jobName, iconTitle, null);
    }

    /**
     * As {@link #jobAction(String, String)}, in the row of the job in the given child plan: a job shared by several
     * child plans has a row in each, all with the same name. With no child plan, the first row of the job that
     * offers the icon is used.
     * <p>
     * With a status (the job's status as the dashboard has it, e.g. from SchedulerApi), the job's status is read before
     * the first click; before any further click, and when the icon cannot be found, a status that has changed means the
     * first click worked (or the job has moved on), and nothing more is clicked. When the action fails, every row of
     * the job (child plan, status, action icons) is written into the failure and the log.
     */
    public void jobAction(String child, String jobName, String iconTitle, Supplier<String> status)
    {
        jobAction(child, jobName, iconTitle, status, null);
    }

    /**
     * How many clicks the last job action took: 1 when the first click reached the dashboard.
     */
    public int lastClickAttempts()
    {
        return lastClickAttempts;
    }

    /**
     * As {@link #jobAction(String, String, String, Supplier)}; with notSubmitted, the icon is clicked again only while
     * it says the first click did nothing (for a submit: the status unchanged and no "Manually Submitted By").
     */
    private void jobAction(String child, String jobName, String iconTitle, Supplier<String> status,
        BooleanSupplier notSubmitted)
    {
        String icon = "vaadin-icon[title='" + iconTitle + "']";
        String before = status == null ? null : status.get();
        for (int attempt = 1; ; attempt++)
        {
            lastClickAttempts = attempt;
            boolean delivered;
            try
            {
                delivered = clickDelivered(child, jobName, icon);
            }
            catch (AssertionError noIcon)
            {
                if (taken(status, before, notSubmitted))
                {
                    return;
                }
                throw failure(jobName, "No '" + iconTitle + "' action for " + where(child, jobName), status, before, noIcon);
            }
            if (delivered)
            {
                break;
            }
            if (taken(status, before, notSubmitted))
            {
                logger.info("the click on '{}' of {} was taken: the job is no longer {} as it was", iconTitle,
                    where(child, jobName), before);
                return;
            }
            if (attempt == CLICK_ATTEMPTS)
            {
                throw failure(jobName, "Clicked '" + iconTitle + "' of " + where(child, jobName) + " " + CLICK_ATTEMPTS
                    + " times, and the browser never sent the click to the dashboard", status, before, null);
            }
            logger.warn("the click on '{}' of {} did not reach the dashboard (attempt {} of {}): clicking again",
                iconTitle, where(child, jobName), attempt, CLICK_ATTEMPTS);
        }
        Vaadin.waitForVaadin(page);
        if (page.locator("vaadin-confirm-dialog[opened]").count() > 0)
        {
            Vaadin.confirm(page);
        }
    }

    /**
     * Submit a job by hand for a plan run, from the row of its child plan: Submit Job, and for a command execution job
     * the submission dialog's Submit Job. The submit is judged by the job's status leaving the one it had before; the
     * notification "Job submitted successfully!" counts too, but is not needed (on a large instance it may come and
     * go unseen, while the job has been submitted).
     */
    public void submitJob(String child, String jobName, boolean command, Supplier<String> status)
    {
        String before = status.get();
        // nothing was submitted while the job keeps its status and nobody is recorded as having submitted it
        jobAction(child, jobName, SUBMIT, status,
            () -> java.util.Objects.equals(before, status.get()) && manuallySubmittedBy(child, jobName).isEmpty());
        if (command && page.locator("vaadin-dialog[opened]").count() > 0)
        {
            Locator dialog = Vaadin.dialog(page, "Command Execution Job Submission");
            Vaadin.button(dialog, "Submit Job").click();
            Vaadin.waitForVaadin(page);
            if (page.locator("vaadin-confirm-dialog[opened]").count() > 0)
            {
                Vaadin.confirm(page);
            }
        }
        Locator notification = page.locator("vaadin-notification-card").filter(
            new Locator.FilterOptions().setHasText("Job submitted successfully!"));
        long deadline = System.nanoTime() + Timeouts.seconds(30).toNanos();
        while (!moved(status, before) && notification.count() == 0)
        {
            if (System.nanoTime() > deadline)
            {
                throw failure(jobName, "Submitted " + where(child, jobName) + ", and it is still " + before
                    + " 30 s later (no \"Job submitted successfully!\" either)", status, before, null);
            }
            page.waitForTimeout(250);
        }
    }

    /** Whether the first click worked after all: the status has moved, or notSubmitted no longer holds. */
    private static boolean taken(Supplier<String> status, String before, BooleanSupplier notSubmitted)
    {
        return moved(status, before) || (notSubmitted != null && !notSubmitted.getAsBoolean());
    }

    /** The "Manually Submitted By" cell of the job's row (in the child plan, when given); empty when none. */
    private String manuallySubmittedBy(String child, String jobName)
    {
        List<String> cells = child == null ? List.of(jobName) : List.of(child, jobName);
        String by = jobs().rowWithCells(cells).get("Manually Submitted By");
        return by == null || "N/A".equals(by.trim()) ? "" : by.trim();
    }

    private static boolean moved(Supplier<String> status, String before)
    {
        return status != null && !java.util.Objects.equals(before, status.get());
    }

    private static String where(String child, String jobName)
    {
        return child == null ? "job " + jobName : "job " + child + "/" + jobName;
    }

    /**
     * A failure of a job action that says what the grid shows: every row of the job, with its child plan, status and
     * action icons, and the job's status before and now. The same goes into the log, so a failure in a CI build can be
     * diagnosed from the log alone.
     */
    private AssertionError failure(String jobName, String what, Supplier<String> status, String before, Throwable cause)
    {
        StringBuilder text = new StringBuilder(what).append(" (instance ").append(id).append(")");
        if (status != null)
        {
            text.append("\n  status before: ").append(before).append(", now: ").append(status.get());
        }
        try
        {
            List<String> rows = new Grid(page.locator("#jobInstanceGrid")).describeRowsWithCell(jobName,
                "vaadin-icon[title]", "title");
            text.append("\n  rows of ").append(jobName).append(" in the Job Instances grid (").append(rows.size()).append("):");
            rows.forEach(r -> text.append("\n    ").append(r));
        }
        catch (RuntimeException unreadable)
        {
            text.append("\n  the Job Instances grid could not be read: ").append(unreadable.getMessage());
        }
        logger.error(text.toString());
        return new AssertionError(text.toString(), cause);
    }

    // ------------------------------------------------------------------------------------------------- instance actions

    /** Open the Actions popup and click one of its buttons by id (holdContextButton, resetContextButton, ...). */
    public void instanceAction(String buttonId)
    {
        page.locator("#actionsButton").click();
        Locator button = page.locator("#" + buttonId);
        assertThat(button).isVisible();
        button.click();
        Vaadin.waitForVaadin(page);
        // most instance actions ask for confirmation first
        Locator confirm = page.locator("vaadin-confirm-dialog[opened]");
        try
        {
            confirm.first().waitFor(new Locator.WaitForOptions().setState(
                com.microsoft.playwright.options.WaitForSelectorState.ATTACHED).setTimeout(Timeouts.millis(2000)));
            Vaadin.confirm(page);
        }
        catch (com.microsoft.playwright.TimeoutError noConfirmation)
        {
            // the action needed no confirmation
        }
    }

    /**
     * End the instance by hand. The dashboard offers that only once the plan's duration is ignored ("run until
     * manually ended"), so that is done first when it has not been. Does nothing to an instance that has ended.
     */
    public void end()
    {
        page.locator("#actionsButton").click();
        Locator ignore = page.locator("#ignoreContextInstanceEndButton");
        Locator end = page.locator("#contextInstanceEndButton");
        assertThat(ignore.or(end).first()).isVisible();
        if ((ignore.isVisible() ? ignore : end).isDisabled())
        {
            // the instance has ended by itself in the meantime: the dashboard then disables both
            page.keyboard().press("Escape");
            Vaadin.waitForVaadin(page);
            return;
        }
        if (ignore.isVisible())
        {
            // close the popup again: instanceAction opens it itself
            page.keyboard().press("Escape");
            Vaadin.waitForVaadin(page);
            instanceAction("ignoreContextInstanceEndButton");
            Vaadin.expectNotification(page, "The job plan duration has been successfully ignored");
        }
        else
        {
            page.keyboard().press("Escape");
            Vaadin.waitForVaadin(page);
        }
        instanceAction("contextInstanceEndButton");
        Vaadin.expectNotification(page, "This job plan instance has ended successfully");
    }

    /**
     * Reset Job Plan from the Actions popup: tick the dialog's options (hold all command jobs, initiate with the same
     * parameters), confirm, and, when {@code parameters} is given, set them in the parameters dialog that follows.
     * This instance ends and its replacement opens in a new tab, which is returned.
     */
    public ContextInstancePage reset(boolean hold, boolean sameParameters, Map<String, String> parameters)
    {
        page.locator("#actionsButton").click();
        page.locator("#resetContextButton").click();
        Locator confirm = page.locator("vaadin-confirm-dialog[opened]");
        confirm.first().waitFor(new Locator.WaitForOptions().setState(
            com.microsoft.playwright.options.WaitForSelectorState.ATTACHED));
        Locator options = page.locator("vaadin-confirm-dialog[opened] vaadin-checkbox, vaadin-confirm-dialog-overlay[opened] vaadin-checkbox");
        Vaadin.setChecked(options.nth(0), hold);
        Vaadin.setChecked(options.nth(1), sameParameters);
        Vaadin.setChecked(options.nth(2), parameters != null);
        Page replacement;
        if (parameters == null)
        {
            replacement = page.context().waitForPage(() -> Vaadin.confirm(page));
        }
        else
        {
            Vaadin.confirm(page);
            ParametersDialog dialog = ParametersDialog.open(page);
            parameters.forEach(dialog::setValue);
            replacement = page.context().waitForPage(() -> dialog.submit("Save"));
        }
        replacement.waitForLoadState();
        Vaadin.waitForVaadin(replacement);
        return new ContextInstancePage(replacement, idFromUrl(replacement.url()));
    }

    /** Text of the instance header (status counters, dates). */
    public String headerText()
    {
        return page.locator("h4").first().textContent();
    }

    // ------------------------------------------------------------------------------------------------- job dialogs

    /** Submit a command execution job by hand (Submit Job -> "Command Execution Job Submission" -> Submit Job). */
    public void submitCommandJob(String jobName)
    {
        jobAction(jobName, SUBMIT);
        Locator dialog = Vaadin.dialog(page, "Command Execution Job Submission");
        Vaadin.button(dialog, "Submit Job").click();
        Vaadin.waitForVaadin(page);
        if (page.locator("vaadin-confirm-dialog[opened]").count() > 0)
        {
            Vaadin.confirm(page);
        }
        Vaadin.expectNotification(page, "Job submitted successfully!");
    }

    /** Acknowledge a job's error (Acknowledge Error dialog: Ticket ID, Reason, Acknowledge). */
    public void acknowledgeError(String jobName, String ticketId, String reason)
    {
        jobAction(jobName, ACKNOWLEDGE_ERROR);
        Locator dialog = Vaadin.dialog(page, "Acknowledge Error");
        Vaadin.fillField(Vaadin.field(dialog, "Ticket ID"), ticketId);
        Vaadin.fillField(Vaadin.field(dialog, "Reason"), reason);
        Vaadin.button(dialog, "Acknowledge").click();
        Vaadin.expectNotification(page, "The error has been successfully acknowledged!");
    }

    /**
     * The visible action icon titles of a job's row. The row is scrolled into view first (see
     * {@link #jobAction(String, String)}): Grid#attributesInRow reads only the rendered rows.
     */
    public List<String> visibleJobActions(String jobName)
    {
        Grid grid = jobs();
        inJobRow(grid, null, jobName, "vaadin-icon");
        return grid.attributesInRow(jobName, "vaadin-icon[title]", "title");
    }

    /**
     * Click the icon in the job's row once, and say whether the browser sent the click to the dashboard.
     * <p>
     * Open notifications are left to close first. On a real dashboard, Playwright traces showed clicks made while the
     * previous submit's "Job submitted successfully!" was on screen (mid-screen, for 5 s) being lost: no click went to
     * the dashboard, and the only request was the notification closing. Clicks made with none open all got through.
     * <p>
     * Scrolling a large grid fetches rows from the dashboard, and vaadin-grid redraws the rendered rows when they
     * arrive, replacing the icons. An icon clicked while that happens is no longer the one the dashboard listens to:
     * Playwright reports the click as done, and nothing is sent. So the grid is refreshed once (not for every look,
     * which would reload every row again), the page is left to finish talking to the server both before the row is
     * found and after it is scrolled into view (the row is then found again, as it may have been redrawn).
     * <p>
     * The click counts as delivered only when, within {@link #CLICK_SENT}, the browser sends the dashboard a click
     * event (the dashboard uses push with its default transport, which sends the browser's events as HTTP requests,
     * ?v-r=uidl, whose body names the event), or a dialog, a confirmation or a notification has opened. Other requests
     * (a notification closing, the grid fetching rows) prove nothing.
     */
    private boolean clickDelivered(String child, String jobName, String icon)
    {
        waitForNotificationsClosed();
        Grid grid = jobs();
        Vaadin.waitForVaadin(page);
        inJobRow(grid, child, jobName, icon);
        Vaadin.waitForVaadin(page);
        Locator target = inJobRow(grid, child, jobName, icon);
        try
        {
            page.waitForRequest(request -> request.url().contains("v-r=uidl") && request.postData() != null
                    && request.postData().contains("\"event\":\"click\""),
                new Page.WaitForRequestOptions().setTimeout(Timeouts.millis(CLICK_SENT.toMillis())), target::click);
            return true;
        }
        catch (com.microsoft.playwright.TimeoutError nothingSent)
        {
            return page.locator("vaadin-dialog[opened], vaadin-confirm-dialog[opened], vaadin-notification-card")
                .count() > 0;
        }
    }

    /**
     * Wait until no notification is open (they close by themselves), then for the page to finish talking to the
     * server. A notification still open after {@link #NOTIFICATIONS_CLOSE} is logged, and the click is tried anyway.
     */
    private void waitForNotificationsClosed()
    {
        Locator open = page.locator("vaadin-notification-card, vaadin-notification[opened]");
        if (open.count() > 0)
        {
            long deadline = System.nanoTime() + (long) (Timeouts.millis(NOTIFICATIONS_CLOSE.toMillis()) * 1_000_000L);
            while (open.count() > 0 && System.nanoTime() < deadline)
            {
                page.waitForTimeout(100);
            }
            if (open.count() > 0)
            {
                logger.warn("waiting for notification: still open after {} s, clicking anyway: {}",
                    NOTIFICATIONS_CLOSE.toSeconds(), page.locator("vaadin-notification-card").allInnerTexts());
            }
        }
        Vaadin.waitForVaadin(page);
    }

    /**
     * The element matching the selector in the row of the job (in the child plan, when one is given), scrolled into
     * view by Grid#inRowWithCells, tried again for 15 s while the row or the element is not yet there (the job's state
     * may still be changing). The grid is refreshed only every 5 s of that: a refresh reloads every row, and on a
     * large instance that redraws the rows for a good while.
     */
    private Locator inJobRow(Grid grid, String child, String jobName, String selector)
    {
        List<String> cells = child == null ? List.of(jobName) : List.of(child, jobName);
        long deadline = System.nanoTime() + Timeouts.seconds(15).toNanos();
        long nextRefresh = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (true)
        {
            try
            {
                return grid.inRowWithCells(cells, selector, null);
            }
            catch (IllegalStateException notYetShown)
            {
                if (System.nanoTime() > nextRefresh && System.nanoTime() < deadline)
                {
                    grid = jobs();
                    Vaadin.waitForVaadin(page);
                    nextRefresh = System.nanoTime() + Duration.ofSeconds(5).toNanos();
                    continue;
                }
                if (System.nanoTime() > deadline)
                {
                    throw new AssertionError("No " + selector + " in the row of " + where(child, jobName)
                        + " in the Job Instances grid of instance " + id, notYetShown);
                }
                page.waitForTimeout(200);
            }
        }
    }

    /**
     * Open a job's log file (real agent: the job's captured output) and return the log's rendered text. The viewer is
     * an Ace editor (lit-ace) inside a shadow root, so the dialog's own text does not include it; CSS selectors pierce
     * the shadow root.
     */
    public Locator viewLog(String jobName)
    {
        jobAction(jobName, "View log file");
        // the newest editor on the page: the viewer's editor is not under the vaadin-dialog element itself
        Locator log = page.locator("lit-ace .ace_content").last();
        log.waitFor();
        return log;
    }
}
