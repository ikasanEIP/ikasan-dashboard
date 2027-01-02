package org.ikasan.testharness.support;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Thin wrapper around {@code docker compose} for the harness stack (docker/compose.yml).
 * <p>
 * Profiles: {@code <backend>} starts the datastore, {@code <backend>-dashboard} starts the dashboard for that backend.
 * Only one backend runs at a time; both dashboards publish the same host port.
 */
public class Compose
{
    private static final Logger logger = LoggerFactory.getLogger(Compose.class);

    /** How long one docker compose command may take (datastore start with --wait included) before the run fails. */
    static final String TIMEOUT_PROPERTY = "harness.compose.timeoutMinutes";
    private static final Duration TIMEOUT = Duration.ofMinutes(Long.getLong(TIMEOUT_PROPERTY, 10));

    private final HarnessConfig config;

    public Compose(HarnessConfig config)
    {
        this.config = config;
    }

    private static String port(String url, String fallback)
    {
        int port = URI.create(url.replaceFirst("^mongodb(\\+srv)?:", "http:")).getPort();
        return port > 0 ? String.valueOf(port) : fallback;
    }

    private Map<String, String> environment()
    {
        String agentJar = config.scheduler().realAgentJar() == null ? ""
            : config.scheduler().realAgentJar().replaceFirst("^~", java.util.regex.Matcher.quoteReplacement(System.getProperty("user.home")));
        Map<String, String> env = new java.util.HashMap<>(Map.of(
            "HARNESS_AGENT_JAR", agentJar.isEmpty() ? "" : ConfigLoader.resolve(agentJar).toString(),
            "HARNESS_DASHBOARD_PORT", port(config.dashboard().url(), "9190"),
            "HARNESS_DASHBOARD_JAR", ConfigLoader.resolve(config.compose().dashboardJar()).toString(),
            "HARNESS_MONGO_PORT", port(config.mongo().uri(), "27117"),
            "HARNESS_MONGO_ATLASSEARCH", String.valueOf(config.mongo().atlasSearch()),
            "HARNESS_SOLR_PORT", port(config.solr().url(), "8993"),
            // the datastore definitions: this repository's, else the copies bundled in the harness jar
            "HARNESS_MONGO_INDEXES", ConfigLoader.bundledPath(MONGO_INDEXES).toString(),
            "HARNESS_SOLR_CONF", ConfigLoader.bundledPath(SOLR_CONF).toString()));
        env.put("HARNESS_DASHBOARD_IMAGES", DesignerImages.directory().toString());
        // for the paths of a project's docker/compose.agent.yml: compose resolves relative ones against the stack's file
        env.put("HARNESS_ROOT", ConfigLoader.harnessRoot().toString());
        // what the dashboard container connects to: the datastore container, unless the datastore is somebody's own
        env.put("HARNESS_MONGO_DATABASE", config.mongo().database());
        env.put("HARNESS_SOLR_USERNAME", config.solr().username());
        env.put("HARNESS_SOLR_PASSWORD", config.solr().password());
        if (!config.storeInCompose())
        {
            env.put("HARNESS_DASHBOARD_MONGODB_URI", forContainer(config.mongo().uri()));
            env.put("HARNESS_DASHBOARD_SOLR_URL", forContainer(config.solr().url()));
        }
        // compose.images: other images than the compose file's, e.g. from a private registry (HARNESS_IMAGE_<NAME>)
        if (config.compose().images() != null)
        {
            config.compose().images().forEach((name, image) ->
                env.put("HARNESS_IMAGE_" + name.replaceAll("([a-z])([A-Z])", "$1_$2").toUpperCase(java.util.Locale.ROOT), image));
        }
        return env;
    }

    /**
     * A datastore address as a container must write it: this machine is not {@code localhost} in there, but
     * {@code host.docker.internal} (the compose file maps that name on Linux too).
     */
    public static String forContainer(String url)
    {
        return url.replaceAll("(://(?:[^/@]*@)?)(?:localhost|127\\.0\\.0\\.1)(?=[:/?,]|$)", "$1host.docker.internal");
    }

    /** Optional, in the project: a compose file merged over the stack's, for the {@code scheduler-agent} service. */
    public static final String AGENT_OVERRIDE = "docker/compose.agent.yml";

    /**
     * The Mongo index definitions and the Solr configset, as the harness bundles them (harness-defaults/): the
     * indexes from the ikasan-mongo jar, the configset a copy in its sources. Nothing reaches into the rest of the
     * dashboard's repository, so the harness builds and runs in its own folder.
     */
    public static final String MONGO_INDEXES = "mongo-indexes";
    public static final String SOLR_CONF = "solr-conf";

