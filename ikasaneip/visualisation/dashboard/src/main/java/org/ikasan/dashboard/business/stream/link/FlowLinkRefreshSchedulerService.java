package org.ikasan.dashboard.business.stream.link;

import org.ikasan.quartz.AbstractDashboardSchedulerService;
import org.ikasan.scheduler.ScheduledJobFactory;
import org.quartz.JobDetail;
import org.quartz.Scheduler;

/**
 * Schedules the {@link FlowLinkRefreshJob}.
 */
public class FlowLinkRefreshSchedulerService extends AbstractDashboardSchedulerService
{
    static final String GROUP = "business-stream";

    private final FlowLinkRefreshJob job;

    FlowLinkRefreshSchedulerService(Scheduler scheduler, ScheduledJobFactory scheduledJobFactory, FlowLinkRefreshJob job)
    {
        super(scheduler, scheduledJobFactory);
        this.job = job;
    }

    @Override
    public void registerJobs()
    {
        JobDetail jobDetail = this.scheduledJobFactory.createJobDetail(this.job, FlowLinkRefreshJob.class, this.job.getJobName(), GROUP);

        super.dashboardJobDetailsMap.put(this.job.getJobName(), jobDetail);
        super.dashboardJobsMap.put(jobDetail.getKey().toString(), this.job);
        this.addJob(jobDetail);
    }
}
