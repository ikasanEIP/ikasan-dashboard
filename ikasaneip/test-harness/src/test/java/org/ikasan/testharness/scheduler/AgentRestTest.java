package org.ikasan.testharness.scheduler;

import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import java.io.FileInputStream;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.file.Path;
import java.security.KeyStore;
import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The harness calls an agent's REST endpoints as the dashboard's Submit Job does: checked against the fake agent,
 * which records what it is sent and accepts only the dashboard's credentials (HTTP Basic).
 */
class AgentRestTest
{
    private static int freePort() throws Exception
    {
        try (ServerSocket socket = new ServerSocket(0))
        {
            return socket.getLocalPort();
        }
    }

    @Test
    void submitsReachTheAgentsEndpointsWithBasicAuth() throws Exception
    {
        int port = freePort();
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start())
        {
            AgentRest rest = new AgentRest("http://localhost:" + port + "/scheduler-agent/", "admin", "admin");
            assertThat(rest.url()).as("no trailing slash").isEqualTo("http://localhost:" + port + "/scheduler-agent");

            rest.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1");
            assertThat(agent.awaitFireNow("trigger", "instance-1", Duration.ofSeconds(5)).path())
                .endsWith("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");

            rest.dryRun("watch_E2E-FILE", true);
            assertThat(agent.calls("PUT", "/rest/dryRun/jobmode")).singleElement()
                .satisfies(c -> assertThat(c.body()).contains("\"jobName\":\"watch_E2E-FILE\"").contains("\"isDryRun\":true"));

            rest.initiate("{\"agentName\":\"scheduler-agent\",\"jobName\":\"okB\",\"contextName\":\"E2E-CHAIN\","
                + "\"contextInstanceId\":\"instance-1\",\"internalEventDrivenJob\":{\"jobName\":\"okB\",\"commandLine\":\"echo ok\"}}");
            assertThat(agent.initiations("instance-1")).singleElement()
                .satisfies(i -> assertThat(i).containsEntry("jobName", "okB"));
        }
    }

    @Test
    void anAgentThatRefusesSaysWhy() throws Exception
    {
        int port = freePort();
        try (FakeSchedulerAgent agent = new FakeSchedulerAgent("scheduler-agent", port, "admin", "admin", null).start())
        {
            AgentRest wrong = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "nope");
            assertThatThrownBy(() -> wrong.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("HTTP 401")
                .hasMessageContaining("/rest/scheduler/scheduler-agent/trigger_E2E-CHAIN/instance-1");
        }
        AgentRest gone = new AgentRest("http://localhost:" + port + "/scheduler-agent", "admin", "admin");
        assertThatThrownBy(() -> gone.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot be reached")
            .satisfies(e -> assertThat(e.getMessage()).as("a cause with no message is named by its class")
                .doesNotEndWith(": null"));
        assertThat(AgentRest.why(new ConnectException())).isEqualTo("ConnectException");
        assertThat(AgentRest.why(new ConnectException("Connection refused"))).isEqualTo("Connection refused");
    }

    /**
     * An agent on https whose certificate no authority the JVM trusts signed, issued for another host name (as one
     * signed by a company's own authority looks to the harness): refused with the JVM's trust, accepted with
     * run.ignoreHttpsErrors.
     */
    @Test
    void anAgentsPrivateCertificateIsAcceptedOnlyWhenHttpsErrorsAreIgnored(@TempDir Path dir) throws Exception
    {
        Path keystore = dir.resolve("agent.p12");
        String keytool = Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process p = new ProcessBuilder(keytool, "-genkeypair", "-alias", "agent", "-keyalg", "RSA", "-keysize", "2048",
            "-validity", "2", "-dname", "CN=agent.internal.example", "-ext", "SAN=dns:agent.internal.example",
            "-storetype", "PKCS12", "-keystore", keystore.toString(), "-storepass", "changeit", "-keypass", "changeit")
            .redirectErrorStream(true).start();
        assertThat(p.waitFor(60, TimeUnit.SECONDS) && p.exitValue() == 0)
            .as("keytool: " + new String(p.getInputStream().readAllBytes())).isTrue();

        KeyStore store = KeyStore.getInstance("PKCS12");
        try (InputStream in = new FileInputStream(keystore.toFile()))
        {
            store.load(in, "changeit".toCharArray());
        }
        KeyManagerFactory keys = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keys.init(store, "changeit".toCharArray());
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(keys.getKeyManagers(), null, null);

        HttpsServer server = HttpsServer.create(new InetSocketAddress("localhost", 0), 0);
        server.setHttpsConfigurator(new HttpsConfigurator(tls));
        server.createContext("/scheduler-agent/rest/scheduler", exchange -> {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
        });
        server.start();
        try
        {
            String url = "https://localhost:" + server.getAddress().getPort() + "/scheduler-agent";

            AgentRest checked = new AgentRest(url, "admin", "admin", false);
            assertThat(checked.trustsAnyCertificate()).isFalse();
            assertThatThrownBy(() -> checked.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("cannot be reached")
                .hasMessageContaining("PKIX path building failed");

            AgentRest trusting = new AgentRest(url, "admin", "admin", true);
            assertThat(trusting.trustsAnyCertificate()).isTrue();
            trusting.fireNow("scheduler-agent", "trigger_E2E-CHAIN", "instance-1");
        }
        finally
        {
            server.stop(0);
        }
    }
}
