package org.ikasan.testharness.support;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/** How the dashboard the harness starts as a local process is told its datastore. */
class DashboardProcessTest
{
    private static HarnessConfig config(String env, Map<String, String> settings)
    {
        Properties props = new Properties();
        settings.forEach((k, v) -> props.setProperty("harness." + k, v));
        return ConfigLoader.load(env, Map.of(), props);
    }

    /**
     * The dashboard's default queue directory is a fixed path on the machine (/opt/data/bigqueue), shared with a
     * dashboard that is really installed there. The one the harness starts keeps its queues in the project.
     */
    @Test
    void theDashboardKeepsItsQueuesInsideTheProject()
    {
        HarnessConfig config = config("local-solr", Map.of("dashboardProcess.dashboardJar", "pom.xml"));

        java.util.List<String> command = DashboardProcess.command(config, 9190);

        String queues = command.stream().filter(a -> a.startsWith("--scheduled.job.context.queue.directory=")).findFirst()
            .orElseThrow(() -> new AssertionError("no queue directory in " + command));
        // compared as written: the directory need not exist yet
        assertThat(java.nio.file.Path.of(queues.substring(queues.indexOf('=') + 1)))
            .startsWithRaw(ConfigLoader.harnessRoot().resolve("target")).isEqualTo(DashboardProcess.workDir(config).resolve("bigqueue"));
        // it reports to itself (system events, flow states) on the port it is really started on
        assertThat(command).contains("--server.port=9190", "--ikasan.dashboard.extract.base.url=http://localhost:9190");
        assertThat(String.join(" ", command)).as("no fixed path of the machine, and no credentials")
            .doesNotContain("/opt/data").doesNotContain("password").doesNotContain(config.solr().password());
    }

    /** A command line is visible to every user of the machine: the datastore and its credentials go in the environment. */
    @Test
    void theDatastoreAndItsCredentialsAreInTheEnvironment()
    {
        HarnessConfig solr = config("local-solr", Map.of("solr.url", "https://solr.example.com/solr", "solr.username", "tester",
            "solr.password", "s3cret"));
        assertThat(DashboardProcess.environment(solr)).containsEntry("SOLR_URL", "https://solr.example.com/solr")
            .containsEntry("SOLR_USERNAME", "tester").containsEntry("SOLR_PASSWORD", "s3cret");

        HarnessConfig mongo = config("local-mongo", Map.of("mongo.uri", "mongodb+srv://u:p@cluster.example.net/", "mongo.database", "ikasan_harness"));
        assertThat(DashboardProcess.environment(mongo)).containsEntry("MONGODB_URI", "mongodb+srv://u:p@cluster.example.net/")
            .containsEntry("MONGODB_DATABASE", "ikasan_harness").containsEntry("MONGODB_ATLAS_SEARCH_ENABLED", "true");
    }
}
