package org.ikasan.testharness.config;

import org.ikasan.testharness.config.HarnessConfig.Backend;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Runs against the real config/ files of the module. */
class ConfigLoaderTest
{
    @Test
    void defaultsToComposeMongo()
    {
        HarnessConfig config = ConfigLoader.load(Map.of(), new Properties());
        assertThat(config.env()).isEqualTo("compose-mongo");
        assertThat(config.backend()).isEqualTo(Backend.mongo);
        assertThat(config.compose().enabled()).isTrue();
        assertThat(config.seed().enabled()).isTrue();
        assertThat(config.expectations().paths()).containsExactly("expectations", "expectations/env/compose-mongo");
    }

    /** The browser reports every name for UTC as "UTC", and the dashboard shows that name, so the harness uses it. */
    @Test
    void everyNameForUtcIsUtc()
    {
        for (String name : List.of("Etc/UTC", "UTC", "Zulu", "GMT", "Etc/GMT0", "Etc/Universal"))
        {
            assertThat(withTimezone(name).zone().getId()).as(name).isEqualTo("UTC");
        }
        assertThat(withTimezone("Europe/London").zone().getId()).isEqualTo("Europe/London");
    }

    private static HarnessConfig.Run withTimezone(String timezone)
    {
        return new HarnessConfig.Run("chromium", true, 0, 30, 10, List.of(), List.of(), true, timezone, 1, false, 180, true);
    }

    /** A per-backend suite names its environment, which wins over HARNESS_ENV / -Dharness.env (e.g. "all"). */
    @Test
    void anExplicitEnvironmentWinsOverTheProcessEnvironment()
    {
        Properties props = new Properties();
        props.setProperty("harness.env", "all");

        HarnessConfig solr = ConfigLoader.load("compose-solr", Map.of("HARNESS_ENV", "all"), props);
        HarnessConfig mongo = ConfigLoader.load("compose-mongo", Map.of("HARNESS_ENV", "all"), props);

        assertThat(solr.env()).isEqualTo("compose-solr");
        assertThat(solr.backend()).isEqualTo(HarnessConfig.Backend.solr);
        assertThat(mongo.env()).isEqualTo("compose-mongo");
        assertThat(mongo.backend()).isEqualTo(HarnessConfig.Backend.mongo);
    }

    @Test
    void environmentFileIsLayeredOverTheDefaults()
    {
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_ENV", "compose-solr"), new Properties());
        assertThat(config.backend()).isEqualTo(Backend.solr);

        HarnessConfig external = ConfigLoader.load(Map.of("HARNESS_ENV", "external"), new Properties());
        assertThat(external.compose().enabled()).isFalse();
        assertThat(external.seed().enabled()).isFalse();
        assertThat(external.seed().preserveTypes()).contains("securityUser", "dashboardPlatformSetup");
    }

    /**
     * remote-*: an installed dashboard, datastore and agent, without docker. The harness starts nothing, seeds, keeps
     * the dashboard's own security data, and runs plans on the agents they name.
     */
    @Test
    void remoteEnvironmentsStartNothingAndUseTheInstalledAgents()
    {
        for (String env : List.of("remote-mongo", "remote-solr"))
        {
            HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_ENV", env), new Properties());
            assertThat(config.backend()).as(env).isEqualTo(env.endsWith("solr") ? Backend.solr : Backend.mongo);
            assertThat(config.compose().enabled()).as(env).isFalse();
            assertThat(config.dashboardProcess().enabled()).as(env).isFalse();
            assertThat(config.dashboardInstalled()).as(env).isTrue();
            assertThat(config.seed().enabled()).as(env).isTrue();
            assertThat(config.seed().preserveTypes()).as(env).contains("securityUser", "dashboardPlatformSetup");
            assertThat(config.scheduler().real()).as(env).isTrue();
            assertThat(config.scheduler().keepPlanAgents()).as(env).isTrue();
            assertThat(config.scheduler().uploadAgent()).as(env + ": plans are uploaded as they are").isNull();
            assertThat(config.scheduler().realAgentUrl()).as(env).isEmpty();
            assertThat(config.scheduler().agentRestUrl()).as(env + ": agents are called where they registered").isEmpty();
            assertThat(config.dashboard().restartCommand()).as(env + ": the project's own").isEmpty();
        }
    }

