package org.ikasan.testharness.support;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.seed.Clock;
import tools.jackson.core.type.TypeReference;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Externalised expectations: expectations/&lt;feature&gt;/&lt;name&gt;.yaml
 * <pre>
 * scenarios:
 *   - name: wiretap events for a module
 *     tags: [search, wiretap]       # selection via run.include / run.exclude
 *     skip: false                   # or a reason string
 *     backends: [mongo, solr]       # optional
 *     input:  { ... }               # interpreted by the test
 *     expect: { ... }               # interpreted by the test
 * </pre>
 * Values that genuinely vary can reference a named pattern of the file: a top-level
 * {@code patterns: { timestamp: '/regex/' }} map, used as {@code "@timestamp"} in any value.
 * <p>
 * The directories in {@code expectations.paths} are read in order. A later file's scenario with the same name is
 * deep-merged over the earlier one, so an environment can change individual values
 * (expectations/env/&lt;env&gt;/...). Time tokens are resolved with the clock the dataset was seeded with, and an
 * agent token, {@code {{agent:<name in the job plans>}}}, becomes the name that agent runs as here
 * ({@code scheduler.agents}), e.g. {@code {{agent:scheduler-agent}}-okA}.
 * <p>
 * A top-level {@code defaults: { input: {...}, expect: {...} }} map is what every scenario of that file starts from.
 */
public final class Expectations
{
    private static final YAMLMapper YAML = YAMLMapper.builder().build();

    private Expectations() {}

    /**
     * Scenarios of one expectations file for the active backend and tag selection, tokens resolved.
     *
     * @param name e.g. {@code search/wiretap}
     */
    public static Stream<Scenario> scenarios(HarnessConfig config, Clock clock, String name, List<String> classTags)
    {
        TagFilter filter = TagFilter.of(config);
        return load(config, name).stream()
            .filter(s -> s.get("backends") == null || stringList(s.get("backends")).contains(config.backend().name()))
            .map(s -> toScenario(s, clock, config.scheduler()))
            .filter(s -> {
                List<String> all = new ArrayList<>(classTags);
                all.addAll(s.tags());
                return filter.accepts(all);
            });
    }

    /**
     * A scenario of a file, and why it cannot run here (null: it can): what {@link #scenarios} leaves out (another
     * backend, tags the run does not select) and a {@code skip:}. {@code scenario} is null for another backend's.
     */
    public record Choice(String file, String name, Scenario scenario, String whyNot) {}

    /** Every scenario of one expectations file, with why it cannot run here: {@link #scenarios} plus what it leaves out. */
    public static List<Choice> choices(HarnessConfig config, Clock clock, String name, List<String> classTags)
    {
        TagFilter filter = TagFilter.of(config);
        String backend = config.backend().name();
        List<Choice> out = new ArrayList<>();
        for (Map<String, Object> raw : load(config, name))
        {
            String scenarioName = String.valueOf(raw.get("name"));
            if (raw.get("backends") != null && !stringList(raw.get("backends")).contains(backend))
            {
                out.add(new Choice(name, scenarioName, null,
                    "backends " + stringList(raw.get("backends")) + " do not include " + backend));
                continue;
            }
            Scenario s = toScenario(raw, clock, config.scheduler());
            List<String> all = new ArrayList<>(classTags);
            all.addAll(s.tags());
            String why = !filter.accepts(all) ? "tags " + all + " not selected by run.include " + config.run().include()
                + " / run.exclude " + config.run().exclude()
                : s.skip() != null ? "skip: " + s.skip() : null;
            out.add(new Choice(name, scenarioName, s, why));
        }
        return out;
    }

    /** All scenarios of one expectations file for the active backend, tokens resolved, ignoring tag selection. */
    public static Stream<Scenario> all(HarnessConfig config, Clock clock, String name)
    {
        return load(config, name).stream()
            .filter(s -> s.get("backends") == null || stringList(s.get("backends")).contains(config.backend().name()))
            .map(s -> toScenario(s, clock, config.scheduler()));
    }

    /** Whether any of the expectation directories has the file. */
    public static boolean exists(HarnessConfig config, String name)
    {
        return config.expectations().paths().stream()
            .anyMatch(dir -> Files.exists(ConfigLoader.resolve(dir).resolve(name + ".yaml")));
    }

    /**
     * The expectation files of a directory, as names for {@link #scenarios}: {@code scheduler/plan-runs} gives
     * {@code scheduler/plan-runs/<file>} for each {@code <file>.yaml} in any of the expectation directories.
     */
    public static List<String> names(HarnessConfig config, String directory)
    {
        java.util.Set<String> names = new java.util.TreeSet<>();
        for (String dir : config.expectations().paths())
        {
            Path folder = ConfigLoader.resolve(dir).resolve(directory);
            if (!Files.isDirectory(folder))
            {
                continue;
            }
            try (Stream<Path> files = Files.list(folder))
            {
                files.map(f -> f.getFileName().toString()).filter(f -> f.endsWith(".yaml"))
                    .forEach(f -> names.add(directory + "/" + f.substring(0, f.length() - ".yaml".length())));
            }
            catch (IOException e)
            {
                throw new UncheckedIOException("Cannot list " + folder, e);
            }
        }
        return List.copyOf(names);
    }