    private String run(List<String> args, boolean quiet)
    {
        List<String> cmd = new ArrayList<>(List.of("docker", "compose",
            "-f", ConfigLoader.resolveOrDefault(config.compose().file()).toString(), "-p", config.compose().project()));
        // a project's own additions to the real scheduler agent's container (its scripts, as volumes; environment)
        java.nio.file.Path agentOverride = ConfigLoader.resolve(AGENT_OVERRIDE);
        if (java.nio.file.Files.isRegularFile(agentOverride))
        {
            cmd.addAll(List.of("-f", agentOverride.toString()));
        }
        cmd.addAll(args);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.environment().putAll(environment());
        try
        {
            Process p = pb.start();
            CompletableFuture<String> out = CompletableFuture.supplyAsync(() -> read(p.getInputStream()));
            CompletableFuture<String> err = CompletableFuture.supplyAsync(() -> read(p.getErrorStream()));
            // docker compose can wait forever, e.g. on a container Docker creates but never starts: fail instead
            if (!p.waitFor(TIMEOUT.toSeconds(), TimeUnit.SECONDS))
            {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                throw new IllegalStateException(String.join(" ", cmd) + " did not finish within " + TIMEOUT.toMinutes()
                    + " minutes (-D" + TIMEOUT_PROPERTY + "). Docker may be stuck: check `docker ps -a` for a container"
                    + " left in \"Created\", remove it, or restart Docker Desktop.");
            }
            int code = p.exitValue();
            if (!quiet && !err.join().isBlank())
            {
                logger.info("{}", err.join().strip());
            }
            if (code != 0)
            {
                throw new IllegalStateException(String.join(" ", cmd) + " exited " + code + "\n" + err.join() + "\n" + out.join());
            }
            return out.join();
        }
        catch (IOException e)
        {
            throw new IllegalStateException("Cannot run " + String.join(" ", cmd) + " - is docker installed?", e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static String read(java.io.InputStream in)
    {
        try (in)
        {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        catch (IOException e)
        {
            return "";
        }
    }

    private static List<String> profiles(String... names)
    {
        List<String> out = new ArrayList<>();
        for (String n : names)
        {
            out.add("--profile");
            out.add(n);
        }
        return out;
    }

    private static List<String> concat(List<String> a, String... b)
    {
        List<String> out = new ArrayList<>(a);
        out.addAll(List.of(b));
        return out;
    }

    /**
     * Start (or keep running) the datastore and wait until healthy. Services of the other backend are removed
     * first, because both dashboards share a host port.
     */
    public void upStore()
    {
        ConfigLoader.bundled(config.backend() == HarnessConfig.Backend.mongo ? MONGO_INDEXES : SOLR_CONF);
        String b = config.backend().name();
        String other = config.backend().other().name();
        run(concat(profiles(other, other + "-dashboard"), "rm", "-sf", other, "dashboard-" + other), true);
        try
        {
            run(concat(profiles(b), "up", "-d", "--quiet-pull", "--wait", b), false);
        }
        catch (IllegalStateException failed)
        {
            if (failed.getMessage().contains("did not finish within"))
            {
                // docker itself is stuck: a second attempt would only wait as long again
                throw failed;
            }
            // A datastore container recreated over its old volume may not start: compose recreates it when the stack
            // changed (another harness version, or another project using the bundled stack), and Atlas Local refuses
            // the data of the container it replaced. The data is wiped by the baseline anyway: start it afresh, once.
            logger.warn("the {} container did not start; removing it with its data and starting it again: {}", b,
                failed.getMessage().lines().reduce((first, last) -> last).orElse(""));
            run(concat(profiles(b, b + "-dashboard"), "rm", "-sfv", b, "dashboard-" + b), true);
            run(concat(profiles(b), "up", "-d", "--quiet-pull", "--wait", b), false);
        }
    }

    /** Remove the other backend's dashboard (both publish the same host port), when the datastore is not in docker. */
    public void removeOtherDashboard()
    {
        String other = config.backend().other().name();
        run(concat(profiles(other, other + "-dashboard"), "rm", "-sf", "dashboard-" + other), true);
    }

    /** Docker would mount a jar that is not there as an empty folder, and the dashboard would fail obscurely. */
    private void requireDashboardJar()
    {
        java.nio.file.Path jar = ConfigLoader.resolve(config.compose().dashboardJar());
        if (!java.nio.file.Files.isRegularFile(jar))
        {
            throw new IllegalStateException("dashboard jar " + jar + " not found: the build copies org.ikasan:ikasan-dashboard "
                + "there from the Maven repository (mvn install -DskipTests, or mvn verify), or set compose.dashboardJar");
        }
    }

    /** (Re)start the dashboard so it boots against the freshly seeded store. */
    public void restartDashboard()
    {
        requireDashboardJar();
        String b = config.backend().name();
        String svc = "dashboard-" + b;
        run(concat(profiles(b, b + "-dashboard"), "rm", "-sf", svc), true);
        DesignerImages.reset();
        run(concat(profiles(b, b + "-dashboard"), "up", "-d", "--quiet-pull", "--no-deps", svc), false);
    }

    /**
     * (Re)start the real scheduler agent and wait until it is healthy. Restarted every run, after the dashboard, so
     * it starts empty and registers with the freshly seeded dashboard.
     */
    public void upAgent()
    {
        String b = config.backend().name();
        List<String> withAgent = profiles(b, b + "-dashboard", "agent");
        run(concat(withAgent, "rm", "-sf", "scheduler-agent"), true);
        run(concat(withAgent, "up", "-d", "--quiet-pull", "--no-deps", "--wait", "scheduler-agent"), false);
    }

    /**
     * Remove the real scheduler agent container, if one is left from an earlier run. Without this a fake agent run
     * is hijacked: the real agent keeps re-registering itself under the same name, with its own url.
     */
    public void removeAgent()
    {
        String b = config.backend().name();
        run(concat(profiles(b, b + "-dashboard", "agent"), "rm", "-sf", "scheduler-agent"), true);
    }

    /** Stop and remove the whole stack including volumes. */
    public void down()
    {
        run(concat(profiles("mongo", "solr", "mongo-dashboard", "solr-dashboard", "agent"), "down", "-v"), false);
    }

    public String exec(String service, List<String> command)
    {
        List<String> args = new ArrayList<>(profiles(config.backend().name()));
        args.addAll(List.of("exec", "-T", service));
        args.addAll(command);
        return run(args, false);
    }

    public String logs(String service, int tail)
    {
        String b = config.backend().name();
        return run(concat(profiles(b, b + "-dashboard", "agent"), "logs", "--no-color", "--tail", String.valueOf(tail), service), true);
    }

    /**
     * A thread dump of a running service's JVM: every thread, without the compose log prefix; empty when none was
     * found. The service's Java must run under an init process (compose {@code init: true}), which passes the QUIT
     * signal on: the JVM then prints a thread dump into its log and carries on.
     */
    public String threadDump(String service)
    {
        String b = config.backend().name();
        run(concat(profiles(b, b + "-dashboard", "agent"), "kill", "-s", "QUIT", service), true);
        try
        {
            Thread.sleep(2000);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
        return threadDumpOf(logs(service, 20_000));
    }

    /** The last thread dump in a log, without the compose log prefix; empty when there is none (package-private for a test). */
    static String threadDumpOf(String log)
    {
        int start = log.lastIndexOf("Full thread dump");
        if (start < 0)
        {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (String line : log.substring(start).split("\n"))
        {
            // compose prefixes each line with "<container> | "
            String text = line.replaceFirst("^\\S+\\s+\\|\\s?", "");
            if (text.startsWith("JNI global refs"))
            {
                break;
            }
            out.append(text).append('\n');
        }
        return out.toString();
    }

    /**
     * The thread blocks of a thread dump with a frame in one of the packages, e.g. "org.ikasan": threads only in other
     * code (idle pools, Tomcat, Mongo) are left out. Says so when there is no dump or no such thread.
     */
    public static String threadsIn(String dump, String... packages)
    {
        if (dump.isBlank())
        {
            return "(no thread dump in the log)";
        }
        StringBuilder out = new StringBuilder();
        StringBuilder block = new StringBuilder();
        for (String text : (dump + "\n\n").split("\n", -1))
        {
            if (text.isBlank() || text.startsWith("\""))
            {
                String b = block.toString();
                if (java.util.Arrays.stream(packages).anyMatch(b::contains))
                {
                    out.append(b).append('\n');
                }
                block.setLength(0);
                if (text.isBlank())
                {
                    continue;
                }
            }
            block.append(text).append('\n');
        }
        return out.length() == 0 ? "(no thread in " + String.join(", ", packages) + " code)" : out.toString().stripTrailing();
    }
}
