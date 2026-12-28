package org.ikasan.dashboard.business.stream.link;

import org.ikasan.scheduler.CachingScheduledJobFactory;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.quartz.CronTrigger;
import org.quartz.JobDetail;
import org.quartz.JobExecutionException;
import org.quartz.Scheduler;
import org.quartz.Trigger;
import org.springframework.boot.env.PropertiesPropertySourceLoader;
import org.springframework.core.io.FileSystemResource;

import java.time.Duration;
import java.util.Date;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When the configuration of the modules is read for the links between flows.
 */
public class FlowLinkRefreshTest
{
    private final FlowLinkService service = Mockito.mock(FlowLinkService.class);

    /** In the background: the dashboard does not wait for it, and starts when it fails. */
    @Test
    public void itIsReadWhenTheDashboardHasStarted() throws Exception
    {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch read = new CountDownLatch(1);
        Mockito.doAnswer(call -> {
            assertTrue(started.await(10, TimeUnit.SECONDS));
            read.countDown();
            throw new IllegalStateException("no datastore");
        }).when(service).refresh();

        new FlowLinkRefreshConfiguration(service).readOnceStarted();
        started.countDown();

        assertTrue(read.await(10, TimeUnit.SECONDS));
    }

    @Test
    public void itIsReadEveryFiveMinutesByTheSettingsOfTheDashboard() throws Exception
    {
        Scheduler scheduler = Mockito.mock(Scheduler.class);
        String cronExpression = (String) new PropertiesPropertySourceLoader()
            .load("jar", new FileSystemResource("src/main/resources/application.properties")).getFirst()
            .getProperty("business.stream.flow.links.refresh.cron.expression").toString();

        new FlowLinkRefreshSchedulerService(scheduler, CachingScheduledJobFactory.getInstance(), new FlowLinkRefreshJob(service, cronExpression))
            .registerJobs();

        ArgumentCaptor<JobDetail> job = ArgumentCaptor.forClass(JobDetail.class);
        ArgumentCaptor<Trigger> trigger = ArgumentCaptor.forClass(Trigger.class);
        Mockito.verify(scheduler).scheduleJob(job.capture(), trigger.capture());
        assertEquals("business-stream.businessStreamFlowLinksRefreshJob", job.getValue().getKey().toString());
        assertEquals(FlowLinkRefreshJob.class, job.getValue().getJobClass());
        assertTrue(job.getValue().isConcurrentExectionDisallowed(), "one at a time");
        Date first = ((CronTrigger) trigger.getValue()).getFireTimeAfter(new Date());
        assertEquals(Duration.ofMinutes(5), Duration.between(first.toInstant(), trigger.getValue().getFireTimeAfter(first).toInstant()));
    }

    @Test
    public void theJobReadsItAndReportsAFailureToTheScheduler() throws Exception
    {
        FlowLinkRefreshJob job = new FlowLinkRefreshJob(service, "0 0/5 * * * ?");

        job.execute(null);
        Mockito.verify(service).refresh();

        Mockito.doThrow(new IllegalStateException("no datastore")).when(service).refresh();
        assertThrows(JobExecutionException.class, () -> job.execute(null));
    }
}