    /** Raw scenarios after layering, tokens not resolved. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> load(HarnessConfig config, String name)
    {
        Map<String, Map<String, Object>> byName = new LinkedHashMap<>();
        Map<String, Object> patterns = new LinkedHashMap<>();
        boolean found = false;
        for (String dir : config.expectations().paths())
        {
            Path file = ConfigLoader.resolve(dir).resolve(name + ".yaml");
            if (!Files.exists(file))
            {
                continue;
            }
            found = true;
            try
            {
                Map<String, Object> doc = YAML.readValue(Files.readString(file), new TypeReference<Map<String, Object>>() {});
                if (doc.get("patterns") instanceof Map<?, ?> named)
                {
                    named.forEach((k, v) -> patterns.put(String.valueOf(k), v));
                }
                // defaults: { input: {...}, expect: {...} } is what every scenario of this file starts from
                Object defaults = doc.get("defaults");
                Object scenarios = doc.get("scenarios");
                for (Object o : scenarios == null ? List.of() : (List<Object>) scenarios)
                {
                    Map<String, Object> s = (Map<String, Object>) (defaults instanceof Map<?, ?> ? merge(defaults, o) : o);
                    String scenarioName = String.valueOf(s.get("name"));
                    byName.put(scenarioName, (Map<String, Object>) merge(byName.get(scenarioName), s));
                }
            }
            catch (IOException e)
            {
                throw new UncheckedIOException("Cannot read " + file, e);
            }
        }
        if (!found)
        {
            throw new IllegalArgumentException("No expectations file '" + name + ".yaml' in " + config.expectations().paths());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        byName.values().forEach(s -> out.add((Map<String, Object>) withPatterns(s, patterns, name)));
        return out;
    }

    /** Replace "@name" values with the file's named pattern. */
    @SuppressWarnings("unchecked")
    private static Object withPatterns(Object value, Map<String, Object> patterns, String file)
    {
        if (value instanceof String s && s.startsWith("@") && s.length() > 1)
        {
            Object pattern = patterns.get(s.substring(1));
            if (pattern == null)
            {
                throw new IllegalArgumentException("expectations/" + file + ".yaml: unknown pattern '" + s
                    + "' (define it under 'patterns:')");
            }
            return pattern;
        }
        if (value instanceof Map<?, ?> map)
        {
            Map<String, Object> out = new LinkedHashMap<>();
            ((Map<String, Object>) map).forEach((k, v) -> out.put(k, withPatterns(v, patterns, file)));
            return out;
        }
        if (value instanceof List<?> list)
        {
            return list.stream().map(v -> withPatterns(v, patterns, file)).toList();
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static Object merge(Object base, Object override)
    {
        if (!(override instanceof Map<?, ?> o) || !(base instanceof Map<?, ?> b))
        {
            return override;
        }
        Map<String, Object> out = new LinkedHashMap<>((Map<String, Object>) b);
        ((Map<String, Object>) o).forEach((k, v) -> out.put(k, merge(out.get(k), v)));
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Scenario toScenario(Map<String, Object> s, Clock clock, HarnessConfig.Scheduler scheduler)
    {
        Object skip = s.get("skip");
        String skipReason = skip == null || Boolean.FALSE.equals(skip) ? null
            : Boolean.TRUE.equals(skip) ? "skipped in expectations" : String.valueOf(skip);
        Map<String, Object> input = (Map<String, Object>) s.getOrDefault("input", Map.of());
        Map<String, Object> expect = (Map<String, Object>) s.getOrDefault("expect", Map.of());
        return new Scenario(String.valueOf(s.get("name")), stringList(s.get("tags")), skipReason,
            stringList(s.get("backends")), clock.resolve(agents(input == null ? Map.of() : input, scheduler)),
            clock.resolve(agents(expect == null ? Map.of() : expect, scheduler)));
    }

    private static final java.util.regex.Pattern AGENT_TOKEN = java.util.regex.Pattern.compile("\\{\\{agent:([^}]+)}}");

    /** Agent tokens resolved in any JSON-like value: {@code {{agent:scheduler-agent}}} is the name it runs as here. */
    @SuppressWarnings("unchecked")
    static <T> T agents(T value, HarnessConfig.Scheduler scheduler)
    {
        if (value instanceof String s)
        {
            return (T) AGENT_TOKEN.matcher(s).replaceAll(m ->
                java.util.regex.Matcher.quoteReplacement(scheduler.agent(m.group(1).trim())));
        }
        if (value instanceof Map<?, ?> map)
        {
            Map<String, Object> out = new java.util.LinkedHashMap<>();
            map.forEach((k, v) -> out.put(String.valueOf(k), agents(v, scheduler)));
            return (T) out;
        }
        if (value instanceof List<?> list)
        {
            List<Object> out = new ArrayList<>(list.size());
            list.forEach(v -> out.add(agents(v, scheduler)));
            return (T) out;
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    private static List<String> stringList(Object o)
    {
        return o == null ? List.of() : ((List<Object>) o).stream().map(String::valueOf).toList();
    }
}
