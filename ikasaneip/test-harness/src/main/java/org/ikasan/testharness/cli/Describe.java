package org.ikasan.testharness.cli;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.scheduler.JobPlans;
import org.ikasan.testharness.scheduler.PlanBundle;
import org.ikasan.testharness.scheduler.PlanRun;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.seed.Dataset;
import org.ikasan.testharness.support.Expectations;
import org.ikasan.testharness.support.Personas;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * What a project holds, in the terms its expectations are written in: for whoever writes them, a person or an AI
 * agent following the project's skills. Everything here is read from the project's files; nothing is started.
 * <ul>
 *     <li>{@link #inventory}: datasets, job plans, personas, expectation files, and what has no expectations yet</li>
 *     <li>{@link #dataset}: each event as the search grid row and the dialog the dashboard shows for it</li>
 *     <li>{@link #plan}: a job plan's jobs, what each waits for, and how a run of it is started</li>
 *     <li>{@link #personas}: each persona's policies and what they let it search</li>
 * </ul>
 */
public final class Describe
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** The event types of the search view, and the expectations file each has. */
    static final List<String> EVENT_TYPES = List.of("wiretap", "error", "exclusion", "replay");

    private Describe() {}

    // ------------------------------------------------------------------------------------------------ inventory

    public static Map<String, Object> inventory(HarnessConfig config)
    {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("project", ConfigLoader.harnessRoot().toString());
        out.put("environment", config.env() + " (" + config.backend() + ")");
        List<String> gaps = new ArrayList<>();

        Map<String, Object> datasets = new LinkedHashMap<>();
        Map<String, Integer> loaded = new TreeMap<>();
        if (Files.exists(ConfigLoader.resolve(Dataset.BASELINE_DIR).resolve("manifest.yaml")))
        {
            for (String name : Dataset.manifest().datasets().keySet())
            {
                Map<String, Integer> counts = countByType(Dataset.raw(name));
                datasets.put(name, counts);
                if (name.equals(config.seed().dataset()))
                {
                    loaded.putAll(counts);
                }
            }
        }
        out.put("datasetLoadedByRuns", config.seed().dataset() + "  # seed.dataset in config/harness.yaml");
        out.put("datasets", datasets);

        Map<String, Integer> runsByPlan = new TreeMap<>();
        Clock clock = new Clock(System.currentTimeMillis());
        for (String file : Expectations.names(config, "scheduler/plan-runs"))
        {
            Expectations.all(config, clock, file).forEach(s -> runsByPlan.merge(String.valueOf(PlanRun.planOf(s)), 1, Integer::sum));
        }
        Map<String, Object> plans = new LinkedHashMap<>();
        for (String plan : PlanBundle.plans())
        {
            PlanBundle bundle = PlanBundle.read(plan);
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("jobs", bundle.jobs().size());
            summary.put("runScenarios", runsByPlan.getOrDefault(plan, 0));
            plans.put(plan, summary);
            if (!runsByPlan.containsKey(plan))
            {
                gaps.add("job plan " + plan + " has no run scenario: write expectations/scheduler/plan-runs/"
                    + plan.toLowerCase(java.util.Locale.ROOT) + ".yaml (skill write-job-plan-runs)");
            }
        }
        out.put("jobPlans", plans);

        boolean personas = Files.exists(ConfigLoader.resolve(Personas.FILE));
        out.put("personas", personas ? new ArrayList<>(Personas.load().personas().keySet()) : List.of());

        List<String> files = new ArrayList<>();
        java.nio.file.Path expectations = ConfigLoader.resolve(config.expectations().paths().getFirst());
        if (Files.isDirectory(expectations))
        {
            try (java.util.stream.Stream<java.nio.file.Path> walk = Files.walk(expectations))
            {
                walk.filter(f -> f.toString().endsWith(".yaml")).sorted()
                    .forEach(f -> files.add(expectations.relativize(f).toString().replace('\\', '/')));
            }
            catch (java.io.IOException e)
            {
                throw new java.io.UncheckedIOException(e);
            }
        }
        out.put("expectationFiles", files);

        for (String type : EVENT_TYPES)
        {
            if (loaded.getOrDefault(type, 0) > 0 && !files.contains("search/" + type + ".yaml"))
            {
                gaps.add("the dataset has " + loaded.get(type) + " " + type + " event(s) and there is no expectations/search/"
                    + type + ".yaml (skill write-search-expectations)");
            }
        }
        long types = EVENT_TYPES.stream().filter(t -> loaded.getOrDefault(t, 0) > 0).count();
        if (types > 1 && !files.contains("search/combined.yaml"))
        {
            gaps.add("the dataset has " + types + " event types and there is no expectations/search/combined.yaml: searches "
                + "across several types are not checked (skill write-search-expectations)");
        }
        if (types > 0 && !files.contains("search/event-details.yaml"))
        {
            gaps.add("there is no expectations/search/event-details.yaml: the event dialogs and the exports are not checked "
                + "(skill write-search-expectations)");
        }
        if (types > 0 && !files.contains("search/event-life-id.yaml"))
        {
            gaps.add("there is no expectations/search/event-life-id.yaml: the event life view is not checked "
                + "(skill write-search-expectations)");
        }
        if (personas)
        {
            for (String file : List.of("access/views.yaml", "access/search.yaml"))
            {
                if (!files.contains(file))
                {
                    gaps.add("there are personas and no expectations/" + file + " (skill write-access-expectations)");
                }
            }
        }
        out.put("gaps", gaps);
        return out;
    }

    private static Map<String, Integer> countByType(List<Map<String, Object>> documents)
    {
        Map<String, Integer> counts = new TreeMap<>();
        documents.forEach(d -> counts.merge(String.valueOf(d.get("type")), 1, Integer::sum));
        return counts;
    }

    // -------------------------------------------------------------------------------------------------- dataset

    /** The dataset as the dashboard shows it: a search grid row and a dialog per event. */
    public static Map<String, Object> dataset(String name)
    {
        List<Map<String, Object>> documents = Dataset.raw(name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("dataset", name);

        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("byType", countByType(documents));
        Map<String, Map<String, Integer>> byModule = new TreeMap<>();
        documents.stream().filter(d -> EVENT_TYPES.contains(String.valueOf(d.get("type")))).forEach(d ->
            byModule.computeIfAbsent(String.valueOf(d.get("moduleName")), m -> new TreeMap<>())
                .merge(String.valueOf(d.get("type")), 1, Integer::sum));
        totals.put("byModule", byModule);
        out.put("totals", totals);
        out.put("gridColumns", List.of("Entity Type", "Module Name", "Flow Name", "Component Name", "Event Id / Error URI", "Timestamp"));

        Map<String, Object> events = new LinkedHashMap<>();
        for (String type : EVENT_TYPES)
        {
            List<Map<String, Object>> ofType = new ArrayList<>();
            for (Map<String, Object> d : documents)
            {
                if (type.equals(d.get("type")))
                {
                    ofType.add(event(d, documents));
                }
            }
            if (!ofType.isEmpty())
            {
                events.put(type, ofType);
            }
        }
        out.put("events", events);
        return out;
    }

    private static Map<String, Object> event(Map<String, Object> d, List<Map<String, Object>> all)
    {
        String type = String.valueOf(d.get("type"));
        String event = text(d.get("event"));
        String errorUri = text(d.get("errorUri"));
        boolean withUri = type.equals("error") || type.equals("exclusion");
        String idCell = withUri ? event + " / " + errorUri : event;
        String time = tableTime(d.get("timestamp"));

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("Entity Type", type);
        row.put("Module Name", text(d.get("moduleName")));
        row.put("Flow Name", text(d.get("flowName")));
        // exclusions and replay events have no component: the grid says so
        row.put("Component Name", type.equals("wiretap") || type.equals("error") ? text(d.get("componentName")) : "not applicable");
        row.put("Event Id / Error URI", idCell);
        row.put("Timestamp", time);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("row", row);
        out.put("eventId", event);
        Map<String, Object> dialog = new LinkedHashMap<>();
        // a wiretap's event id cell is a link (to its event life), so its row is opened by its timestamp cell
        dialog.put("openRowBy", type.equals("wiretap") ? time : idCell);
        dialog.put("title", switch (type)
        {
            case "wiretap" -> "Wiretap " + event;
            case "error" -> "Error " + errorUri;
            case "exclusion" -> "Exclusion " + event;
            default -> "Replay " + event;
        });
        if (type.equals("wiretap"))
        {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("Module Name", row.get("Module Name"));
            fields.put("Flow Name", row.get("Flow Name"));
            fields.put("Component Name", row.get("Component Name"));
            fields.put("Date/Time", time);
            dialog.put("fields", fields);
            dialog.put("eventLifeIdLink", event);
        }
        if (type.equals("error"))
        {
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("Module Name", row.get("Module Name"));
            fields.put("Flow Name", row.get("Flow Name"));
            fields.put("Component Name", row.get("Component Name"));
            fields.put("Event Id", event);
            fields.put("Error URI", errorUri);
            fields.put("Error Action", text(d.get("errorAction")));
            fields.put("Exception Class", text(d.get("exceptionClass")));
            fields.put("Date/Time", time);
            dialog.put("fields", fields);
            dialog.put("errorDetail", text(d.get("errorDetail")));
            dialog.put("errorMessage", text(d.get("errorMessage")));
        }
        if (type.equals("exclusion"))
        {
            // the dialog also shows the details of the error the exclusion was made for
            all.stream().filter(e -> "error".equals(e.get("type")) && Objects.equals(e.get("errorUri"), d.get("errorUri"))
                    && Objects.equals(e.get("moduleName"), d.get("moduleName"))).findFirst()
                .ifPresentOrElse(e -> dialog.put("errorDetail", text(e.get("errorDetail"))),
                    () -> dialog.put("errorDetail", "(the dataset has no error with this error uri: the dialog has no error details)"));
        }
        String payload = text(d.get("payload"));
        dialog.put("payload", payload);
        dialog.put("xml", payload.trim().startsWith("<"));
        out.put("dialog", dialog);
        return out;
    }

    private static String text(Object value)
    {
        return value == null ? "" : String.valueOf(value);
    }

    /** A time as an expectation writes it for a grid: the dataset's token with {@code |table}. */
    static String tableTime(Object timestamp)
    {
        String value = text(timestamp).trim();
        if (value.startsWith("{{") && value.endsWith("}}"))
        {
            String token = value.substring(2, value.length() - 2).trim();
            return "{{" + (token.contains("|") ? token.substring(0, token.indexOf('|')) : token) + "|table}}";
        }
        return "(fixed time " + value + ": write it as the grid shows it, dd/MM/yyyy HH:mm:ss.SSS [zone - abbreviation])";
    }

    /** The expectation files whose {@code rows} are search grid rows of the dataset's events. */
    static final List<String> ROW_FILES = List.of("search/wiretap", "search/error", "search/exclusion", "search/replay",
        "search/combined", "search/event-life-id");

    /**
     * Rows of the search expectations that are not an event of the dataset the runs load, as problems. A row is
     * compared as it is written, tokens and all, with the rows {@link #dataset} gives.
     */
    @SuppressWarnings("unchecked")
    public static List<String> rowProblems(HarnessConfig config)
    {
        List<String> problems = new ArrayList<>();
        java.util.Set<Map<String, String>> known = new java.util.HashSet<>();
        Map<String, Object> described = dataset(config.seed().dataset());
        ((Map<String, List<Map<String, Object>>>) described.get("events")).values().forEach(events ->
            events.forEach(e -> known.add(strings((Map<String, Object>) e.get("row")))));
        for (String file : ROW_FILES)
        {
            if (!Expectations.exists(config, file))
            {
                continue;
            }
            for (Map<String, Object> scenario : Expectations.load(config, file))
            {
                Object rows = scenario.get("expect") instanceof Map<?, ?> expect ? expect.get("rows") : null;
                if (!(rows instanceof List<?> list))
                {
                    continue;
                }
                int n = 0;
                for (Object row : list)
                {
                    n++;
                    if (!(row instanceof Map<?, ?> map))
                    {
                        continue;
                    }
                    Map<String, String> written = strings((Map<String, Object>) map);
                    // a value written as a pattern (/regex/) cannot be compared
                    boolean pattern = written.values().stream().anyMatch(v -> v.length() > 1 && v.startsWith("/") && v.endsWith("/"));
                    if (!pattern && !known.contains(written))
                    {
                        problems.add("expectations/" + file + ".yaml, scenario '" + scenario.get("name") + "': row " + n
                            + " is not an event of dataset '" + config.seed().dataset() + "': " + written
                            + ". Copy rows from: describe dataset");
                    }
                }
            }
        }
        return problems;
    }

    private static Map<String, String> strings(Map<String, Object> map)
    {
        Map<String, String> out = new TreeMap<>();
        map.forEach((k, v) -> out.put(k, String.valueOf(v)));
        return out;
    }

    // ----------------------------------------------------------------------------------------------------- plan

    private static final Map<String, String> TYPE_WORDS = Map.of(PlanBundle.COMMAND, "command", PlanBundle.SCHEDULED, "scheduled",
        PlanBundle.FILE, "file", PlanBundle.GLOBAL, "global event");

    /** A job plan: its jobs, what each waits for, and how a run of it is started. */
    public static Map<String, Object> plan(String name)
    {
        PlanBundle bundle = PlanBundle.read(name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plan", name);
        out.put("bundle", JobPlans.FIXTURE_DIR + "/" + name + (Files.isDirectory(ConfigLoader.resolve(JobPlans.FIXTURE_DIR).resolve(name)) ? "/" : ".zip"));
        out.put("endsByItself", bundle.endsUponCompletion());
        out.put("parameters", bundle.parameters());
        out.put("agents", new ArrayList<>(bundle.agents()));
        out.put("childPlans", bundle.children());

        List<Map<String, Object>> jobs = new ArrayList<>();
        // as the steps a run scenario starts with
        List<Map<String, Object>> starts = new ArrayList<>();
        for (PlanBundle.JobRef ref : bundle.refs())
        {
            String waitsFor = bundle.dependencies().stream()
                .filter(d -> d.child().equals(ref.child()) && d.job().equals(ref.job().name())).map(PlanBundle.Dependency::waitsFor)
                .findFirst().orElse("");
            Map<String, Object> job = new LinkedHashMap<>();
            job.put("name", ref.job().name());
            job.put("childPlan", ref.child());
            job.put("type", TYPE_WORDS.getOrDefault(ref.job().type(), ref.job().type()));
            job.put("agent", ref.job().agent());
            job.put("waitsFor", waitsFor.isEmpty() ? "nothing" : waitsFor);
            jobs.add(job);
            if (ref.job().agentFired() && waitsFor.isEmpty())
            {
                starts.add(Map.of("fire", ref.job().name()));
            }
        }
        for (PlanBundle.Job job : bundle.jobs())
        {
            if (PlanBundle.GLOBAL.equals(job.type()))
            {
                Map<String, Object> event = new LinkedHashMap<>();
                event.put("name", job.name());
                event.put("type", "global event");
                jobs.add(event);
                starts.add(Map.of("globalEvent", job.name()));
            }
        }
        out.put("jobs", jobs);
        out.put("startARunWith", starts);

        // what links child plans together (terminal and start jobs), which are in the plan but are not jobs to run
        List<String> links = new ArrayList<>();
        for (PlanBundle.Dependency d : bundle.dependencies())
        {
            boolean isJob = bundle.jobs().stream().anyMatch(j -> j.name().equals(d.job()) && j.children().contains(d.child()));
            if (!isJob)
            {
                links.add(d.child() + "/" + d.job() + (d.waitsFor().isEmpty() ? "" : " waits for " + d.waitsFor()));
            }
        }
        out.put("otherLinks", links);

        List<String> ambiguous = bundle.jobs().stream().filter(j -> j.children().size() > 1).map(PlanBundle.Job::name).toList();
        if (!ambiguous.isEmpty())
        {
            out.put("writeWithTheChildPlan", ambiguous + "  # these are in several child plans: write CHILD-PLAN/name");
        }
        return out;
    }

    // ------------------------------------------------------------------------------------------------- personas

    /** Each persona's policies, and what their names say it may search. */
    public static Map<String, Object> personas()
    {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!Files.exists(ConfigLoader.resolve(Personas.FILE)))
        {
            out.put("personas", "there is no " + Personas.FILE);
            return out;
        }
        Map<String, Object> personas = new LinkedHashMap<>();
        Personas.load().personas().forEach((name, p) -> {
            Map<String, Object> persona = new LinkedHashMap<>();
            persona.put("description", p.description());
            persona.put("policies", p.policies());
            persona.put("modules", p.modules());
            persona.put("jobPlans", p.jobPlans());
            boolean all = p.policies().stream().anyMatch(x -> x.equalsIgnoreCase("ALL") || x.equalsIgnoreCase("all-write") || x.equalsIgnoreCase("all-read"));
            List<String> types = new ArrayList<>();
            for (String type : EVENT_TYPES)
            {
                if (all || p.policies().stream().anyMatch(x -> x.startsWith(type + "-") || x.startsWith(type + "_")))
                {
                    types.add(type);
                }
            }
            Map<String, Object> derived = new LinkedHashMap<>();
            derived.put("mayOpenSearch", all || p.policies().stream().anyMatch(x -> x.startsWith("search-")));
            derived.put("typesItsPoliciesName", types);
            derived.put("moduleScope", all || p.policies().stream().anyMatch(x -> x.contains("_all_modules")) ? "every module"
                : p.modules().isEmpty() ? "no module: it finds nothing" : "only " + p.modules());
            derived.put("mayActionExclusions", all || p.policies().stream().anyMatch(x -> x.startsWith("exclusion") && x.endsWith("-write")));
            derived.put("mayReplay", all || p.policies().stream().anyMatch(x -> x.startsWith("replay") && x.endsWith("-write")));
            persona.put("readFromThePolicyNames", derived);
            personas.put(name, persona);
        });
        out.put("personas", personas);
        return out;
    }

    // ------------------------------------------------------------------------------------------------ rendering

    public static String json(Object value)
    {
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(value);
    }

    /**
     * As YAML, so that a value can be copied into an expectations file as it is. A map of plain values is written on
     * one line ({@code { "Entity Type": "wiretap", ... }}), the way grid rows are written.
     */
    public static String yaml(Object value)
    {
        StringBuilder out = new StringBuilder();
        write(out, value, 0, false);
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static void write(StringBuilder out, Object value, int indent, boolean inList)
    {
        String pad = "  ".repeat(indent);
        if (value instanceof Map<?, ?> map)
        {
            if (map.isEmpty())
            {
                out.append(" {}\n");
                return;
            }
            if (inList && flat(map))
            {
                out.append(" ").append(flow((Map<String, Object>) map)).append("\n");
                return;
            }
            boolean first = true;
            if (!inList)
            {
                out.append(indent == 0 ? "" : "\n");
            }
            for (Map.Entry<String, Object> e : ((Map<String, Object>) map).entrySet())
            {
                out.append(inList && first ? " " : pad).append(key(e.getKey())).append(":");
                first = false;
                if (e.getValue() instanceof Map<?, ?> m && !m.isEmpty() && flat(m))
                {
                    out.append(" ").append(flow((Map<String, Object>) m)).append("\n");
                }
                else if (e.getValue() instanceof Map<?, ?> || e.getValue() instanceof List<?>)
                {
                    write(out, e.getValue(), indent + 1, false);
                }
                else
                {
                    out.append(" ").append(scalar(e.getValue())).append("\n");
                }
            }
        }
        else if (value instanceof List<?> list)
        {
            if (list.isEmpty())
            {
                out.append(" []\n");
                return;
            }
            out.append("\n");
            for (Object item : list)
            {
                out.append(pad).append("-");
                if (item instanceof Map<?, ?> || item instanceof List<?>)
                {
                    write(out, item, indent + 1, true);
                }
                else
                {
                    out.append(" ").append(scalar(item)).append("\n");
                }
            }
        }
        else
        {
            out.append(pad).append(scalar(value)).append("\n");
        }
    }

    private static boolean flat(Map<?, ?> map)
    {
        return map.values().stream().noneMatch(v -> v instanceof Map<?, ?> || v instanceof List<?>);
    }

    private static String flow(Map<String, Object> map)
    {
        List<String> parts = new ArrayList<>();
        map.forEach((k, v) -> parts.add(key(k) + ": " + scalar(v)));
        return "{ " + String.join(", ", parts) + " }";
    }

    private static String key(String key)
    {
        return key.matches("[A-Za-z_][A-Za-z0-9_-]*") ? key : JSON.writeValueAsString(key);
    }

    private static String scalar(Object value)
    {
        if (value == null)
        {
            return "null";
        }
        if (value instanceof Number || value instanceof Boolean)
        {
            return String.valueOf(value);
        }
        String text = String.valueOf(value);
        // a comment the description adds to a value is kept outside the quotes
        int comment = text.indexOf("  # ");
        if (comment > 0)
        {
            return scalar(text.substring(0, comment)) + text.substring(comment);
        }
        // quoted as JSON, which YAML reads the same way: nothing in a payload or a token can be misread
        return text.matches("[A-Za-z0-9_][A-Za-z0-9_ ./-]*") && !text.matches("(?i)true|false|null|yes|no|on|off|\\d.*")
            ? text : JSON.writeValueAsString(text);
    }
}
