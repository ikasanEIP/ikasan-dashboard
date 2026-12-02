package org.ikasan.testharness.cli;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.seed.Seeder;
import org.ikasan.testharness.support.Baseline;
import org.ikasan.testharness.support.Compose;
import org.ikasan.testharness.support.DashboardApi;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Command line tools, run from the test-harness directory with:
 * <pre>
 *   mvn -q exec:java -Dexec.args="audit"                   # what is out of date after a change: test docs, ids, skills (this repository only)
 *   mvn -q exec:java -Dexec.args="describe"                # what the project holds, and what has no expectations yet
 *   mvn -q exec:java -Dexec.args="describe plan <name>"    # a job plan's jobs and what each waits for (also: dataset, personas)
 *   mvn -q exec:java -Dexec.args="validate"                # check config, dataset, personas and expectations; starts nothing
 *   mvn -q exec:java -Dexec.args="seed"                    # stack up, baseline loaded, dashboard up
 *   mvn -q exec:java -Dexec.args="stack up"                # stack up without seeding
 *   mvn -q exec:java -Dexec.args="stack down"              # remove the stack and its volumes
 *   mvn -q exec:java -Dexec.args="capture my-dataset [type,type...]"
 * </pre>
 * The environment is chosen as for the tests: {@code -Dharness.env=compose-solr} or {@code HARNESS_ENV}.
 */
public final class HarnessCli
{
    /** Epoch-millis fields rewritten as time tokens by capture. */
    private static final Set<String> TIME_FIELDS = Set.of("timestamp", "modifiedTimestamp", "expiry",
        "harvestReceivedTimestamp", "startTime", "endTime", "createdDateTime", "updatedDateTime", "executionTimestamp");

    /** The dashboard creates these on start-up, so they are never part of a baseline. */
    private static final Set<String> NEVER_CAPTURED = Set.of(org.ikasan.testharness.seed.StoreGuard.MARKER, "securityUser", "securityRole", "securityPolicy",
        "securityPrincipal", "securityAuthenticationMethod");

    /** The commands: the first word of {@code -Dexec.args}. The project skills name them (SkillsTest checks they exist). */
    public static final List<String> COMMANDS = List.of("validate", "describe", "audit", "check", "seed", "stack", "capture", "export");

    private HarnessCli() {}

    public static void main(String[] args) throws IOException
    {
        String command = args.length == 0 ? "help" : args[0];
        if (command.equals("validate"))
        {
            validate();
            return;
        }
        if (command.equals("audit"))
        {
            Audit audit = new Audit(ConfigLoader.harnessRoot());
            if (!audit.applies())
            {
                System.out.println("[harness] audit reads the sources of the dashboard repository: run it in ikasaneip/test-harness");
                return;
            }
            System.out.print(Audit.report(audit.run()));
            return;
        }
        if (command.equals("describe"))
        {
            describe(Arrays.asList(args).subList(1, args.length));
            return;
        }
        if (command.equals("check"))
        {
            check(ConfigLoader.get());
            return;
        }
        if (command.equals("export"))
        {
            if (args.length < 3 || !args[1].equals("solr-configset"))
            {
                throw new IllegalArgumentException("usage: export solr-configset <directory>");
            }
            exportSolrConfigset(Path.of(args[2]).toAbsolutePath());
            return;
        }
        HarnessConfig config = ConfigLoader.get();
        switch (command)
        {
            case "seed" -> {
                Baseline.Result r = Baseline.establish(config);
                System.out.println("[harness] baseline ready at " + config.dashboard().url() + ", clock anchor "
                    + Instant.ofEpochMilli(r.clock().anchor()));
            }
            case "stack" -> stack(config, args.length > 1 ? args[1] : "");
            case "capture" -> {
                if (args.length < 2)
                {
                    throw new IllegalArgumentException("usage: capture <dataset> [type,type...]");
                }
                capture(config, args[1], args.length > 2 ? Arrays.asList(args[2].split(",")) : List.of());
            }
            default -> System.out.println("usage: audit | validate | describe [dataset [name] | plan <name> | personas] [--json] | check | seed | stack up|down | capture <dataset> [type,type...]"
                + " | export solr-configset <directory>");
        }
    }

