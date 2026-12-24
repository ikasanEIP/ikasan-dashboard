package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** Which job plans a run disables once every test has finished (scheduler.disablePlansWhenDone). */
class PlansToDisableTest
{
    private static final List<String> USED = List.of("E2E-CHAIN", "E2E-CRON", "E2E-CHAIN", "E2E-AGENTS");

    @Test
    void thePlansTheTestsUsedAreDisabledOnADashboardThatOutlivesTheRun()
    {
        HarnessConfig installed = ConfigLoader.load(Map.of("HARNESS_COMPOSE_ENABLED", "false"), new Properties());
        assertThat(HarnessSession.plansToDisable(installed, USED)).as("each once, in name order")
            .containsExactly("E2E-AGENTS", "E2E-CHAIN", "E2E-CRON");

        HarnessConfig kept = ConfigLoader.load(Map.of("HARNESS_COMPOSE_ENABLED", "true",
            "HARNESS_COMPOSE_TEARDOWN", "false"), new Properties());
        assertThat(HarnessSession.plansToDisable(kept, USED)).as("a docker stack left up after the run")
            .containsExactly("E2E-AGENTS", "E2E-CHAIN", "E2E-CRON");

        assertThat(HarnessSession.plansToDisable(installed, List.of())).as("no test used a plan").isEmpty();
    }

    @Test
    void noneAreDisabledWhenTheSettingIsOffOrTheStackIsTornDown()
    {
        HarnessConfig off = ConfigLoader.load(Map.of("HARNESS_COMPOSE_ENABLED", "false",
            "HARNESS_SCHEDULER_DISABLE_PLANS_WHEN_DONE", "false"), new Properties());
        assertThat(HarnessSession.plansToDisable(off, USED)).isEmpty();

        HarnessConfig tornDown = ConfigLoader.load(Map.of("HARNESS_COMPOSE_ENABLED", "true",
            "HARNESS_COMPOSE_TEARDOWN", "true"), new Properties());
        assertThat(HarnessSession.plansToDisable(tornDown, USED)).as("nothing is left running").isEmpty();
    }
}
