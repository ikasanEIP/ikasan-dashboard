package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.scheduler.PlanRun;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.support.Scenario;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which scenarios a scenario-driven test is generated for (Scenarios#select): with run.reportSkipped true every one
 * for this backend and tag selection, which the test skips itself where it cannot run; with false only those that
 * can run here.
 */
class ScenariosTest
{
    private static final Clock CLOCK = new Clock(1_800_000_000_000L);
    private static final String FILE = "scheduler/plan-runs/runs";

    /** A run on a real agent, one that says how jobs end, one with skip:, one for another backend, one excluded by tag. */
    private static Path expectations(Path dir) throws Exception
    {
        Path file = dir.resolve(FILE + ".yaml");
        Files.createDirectories(file.getParent());
        Files.writeString(file, """
            scenarios:
              - name: chain completes
                input: { plan: E2E-CHAIN, steps: [ { fire: trigger } ] }
                expect: { instance: ENDED }
              - name: a job is told to fail
                input:
                  plan: E2E-CHAIN
                  outcomes: { okA: { fail: 1 } }
                  steps: [ { fire: trigger } ]
                expect: { jobs: { okA: ERROR } }
              - name: a job is completed by hand
                input: { plan: E2E-CHAIN, steps: [ { fire: trigger }, { complete: okA } ] }
              - name: not ready yet
                skip: waits for a dashboard fix
                input: { plan: E2E-CHAIN, steps: [ { fire: trigger } ] }
              - name: elsewhere
                backends: [ nosuchbackend ]
                input: { plan: E2E-CHAIN, steps: [ { fire: trigger } ] }
              - name: slow one
                tags: [ nightly ]
                input: { plan: E2E-CHAIN, steps: [ { fire: trigger } ] }
            """);
        return dir;
    }

    private static HarnessConfig config(Path dir, String agent, boolean reportSkipped)
    {
        Map<String, String> env = new HashMap<>(Map.of("HARNESS_EXPECTATIONS_PATHS", dir.toAbsolutePath().toString(),
            "HARNESS_SCHEDULER_AGENT", agent, "HARNESS_RUN_REPORT_SKIPPED", String.valueOf(reportSkipped),
            "HARNESS_RUN_EXCLUDE", "nightly"));
        return ConfigLoader.load(env, new Properties());
    }

    private static List<String> selected(HarnessConfig config, boolean fakeAgent)
    {
        Function<Scenario, String> cannotRunHere = s -> PlanRun.cannotRunHere(s, config.scheduler(), fakeAgent);
        return Scenarios.select(config, CLOCK, List.of(FILE), cannotRunHere, List.of("scheduler"))
            .map(Scenario::name).toList();
    }

    @Test
    void withReportSkippedFalseScenariosThatCannotRunHereAreNotGenerated(@TempDir Path dir) throws Exception
    {
        expectations(dir);

        assertThat(selected(config(dir, "real", false), false))
            .as("a real agent: no skip:, no scenario that decides how jobs end, nor another backend's or tag's")
            .containsExactly("chain completes");
        assertThat(selected(config(dir, "fake", false), true))
            .as("the fake agent can decide how jobs end")
            .containsExactly("chain completes", "a job is told to fail", "a job is completed by hand");
        assertThat(selected(config(dir, "none", false), false)).as("no agent: no plan run can run").isEmpty();
    }

    @Test
    void withReportSkippedTrueTheyAreGeneratedForTheTestToSkip(@TempDir Path dir) throws Exception
    {
        expectations(dir);

        assertThat(selected(config(dir, "real", true), false))
            .as("as before: only another backend's and an excluded tag's are left out")
            .containsExactly("chain completes", "a job is told to fail", "a job is completed by hand", "not ready yet");
    }

    @Test
    void aPlanRunThatCannotBeReadIsKeptSoTheTestSaysWhatIsWrong()
    {
        HarnessConfig real = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real"), new Properties());
        Scenario noPlan = new Scenario("no plan", List.of(), null, List.of(), Map.of("steps", List.of()), Map.of());
        Scenario unknownPlan = new Scenario("unknown plan", List.of(), null, List.of(),
            Map.of("plan", "NO-SUCH-PLAN", "outcomes", Map.of("a", Map.of("fail", 1))), Map.of());

        assertThat(PlanRun.cannotRunHere(noPlan, real.scheduler(), false)).isNull();
        assertThat(PlanRun.cannotRunHere(unknownPlan, real.scheduler(), false)).isNull();
    }
}
