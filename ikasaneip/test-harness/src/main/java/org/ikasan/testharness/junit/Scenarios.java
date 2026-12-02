package org.ikasan.testharness.junit;

import org.ikasan.testharness.support.Expectations;
import org.ikasan.testharness.support.Scenario;

import java.util.List;
import java.util.stream.Stream;

/**
 * Scenario source for {@code @MethodSource} factories:
 * <pre>
 * static Stream&lt;Scenario&gt; scenarios() { return Scenarios.load(List.of("search/wiretap"), "search"); }
 * </pre>
 * Scenarios come from the given expectation files, filtered by backend and the run's tag selection (class tags
 * plus scenario tags), with time tokens resolved by the clock the dataset was seeded with.
 */
public final class Scenarios
{
    private Scenarios() {}

    /**
     * The tag of tests that take every input and expected value from the project's expectation files, so they run on
     * any dataset (README, "Running on your own data"). Such a test is skipped, not failed, when its file is missing:
     * a project supplies only the files it wants checked.
     */
    public static final String PORTABLE = "portable";

    public static Stream<Scenario> load(List<String> files, String... classTags)
    {
        HarnessSession session = HarnessSession.current();
        // a missing file is no scenarios for a portable test, and for a test the run's tags did not select (a project
        // on its own data has only the files of the tests it runs); for any other test it is an error
        boolean mayBeMissing = List.of(classTags).contains(PORTABLE)
            || !org.ikasan.testharness.support.TagFilter.of(session.config()).accepts(List.of(classTags));
        return files.stream()
            .filter(f -> !mayBeMissing || Expectations.exists(session.config(), f))
            .flatMap(f -> Expectations.scenarios(session.config(), session.clock(), f, List.of(classTags)));
    }

    /** Every scenario of every file of an expectations directory (none when the project has no such directory). */
    public static Stream<Scenario> loadDir(String directory, String... classTags)
    {
        return load(Expectations.names(HarnessSession.current().config(), directory), classTags);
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
