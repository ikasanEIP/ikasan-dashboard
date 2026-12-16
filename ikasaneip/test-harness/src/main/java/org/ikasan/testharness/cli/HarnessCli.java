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
    public static final List<String> COMMANDS = List.of("validate", "describe", "audit", "check", "seed", "stack", "capture", "export", "encrypt", "browser");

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
        if (command.equals("encrypt"))
        {
            encrypt(args.length > 1 ? args[1] : null);
            return;
        }
        if (command.equals("browser"))
        {
            Browser.run(ConfigLoader.get(), Arrays.asList(args).subList(1, args.length));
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
                + " | export solr-configset <directory> | encrypt [public-key.pem] | browser install|install-deps");
        }
    }

    /**
     * Print the {@code ENC(...)} value of a password, for a setting such as {@code ssh.password}: encrypted with the
     * public key (the argument, or {@code secrets.publicKeyLocation}), as Ikasan modules encrypt their properties. The
     * password is read from the console without being shown, or from the first line of the input: never from the
     * command line, where the shell's history would keep it.
     */
    static void encrypt(String publicKey)
    {
        String key = publicKey != null ? publicKey : ConfigLoader.get().secrets().publicKeyLocation();
        if (key == null || key.isBlank())
        {
            throw new IllegalArgumentException("usage: encrypt <public-key.pem>, or set secrets.publicKeyLocation");
        }
        String clear;
        java.io.Console console = System.console();
        if (console != null)
        {
            char[] typed = console.readPassword("[harness] the value to encrypt (not shown): ");
            clear = typed == null ? "" : new String(typed);
        }
        else
        {
            try
            {
                clear = new java.io.BufferedReader(new java.io.InputStreamReader(System.in, java.nio.charset.StandardCharsets.UTF_8)).readLine();
            }
            catch (IOException e)
            {
                throw new java.io.UncheckedIOException(e);
            }
        }
        if (clear == null || clear.isEmpty())
        {
            throw new IllegalArgumentException("nothing to encrypt was given");
        }
        System.out.println(org.ikasan.testharness.config.Encryption.encrypt(clear,
            org.ikasan.testharness.config.Encryption.path(key)));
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
     * Look at what the configuration points at, and say whether a run could use it. Changes nothing, restarts nothing.
     * The datastore: that it answers, its version, what is wrong with it, and whether the baseline would be allowed
     * to wipe it. An installed dashboard (one the harness does not start: remote-*, external): that it is up, that the
     * REST login works, that the restart commands a run needs are set, and which scheduler agents are registered.
     * Then the browser: that it is on this machine (downloaded if not, as a run would) and starts.
     */
    static void check(HarnessConfig config)
    {
        List<String> problems = new java.util.ArrayList<>();
        checkStore(config, problems);
        if (config.dashboardInstalled())
        {
            checkInstalledDashboard(config, problems);
        }
        Browser.check(config, problems);
        if (!problems.isEmpty())
        {
            throw new IllegalStateException(problems.size() + " problem(s):\n  " + String.join("\n  ", problems));
        }
        System.out.println("[harness] nothing wrong found");
    }

    private static void checkStore(HarnessConfig config, List<String> problems)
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
            List<String> storeProblems = seeder.problems();
            if (!storeProblems.isEmpty())
            {
                storeProblems.forEach(p -> System.out.println("[harness] PROBLEM  " + p));
                problems.addAll(storeProblems);
                return;
            }
            System.out.println("[harness] it answers: " + config.backend() + " " + seeder.serverVersion() + ", "
                + seeder.total() + " document(s)");
            if (!config.seed().enabled())
            {
                System.out.println("[harness] seeding is off (seed.enabled): a run uses it as it is, and wipes nothing");
                return;
            }
            org.ikasan.testharness.seed.StoreGuard.Verdict verdict = org.ikasan.testharness.seed.StoreGuard.check(config, seeder);
            if (!verdict.allowed())
            {
                System.out.println("[harness] REFUSED  a run would not wipe it: " + verdict.reason());
                problems.add("The harness will not wipe " + config.backend() + " " + name + ": " + verdict.reason());
                return;
            }
            System.out.println("[harness] a run would wipe it and load the baseline: " + verdict.reason()
                + (verdict.claim() ? " (the run will claim it)" : ""));
        }
    }

    private static void checkInstalledDashboard(HarnessConfig config, List<String> problems)
    {
        System.out.println("[harness] dashboard " + config.dashboard().url() + " (not started by the harness)");
        String health = DashboardApi.health(config);
        if (!DashboardApi.UP.equals(health))
        {
            System.out.println("[harness] PROBLEM  /actuator/health: " + health);
            problems.add("the dashboard at " + config.dashboard().url() + " is not up: " + health);
            return;
        }
        System.out.println("[harness] it is up (/actuator/health)");
        try
        {
            new DashboardApi(config).authenticate();
            System.out.println("[harness] the REST login works (dashboard.restUsername)");
        }
        catch (RuntimeException e)
        {
            System.out.println("[harness] PROBLEM  REST login as dashboard.restUsername: " + e.getMessage());
            problems.add("the REST login (dashboard.restUsername / restPassword) fails: " + e.getMessage());
            return;
        }
        HarnessConfig.Dashboard dashboard = config.dashboard();
        HarnessConfig.Scheduler scheduler = config.scheduler();
        boolean sshWorks = true;
        if (config.ssh().enabled())
        {
            String ssh = org.ikasan.testharness.support.RestartCommand.sshProblem(config);
            sshWorks = ssh.isEmpty();
            if (sshWorks)
            {
                System.out.println("[harness] ssh to " + config.ssh().destination() + " works ("
                    + (config.ssh().password() != null && !config.ssh().password().isEmpty() ? "password" : "key")
                    + ", host key known)");
            }
            else
            {
                System.out.println("[harness] PROBLEM  " + ssh);
                problems.add(ssh);
            }
        }
        if (sshWorks && dashboard.hasStatus())
        {
            // the dashboard is up now, so its process must show as running: a pattern that does not match is wrong
            checkStatus("dashboard", config, dashboard.statusCommand(), dashboard.runningPattern(), problems);
        }
        if (sshWorks && scheduler.real() && scheduler.agentHasStatus())
        {
            checkStatus("agent", config, scheduler.agentStatusCommand(), scheduler.agentRunningPattern(), problems);
        }
        if (config.seed().enabled())
        {
            String on = config.ssh().enabled() ? " on " + config.ssh().destination() : "";
            if (dashboard.stopsAndStarts())
            {
                System.out.println("[harness] after seeding a run stops the dashboard with '" + dashboard.stopCommand()
                    + "' and starts it with '" + dashboard.startCommand() + "'" + on + " (not run now)");
            }
            else if (!dashboard.restartCommand().isEmpty())
            {
                System.out.println("[harness] after seeding a run restarts it with " + dashboard.restartCommand()
                    + " (not run now)");
            }
            else
            {
                System.out.println("[harness] PROBLEM  no way to restart the dashboard is set");
                problems.add(org.ikasan.testharness.support.RestartCommand.missingDashboardCommand(config));
            }
        }
        if (!scheduler.real())
        {
            System.out.println("[harness] scheduler.agent is " + scheduler.agent() + ": no installed agent is used");
            return;
        }
        if (config.seed().enabled())
        {
            String on = config.ssh().enabled() ? " on " + config.ssh().destination() : "";
            System.out.println("[harness] after the dashboard, a run " + (scheduler.agentStopsAndStarts()
                ? "stops the agent with '" + scheduler.agentStopCommand() + "' and starts it with '"
                    + scheduler.agentStartCommand() + "'" + on + " (not run now)"
                : !scheduler.agentRestartCommand().isEmpty()
                    ? "restarts the agent with " + scheduler.agentRestartCommand() + " (not run now)"
                    : "waits for the agents to register again (no agent stop and start commands set)"));
        }
        java.util.Set<String> agents = org.ikasan.testharness.scheduler.PlanBundle.agentsNeeded(scheduler);
        org.ikasan.testharness.scheduler.SchedulerApi api = new org.ikasan.testharness.scheduler.SchedulerApi(new DashboardApi(config));
        for (String agent : agents)
        {
            String url = api.registeredUrl(agent);
            if (url == null)
            {
                System.out.println("[harness] PROBLEM  scheduler agent '" + agent + "' is not registered with the dashboard");
                problems.add("scheduler agent '" + agent + "' is not registered with the dashboard"
                    + (scheduler.keepPlanAgents() ? " (a job plan in data/jobplans names it)" : " (scheduler.agentName)"));
            }
            else
            {
                System.out.println("[harness] scheduler agent '" + agent + "' is registered at " + url);
            }
        }
    }

    /** Write the Ikasan Solr configset bundled with the harness, for creating the core the harness and dashboard use. */
    static void exportSolrConfigset(Path directory) throws IOException
    {
        Path source = ConfigLoader.bundled(Compose.SOLR_CONF);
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

        if (config.seed().enabled() && config.dashboardInstalled() && !config.dashboard().canRestart())
        {
            problems.add("environment '" + config.env() + "' seeds a dashboard the harness does not run, and no way to "
                + "restart it is set (dashboard.stopCommand and startCommand, or dashboard.restartCommand): a run would "
                + "stop before wiping anything");
        }
        if (blank(config.dashboard().stopCommand()) != blank(config.dashboard().startCommand()))
        {
            problems.add("dashboard.stopCommand and dashboard.startCommand go together: only one is set");
        }
        for (String pattern : List.of(String.valueOf(config.dashboard().runningPattern()),
            String.valueOf(config.scheduler().agentRunningPattern())))
        {
            try
            {
                java.util.regex.Pattern.compile(pattern);
            }
            catch (java.util.regex.PatternSyntaxException e)
            {
                problems.add("the running pattern '" + pattern + "' is not a regular expression: " + e.getDescription());
            }
        }
        if (blank(config.dashboard().statusCommand()) != blank(config.dashboard().runningPattern()))
        {
            problems.add("dashboard.statusCommand and dashboard.runningPattern go together: only one is set");
        }
        if (blank(config.scheduler().agentStatusCommand()) != blank(config.scheduler().agentRunningPattern()))
        {
            problems.add("scheduler.agentStatusCommand and scheduler.agentRunningPattern go together: only one is set");
        }
        if (blank(config.scheduler().agentStopCommand()) != blank(config.scheduler().agentStartCommand()))
        {
            problems.add("scheduler.agentStopCommand and scheduler.agentStartCommand go together: only one is set");
        }
        if (config.ssh().enabled() && config.ssh().identityFile() != null && !config.ssh().identityFile().isBlank())
        {
            Path key = org.ikasan.testharness.config.Encryption.path(config.ssh().identityFile());
            if (!Files.isRegularFile(key))
            {
                problems.add("ssh.identityFile " + key + " does not exist");
            }
        }
        if (config.scheduler().real() && config.scheduler().keepPlanAgents() && !bundles.isEmpty())
        {
            java.util.Set<String> agents = new java.util.TreeSet<>();
            bundles.values().forEach(b -> b.agents().forEach(a -> agents.add(config.scheduler().agent(a))));
            System.out.println("[harness] agents        the job plans run on " + agents + ": each must be registered with the dashboard");
        }

        if (!problems.isEmpty())
        {
            problems.forEach(p -> System.out.println("[harness] PROBLEM  " + p));
            throw new IllegalStateException(problems.size() + " problem(s) in " + ConfigLoader.harnessRoot() + ":\n  "
                + String.join("\n  ", problems));
        }
        System.out.println("[harness] nothing wrong found");
    }

    /** Run a status command (it changes nothing) and say whether its running pattern finds the process running. */
    private static void checkStatus(String what, HarnessConfig config, String command, String pattern, List<String> problems)
    {
        try
        {
            String output = org.ikasan.testharness.support.RestartCommand.status(config, command);
            String shown = output.strip().replaceAll("\\s*\\n\\s*", " | ");
            if (java.util.regex.Pattern.compile(pattern).matcher(output).find())
            {
                System.out.println("[harness] '" + command + "' shows the " + what + " running (" + shown + ")");
            }
            else
            {
                System.out.println("[harness] PROBLEM  '" + command + "' printed: " + shown);
                problems.add("the " + what + " is up, but its running pattern '" + pattern + "' is not found in what '"
                    + command + "' prints (" + shown + "): fix the pattern, or a run will think it never started");
            }
        }
        catch (RuntimeException e)
        {
            System.out.println("[harness] PROBLEM  '" + command + "': " + e.getMessage());
            problems.add("the " + what + "'s status command '" + command + "' failed: " + e.getMessage());
        }
    }

    private static boolean blank(String s)
    {
        return s == null || s.isBlank();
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
        if (!config.compose().enabled())
        {
            throw new IllegalStateException("environment '" + config.env() + "' uses no docker (compose.enabled is false): "
                + "there is no stack to start or stop. 'check' looks at the dashboard and datastore it uses.");
        }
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
