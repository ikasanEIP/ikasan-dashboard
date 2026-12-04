package org.ikasan.testharness.cli;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.scheduler.PlanBundle;
import org.ikasan.testharness.scheduler.PlanRun;
import org.ikasan.testharness.support.Scenario;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The skills of customer-template (AGENTS.md, skills/**) tell an AI agent how to write expectations. Nothing runs
 * them, so they would quietly go out of date: this fails the build when what they say stops being true.
 * <ul>
 *     <li>every command they name exists, and every expectations file they name is one a test reads</li>
 *     <li>their job plan run examples are valid for the template's sample plan, by the real parser</li>
 *     <li>their search examples only use rows that are events of the template's sample dataset</li>
 *     <li>the list of dashboard views they carry is the one this repository's own access expectations use</li>
 *     <li>they name no vendor, model or agent tool: any agent that reads files and runs commands can follow them</li>
 * </ul>
 */
class SkillsTest
{
    private static final YAMLMapper YAML = YAMLMapper.builder().build();
    private static final Path REPOSITORY = ConfigLoader.harnessRoot();
    private static final Path TEMPLATE = REPOSITORY.resolve("customer-template");

    /** The expectation files the portable tests read (README, "Which tests run"). */
    private static final Set<String> READ_BY_A_TEST = Set.of("search/wiretap.yaml", "search/error.yaml", "search/exclusion.yaml",
        "search/replay.yaml", "search/combined.yaml", "search/event-details.yaml", "search/event-life-id.yaml",
        "access/views.yaml", "access/search.yaml", "auth/login.yaml", "auth/deep-links.yaml", "rest/endpoints.yaml",
        "admin/grids.yaml", "admin/navigation.yaml");

    private String root;

    @BeforeEach
    void theTemplateIsTheProject()
    {
        root = System.getProperty("harness.root");
        System.setProperty("harness.root", TEMPLATE.toString());
    }

    @AfterEach
    void restore()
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

    /** AGENTS.md and every Markdown file under skills/, by its path in the template. */
    private static Map<String, String> documents() throws IOException
    {
        Map<String, String> documents = new TreeMap<>();
        documents.put("AGENTS.md", Files.readString(TEMPLATE.resolve("AGENTS.md")));
        try (Stream<Path> files = Files.walk(TEMPLATE.resolve("skills")))
        {
            for (Path file : (Iterable<Path>) files.filter(f -> f.toString().endsWith(".md"))::iterator)
            {
                documents.put(TEMPLATE.relativize(file).toString().replace('\\', '/'), Files.readString(file));
            }
        }
        return documents;
    }

    /** The {@code ```yaml} blocks of a document. */
    private static List<String> yamlBlocks(String markdown)
    {
        List<String> blocks = new ArrayList<>();
        Matcher m = Pattern.compile("```yaml\\n(.*?)```", Pattern.DOTALL).matcher(markdown);
        while (m.find())
        {
            blocks.add(m.group(1));
        }
        return blocks;
    }

    /** The scenarios of an example: a whole file, or the scenarios of one shown on their own. */
    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> scenarios(String block)
    {
        String yaml = block.stripLeading().startsWith("- ") ? "scenarios:\n" + block : block;
        Map<String, Object> document = YAML.readValue(yaml, new TypeReference<LinkedHashMap<String, Object>>() {});
        Object scenarios = document == null ? null : document.get("scenarios");
        return scenarios instanceof List<?> list ? (List<Map<String, Object>>) list : List.of();
    }

    @Test
    void thereIsASkillForEachKindOfExpectation() throws IOException
    {
        assertThat(documents().keySet()).contains("AGENTS.md", "skills/write-search-expectations/SKILL.md",
            "skills/write-job-plan-runs/SKILL.md", "skills/write-access-expectations/SKILL.md", "skills/check-and-run/SKILL.md",
            "skills/set-up-the-harness/SKILL.md",
            "skills/reference/expectations.md", "skills/reference/plan-runs.md");
        // each skill is reachable from the entry point
        String agents = documents().get("AGENTS.md");
        for (String skill : documents().keySet())
        {
            if (skill.endsWith("SKILL.md") || skill.startsWith("skills/reference/"))
            {
                assertThat(agents).as("AGENTS.md names " + skill).contains(skill);
            }
        }
        // AGENTS.md is the one entry point: no file named for a vendor's agent, which would need one per vendor
        try (Stream<Path> files = Files.list(TEMPLATE))
        {
            assertThat(files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".md")).toList())
                .as("the Markdown files at the top of the template").containsExactlyInAnyOrder("AGENTS.md", "README.md");
        }
    }

    /**
     * Setting a project up asks for every setting the harness has, for the way it runs, with Docker or without: the
     * set-up skill names each setting of harness.default.yaml, as a question or as one it leaves as it is, with the
     * reason. A setting added to the harness and not to the skill fails here.
     */
    @Test
    void theSetUpSkillCoversEverySetting() throws IOException
    {
        String skill = documents().get("skills/set-up-the-harness/SKILL.md");
        assertThat(skill).as("skills/set-up-the-harness/SKILL.md").isNotNull();
        tools.jackson.databind.JsonNode defaults = YAML.readTree(
            Files.readString(REPOSITORY.resolve("config/harness.default.yaml")));
        List<String> missing = new ArrayList<>();
        defaults.properties().forEach(section -> {
            if (section.getValue().isObject())
            {
                section.getValue().propertyNames().forEach(key -> {
                    if (!skill.contains("`" + section.getKey() + "." + key))
                    {
                        missing.add(section.getKey() + "." + key);
                    }
                });
            }
            else if (!skill.contains("`" + section.getKey()))
            {
                missing.add(section.getKey());
            }
        });
        assertThat(missing).as("settings of harness.default.yaml the set-up skill does not name").isEmpty();
    }

    @Test
    void everyCommandTheSkillsNameExists() throws IOException
    {
        Pattern command = Pattern.compile("-Dexec\\.args=\"([a-z-]+)");
        for (Map.Entry<String, String> document : documents().entrySet())
        {
            Matcher m = command.matcher(document.getValue());
            int found = 0;
            while (m.find())
            {
                found++;
                assertThat(HarnessCli.COMMANDS).as("the command in " + document.getKey() + ": " + m.group()).contains(m.group(1));
            }
            if (document.getKey().endsWith("SKILL.md"))
            {
                assertThat(found).as("commands in " + document.getKey()).isPositive();
            }
        }
    }

    @Test
    void everyExpectationsFileTheSkillsNameIsOneATestReads() throws IOException
    {
        Pattern file = Pattern.compile("expectations/([a-z/-]+\\.yaml)");
        for (Map.Entry<String, String> document : documents().entrySet())
        {
            Matcher m = file.matcher(document.getValue());
            while (m.find())
            {
                String name = m.group(1);
                assertThat(name.startsWith("scheduler/plan-runs/") || READ_BY_A_TEST.contains(name))
                    .as("expectations/" + name + ", named in " + document.getKey() + ", is read by a test").isTrue();
            }
        }
    }

    @Test
    void jobPlanRunExamplesAreValidForTheSamplePlan() throws IOException
    {
        PlanBundle bundle = PlanBundle.read("DAILY-ORDERS");
        int checked = 0;
        for (Map.Entry<String, String> document : documents().entrySet())
        {
            for (String block : yamlBlocks(document.getValue()))
            {
                if (!block.contains("plan: DAILY-ORDERS"))
                {
                    continue;
                }
                for (Map<String, Object> s : scenarios(block))
                {
                    @SuppressWarnings("unchecked")
                    Scenario scenario = new Scenario(String.valueOf(s.get("name")), List.of(), null, List.of(),
                        (Map<String, Object>) s.getOrDefault("input", Map.of()), (Map<String, Object>) s.getOrDefault("expect", Map.of()));
                    assertThat(PlanRun.parse(scenario, bundle).problems())
                        .as("problems in the example '" + scenario.name() + "' of " + document.getKey()).isEmpty();
                    checked++;
                }
            }
        }
        assertThat(checked).as("job plan run examples checked").isGreaterThanOrEqualTo(3);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchExamplesOnlyUseEventsOfTheSampleDataset() throws IOException
    {
        Set<Map<String, String>> events = new java.util.HashSet<>();
        Map<String, Object> described = Describe.dataset("sample");
        ((Map<String, List<Map<String, Object>>>) described.get("events")).values().forEach(list ->
            list.forEach(e -> events.add(strings((Map<String, Object>) e.get("row")))));
        int checked = 0;
        for (String name : List.of("skills/write-search-expectations/SKILL.md", "skills/reference/expectations.md"))
        {
            for (String block : yamlBlocks(documents().get(name)))
            {
                for (Map<String, Object> scenario : scenarios(block))
                {
                    Object rows = scenario.get("expect") instanceof Map<?, ?> expect ? expect.get("rows") : null;
                    if (rows instanceof List<?> list)
                    {
                        for (Object row : list)
                        {
                            assertThat(events).as("an example row of '" + scenario.get("name") + "' in " + name
                                + " is an event of the sample dataset").contains(strings((Map<String, Object>) row));
                            checked++;
                        }
                    }
                }
            }
        }
        assertThat(checked).as("example rows checked").isGreaterThanOrEqualTo(5);
    }

    private static Map<String, String> strings(Map<String, Object> map)
    {
        Map<String, String> out = new TreeMap<>();
        map.forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }

    /** The views are the dashboard's, not a project's: the skills carry the list this repository's own tests use. */
    @Test
    void theViewsListIsTheOneOurOwnAccessExpectationsUse() throws IOException
    {
        TypeReference<LinkedHashMap<String, Object>> map = new TypeReference<>() {};
        Object ours = YAML.readValue(Files.readString(REPOSITORY.resolve("expectations/access/views.yaml")), map).get("views");
        Object theirs = YAML.readValue(Files.readString(TEMPLATE.resolve("skills/reference/access-views.yaml")), map).get("views");
        assertThat(theirs).isEqualTo(ours);
    }

    /** Any agent that can read files and run a command must be able to follow them. */
    @Test
    void theSkillsNameNoVendorModelOrAgentTool() throws IOException
    {
        Pattern specific = Pattern.compile("(?i)\\b(claude|anthropic|gemini|copilot|cursor|codex|chatgpt|gpt-?\\d|openai|llama|"
            + "sub-?agents?|slash commands?|tool calls?|mcp)\\b");
        for (Map.Entry<String, String> document : documents().entrySet())
        {
            Matcher m = specific.matcher(document.getValue());
            assertThat(m.find() ? m.group() : null).as("a vendor, model or agent tool named in " + document.getKey()).isNull();
        }
    }

    /** The template's own files pass the checks its skills tell an agent to run. */
    @Test
    void theTemplateItselfIsValid()
    {
        HarnessCli.validate();
        assertThat(Describe.inventory(ConfigLoader.load(Map.of(), new java.util.Properties())).get("gaps")).asList()
            .as("the template leaves these for whoever adopts it").allMatch(g -> String.valueOf(g).contains("expectations/search/"));
    }
}