    /**
     * On a real agent a plan run submits jobs over the agent's REST endpoints by default; the docker stack's agent is
     * reached on its host port, and as the dashboard's REST user unless the agent's own is set.
     */
    @Test
    void planRunsSubmitOverTheAgentsRestOnItsHostPort()
    {
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real"), new Properties());
        assertThat(config.scheduler().submitViaRest()).isTrue();
        assertThat(config.scheduler().agentRestUrl()).isEqualTo("http://localhost:18080/scheduler-agent");
        assertThat(config.scheduler().agentRestUsername()).isEmpty();
        assertThat(config.scheduler().agentRestPassword()).isEmpty();
        assertThat(config.run().planRunTimeoutSeconds()).isEqualTo(180);
        assertThat(config.run().reportSkipped()).as("skipped tests are reported, as before").isTrue();
        assertThat(ConfigLoader.load(Map.of("HARNESS_RUN_REPORT_SKIPPED", "false"), new Properties()).run().reportSkipped())
            .isFalse();
        assertThat(config.scheduler().agentRetry()).as("not scaled").isEqualTo(java.time.Duration.ofSeconds(120));
        assertThat(ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT_RETRY_SECONDS", "30", "HARNESS_RUN_TIMEOUT_SCALE", "3"),
            new Properties()).scheduler().agentRetry()).isEqualTo(java.time.Duration.ofSeconds(30));
        assertThat(config.scheduler().disablePlansWhenDone()).as("plans the run used are disabled at its end").isTrue();
        assertThat(ConfigLoader.load(Map.of("HARNESS_SCHEDULER_DISABLE_PLANS_WHEN_DONE", "false"), new Properties())
            .scheduler().disablePlansWhenDone()).isFalse();
        assertThat(config.scheduler().settle()).as("no extra wait between plan run scenarios").isZero();
        assertThat(ConfigLoader.load(Map.of("HARNESS_SCHEDULER_SETTLE_SECONDS", "10", "HARNESS_RUN_TIMEOUT_SCALE", "3"),
            new Properties()).scheduler().settle()).as("not scaled").isEqualTo(java.time.Duration.ofSeconds(10));

