package org.ikasan.dashboard.business.stream;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.ikasan.dashboard.notification.business.stream.model.BusinessStreamNotification;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When business streams are active, by the settings of the dashboard.
 */
public class BusinessStreamActivationTest
{
    private static final String SCHEDULER = "is.ikasan.enterprise.scheduler.instance";
    private static final String ENABLED = "business.stream.enabled";

    private final Logger logger = (Logger) LoggerFactory.getLogger(BusinessStreamActivation.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();
    private Level level;

    @Before
    public void listen()
    {
        this.level = logger.getLevel();
        logger.setLevel(Level.INFO);
        log.start();
        logger.addAppender(log);
    }

    @After
    public void stopListening()
    {
        logger.detachAppender(log);
        logger.setLevel(this.level);
    }

    @Test
    public void aSchedulerDoesWithoutThemAndTheConsoleAloneHasThem()
    {
        assertFalse(active(Map.of(SCHEDULER, "true")));
        assertTrue(active(Map.of(SCHEDULER, "false")));
    }

    @Test
    public void theirOwnSettingDecidesWhicheverTheDashboardIs()
    {
        assertTrue(active(Map.of(SCHEDULER, "true", ENABLED, "true")));
        assertTrue(active(Map.of(SCHEDULER, "false", ENABLED, "true")));
        assertFalse(active(Map.of(SCHEDULER, "true", ENABLED, "false")));
        assertFalse(active(Map.of(SCHEDULER, "false", ENABLED, "false")));
    }

    /** As the menu has it, which offers the scheduler when nothing is said. */
    @Test
    public void aDashboardThatDoesNotSayIsAScheduler()
    {
        assertFalse(active(Map.of()));
        assertTrue(active(Map.of(ENABLED, "true")));
    }

    @Test
    public void aSettingWithoutAValueIsNotSet()
    {
        assertFalse(active(Map.of(SCHEDULER, "true", ENABLED, "")));
        assertTrue(active(Map.of(SCHEDULER, "false", ENABLED, "")));
    }

    /** The beans and the screens go by the same rule. */
    @Test
    public void aBeanWithTheConditionIsThereWhenTheyAreActive()
    {
        for(String scheduler : List.of("true", "false")) {
            for(String enabled : List.of("true", "false", "")) {
                Map<String, String> settings = Map.of(SCHEDULER, scheduler, ENABLED, enabled);
                try(AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
                    context.setEnvironment(environment(settings));
                    context.register(Beans.class);
                    context.refresh();
                    assertEquals(active(settings), context.containsBean("ofBusinessStreams"), settings.toString());
                    assertTrue(context.containsBean("ofAnyDashboard"), settings.toString());
                }
            }
        }
    }

    @Test
    public void theLogSaysWhetherTheyAreActiveAndWhy()
    {
        active(Map.of(SCHEDULER, "true"));
        active(Map.of(SCHEDULER, "true", ENABLED, "true"));

        assertEquals(List.of(
            "INFO Business streams are not active: [business.stream.enabled] is [not set] and [is.ikasan.enterprise.scheduler.instance] is [true]",
            "INFO Business streams are active: [business.stream.enabled] is [true] and [is.ikasan.enterprise.scheduler.instance] is [true]"), logged());
    }

    /** So that emails do not stop without a word when a dashboard is upgraded. */
    @Test
    public void theLogWarnsOfEmailsThatAreConfiguredAndNotSent()
    {
        List<BusinessStreamNotification> notifications = List.of(new BusinessStreamNotification(), new BusinessStreamNotification());

        new BusinessStreamActivation(environment(Map.of(SCHEDULER, "true", ENABLED, "true")), notifications);
        assertEquals(1, logged().size(), "they are sent");

        new BusinessStreamActivation(environment(Map.of(SCHEDULER, "true")), notifications);
        assertEquals("WARN [2] emails about business streams are configured and will not be sent, as business streams are not active."
            + " Set [business.stream.enabled=true] to have them", logged().getLast());
    }

    private static boolean active(Map<String, String> settings)
    {
        return new BusinessStreamActivation(environment(settings), List.of()).isActive();
    }

    private static MockEnvironment environment(Map<String, String> settings)
    {
        MockEnvironment environment = new MockEnvironment();
        settings.forEach(environment::setProperty);
        return environment;
    }

    private List<String> logged()
    {
        return log.list.stream().map(event -> event.getLevel() + " " + event.getFormattedMessage()).collect(Collectors.toList());
    }

    static class Beans
    {
        @Bean
        @ConditionalOnBusinessStreams
        String ofBusinessStreams()
        {
            return "of business streams";
        }

        @Bean
        String ofAnyDashboard()
        {
            return "of any dashboard";
        }
    }
}
