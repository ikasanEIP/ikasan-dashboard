package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.config.ConfigLoader;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Job plan fixtures: data/jobplans/&lt;PLAN&gt;/ holds a plan in the dashboard's export layout
 * ({@code context/<plan>.json}, {@code jobs/{internal,quartz,file,global}/*.json}).
 * {@link #zip(String)} packs one into the zip the dashboard's "Upload Job Plan" expects
 * ({@code org.ikasan.job.orchestration.util.ContextImportZipUtils}: the plan's root directory must be the first entry).
 */
public final class JobPlans
{
    public static final String FIXTURE_DIR = "data/jobplans";

    private JobPlans() {}

    public static Path fixture(String plan)
    {
        Path dir = ConfigLoader.resolve(FIXTURE_DIR).resolve(plan);
        if (!Files.isDirectory(dir))
        {
            throw new IllegalArgumentException("No job plan fixture " + dir);
        }
        return dir;
    }

    /**
     * The plan's bundle as the zip the upload dialog takes: {@code data/jobplans/<plan>.zip} as it is (an export of
     * a dashboard), or the folder {@code data/jobplans/<plan>} zipped into target/jobplans.
     */
    public static Path zip(String plan)
    {
        Path exported = ConfigLoader.resolve(FIXTURE_DIR).resolve(plan + ".zip");
        if (!Files.isDirectory(ConfigLoader.resolve(FIXTURE_DIR).resolve(plan)) && Files.isRegularFile(exported))
        {
            return exported;
        }
        Path source = fixture(plan);
        Path zip = ConfigLoader.resolve("target/jobplans").resolve(plan + ".zip");
        try
        {
            Files.createDirectories(zip.getParent());
            List<Path> entries;
            try (Stream<Path> walk = Files.walk(source))
            {
                // directories before their files, so the plan's root directory is the first entry
                entries = walk.sorted().toList();
            }
            try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(out))
            {
                for (Path p : entries)
                {
                    String name = plan + "/" + source.relativize(p).toString().replace('\\', '/');
                    if (Files.isDirectory(p))
                    {
                        zos.putNextEntry(new ZipEntry(name.endsWith("/") ? name : name + "/"));
                    }
                    else
                    {
                        zos.putNextEntry(new ZipEntry(name));
                        Files.copy(p, zos);
                    }
                    zos.closeEntry();
                }
            }
            return zip;
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot zip job plan fixture " + plan, e);
        }
    }

    /**
     * The plan's bundle with every job moved to one agent: for a run on a real agent, of which the stack has one,
     * whatever agents the plan names. A bundle that is already on that agent is used as it is.
     */
    public static Path zip(String plan, String agent)
    {
        PlanBundle bundle = PlanBundle.read(plan);
        if (agent == null || bundle.agents().stream().allMatch(agent::equals))
        {
            return zip(plan);
        }
        Path zip = ConfigLoader.resolve("target/jobplans").resolve(plan + "-on-" + agent + ".zip");
        try
        {
            Files.createDirectories(zip.getParent());
            java.util.Map<String, byte[]> files = PlanBundle.files(plan);
            java.util.Set<String> written = new java.util.HashSet<>();
            try (OutputStream out = Files.newOutputStream(zip); ZipOutputStream zos = new ZipOutputStream(out))
            {
                // the plan's root directory must be the first entry, and directories come before their files
                zos.putNextEntry(new ZipEntry(plan + "/"));
                zos.closeEntry();
                for (java.util.Map.Entry<String, byte[]> file : files.entrySet())
                {
                    String[] parts = file.getKey().split("/");
                    String dir = plan + "/";
                    for (int i = 0; i < parts.length - 1; i++)
                    {
                        dir += parts[i] + "/";
                        if (written.add(dir))
                        {
                            zos.putNextEntry(new ZipEntry(dir));
                            zos.closeEntry();
                        }
                    }
                    byte[] content = file.getValue();
                    if (file.getKey().endsWith(".json"))
                    {
                        content = onAgent(new String(content, java.nio.charset.StandardCharsets.UTF_8), bundle, agent)
                            .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    }
                    zos.putNextEntry(new ZipEntry(plan + "/" + file.getKey()));
                    zos.write(content);
                    zos.closeEntry();
                }
            }
            return zip;
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("Cannot write job plan " + plan + " for agent " + agent, e);
        }
    }

    /** A bundle file with each job's agent, and its identifier (agentName-jobName), changed to the one agent. */
    static String onAgent(String json, PlanBundle bundle, String agent)
    {
        for (PlanBundle.Job job : bundle.jobs())
        {
            if (PlanBundle.GLOBAL.equals(job.type()) || job.agent().equals(agent))
            {
                continue;
            }
            json = json.replace("\"" + job.identifier() + "\"", "\"" + agent + "-" + job.name() + "\"")
                .replaceAll("(\"agentName\"\\s*:\\s*)\"" + java.util.regex.Pattern.quote(job.agent()) + "\"",
                    "$1\"" + java.util.regex.Matcher.quoteReplacement(agent) + "\"");
        }
        return json;
    }

    /** The agent names of the jobs in an exported job plan bundle (each {@code jobs/**.json} entry's agentName). */
    public static java.util.Set<String> jobAgentNames(Path bundle) throws java.io.IOException
    {
        java.util.Set<String> agents = new java.util.TreeSet<>();
        tools.jackson.databind.json.JsonMapper json = tools.jackson.databind.json.JsonMapper.builder().build();
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(bundle);
             java.util.zip.ZipInputStream zip = new java.util.zip.ZipInputStream(in))
        {
            for (java.util.zip.ZipEntry e; (e = zip.getNextEntry()) != null; )
            {
                if (e.getName().contains("/jobs/") && e.getName().endsWith(".json"))
                {
                    agents.add(json.readTree(zip.readAllBytes()).path("agentName").asString());
                }
            }
        }
        return agents;
    }
}
