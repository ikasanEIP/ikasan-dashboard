package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The cron builder (JobPlanCronBuilderDialog) behind the New Job Plan dialog's time window field: it starts from the
 * field's expression (or every day at midnight), describes it in words, builds a new one from the tabs, and only
 * writes it back on OK. Nothing is saved.
 */
@HarnessTest
@Tag("scheduler")
class CronBuilderIT
{
    private static final String WINDOW = "Time Window Start Cron Expression";

    private static Locator openBuilder(Page page, Locator newPlan)
    {
        newPlan.locator("vaadin-icon[title='Build cron expression']").first().click();
        Vaadin.waitForVaadin(page);
        return Vaadin.dialog(page, "Cron Builder");
    }

    private static String value(Locator scope, String label)
    {
        return Vaadin.field(scope, label).inputValue();
    }

    @Test
    @Tag("smoke")
    void builderStartsFromTheFieldDescribesItAndWritesBackOnOk(JobPlansPage jobPlans, Page page)
    {
        Locator newPlan = jobPlans.open().openNewPlanDialog();
        Vaadin.fillField(Vaadin.field(newPlan, WINDOW), "0 30 9 ? * MON-FRI *");

        Locator builder = openBuilder(page, newPlan);
        assertThat(value(builder, "Cron Expression")).isEqualTo("0 30 9 ? * MON-FRI *");
        assertThat(value(builder, "Description")).as("described in words").containsIgnoringCase("monday");

        builder.getByRole(com.microsoft.playwright.options.AriaRole.TAB,
            new Locator.GetByRoleOptions().setName("Minutes").setExact(true)).click();
        Vaadin.waitForVaadin(page);
        builder.getByText("Every minute", new Locator.GetByTextOptions().setExact(true)).first().click();
        Vaadin.waitForVaadin(page);
        assertThat(value(builder, "Cron Expression")).isEqualTo("0 * 9 ? * MON-FRI *");

        Vaadin.button(builder, "OK").click();
        Vaadin.waitForVaadin(page);
        assertThat(value(newPlan, WINDOW)).as("written back to the plan's time window").isEqualTo("0 * 9 ? * MON-FRI *");
        Vaadin.closeDialog(page, newPlan);
    }

    @Test
    void builderDefaultsToMidnightAndCancelLeavesTheFieldAlone(JobPlansPage jobPlans, Page page)
    {
        Locator newPlan = jobPlans.open().openNewPlanDialog();

        Locator builder = openBuilder(page, newPlan);
        assertThat(value(builder, "Cron Expression")).isEqualTo("0 0 0 ? * * *");
        builder.getByRole(com.microsoft.playwright.options.AriaRole.TAB,
            new Locator.GetByRoleOptions().setName("Minutes").setExact(true)).click();
        builder.getByText("Every minute", new Locator.GetByTextOptions().setExact(true)).first().click();
        Vaadin.waitForVaadin(page);

        Vaadin.button(builder, "Cancel").click();
        Vaadin.waitForVaadin(page);
        assertThat(value(newPlan, WINDOW)).as("unchanged by a cancelled builder").isEmpty();
        Vaadin.closeDialog(page, newPlan);
    }
}
