package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.ConditionalOnBusinessStreams;
import org.ikasan.scheduler.CachingScheduledJobFactory;
import org.ikasan.scheduler.SchedulerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * When the {@link FlowLinkService} reads the configuration of the modules and the {@link BusinessStreamSearchService} the
 * business streams: once the dashboard has started, and then by a scheduled job. Each dashboard of a cluster does so for
 * itself.
 */
@Component
@ConditionalOnBusinessStreams
public class FlowLinkRefreshConfiguration
{
    private final FlowLinkService flowLinkService;
    private final BusinessStreamSearchService searchService;

    @Value("${business.stream.flow.links.refresh.cron.expression:0 0/5 * * * ?}")
    private String cronExpression;

    public FlowLinkRefreshConfiguration(FlowLinkService flowLinkService, BusinessStreamSearchService searchService)
    {
        this.flowLinkService = flowLinkService;
        this.searchService = searchService;
    }

    @Bean
    @DependsOn("dashboardSchedulerService")
    public FlowLinkRefreshSchedulerService flowLinkRefreshSchedulerService()
    {
        return new FlowLinkRefreshSchedulerService(SchedulerFactory.getInstance().getScheduler(), CachingScheduledJobFactory.getInstance(),
            this.job());
    }

    private FlowLinkRefreshJob job()
    {
        return new FlowLinkRefreshJob(this.flowLinkService, this.searchService, this.cronExpression);
    }

    /** In the background, as the dashboard is ready for its users without it. */
    @EventListener(ApplicationReadyEvent.class)
    public void readOnceStarted()
    {
        Thread.ofVirtual().name("business-stream-flow-links").start(() -> {
            try {
                this.job().refresh();
            }
            catch (RuntimeException e) {
                // the services have logged it. It is tried again by the job, and when a user asks for the links of a flow or searches
            }
        });
    }
}
