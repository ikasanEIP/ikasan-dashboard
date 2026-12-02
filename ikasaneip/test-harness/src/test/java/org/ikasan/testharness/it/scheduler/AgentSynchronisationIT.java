package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Locator;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.pages.scheduler.SchedulerPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Timeouts;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Synchronising the agent from the dashboard: an instance's "Synchronise Plan with Agent" publishes the instance to
 * its agent, and the agent dialog's "Synchronise All Enabled Agent Jobs" provisions the jobs of every enabled plan.
 * What arrives is read from the fake agent.
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class AgentSynchronisationIT
{
    private static String bodiesSince(FakeSchedulerAgent agent, long since, String method, String pathSuffix)
    {
        return agent.calls(method, pathSuffix).stream().filter(c -> c.timestamp() >= since)
            .map(FakeSchedulerAgent.Call::body).collect(Collectors.joining("\n"));
    }

    @Test
    void instanceIsPublishedToItsAgent(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        ContextInstancePage instance = Instances.start(jobPlans, api, "E2E-CHAIN");
        long since = System.currentTimeMillis();

        Vaadin.button(instance.page().locator("body"), "Synchronise Plan with Agent").click();
        Vaadin.expectNotification(instance.page(), "Successfully synchronised the job plan instance with the agent.");

        FakeSchedulerAgent.Call published = agent.awaitCall(
            c -> c.timestamp() >= since && c.body() != null && c.body().contains(instance.id()), Timeouts.seconds(30));
        assertThat(published.body()).as("instance published to the agent (" + published.method() + " " + published.path() + ")")
            .contains("E2E-CHAIN");
    }

    @Test
    void synchroniseAllProvisionsTheJobsOfEnabledPlans(com.microsoft.playwright.Page page, SchedulerPage scheduler,
                                                       JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent,
                                                       HarnessConfig config)
    {
        jobPlans.open().ensureUploaded("E2E-CHAIN", api);
        jobPlans.open().ensureUploaded("E2E-FAILURE", api);
        long since = System.currentTimeMillis();

        Locator dialog = scheduler.open().openAgent(config.scheduler().agentName());
        Vaadin.button(dialog, "Synchronise All Enabled Agent Jobs").click();
        Vaadin.confirm(page);
        Vaadin.waitForVaadin(page);

        agent.awaitCall(c -> c.timestamp() >= since && c.method().equals("PUT") && c.path().endsWith("/rest/jobProvision"),
            Timeouts.seconds(60));
        String provisioned = bodiesSince(agent, since, "PUT", "/rest/jobProvision");
        for (String job : List.of("\"okA\"", "\"okB\"", "\"failJob\""))
        {
            assertThat(provisioned).as("jobs provisioned by Synchronise All").contains(job);
        }
    }
}