    /**
     * Describe what the project holds, in the terms its expectations are written in (see {@link Describe}):
     * {@code describe}, {@code describe dataset [name]}, {@code describe plan <name>}, {@code describe personas};
     * add {@code --json} for JSON. YAML otherwise, so values can be copied into an expectations file.
     */
    static void describe(List<String> arguments)
    {
        List<String> args = new ArrayList<>(arguments);
        boolean json = args.remove("--json");
        HarnessConfig config = ConfigLoader.get();
        String what = args.isEmpty() ? "" : args.get(0);
        Map<String, Object> described = switch (what)
        {
            case "" -> Describe.inventory(config);
            case "dataset" -> Describe.dataset(args.size() > 1 ? args.get(1) : config.seed().dataset());
            case "plan" -> {
                if (args.size() < 2)
                {
                    throw new IllegalArgumentException("usage: describe plan <name>; the plans are "
                        + org.ikasan.testharness.scheduler.PlanBundle.plans());
                }
                yield Describe.plan(args.get(1));
            }
            case "personas" -> Describe.personas();
            default -> throw new IllegalArgumentException("usage: describe | describe dataset [name] | describe plan <name> | describe personas  [--json]");
        };
        System.out.println(json ? Describe.json(described) : Describe.yaml(described));
    }

    /**
     * Look at the datastore the configuration points at, and say whether a run could use it: that it answers, its
     * version, what is wrong with it, and whether the baseline would be allowed to wipe it. Changes nothing.
     */
    static void check(HarnessConfig config)
    {
        String name = org.ikasan.testharness.seed.StoreGuard.name(config);
        System.out.println("[harness] environment " + config.env() + ": " + config.backend() + " " + name
            + (config.storeInCompose() ? " (started by the harness in docker)" : ""));
        if (config.storeInCompose())
        {
            System.out.println("[harness] the harness starts this datastore itself, as a throwaway one: there is nothing to check before a run");
            return;
        }
        try
        {
            org.ikasan.testharness.seed.StoreGuard.refuseProduction(config);
        }
        catch (IllegalStateException e)
        {
            System.out.println("[harness] REFUSED  " + e.getMessage());
            throw e;
        }
        try (Seeder seeder = Seeder.create(config))
        {
            List<String> problems = seeder.problems();
            if (!problems.isEmpty())
            {
                problems.forEach(p -> System.out.println("[harness] PROBLEM  " + p));
                throw new IllegalStateException(problems.size() + " problem(s) with " + config.backend() + " " + name
                    + ":\n  " + String.join("\n  ", problems));
            }
            System.out.println("[harness] it answers: " + config.backend() + " " + seeder.serverVersion() + ", "
                + seeder.total() + " document(s)");
            org.ikasan.testharness.seed.StoreGuard.Verdict verdict = org.ikasan.testharness.seed.StoreGuard.check(config, seeder);
            if (!verdict.allowed())
            {
                System.out.println("[harness] REFUSED  a run would not wipe it: " + verdict.reason());
                throw new IllegalStateException("The harness will not wipe " + config.backend() + " " + name + ": " + verdict.reason());
            }
            System.out.println("[harness] a run would wipe it and load the baseline: " + verdict.reason()
                + (verdict.claim() ? " (the run will claim it)" : ""));
        }
    }

