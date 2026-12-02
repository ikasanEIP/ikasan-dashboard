package org.ikasan.testharness.cli;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.core.type.TypeReference;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** What `describe` says of this repository's own fixtures, where the right answer is known. */
class DescribeTest
{
    @SuppressWarnings("unchecked")
    private static Map<String, Object> job(Map<String, Object> plan, String name)
    {
        return ((List<Map<String, Object>>) plan.get("jobs")).stream().filter(j -> name.equals(j.get("name"))).findFirst()
            .orElseThrow(() -> new AssertionError("no job " + name + " in " + plan.get("jobs")));
    }

    @Test
    void aPlansDependenciesAreWrittenAsConditions()
    {
        Map<String, Object> plan = Describe.plan("E2E-LOGIC");

        assertThat(job(plan, "trigger")).containsEntry("type", "scheduled").containsEntry("waitsFor", "nothing");
        assertThat(job(plan, "a")).containsEntry("type", "command").containsEntry("waitsFor", "trigger");
        assertThat(job(plan, "d")).containsEntry("waitsFor", "AND(a, b)");
        assertThat(job(plan, "e")).containsEntry("waitsFor", "OR(b, c)");
        assertThat(plan).containsEntry("endsByItself", false).containsEntry("startARunWith", List.of(Map.of("fire", "trigger")));
    }

    @Test
    void aPlanSaysHowARunStartsWhatItsParametersAreAndHowItsChildPlansAreJoined()
    {
        assertThat(Describe.plan("E2E-GLOBAL")).containsEntry("startARunWith", List.of(Map.of("globalEvent", "e2e-go")));
        assertThat(Describe.plan("E2E-PARAMS")).containsEntry("parameters", Map.of("GREETING", "hello"));

        Map<String, Object> nested = Describe.plan("E2E-NESTED");
        assertThat(nested).containsEntry("endsByItself", true)
            .containsEntry("childPlans", List.of("E2E-NESTED-STEP-1", "E2E-NESTED-STEP-2"));
        assertThat(nested.get("otherLinks")).asList().contains("E2E-NESTED-STEP-1/E2E-NESTED-STEP-1 Terminal waits for step1Job");
        assertThat(Describe.plan("E2E-AGENTS").get("agents")).asList().containsExactly("scheduler-agent", "second-agent");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aDatasetIsDescribedAsTheGridRowsAndDialogsOfItsEvents()
    {
        Map<String, Object> dataset = Describe.dataset("core");

        assertThat((Map<String, Object>) dataset.get("totals")).containsEntry("byType", Map.of("wiretap", 12, "error", 5, "exclusion", 3, "replay", 4));
        Map<String, List<Map<String, Object>>> events = (Map<String, List<Map<String, Object>>>) dataset.get("events");
        // an error's id cell carries its error uri; an exclusion has no component; times are written as grids show them
        assertThat(events.get("error").getFirst().get("row")).isEqualTo(Map.of("Entity Type", "error", "Module Name", "harness-module-a",
            "Flow Name", "Order Flow", "Component Name", "orderProducer", "Event Id / Error URI", "EVT-ERR-001 / err-0001",
            "Timestamp", "{{now-7m|table}}"));
        assertThat((Map<String, Object>) events.get("exclusion").getFirst().get("row")).containsEntry("Component Name", "not applicable")
            .containsEntry("Event Id / Error URI", "EVT-ERR-001 / err-0001");
        Map<String, Object> wiretap = (Map<String, Object>) events.get("wiretap").getFirst().get("dialog");
        assertThat(wiretap).containsEntry("openRowBy", "{{now-5m|table}}").containsEntry("title", "Wiretap EVT-A-001")
            .containsEntry("eventLifeIdLink", "EVT-A-001").containsEntry("xml", true);
        // the exclusion dialog also shows the details of the error it was made for
        assertThat((Map<String, Object>) events.get("exclusion").getFirst().get("dialog"))
            .containsEntry("errorDetail", "java.lang.IllegalStateException: harness failure 1\n\tat org.ikasan.Harness.run(Harness.java:1)");
        assertThat(Describe.tableTime("{{ now-1d|iso }}")).isEqualTo("{{now-1d|table}}");
    }

    /** Every search row this repository expects, on both backends, is a row describe gives: so its rows can be copied. */
    @Test
    void everySearchRowWeExpectIsARowOfTheDescribedDataset()
    {
        assertThat(Describe.rowProblems(ConfigLoader.load(Map.of(), new Properties()))).isEmpty();
    }

    @Test
    void theOutputIsYamlThatReadsBackAsWhatWasDescribed()
    {
        for (Map<String, Object> described : List.of(Describe.plan("E2E-LOGIC"), Describe.dataset("core"), Describe.personas()))
        {
            Map<String, Object> read = YAMLMapper.builder().build().readValue(Describe.yaml(described), new TypeReference<LinkedHashMap<String, Object>>() {});
            assertThat(read).isEqualTo(JSON_SHAPE.convertValue(described, new TypeReference<LinkedHashMap<String, Object>>() {}));
        }
    }

    private static final tools.jackson.databind.json.JsonMapper JSON_SHAPE = tools.jackson.databind.json.JsonMapper.builder().build();

    /** A project that has data without expectations, and a row that is not in its data: describe and validate say so. */
    @Test
    void gapsAndMadeUpRowsAreReported(@TempDir Path project) throws IOException
    {
        Path template = ConfigLoader.harnessRoot().resolve("customer-template");
        try (Stream<Path> files = Files.walk(template))
        {
            for (Path file : (Iterable<Path>) files::iterator)
            {
                Path copy = project.resolve(template.relativize(file).toString());
                if (Files.isDirectory(file))
                {
                    Files.createDirectories(copy);
                }
                else if (!template.relativize(file).startsWith("target"))
                {
                    Files.copy(file, copy);
                }
            }
        }
        Files.delete(project.resolve("expectations/search/error.yaml"));
        Files.delete(project.resolve("expectations/scheduler/plan-runs/daily-orders.yaml"));
        Path wiretaps = project.resolve("expectations/search/wiretap.yaml");
        Files.writeString(wiretaps, Files.readString(wiretaps).replace("\"Event Id / Error URI\": ORD-0002", "\"Event Id / Error URI\": ORD-9999"));

        String root = System.getProperty("harness.root");
        System.setProperty("harness.root", project.toString());
        try
        {
            HarnessConfig config = ConfigLoader.load(Map.of(), new Properties());
            assertThat(Describe.inventory(config).get("gaps")).asList().map(String::valueOf)
                .anyMatch(g -> g.contains("1 error event(s)") && g.contains("expectations/search/error.yaml"))
                .anyMatch(g -> g.contains("job plan DAILY-ORDERS has no run scenario"));
            assertThat(Describe.rowProblems(config)).singleElement().asString()
                .contains("expectations/search/wiretap.yaml, scenario 'all wiretaps in the last day': row 2 is not an event of dataset 'sample'")
                .contains("ORD-9999").contains("describe dataset");
        }
        finally
        {
            if (root == null)
            {
                System.clearProperty("harness.root");
            }
            else
            {
                System.setProperty("harness.root", root);
            }
        }
    }
}
