package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.support.Expectations;
import org.ikasan.testharness.support.Scenario;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * Scenario source for {@code @MethodSource} factories:
 * <pre>
 * static Stream&lt;Scenario&gt; scenarios() { return Scenarios.load(List.of("search/wiretap"), "search"); }
 * </pre>
 * Scenarios come from the given expectation files, filtered by backend and the run's tag selection (class tags
 * plus scenario tags), with time tokens resolved by the clock the dataset was seeded with.
 * <p>
 * With {@code run.reportSkipped: false} a scenario that would only be skipped is not generated at all: one with
 * {@code skip:}, and one the test says cannot run here ({@link #load(List, Function, String...)}, e.g. a plan run
 * that needs the fake agent). Each is logged at INFO with its file and why, and the number left out after them.
 */
public final class Scenarios
{
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(Scenarios.class);

    /** Scenarios left out in this JVM (run.reportSkipped: false), for the run's total. */
    private static final AtomicInteger LEFT_OUT = new AtomicInteger();

    private Scenarios() {}

    /**
     * The tag of tests that take every input and expected value from the project's expectation files, so they run on
     * any dataset (README, "Running on your own data"). Such a test is skipped, not failed, when its file is missing:
     * a project supplies only the files it wants checked.
     */
    public static final String PORTABLE = "portable";

    public static Stream<Scenario> load(List<String> files, String... classTags)
    {
        return load(files, s -> null, classTags);
    }

    /**
     * As {@link #load(List, String...)}, with the test's own reason a scenario cannot run here (null: it can), asked
     * only with {@code run.reportSkipped: false}; otherwise the test skips such a scenario itself.
     */
    public static Stream<Scenario> load(List<String> files, Function<Scenario, String> cannotRunHere, String... classTags)
    {
        HarnessSession session = HarnessSession.current();
        // a missing file is no scenarios for a portable test, and for a test the run's tags did not select (a project
        // on its own data has only the files of the tests it runs); for any other test it is an error
        boolean mayBeMissing = List.of(classTags).contains(PORTABLE)
            || !org.ikasan.testharness.support.TagFilter.of(session.config()).accepts(List.of(classTags));
        List<String> present = files.stream().filter(f -> !mayBeMissing || Expectations.exists(session.config(), f)).toList();
        return select(session.config(), session.clock(), present, cannotRunHere, List.of(classTags));
    }

    /**
     * The scenarios of the files that a test is generated for. With run.reportSkipped true, every one for this
     * backend and tag selection; with false, only those that can run here, the others logged.
     */
    static Stream<Scenario> select(HarnessConfig config, Clock clock, List<String> files,
                                   Function<Scenario, String> cannotRunHere, List<String> classTags)
    {
        if (config.run().reportSkipped())
        {
            return files.stream().flatMap(f -> Expectations.scenarios(config, clock, f, classTags));
        }
        List<Scenario> kept = new ArrayList<>();
        int leftOut = 0;
        for (String file : files)
        {
            for (Expectations.Choice choice : Expectations.choices(config, clock, file, classTags))
            {
                String why = choice.whyNot() != null ? choice.whyNot() : cannotRunHere.apply(choice.scenario());
                if (why == null)
                {
                    kept.add(choice.scenario());
                }
                else
                {
                    leftOut++;
                    logger.info("left out scenario '{}' of expectations/{}.yaml: {}", choice.name(), file, why);
                }
            }
        }
        if (leftOut > 0)
        {
            logger.info("left out {} scenarios that cannot run here (run.reportSkipped: false; {} in this run so far)",
                leftOut, LEFT_OUT.addAndGet(leftOut));
        }
        return kept.stream();
    }

    /** Every scenario of every file of an expectations directory (none when the project has no such directory). */
    public static Stream<Scenario> loadDir(String directory, String... classTags)
    {
        return load(Expectations.names(HarnessSession.current().config(), directory), classTags);
    }

    /** As {@link #loadDir(String, String...)}, with the test's own reason a scenario cannot run here. */
    public static Stream<Scenario> loadDir(String directory, Function<Scenario, String> cannotRunHere, String... classTags)
    {
        return load(Expectations.names(HarnessSession.current().config(), directory), cannotRunHere, classTags);
    }

    public static Stream<Scenario> load(String file, String... classTags)
    {
        return load(List.of(file), classTags);
    }

    /**
     * One named scenario of an expectations file, for tests that are not parameterized. Not filtered by tags:
     * the test method's own @Tag selection applies.
     */
    public static Scenario one(String file, String name)
    {
        HarnessSession session = HarnessSession.current();
        return Expectations.all(session.config(), session.clock(), file)
            .filter(s -> s.name().equals(name)).findFirst()
            .orElseGet(() -> {
                throw new IllegalArgumentException("No scenario '" + name + "' in expectations/" + file + ".yaml");
            });
    }

    /**
     * As {@link #one(String, String)} for a {@link #PORTABLE} test: the test is skipped when the project has no such
     * file or scenario.
     */
    public static Scenario portable(String file, String name)
    {
        HarnessSession session = HarnessSession.current();
        org.junit.jupiter.api.Assumptions.assumeTrue(Expectations.exists(session.config(), file),
            "no expectations/" + file + ".yaml");
        java.util.Optional<Scenario> scenario = Expectations.all(session.config(), session.clock(), file)
            .filter(s -> s.name().equals(name)).findFirst();
        org.junit.jupiter.api.Assumptions.assumeTrue(scenario.isPresent(),
            "no scenario '" + name + "' in expectations/" + file + ".yaml");
        org.junit.jupiter.api.Assumptions.assumeTrue(scenario.get().skip() == null, scenario.get().skip());
        return scenario.get();
    }
}
