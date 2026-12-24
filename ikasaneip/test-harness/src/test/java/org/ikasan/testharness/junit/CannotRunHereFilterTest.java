package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * With run.reportSkipped: false the harness tests that cannot run here are left out as they are discovered
 * (CannotRunHereFilter), for the reasons they would otherwise be skipped; with true, every test is kept.
 */
class CannotRunHereFilterTest
{
    /** Not run here: its methods are only looked at. */
    @HarnessTest
    static class Sample
    {
        @Test
        void drivesTheFakeAgent(FakeSchedulerAgent agent) {}

        @Test
        void needsTheRealAgent() {}

        @Test
        void slow() {}

        @Test
        void plain() {}

        @ParameterizedTest
        @ValueSource(strings = "a")
        void scenarios(String s) {}
    }

    /** Not a harness test. */
    static class Other
    {
        @Test
        void drivesTheFakeAgent(FakeSchedulerAgent agent) {}
    }

    private static Method method(Class<?> type, String name)
    {
        for (Method m : type.getDeclaredMethods())
        {
            if (m.getName().equals(name))
            {
                return m;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static HarnessConfig config(String agent, boolean reportSkipped)
    {
        return ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", agent,
            "HARNESS_RUN_REPORT_SKIPPED", String.valueOf(reportSkipped)), new Properties());
    }

    @Test
    void withReportSkippedFalseATestThatCannotRunHereIsLeftOutSayingWhy()
    {
        HarnessConfig real = config("real", false);

        assertThat(CannotRunHereFilter.whyLeftOut(real, Sample.class, method(Sample.class, "drivesTheFakeAgent"), Set.of()))
            .startsWith("needs the fake scheduler agent");
        assertThat(CannotRunHereFilter.whyLeftOut(real, Sample.class, method(Sample.class, "slow"), Set.of("slow")))
            .startsWith("slow");
        assertThat(CannotRunHereFilter.whyLeftOut(real, Sample.class, method(Sample.class, "plain"), Set.of("scheduler")))
            .isNull();
        assertThat(CannotRunHereFilter.whyLeftOut(config("fake", false), Sample.class,
            method(Sample.class, "needsTheRealAgent"), Set.of("real-agent"))).startsWith("needs the real scheduler agent");
        assertThat(CannotRunHereFilter.whyLeftOut(real, Sample.class, method(Sample.class, "scenarios"), Set.of("slow")))
            .as("a parameterized test's scenarios are chosen by Scenarios").isNull();
        assertThat(CannotRunHereFilter.whyLeftOut(real, Other.class, method(Other.class, "drivesTheFakeAgent"), Set.of()))
            .as("only harness tests").isNull();
    }

    @Test
    void withReportSkippedTrueEveryTestIsKeptToBeSkipped()
    {
        assertThat(CannotRunHereFilter.whyLeftOut(config("real", true), Sample.class,
            method(Sample.class, "drivesTheFakeAgent"), Set.of())).isNull();
        assertThat(CannotRunHereFilter.whyLeftOut(config("real", true), Sample.class, method(Sample.class, "slow"),
            Set.of("slow"))).isNull();
    }
}
