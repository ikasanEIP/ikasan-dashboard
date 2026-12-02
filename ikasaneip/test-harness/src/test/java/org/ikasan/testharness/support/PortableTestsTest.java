package org.ikasan.testharness.support;

import org.ikasan.testharness.config.ConfigLoader;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Portable tests (tag {@code portable}) run on any project's data, so they may not name this repository's baseline:
 * every module, event and payload they use comes from the expectation files. This reads their source and fails when
 * a baseline value has found its way back into one.
 */
class PortableTestsTest
{
    /** Values of data/baseline/core: module names, event ids, error uris, payload ids. */
    private static final Pattern BASELINE = Pattern.compile("harness-module-|EVT-|err-0|ORDER-");

    @Test
    void portableTestsDoNotNameTheBaseline() throws IOException
    {
        Path tests = ConfigLoader.harnessRoot().resolve("src/test/java/org/ikasan/testharness/it");
        List<String> found = new ArrayList<>();
        List<Path> portable = new ArrayList<>();
        try (Stream<Path> files = Files.walk(tests))
        {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith("IT.java"))::iterator)
            {
                String source = Files.readString(file);
                if (!source.contains("Scenarios.PORTABLE"))
                {
                    continue;
                }
                portable.add(file);
                String[] lines = source.split("\n");
                for (int i = 0; i < lines.length; i++)
                {
                    Matcher m = BASELINE.matcher(lines[i]);
                    if (m.find())
                    {
                        found.add(tests.relativize(file) + ":" + (i + 1) + " " + lines[i].trim());
                    }
                }
            }
        }
        assertThat(portable).as("portable test classes").isNotEmpty();
        assertThat(found).as("baseline values named in portable tests (move them to the expectation files)").isEmpty();
    }
}