    /** Write the Ikasan Solr configset bundled with the harness, for creating the core the harness and dashboard use. */
    static void exportSolrConfigset(Path directory) throws IOException
    {
        Path source = ConfigLoader.resolveOrDefault(Compose.SOLR_CONF, "solr-conf");
        if (!Files.isDirectory(source))
        {
            throw new IllegalStateException("the Ikasan Solr configset is not bundled with this harness (" + source + ")");
        }
        Path conf = directory.resolve("conf");
        try (java.util.stream.Stream<Path> files = Files.walk(source))
        {
            for (Path file : (Iterable<Path>) files::iterator)
            {
                Path copy = conf.resolve(source.relativize(file).toString());
                if (Files.isDirectory(file))
                {
                    Files.createDirectories(copy);
                }
                else
                {
                    Files.createDirectories(copy.getParent());
                    Files.copy(file, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
        System.out.println("[harness] wrote the Ikasan configset to " + conf);
        System.out.println("[harness] create the core from it, e.g.: bin/solr create -c ikasan_harness -d " + directory);
    }

    /**
     * Read everything a run reads from the project (configuration, the dataset, personas, every expectations file)
     * without starting anything, and report each problem with its file. Fails when there is one.
     */
    static void validate()
    {
        List<String> problems = new ArrayList<>();
        System.out.println("[harness] project " + ConfigLoader.harnessRoot());
        HarnessConfig config;
        try
        {
            config = ConfigLoader.get();
            System.out.println("[harness] config        ok: environment " + config.env() + ", backend " + config.backend());
        }
        catch (RuntimeException e)
        {
            throw new IllegalStateException("configuration: " + message(e), e);
        }
        org.ikasan.testharness.seed.Clock clock = new org.ikasan.testharness.seed.Clock(System.currentTimeMillis());

        if (config.seed().enabled())
        {
            try
            {
                org.ikasan.testharness.seed.Dataset dataset = org.ikasan.testharness.seed.Dataset.load(config.seed().dataset(), clock);
                System.out.println("[harness] dataset       ok: '" + dataset.name() + "' " + dataset.countByType());
            }
            catch (RuntimeException e)
            {
                problems.add("dataset '" + config.seed().dataset() + "': " + message(e));
            }
        }

        if (Files.exists(ConfigLoader.resolve(org.ikasan.testharness.support.Personas.FILE)))
        {
            try
            {
                System.out.println("[harness] personas      ok: "
                    + org.ikasan.testharness.support.Personas.load().personas().keySet());
            }
            catch (RuntimeException e)
            {
                problems.add(org.ikasan.testharness.support.Personas.FILE + ": " + message(e));
            }
        }

        // every expectations file of the first directory (the others are layered over it by name)
        Path expectations = ConfigLoader.resolve(config.expectations().paths().getFirst());
        int files = 0;
        int scenarios = 0;
        if (Files.isDirectory(expectations))
        {
            List<Path> yaml;
            try (java.util.stream.Stream<Path> walk = Files.walk(expectations))
            {
                yaml = walk.filter(f -> f.toString().endsWith(".yaml"))
                    .filter(f -> !expectations.relativize(f).startsWith("env")).sorted().toList();
            }
            catch (IOException e)
            {
                throw new java.io.UncheckedIOException(e);
            }
            for (Path file : yaml)
            {
                String name = expectations.relativize(file).toString().replace('\\', '/').replaceFirst("\\.yaml$", "");
                try
                {
                    scenarios += (int) org.ikasan.testharness.support.Expectations.all(config, clock, name).count();
                    files++;
                }
                catch (RuntimeException e)
                {
                    problems.add(expectations.getFileName() + "/" + name + ".yaml: " + message(e));
                }
            }
        }
        System.out.println("[harness] expectations  " + files + " file(s), " + scenarios + " scenario(s) for " + config.backend());

        // search rows must be events of the dataset: a row that is not was made up, or the dataset has changed
        if (config.seed().enabled())
        {
            try
            {
                problems.addAll(Describe.rowProblems(config));
            }
            catch (RuntimeException e)
            {
                // the dataset or a file could not be read: reported above
            }
        }

        // job plans, and the runs written for them
        Map<String, org.ikasan.testharness.scheduler.PlanBundle> bundles = new LinkedHashMap<>();
        for (String plan : org.ikasan.testharness.scheduler.PlanBundle.plans())
        {
            try
            {
                org.ikasan.testharness.scheduler.PlanBundle bundle = org.ikasan.testharness.scheduler.PlanBundle.read(plan);
                if (bundle.jobs().isEmpty())
                {
                    problems.add("job plan " + plan + ": no jobs found (expected jobs/<type>/<job>.json in the bundle)");
                }
                bundles.put(plan, bundle);
            }
            catch (RuntimeException e)
            {
                problems.add("job plan " + plan + ": " + message(e));
            }
        }
        int runs = 0;
        for (String name : org.ikasan.testharness.support.Expectations.names(config, "scheduler/plan-runs"))
        {
            try
            {
                for (org.ikasan.testharness.support.Scenario scenario
                    : org.ikasan.testharness.support.Expectations.all(config, clock, name).toList())
                {
                    runs++;
                    String where = "expectations/" + name + ".yaml, scenario '" + scenario.name() + "': ";
                    String plan = org.ikasan.testharness.scheduler.PlanRun.planOf(scenario);
                    if (plan == null)
                    {
                        problems.add(where + "input.plan is missing");
                    }
                    else if (!bundles.containsKey(plan))
                    {
                        problems.add(where + "there is no job plan '" + plan + "' in "
                            + org.ikasan.testharness.scheduler.JobPlans.FIXTURE_DIR + " (it has " + bundles.keySet() + ")");
                    }
                    else
                    {
                        org.ikasan.testharness.scheduler.PlanRun.parse(scenario, bundles.get(plan)).problems()
                            .forEach(problem -> problems.add(where + problem));
                    }
                }
            }
            catch (RuntimeException e)
            {
                // the file itself is reported above, with the other expectation files
            }
        }
        if (!bundles.isEmpty() || runs > 0)
        {
            System.out.println("[harness] job plans     " + bundles.size() + " plan(s) " + bundles.keySet() + ", " + runs + " run scenario(s)");
        }

        Path jar = ConfigLoader.resolve(config.compose().enabled() ? config.compose().dashboardJar()
            : config.dashboardProcess().dashboardJar());
        if ((config.compose().enabled() || config.dashboardProcess().enabled()) && !Files.isRegularFile(jar))
        {
            System.out.println("[harness] dashboard jar not there yet: " + jar);
        }

        if (!problems.isEmpty())
        {
            problems.forEach(p -> System.out.println("[harness] PROBLEM  " + p));
            throw new IllegalStateException(problems.size() + " problem(s) in " + ConfigLoader.harnessRoot() + ":\n  "
                + String.join("\n  ", problems));
        }
        System.out.println("[harness] nothing wrong found");
    }

    /** The message of the cause that says most: a parser's line and column rather than its wrapper. */
    private static String message(Throwable e)
    {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t && (t.getMessage() == null || t instanceof java.io.UncheckedIOException))
        {
            t = t.getCause();
        }
        return t.getClass().getSimpleName() + ": " + String.valueOf(t.getMessage()).strip();
    }

    private static void stack(HarnessConfig config, String action)
    {
        Compose compose = new Compose(config);
        switch (action)
        {
            case "up" -> {
                if (config.storeInCompose())
                {
                    compose.upStore();
                }
                compose.restartDashboard();
                DashboardApi.waitForDashboard(config);
                System.out.println("[harness] dashboard up at " + config.dashboard().url() + " (" + config.backend() + ")");
            }
            case "down" -> compose.down();
            default -> throw new IllegalArgumentException("usage: stack up|down");
        }
    }

    /**
     * Write the current datastore contents as data/baseline/&lt;dataset&gt;/&lt;type&gt;.ndjson. Timestamps become
     * {@code {{now-…}}} tokens relative to now, so the captured data stays recent whenever it is replayed.
     */
    static void capture(HarnessConfig config, String dataset, List<String> types) throws IOException
    {
        List<Map<String, Object>> docs;
        try (Seeder seeder = Seeder.create(config))
        {
            docs = seeder.dump(types);
        }
        long anchor = System.currentTimeMillis();
        Map<String, List<Map<String, Object>>> byType = new TreeMap<>();
        for (Map<String, Object> d : docs)
        {
            String type = String.valueOf(d.get("type"));
            boolean wanted = types.contains(type) || (!NEVER_CAPTURED.contains(type) && !"dashboardPlatformSetup".equals(d.get("id")));
            if (wanted)
            {
                byType.computeIfAbsent(type, t -> new ArrayList<>()).add(tokenise(d, anchor));
            }
        }
        Path dir = ConfigLoader.resolve("data/baseline").resolve(dataset);
        Files.createDirectories(dir);
        JsonMapper json = JsonMapper.builder().build();
        StringBuilder manifest = new StringBuilder("  " + dataset + ":\n    documents:\n");
        for (Map.Entry<String, List<Map<String, Object>>> e : byType.entrySet())
        {
            e.getValue().sort((a, b) -> String.valueOf(a.get("id")).compareTo(String.valueOf(b.get("id"))));
            StringBuilder sb = new StringBuilder();
            for (Map<String, Object> d : e.getValue())
            {
                sb.append(json.writeValueAsString(d)).append('\n');
            }
            Path file = dir.resolve(e.getKey() + ".ndjson");
            Files.writeString(file, sb.toString());
            manifest.append("      - ").append(e.getKey()).append(".ndjson\n");
            System.out.println("[harness] " + e.getKey() + ": " + e.getValue().size() + " -> " + file);
        }
        System.out.println("\nAdd to data/baseline/manifest.yaml:\n\n" + manifest);
    }

    private static Map<String, Object> tokenise(Map<String, Object> doc, long anchor)
    {
        Map<String, Object> out = new LinkedHashMap<>();
        doc.forEach((k, v) -> out.put(k, TIME_FIELDS.contains(k) && v instanceof Number n && n.longValue() > 1_000_000_000_000L
            ? token(n.longValue() - anchor) : v));
        return out;
    }

    static String token(long diff)
    {
        if (diff == 0)
        {
            return "{{now}}";
        }
        long[] sizes = {86_400_000L, 3_600_000L, 60_000L, 1000L};
        String[] units = {"d", "h", "m", "s"};
        String sign = diff > 0 ? "+" : "-";
        long abs = Math.abs(diff);
        for (int i = 0; i < sizes.length; i++)
        {
            if (abs % sizes[i] == 0)
            {
                return "{{now" + sign + abs / sizes[i] + units[i] + "}}";
            }
        }
        return "{{now" + sign + Math.round(abs / 1000.0) + "s}}";
    }
}