        HarnessConfig ui = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_SUBMIT_VIA", "ui",
            "HARNESS_SCHEDULER_AGENT_REST_URL", "http://agent-host:9000/scheduler-agent"), new Properties());
        assertThat(ui.scheduler().submitViaRest()).isFalse();
        assertThat(ui.scheduler().agentRestUrl()).isEqualTo("http://agent-host:9000/scheduler-agent");
    }

    /** The docker stack's real agent is one container: every job of an uploaded plan is moved onto it. */
    @Test
    void theDockerStacksRealAgentTakesEveryJob()
    {
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_SCHEDULER_AGENT", "real"), new Properties());
        assertThat(config.scheduler().keepPlanAgents()).isFalse();
        assertThat(config.scheduler().uploadAgent()).isEqualTo("scheduler-agent");
        assertThat(ConfigLoader.load(Map.of(), new Properties()).scheduler().uploadAgent()).as("fake agent").isNull();
    }

    /**
     * The agents the job plans name run under the names scheduler.agents gives them: by default their own; a name the
     * map does not hold is kept; and the docker stack's real agent takes every one.
     */
    @Test
    void eachAgentThePlansNameRunsAsTheConfigSays()
    {
        HarnessConfig.Scheduler defaults = ConfigLoader.load(Map.of(), new Properties()).scheduler();
        assertThat(defaults.agents()).containsEntry("scheduler-agent", "scheduler-agent")
            .containsEntry("second-agent", "second-agent");
        assertThat(defaults.agent("scheduler-agent")).isEqualTo("scheduler-agent");

        HarnessConfig.Scheduler renamed = withAgents(defaults, "fake",
            Map.of("scheduler-agent", "orders-agent", "second-agent", "billing-agent"));
        assertThat(renamed.agent("scheduler-agent")).isEqualTo("orders-agent");
        assertThat(renamed.agent("second-agent")).isEqualTo("billing-agent");
        assertThat(renamed.agent("other-agent")).as("not in the map").isEqualTo("other-agent");

        HarnessConfig.Scheduler real = withAgents(defaults, "real", Map.of("scheduler-agent", "orders-agent"));
        assertThat(real.agent("second-agent")).as("every plan on the one real agent").isEqualTo(real.agentName());
    }

    private static HarnessConfig.Scheduler withAgents(HarnessConfig.Scheduler s, String agent, Map<String, String> agents)
    {
        return new HarnessConfig.Scheduler(agent, s.agentName(), s.fakeAgentPort(), s.fakeAgentHost(), s.realAgentUrl(),
            s.realAgentJar(), s.fakeOutcomes(), s.checkEveryPlan(), s.planAgents(), s.agentRestartCommand(),
            s.agentStopCommand(), s.agentStartCommand(), s.agentStatusCommand(), s.agentRunningPattern(), agents,
            s.submitVia(), s.agentRestUrl(), s.agentRestUsername(), s.agentRestPassword(), s.agentRetrySeconds(),
            s.disablePlansWhenDone(), s.settleSeconds());
    }

    /** Restart commands are lists: in the environment, comma separated. */
    @Test
    void restartCommandsComeFromTheEnvironment()
    {
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_ENV", "remote-solr",
            "HARNESS_DASHBOARD_RESTARTCOMMAND", "sudo,systemctl,restart,ikasan-dashboard",
            "HARNESS_SCHEDULER_AGENT_RESTART_COMMAND", "ssh, agent-host, sudo systemctl restart ikasan-agent",
            "HARNESS_DASHBOARD_RESTART_TIMEOUT_SECONDS", "600",
            "HARNESS_RUN_IGNOREHTTPSERRORS", "true",
            "HARNESS_RUN_TIMEOUTSCALE", "1.5"), new Properties());
        assertThat(config.dashboard().restartCommand()).containsExactly("sudo", "systemctl", "restart", "ikasan-dashboard");
        assertThat(config.scheduler().agentRestartCommand())
            .containsExactly("ssh", "agent-host", "sudo systemctl restart ikasan-agent");
        assertThat(config.dashboard().restartTimeoutSeconds()).isEqualTo(600);
        assertThat(config.run().ignoreHttpsErrors()).isTrue();
        assertThat(config.run().timeoutScale()).isEqualTo(1.5);
    }

    /** The installed dashboard is stopped, started and looked at over ssh, as a given user. */
    @Test
    void stopStartAndStatusCommandsRunOverSshAsTheGivenUser()
    {
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_ENV", "remote-solr",
            "HARNESS_SSH_HOST", "dashboard-test.example.com", "HARNESS_SSH_USER", "ikasan", "HARNESS_SSH_PORT", "2222",
            "HARNESS_DASHBOARD_STOPCOMMAND", "cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard",
            "HARNESS_DASHBOARD_STARTCOMMAND", "cd /opt/ikasan/dashboard && ./ikasan.sh start-dashboard",
            "HARNESS_DASHBOARD_STATUSCOMMAND", "cd /opt/ikasan/dashboard && ./ikasan.sh ps",
            "HARNESS_DASHBOARD_RUNNINGPATTERN", "ikasan-dashboard running on PID"), new Properties());
        assertThat(config.ssh().enabled()).isTrue();
        assertThat(config.ssh().destination()).isEqualTo("ikasan@dashboard-test.example.com:2222");
        assertThat(config.ssh().knownHosts()).as("the default").isEqualTo("~/.ssh/known_hosts");
        assertThat(config.dashboard().stopsAndStarts()).isTrue();
        assertThat(config.dashboard().hasStatus()).isTrue();
        assertThat(config.dashboard().canRestart()).isTrue();

        HarnessConfig local = ConfigLoader.load(Map.of("HARNESS_ENV", "remote-solr"), new Properties());
        assertThat(local.ssh().enabled()).isFalse();
        assertThat(local.dashboard().canRestart()).as("nothing set").isFalse();
        assertThat(local.dashboard().hasStatus()).isFalse();
    }

    /**
     * Any setting may be written ENC(...), as Ikasan modules write theirs: it is decrypted with
     * secrets.privateKeyLocation. Without the key the run stops, naming the setting and not its value.
     */
    @Test
    void encryptedSettingsAreDecryptedWithThePrivateKey(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception
    {
        java.nio.file.Path[] keys = EncryptionTest.keyPair(dir);
        String password = Encryption.encrypt("s3cret-Pa55", keys[1]);
        String solr = Encryption.encrypt("1ka5an", keys[1]);

        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_ENV", "remote-solr", "HARNESS_SSH_PASSWORD", password,
            "HARNESS_SOLR_PASSWORD", solr, "HARNESS_SECRETS_PRIVATEKEYLOCATION", keys[0].toString()), new Properties());
        assertThat(config.ssh().password()).isEqualTo("s3cret-Pa55");
        assertThat(config.solr().password()).isEqualTo("1ka5an");

        assertThatThrownBy(() -> ConfigLoader.load(Map.of("HARNESS_SSH_PASSWORD", password), new Properties()))
            .hasMessageContaining("ssh.password is encrypted").hasMessageContaining("secrets.privateKeyLocation")
            .hasMessageNotContaining(password.substring(4, 20));

        java.nio.file.Path[] other = EncryptionTest.keyPair(dir.resolve("other"));
        assertThatThrownBy(() -> ConfigLoader.load(Map.of("HARNESS_SSH_PASSWORD", password,
            "HARNESS_SECRETS_PRIVATEKEYLOCATION", other[0].toString()), new Properties()))
            .hasMessageContaining("ssh.password").hasMessageContaining("another key pair");
    }

    @Test
    void environmentVariablesOverrideWithTypeCoercion()
    {
        HarnessConfig config = ConfigLoader.load(Map.of(
            "HARNESS_DASHBOARD_URL", "http://example:1234",
            "HARNESS_BACKEND", "solr",
            "HARNESS_RUN_EXPECT_TIMEOUT_SECONDS", "42",
            "HARNESS_RUN_HEADLESS", "false",
            "HARNESS_RUN_INCLUDE", "smoke, search",
            "HARNESS_SEED_PRESERVETYPES", ""), new Properties());
        assertThat(config.dashboard().url()).isEqualTo("http://example:1234");
        assertThat(config.backend()).isEqualTo(Backend.solr);
        assertThat(config.run().expectTimeoutSeconds()).isEqualTo(42);
        assertThat(config.run().headless()).isFalse();
        assertThat(config.run().include()).isEqualTo(List.of("smoke", "search"));
        assertThat(config.seed().preserveTypes()).isEmpty();
    }

    @Test
    void systemPropertiesOverrideAndEnvironmentVariablesWin()
    {
        Properties props = new Properties();
        props.setProperty("harness.env", "compose-solr");
        props.setProperty("harness.run.timeoutSeconds", "7");
        props.setProperty("harness.dashboard.url", "http://from-property");
        HarnessConfig config = ConfigLoader.load(Map.of("HARNESS_DASHBOARD_URL", "http://from-env"), props);
        assertThat(config.env()).isEqualTo("compose-solr");
        assertThat(config.run().timeoutSeconds()).isEqualTo(7);
        assertThat(config.dashboard().url()).isEqualTo("http://from-env");
    }

    @Test
    void unknownEnvironmentFails()
    {
        assertThatThrownBy(() -> ConfigLoader.load(Map.of("HARNESS_ENV", "nope"), new Properties()))
            .hasMessageContaining("Unknown harness environment 'nope'");
    }

    /** -Dharness.env=all -Dharness.stack=local: the per-backend suites run on the docker-free environments. */
    @Test
    void aStackRenamesTheComposeEnvironments()
    {
        assertThat(ConfigLoader.onStack("compose-solr", "local")).isEqualTo("local-solr");
        assertThat(ConfigLoader.onStack("compose-mongo", "local")).isEqualTo("local-mongo");
        assertThat(ConfigLoader.onStack("compose-solr", "")).isEqualTo("compose-solr");
        assertThat(ConfigLoader.onStack("external", "local")).isEqualTo("external");
    }

    @Test
    void localEnvironmentsStartNoContainers()
    {
        for (String env : java.util.List.of("local-mongo", "local-solr"))
        {
            HarnessConfig config = ConfigLoader.load(env, java.util.Map.of(), new java.util.Properties());
            assertThat(config.compose().enabled()).as(env + " compose").isFalse();
            assertThat(config.dashboardProcess().enabled()).as(env + " dashboard process").isTrue();
            assertThat(config.scheduler().fakeAgentHost()).as(env + " fake agent host").isEqualTo("localhost");
        }
    }

    /** With -Dharness.env=all, the run's own configuration (e.g. for timeouts) is the first backend's, on its stack. */
    @Test
    void allResolvesToTheFirstBackendsEnvironment()
    {
        Properties props = new Properties();
        props.setProperty("harness.env", "all");
        assertThat(ConfigLoader.load(Map.of(), props).env()).isEqualTo("compose-mongo");

        props.setProperty("harness.stack", "local");
        assertThat(ConfigLoader.load(Map.of(), props).env()).isEqualTo("local-mongo");
    }
}
