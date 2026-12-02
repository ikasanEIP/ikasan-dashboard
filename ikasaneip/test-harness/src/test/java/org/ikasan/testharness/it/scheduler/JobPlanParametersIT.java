package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.pages.scheduler.ParametersDialog;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Job plan parameters on their own plan (E2E-PARAMEDIT): the plan's parameters managed from the management view
 * (validation, saved, used by the next instance), an instance's parameters changed before its job runs, an instance
 * created with its own values, and encrypting a value. The agent's initiation request shows what the job received.
 * Scenarios: expectations/scheduler/parameters.yaml.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobPlanParametersIT
{
    private static String plan(Scenario s)
    {
        return String.valueOf(s.input().get("plan"));
    }

    /** Open the management view's Actions menu item. */
    private static void managementAction(Page page, String plan, String menuItem)
    {
        Vaadin.gotoRoute(page, "contextTemplateManagement/" + plan);
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Actions").setExact(true)).click();
        page.getByRole(AriaRole.MENUITEM, new Page.GetByRoleOptions().setName(menuItem).setExact(true)).click();
        Vaadin.waitForVaadin(page);
    }

    /** Fire the trigger and return what the agent was asked to run paramJob with, once the instance has ended. */
    private static String paramJobInitiation(SchedulerApi api, FakeSchedulerAgent agent, String plan, ContextInstancePage instance)
    {
        agent.fireJob(plan, instance.id(), "trigger", List.of(plan + "-1"), FakeSchedulerAgent.Outcome.succeed());
        Map<String, Object> initiation = agent.awaitInitiation(instance.id(), "paramJob", Instances.WAIT);
        api.waitForInstance(instance.id(), "ENDED", Instances.WAIT);
        return initiation.toString();
    }

    @Test
    @SuppressWarnings("unchecked")
    void planParametersAreValidatedSavedAndUsedByTheNextInstance(Page page, JobPlansPage jobPlans, SchedulerApi api,
                                                                 FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/parameters", "manage plan parameters");
        String plan = plan(s);
        Map<String, String> added = (Map<String, String>) s.input().get("added");
        String greeting = String.valueOf(s.input().get("greeting"));
        String menu = String.valueOf(s.input().get("menu"));

        // start from the fixture: an earlier run may have changed the plan's parameters
        if (api.planExists(plan))
        {
            jobPlans.open().delete(plan);
        }
        jobPlans.open().upload(plan);

        managementAction(page, plan, menu);
        ParametersDialog dialog = ParametersDialog.open(page);
        ((Map<String, String>) s.expect().get("initial")).forEach((name, value) ->
            assertThat(dialog.value(name)).as("initial " + name).isEqualTo(value));

        // a new row without a name
        dialog.add().submit("OK");
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("nameRequired")));
        assertThat(dialog.isOpen()).as("dialog stays open").isTrue();

        // the same name twice
        dialog.nameNewRow("GREETING").submit("OK");
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("unique")));
        assertThat(dialog.isOpen()).as("dialog stays open").isTrue();

        dialog.rename("GREETING", added.get("name"));
        dialog.setValue(added.get("name"), added.get("value"));
        dialog.setValue("GREETING", greeting);
        dialog.submit("OK");
        assertThat(dialog.isOpen()).as("dialog closed on OK").isFalse();

        // saved: shown again when the dialog is reopened
        managementAction(page, plan, menu);
        ParametersDialog reopened = ParametersDialog.open(page);
        ((Map<String, String>) s.expect().get("saved")).forEach((name, value) ->
            assertThat(reopened.value(name)).as("saved " + name).isEqualTo(value));
        page.keyboard().press("Escape");

        // and used by a new instance
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);
        assertThat(paramJobInitiation(api, agent, plan, instance)).as("initiation of paramJob")
            .contains("GREETING").contains(greeting);
    }

    @Test
    void instanceParametersCanBeChangedBeforeTheJobRuns(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/parameters", "change an instance's parameters");
        String plan = plan(s);
        String greeting = String.valueOf(s.input().get("greeting"));
        ContextInstancePage instance = Instances.start(jobPlans, api, plan);
        Page page = instance.page();

        instance.instanceAction("contextInstanceParametersButton");
        ParametersDialog.open(page).setValue("GREETING", greeting).submit("Save");
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("updated")));

        assertThat(paramJobInitiation(api, agent, plan, instance)).as("initiation of paramJob")
            .contains("GREETING").contains(greeting);
    }

    @Test
    void instanceCanBeCreatedWithItsOwnParameterValues(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        Scenario s = Scenarios.one("scheduler/parameters", "create an instance with parameters");
        String plan = plan(s);
        String greeting = String.valueOf(s.input().get("greeting"));
        jobPlans.open().ensureUploaded(plan, api);

        ContextInstancePage instance = jobPlans.createInstanceWithParameters(plan, Map.of("GREETING", greeting));
        api.waitForInstance(instance.id(), "WAITING", Instances.WAIT);

        assertThat(paramJobInitiation(api, agent, plan, instance)).as("initiation of paramJob")
            .contains("GREETING").contains(greeting);
    }

    @Test
    void encryptingWithoutAConfigServerIsRefused(Page page, JobPlansPage jobPlans, SchedulerApi api)
    {
        Scenario s = Scenarios.one("scheduler/parameters", "encrypt without a config server");
        String plan = plan(s);
        jobPlans.open().ensureUploaded(plan, api);

        managementAction(page, plan, String.valueOf(s.input().get("menu")));
        Vaadin.fillField(page.locator("#valueToEncrypt"), String.valueOf(s.input().get("value")));
        page.getByRole(AriaRole.BUTTON, new Page.GetByRoleOptions().setName("Encrypt").setExact(true)).click();
        Vaadin.expectNotification(page, String.valueOf(s.expect().get("notification")));
        assertThat(page.locator("#encryptedValue textarea").inputValue()).as("no encrypted value").isEmpty();
    }
}
