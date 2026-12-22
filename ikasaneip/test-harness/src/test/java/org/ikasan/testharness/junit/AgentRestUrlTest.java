package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Where SchedulerApi#submitJob calls an agent: the fake agent in this JVM, or scheduler.agentRestUrl. */
class AgentRestUrlTest
{
    @Test
    void theFakeAgentIsCalledInThisJvmAndARealOneOnTheConfiguredUrl()
    {
        HarnessConfig fake = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "fake",
            "HARNESS_SCHEDULER_FAKE_AGENT_PORT", "18099"), new Properties());
        assertThat(HarnessSession.agentRest(fake, null).apply("scheduler-agent").url())
            .isEqualTo("http://localhost:18099/scheduler-agent");

        HarnessConfig real = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real"), new Properties());
        assertThat(HarnessSession.agentRest(real, null).apply("scheduler-agent").url())
            .as("the docker stack's agent, on its host port").isEqualTo("http://localhost:18080/scheduler-agent");
    }

    @Test
    void theAgentsCertificateIsCheckedUnlessHttpsErrorsAreIgnored()
    {
        HarnessConfig checked = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real"), new Properties());
        assertThat(HarnessSession.agentRest(checked, null).apply("scheduler-agent").trustsAnyCertificate()).isFalse();

        HarnessConfig ignored = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real",
            "HARNESS_RUN_IGNORE_HTTPS_ERRORS", "true"), new Properties());
        assertThat(HarnessSession.agentRest(ignored, null).apply("scheduler-agent").trustsAnyCertificate()).isTrue();
    }
}
