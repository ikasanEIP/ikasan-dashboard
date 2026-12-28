package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.scheduler.DashboardJob;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import java.time.ZoneId;

/**
 * Reads the configuration of the integration modules again, for the links between flows to follow it.
 */
@DisallowConcurrentExecution
public class FlowLinkRefreshJob implements DashboardJob
{
    static final String NAME = "businessStreamFlowLinksRefreshJob";

    private final FlowLinkService flowLinkService;
    private final String cronExpression;

    FlowLinkRefreshJob(FlowLinkService flowLinkService, String cronExpression)
    {
        this.flowLinkService = flowLinkService;
        this.cronExpression = cronExpression;
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException
    {
        try {
            this.flowLinkService.refresh();
        }
        catch (RuntimeException e) {
            // the service has logged it, and goes on with what it read before
            throw new JobExecutionException(e);
        }
    }

    @Override
    public String getJobName()
    {
        return NAME;
    }

    @Override
    public String getCronExpression()
    {
        return this.cronExpression;
    }

    @Override
    public String getTimezone()
    {
        return ZoneId.systemDefault().getId();
    }
}
