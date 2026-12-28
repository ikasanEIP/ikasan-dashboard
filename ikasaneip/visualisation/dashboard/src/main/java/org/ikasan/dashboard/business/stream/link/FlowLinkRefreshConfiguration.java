package org.ikasan.dashboard.business.stream.link;

import org.ikasan.scheduler.CachingScheduledJobFactory;
import org.ikasan.scheduler.SchedulerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * When the {@link FlowLinkService} reads the configuration of the modules: once the dashboard has started, and then by a
 * scheduled job. Each dashboard of a cluster does so for itself.
 */
@Component
public class FlowLinkRefreshConfiguration
{
    private final FlowLinkService flowLinkService;

    @Value("${business.stream.flow.links.refresh.cron.expression:0 0/5 * * * ?}")
    private String cronExpression;

    public FlowLinkRefreshConfiguration(FlowLinkService flowLinkService)
    {
        this.flowLinkService = flowLinkService;
    }

    @Bean
    @DependsOn("dashboardSchedulerService")
    public FlowLinkRefreshSchedulerService flowLinkRefreshSchedulerService()
    {
        return new FlowLinkRefreshSchedulerService(SchedulerFactory.getInstance().getScheduler(), CachingScheduledJobFactory.getInstance(),
            new FlowLinkRefreshJob(this.flowLinkService, this.cronExpression));
    }

    /** In the background, as the dashboard is ready for its users without it. */
    @EventListener(ApplicationReadyEvent.class)
    public void readOnceStarted()
    {
        Thread.ofVirtual().name("business-stream-flow-links").start(() -> {
            try {
                this.flowLinkService.refresh();
            }
            catch (RuntimeException e) {
                // the service has logged it. It is tried again by the job, and when a user asks for the links of a flow
            }
        });
    }
}
