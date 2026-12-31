package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.scheduler.DashboardJob;
import org.quartz.DisallowConcurrentExecution;
import org.quartz.JobExecutionContext;
import org.quartz.JobExecutionException;

import java.time.ZoneId;

/**
 * Reads the configuration of the integration modules again, for the links between flows to follow it, and the business
 * streams, for users to find those another dashboard has saved.
 */
@DisallowConcurrentExecution
public class FlowLinkRefreshJob implements DashboardJob
{
    static final String NAME = "businessStreamFlowLinksRefreshJob";

    private final FlowLinkService flowLinkService;
    private final BusinessStreamSearchService searchService;
    private final String cronExpression;

    FlowLinkRefreshJob(FlowLinkService flowLinkService, BusinessStreamSearchService searchService, String cronExpression)
    {
        this.flowLinkService = flowLinkService;
        this.searchService = searchService;
        this.cronExpression = cronExpression;
    }

    @Override
    public void execute(JobExecutionContext context) throws JobExecutionException
    {
        try {
            this.refresh();
        }
        catch (RuntimeException e) {
            // the services have logged it, and go on with what they read before
            throw new JobExecutionException(e);
        }
    }

    /**
     * Read both. The streams are read when the configuration of the modules cannot be.
     */
    void refresh()
    {
        try {
            this.flowLinkService.refresh();
        }
        finally {
            this.searchService.refresh();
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
