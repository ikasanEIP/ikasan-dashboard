package org.ikasan.testharness.it.scheduler;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.AdminGridPage;
import org.ikasan.testharness.pages.scheduler.ContextInstancePage;
import org.ikasan.testharness.pages.scheduler.JobPlansPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent.Outcome;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Job locks (E2E-LOCKS: lockedJob under lock E2E-LOCK, one holder at a time). Two instances run at once: the second's
 * lockedJob is LOCK_QUEUED while the first's runs, and starts when it completes. The Job Lock Management view
 * (route jobLockView) shows the holder and the queue, and can release a holder (starting the queued job) or remove a
 * queued job (back to WAITING).
 */
@HarnessTest
@Tag("scheduler")
@Tag("mutating")
class JobLocksIT
{
    private static final String PLAN = "E2E-LOCKS";
    private static final String CHILD = PLAN + "-1";
    private static final String LOCK = "E2E-LOCK";
    private static final String JOB = "lockedJob";

    private FakeSchedulerAgent agent;

    @AfterEach
    void finishRunningJobs()
    {
        if (agent != null)
        {
            agent.clearScripts();
            for (String running : agent.runningJobs())
            {
                String[] instanceAndJob = running.split("/", 2);
                agent.complete(instanceAndJob[0], instanceAndJob[1], Outcome.succeed());
            }
        }
    }

    /** Two instances: the first holds the lock (its lockedJob runs until told), the second is queued behind it. */
    private ContextInstancePage[] holderAndQueued(JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        this.agent = agent;
        agent.script(JOB, Outcome.runUntilCompleted());
        ContextInstancePage holder = Instances.start(jobPlans, api, PLAN);
        agent.fireJob(PLAN, holder.id(), "trigger", List.of(CHILD), Outcome.succeed());
        Instances.waitForJob(api, holder, CHILD, JOB, "RUNNING");

        ContextInstancePage queued = Instances.start(jobPlans, api, PLAN);
        agent.fireJob(PLAN, queued.id(), "trigger", List.of(CHILD), Outcome.succeed());
        Instances.waitForJob(api, queued, CHILD, JOB, "LOCK_QUEUED");
        Instances.assertNotInitiated(agent, queued, JOB);
        return new ContextInstancePage[] {holder, queued};
    }

    private static Grid locks(Page page)
    {
        Grid grid = new AdminGridPage(page).open("jobLockView");
        grid.waitForText(LOCK);
        return grid;
    }

    @Test
    @Tag("smoke")
    void secondInstanceWaitsForTheLockAndRunsWhenItIsFreed(Page page, JobPlansPage jobPlans, SchedulerApi api,
                                                          FakeSchedulerAgent agent)
    {
        ContextInstancePage[] instances = holderAndQueued(jobPlans, api, agent);
        ContextInstancePage holder = instances[0];
        ContextInstancePage queued = instances[1];

        Grid grid = locks(page);
        assertThat(grid.inRow(LOCK, "vaadin-button[title*='" + holder.id() + "']").first()).isVisible();
        assertThat(grid.inRow(LOCK, "vaadin-button[title*='" + queued.id() + "']").first()).isVisible();

        agent.complete(holder.id(), JOB, Outcome.succeed());
        api.waitForInstance(holder.id(), "ENDED", Instances.WAIT);
        agent.awaitInitiation(queued.id(), JOB, Instances.WAIT);
        agent.complete(queued.id(), JOB, Outcome.succeed());
        api.waitForInstance(queued.id(), "ENDED", Instances.WAIT);
    }

    @Test
    void releasingTheHolderStartsTheQueuedJob(Page page, JobPlansPage jobPlans, SchedulerApi api, FakeSchedulerAgent agent)
    {
        ContextInstancePage[] instances = holderAndQueued(jobPlans, api, agent);
        ContextInstancePage queued = instances[1];

        Grid grid = locks(page);
        grid.inRow(LOCK, "vaadin-button", "Release").first().click();
        Vaadin.confirm(page);
        Vaadin.waitForVaadin(page);

        agent.awaitInitiation(queued.id(), JOB, Instances.WAIT);
        Instances.waitForJob(api, queued, CHILD, JOB, "RUNNING");
    }

    @Test
    void removingTheQueuedJobPutsItBackToWaiting(Page page, JobPlansPage jobPlans, SchedulerApi api,
                                                FakeSchedulerAgent agent)
    {
        ContextInstancePage[] instances = holderAndQueued(jobPlans, api, agent);
        ContextInstancePage queued = instances[1];

        Grid grid = locks(page);
        grid.inRow(LOCK, "vaadin-button", "Remove").first().click();
        Vaadin.confirm(page);
        Vaadin.expectNotification(page, "has been successfully removed from the job lock cache queue!");

        Instances.waitForJob(api, queued, CHILD, JOB, "WAITING");
        Instances.assertNotInitiated(agent, queued, JOB);
    }
}
