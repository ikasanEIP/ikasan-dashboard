package org.ikasan.dashboard.business.stream;

import org.ikasan.dashboard.notification.business.stream.model.BusinessStreamNotification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Whether business streams are active in this dashboard: their jobs, what is kept of them in memory, their emails and
 * their screens. A dashboard that runs the scheduler does without them, unless {@value #ENABLED} says otherwise. What is
 * stored stays as it is.
 * <p>
 * Screens ask this. Beans that are only there when business streams are active have {@link ConditionalOnBusinessStreams}.
 */
@Component
public class BusinessStreamActivation
{
    private static final Logger logger = LoggerFactory.getLogger(BusinessStreamActivation.class);

    static final String ENABLED = "business.stream.enabled";
    static final String SCHEDULER_INSTANCE = "is.ikasan.enterprise.scheduler.instance";

    private final boolean active;

    /**
     * @param notifications the emails about business streams that the settings ask for.
     */
    public BusinessStreamActivation(Environment environment, List<BusinessStreamNotification> notifications)
    {
        this.active = isActive(environment);

        Boolean enabled = enabled(environment);
        logger.info("Business streams are {}: [{}] is [{}] and [{}] is [{}]", this.active ? "active" : "not active",
            ENABLED, enabled == null ? "not set" : enabled, SCHEDULER_INSTANCE, schedulerInstance(environment));
        if(!this.active && !notifications.isEmpty()) {
            logger.warn("[{}] emails about business streams are configured and will not be sent, as business streams are not"
                + " active. Set [{}=true] to have them", notifications.size(), ENABLED);
        }
    }

    public boolean isActive()
    {
        return this.active;
    }

    static boolean isActive(Environment environment)
    {
        Boolean enabled = enabled(environment);
        return enabled == null ? !schedulerInstance(environment) : enabled;
    }

    private static Boolean enabled(Environment environment)
    {
        return environment.getProperty(ENABLED, Boolean.class);
    }

    /** As the menu reads it: a dashboard that does not say is a scheduler. */
    private static boolean schedulerInstance(Environment environment)
    {
        return environment.getProperty(SCHEDULER_INSTANCE, Boolean.class, true);
    }
}
