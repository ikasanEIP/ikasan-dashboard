package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.config.ConfigLoader;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * What a job plan bundle says about its jobs: read from {@code data/jobplans/<PLAN>/} (unpacked) or
 * {@code data/jobplans/<PLAN>.zip} (as a dashboard exports it). Scenarios name a job by its name only; the bundle
 * supplies its agent, its type and the child plans it belongs to.
 *
 * @param plan               the plan's name
 * @param jobs               every job of the bundle
 * @param children           the plan's child plans, outermost first, as {@code PARENT/CHILD} paths below the plan
 * @param dependencies       what each job of each child plan waits for
 * @param parameters         the plan's parameters, with their default values
 * @param endsUponCompletion whether an instance ends by itself once its jobs are complete
 */
public record PlanBundle(String plan, List<Job> jobs, List<String> children, List<Dependency> dependencies,
                         Map<String, String> parameters, boolean endsUponCompletion)
{
    /**
     * What a job waits for before it runs.
     *
     * @param child    the child plan the job is in
     * @param job      the job's name
     * @param waitsFor the condition, e.g. {@code AND(a, b)} or {@code OR(b, c)}; empty for a job that waits for
     *                 nothing in the plan (it starts the chain: a scheduled, file or event job)
     * @param inputs   the names of the jobs in the condition
     */
    public record Dependency(String child, String job, String waitsFor, List<String> inputs) {}

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** The job types, by the bundle directory a job is in. */
    public static final String COMMAND = "internal";
    public static final String SCHEDULED = "quartz";
    public static final String FILE = "file";
    public static final String GLOBAL = "global";

    /**
     * @param name     the job's name
     * @param agent    the agent that runs it
     * @param type     the bundle directory it is in: internal (a command job), quartz (scheduled), file, global
     * @param children the child plans it belongs to
     */
    public record Job(String name, String agent, String type, List<String> children)
    {
        /** How the context machine identifies the job: agentName-jobName. */
        public String identifier()
        {
            return agent + "-" + name;
        }

        /** Fired by the agent itself, not sent to it by the dashboard. */
        public boolean agentFired()
        {
            return SCHEDULED.equals(type) || FILE.equals(type);
        }
    }

    /** A job in one of its child plans: what a scenario's {@code jobName} or {@code CHILD/jobName} refers to. */
    public record JobRef(Job job, String child)
    {
        @Override
        public String toString()
        {
            return child + "/" + job.name();
        }
    }

    /** The plans of data/jobplans: each folder, and each zip. */
    public static List<String> plans()
    {
        Path dir = ConfigLoader.resolve(JobPlans.FIXTURE_DIR);
        if (!Files.isDirectory(dir))
        {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir))
        {
            Set<String> names = new TreeSet<>();
            files.forEach(f -> {
                String name = f.getFileName().toString();
                if (Files.isDirectory(f) && Files.isDirectory(f.resolve("context")))
                {
                    names.add(name);
                }
                else if (name.endsWith(".zip"))
                {
                    names.add(name.substring(0, name.length() - ".zip".length()));
                }
            });
            return List.copyOf(names);
        }
        catch (IOException e)
        {
            throw new UncheckedIOException(e);
        }
    }

    public static boolean exists(String plan)
    {
        Path dir = ConfigLoader.resolve(JobPlans.FIXTURE_DIR);
        return Files.isDirectory(dir.resolve(plan)) || Files.isRegularFile(dir.resolve(plan + ".zip"));
    }

    /** Read the plan's bundle, whichever form it is in. */
    public static PlanBundle read(String plan)
    {
        return of(plan, files(plan));
    }

    /** The bundle's files by their path in it ({@code context/<plan>.json}, {@code jobs/<type>/<job>.json}, ...). */
    public static Map<String, byte[]> files(String plan)
    {
        Path dir = ConfigLoader.resolve(JobPlans.FIXTURE_DIR);
        try
        {
            if (Files.isDirectory(dir.resolve(plan)))
            {
                return folderFiles(dir.resolve(plan));
            }
            if (Files.isRegularFile(dir.resolve(plan + ".zip")))
            {
                return zipFiles(dir.resolve(plan + ".zip"));
            }
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot read the job plan bundle of " + plan, e);
        }
        throw new IllegalArgumentException("No job plan bundle " + dir.resolve(plan) + " or " + dir.resolve(plan + ".zip"));
    }

    private static Map<String, byte[]> folderFiles(Path folder) throws IOException
    {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (Stream<Path> walk = Files.walk(folder))
        {
            for (Path file : (Iterable<Path>) walk.filter(Files::isRegularFile).sorted()::iterator)
            {
                files.put(folder.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return files;
    }

    static PlanBundle ofFolder(String plan, Path folder) throws IOException
    {
        return of(plan, folderFiles(folder));
    }

    static PlanBundle ofZip(String plan, Path zip) throws IOException
    {
        return of(plan, zipFiles(zip));
    }

    private static Map<String, byte[]> zipFiles(Path zip) throws IOException
    {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (InputStream in = Files.newInputStream(zip); ZipInputStream entries = new ZipInputStream(in))
        {
            for (ZipEntry e; (e = entries.getNextEntry()) != null; )
            {
                if (!e.isDirectory())
                {
                    // an export's entries are under the plan's own directory
                    String name = e.getName().replace('\\', '/');
                    files.put(name.substring(name.indexOf('/') + 1), entries.readAllBytes());
                }
            }
        }
        return files;
    }

    /** @param files the bundle's files by their path in it: {@code jobs/<type>/<job>.json}, ... */
    private static PlanBundle of(String plan, Map<String, byte[]> files)
    {
        List<Job> jobs = new ArrayList<>();
        files.forEach((path, content) -> {
            String[] parts = path.split("/");
            if (parts.length == 3 && parts[0].equals("jobs") && path.endsWith(".json"))
            {
                JsonNode job = JSON.readTree(content);
                List<String> children = new ArrayList<>();
                job.path("childContextNames").forEach(c -> children.add(c.asString()));
                jobs.add(new Job(job.path("jobName").asString(), job.path("agentName").asString(), parts[1], List.copyOf(children)));
            }
        });
        List<String> children = new ArrayList<>();
        List<Dependency> dependencies = new ArrayList<>();
        Map<String, String> parameters = new LinkedHashMap<>();
        boolean ends = false;
        for (Map.Entry<String, byte[]> file : files.entrySet())
        {
            if (file.getKey().startsWith("context/") && file.getKey().endsWith(".json"))
            {
                JsonNode context = JSON.readTree(file.getValue());
                ends = context.path("endJobPlanUponCompletion").asBoolean(false);
                context.path("contextParameters").forEach(p ->
                    parameters.put(p.path("name").asString(), p.path("defaultValue").asString("")));
                context.path("contexts").forEach(child -> readChild(child, "", children, dependencies));
            }
        }
        return new PlanBundle(plan, List.copyOf(jobs), List.copyOf(children), List.copyOf(dependencies), parameters, ends);
    }

    /** A child plan of the context JSON: its place in the tree, and its jobs' dependencies. */
    private static void readChild(JsonNode child, String parent, List<String> children, List<Dependency> dependencies)
    {
        String name = child.path("name").asString();
        children.add(parent + name);
        // the plan refers to jobs by identifier (agentName-jobName): scenarios and people use their names
        Map<String, String> names = new LinkedHashMap<>();
        child.path("scheduledJobs").forEach(j -> names.put(j.path("identifier").asString(), j.path("jobName").asString()));
        child.path("jobDependencies").forEach(d -> {
            List<String> inputs = new ArrayList<>();
            String condition = d.has("logicalGrouping") ? condition(d.path("logicalGrouping"), names, inputs) : "";
            String identifier = d.path("jobIdentifier").asString();
            dependencies.add(new Dependency(name, names.getOrDefault(identifier, identifier), condition, List.copyOf(inputs)));
        });
        child.path("contexts").forEach(c -> readChild(c, parent + name + "/", children, dependencies));
    }

    /** A logical grouping as text: {@code AND(a, b)}, {@code OR(a, AND(b, c))}, {@code NOT(a)}. */
    private static String condition(JsonNode grouping, Map<String, String> names, List<String> inputs)
    {
        List<String> parts = new ArrayList<>();
        for (String operator : List.of("and", "or", "not"))
        {
            JsonNode operands = grouping.path(operator);
            if (!operands.isArray() || operands.isEmpty())
            {
                continue;
            }
            List<String> terms = new ArrayList<>();
            for (JsonNode operand : operands)
            {
                if (operand.has("logicalGrouping") && !operand.path("logicalGrouping").isNull())
                {
                    terms.add(condition(operand.path("logicalGrouping"), names, inputs));
                }
                else
                {
                    String identifier = operand.path("identifier").asString();
                    String name = names.getOrDefault(identifier, identifier);
                    inputs.add(name);
                    terms.add(name);
                }
            }
            // a single condition under 'and' is just that condition
            parts.add(terms.size() == 1 && !operator.equals("not") ? terms.getFirst()
                : operator.toUpperCase(java.util.Locale.ROOT) + "(" + String.join(", ", terms) + ")");
        }
        JsonNode nested = grouping.path("logicalGrouping");
        if (nested.isObject())
        {
            parts.add(condition(nested, names, inputs));
        }
        return parts.size() == 1 ? parts.getFirst() : parts.isEmpty() ? "" : "AND(" + String.join(", ", parts) + ")";
    }

    /** The bundle as it is once every job runs on one agent (a real agent run: {@link JobPlans#zip(String, String)}). */
    public PlanBundle onAgent(String agent)
    {
        return onAgents(a -> agent);
    }

    /** The bundle as it is once each job's agent is changed as {@code agentOf} says ({@link JobPlans#zip(String, java.util.function.UnaryOperator)}). */
    public PlanBundle onAgents(java.util.function.UnaryOperator<String> agentOf)
    {
        return new PlanBundle(plan, jobs.stream()
            .map(j -> GLOBAL.equals(j.type()) ? j : new Job(j.name(), agentOf.apply(j.agent()), j.type(), j.children())).toList(),
            children, dependencies, parameters, endsUponCompletion);
    }

    /** The bundle as this run uploads it, each agent named as it runs here ({@link org.ikasan.testharness.config.HarnessConfig.Scheduler#agent(String)}). */
    public PlanBundle asUploaded(org.ikasan.testharness.config.HarnessConfig.Scheduler scheduler)
    {
        return onAgents(scheduler::agent);
    }

    /** The agents the plan's jobs run on (not the global event jobs' placeholder agent). */
    /**
     * The agents a real-agent run needs registered with the dashboard: with {@code scheduler.planAgents: keep}, every
     * agent the plans of data/jobplans name, as each runs here ({@code scheduler.agents}), or {@code agentName} when
     * there are no plans; otherwise {@code agentName}, which every plan is moved onto.
     */
    public static Set<String> agentsNeeded(org.ikasan.testharness.config.HarnessConfig.Scheduler scheduler)
    {
        Set<String> agents = new TreeSet<>();
        if (scheduler.keepPlanAgents())
        {
            plans().forEach(plan -> read(plan).agents().forEach(a -> agents.add(scheduler.agent(a))));
        }
        if (agents.isEmpty())
        {
            agents.add(scheduler.agentName());
        }
        return agents;
    }

    public Set<String> agents()
    {
        Set<String> agents = new TreeSet<>();
        jobs.stream().filter(j -> !GLOBAL.equals(j.type())).forEach(j -> agents.add(j.agent()));
        return agents;
    }

    /** The plan's jobs of one agent that the dashboard provisions to it. */
    public List<String> jobNames(String agent)
    {
        return jobs.stream().filter(j -> j.agent().equals(agent)).map(Job::name).sorted().toList();
    }

    /**
     * The job a scenario names: {@code jobName}, or {@code CHILD-PLAN/jobName} when it is in several child plans or
     * several jobs share the name.
     *
     * @throws IllegalArgumentException when there is no such job, or the name does not say which
     */
    public JobRef job(String ref)
    {
        int slash = ref.lastIndexOf('/');
        String child = slash < 0 ? null : ref.substring(0, slash);
        String name = ref.substring(slash + 1);
        List<JobRef> found = new ArrayList<>();
        for (Job job : jobs)
        {
            if (job.name().equals(name))
            {
                job.children().stream().filter(c -> child == null || c.equals(child)).forEach(c -> found.add(new JobRef(job, c)));
            }
        }
        if (found.isEmpty())
        {
            throw new IllegalArgumentException("plan " + plan + " has no job '" + ref + "' (its jobs: "
                + jobs.stream().flatMap(j -> j.children().stream().map(c -> c + "/" + j.name())).sorted().toList() + ")");
        }
        if (found.size() > 1)
        {
            throw new IllegalArgumentException("'" + ref + "' is more than one job of plan " + plan + ": write it as one of " + found);
        }
        return found.getFirst();
    }

    /** Every job in each of its child plans. */
    public List<JobRef> refs()
    {
        List<JobRef> refs = new ArrayList<>();
        jobs.forEach(j -> j.children().forEach(c -> refs.add(new JobRef(j, c))));
        return refs;
    }
}
