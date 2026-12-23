package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.support.Timeouts;
import tools.jackson.databind.json.JsonMapper;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.X509ExtendedTrustManager;
import java.net.ConnectException;
import java.net.Socket;
import java.net.SocketException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A scheduler agent's REST endpoints, called as the dashboard calls them when an operator clicks Submit Job
 * (JobInitiationServiceImpl, with HTTP Basic auth as ModuleRestService sends it):
 * <ul>
 *     <li>{@code PUT /rest/schedulerJobInitiation}: run a command job now (a SchedulerJobInitiationEvent)</li>
 *     <li>{@code GET /rest/scheduler/{agent}/{jobName_planName}/{instanceId}}: fire a scheduled or file job now (the
 *     plan is the top-level plan, whatever child plan the job is in)</li>
 *     <li>{@code PUT /rest/dryRun/jobmode}: a file job's dry run, so firing it does not wait for its file</li>
 * </ul>
 * An https agent's certificate is checked against the JVM's trust store, unless {@code run.ignoreHttpsErrors} is
 * true: then any certificate is accepted, for any host name, by this client only (an agent whose certificate a
 * private certificate authority signed).
 * <p>
 * A call that cannot reach the agent (connection refused, timed out or reset) is tried again every 3 s, for as long as
 * the retry given (scheduler.agentRetrySeconds): an agent refuses connections for some seconds after it registers with
 * the dashboard. A call the agent answered, whatever its status, is never tried again.
 */
public class AgentRest
{
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(AgentRest.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    static final Duration RETRY_EVERY = Duration.ofSeconds(3);

    private final String base;
    private final String authorization;
    private final boolean trustAnyCertificate;
    private final Duration retry;
    private final Duration retryEvery;
    private final HttpClient http;

    /** @param url the agent's url, e.g. http://localhost:18080/scheduler-agent */
    public AgentRest(String url, String username, String password)
    {
        this(url, username, password, false);
    }

    /**
     * @param url                 the agent's url, e.g. https://agent-host:8443/scheduler-agent
     * @param trustAnyCertificate accept any certificate and host name (run.ignoreHttpsErrors); false: the JVM's trust
     */
    public AgentRest(String url, String username, String password, boolean trustAnyCertificate)
    {
        this(url, username, password, trustAnyCertificate, Duration.ZERO);
    }

    /** @param retry how long a call that cannot reach the agent is tried again (scheduler.agentRetrySeconds) */
    public AgentRest(String url, String username, String password, boolean trustAnyCertificate, Duration retry)
    {
        this(url, username, password, trustAnyCertificate, retry, RETRY_EVERY);
    }

    AgentRest(String url, String username, String password, boolean trustAnyCertificate, Duration retry,
              Duration retryEvery)
    {
        this.base = url.replaceAll("/$", "");
        this.trustAnyCertificate = trustAnyCertificate;
        this.retry = retry == null ? Duration.ZERO : retry;
        this.retryEvery = retryEvery;
        HttpClient.Builder builder = HttpClient.newBuilder().connectTimeout(Timeouts.seconds(10));
        if (trustAnyCertificate)
        {
            SSLParameters parameters = new SSLParameters();
            parameters.setEndpointIdentificationAlgorithm(null);
            builder.sslContext(trustingAnyCertificate()).sslParameters(parameters);
        }
        this.http = builder.build();
        this.authorization = username == null || username.isBlank() ? null : "Basic " + Base64.getEncoder()
            .encodeToString((username + ":" + (password == null ? "" : password)).getBytes(StandardCharsets.UTF_8));
    }

    public String url()
    {
        return base;
    }

    /** How long a call that cannot reach the agent is tried again. */
    public Duration retry()
    {
        return retry;
    }

    /**
     * Wait until the agent's url answers an HTTP request, with any status, then {@code settle} more: once an agent
     * has registered with the dashboard, its REST may still refuse connections for some seconds.
     *
     * @throws IllegalStateException when it has not answered within the timeout, with the last error
     */
    public void awaitAnswering(Duration timeout, Duration every, Duration settle)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        String last;
        while (true)
        {
            last = whyNotAnswering();
            if (last == null)
            {
                break;
            }
            if (System.nanoTime() + every.toNanos() > deadline)
            {
                throw new IllegalStateException("the scheduler agent at " + base + " did not answer within "
                    + timeout.toSeconds() + " s of its restart: " + last);
            }
            sleep(every);
        }
        logger.info("the scheduler agent answers at {}", base);
        sleep(settle);
    }

    /** Null when the agent's url answers (any HTTP status), else why it does not. */
    String whyNotAnswering()
    {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base)).timeout(Timeouts.seconds(10)).GET();
        if (authorization != null)
        {
            request.header("Authorization", authorization);
        }
        try
        {
            http.send(request.build(), HttpResponse.BodyHandlers.discarding());
            return null;
        }
        catch (java.io.IOException e)
        {
            return why(e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("waiting for the scheduler agent at " + base + " interrupted", e);
        }
    }

    /** Whether any certificate is accepted (run.ignoreHttpsErrors). */
    public boolean trustsAnyCertificate()
    {
        return trustAnyCertificate;
    }

    /** Run a command job now: the body is a SchedulerJobInitiationEvent, as {@link SchedulerApi#initiationEvent} builds. */
    public void initiate(String initiationEvent)
    {
        send("PUT", "/rest/schedulerJobInitiation", initiationEvent);
    }

    /**
     * Fire a scheduled or file job now, for one instance.
     *
     * @param agentName the agent's module name
     * @param flowName  the job's flow on the agent: {@code jobName_<top-level plan name>}, as the agent registers it
     *                  (SchedulerJob#getAggregateJobName of the uploaded plan), whatever child plan the job is in
     */
    public void fireNow(String agentName, String flowName, String contextInstanceId)
    {
        send("GET", "/rest/scheduler/" + enc(agentName) + "/" + enc(flowName) + "/" + enc(contextInstanceId), null);
    }

    /** Set a file job's dry run mode, by its flow name: {@code jobName_<top-level plan name>}, as {@link #fireNow}. */
    public void dryRun(String flowName, boolean dryRun)
    {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("jobName", flowName);
        dto.put("isDryRun", dryRun);
        send("PUT", "/rest/dryRun/jobmode", JSON.writeValueAsString(dto));
    }

    private void send(String method, String path, String body)
    {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
            .timeout(Timeouts.seconds(30))
            .header("Accept", "application/json")
            .method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
        if (body != null)
        {
            request.header("Content-Type", "application/json");
        }
        if (authorization != null)
        {
            request.header("Authorization", authorization);
        }
        HttpResponse<String> res;
        long deadline = System.nanoTime() + retry.toNanos();
        for (int attempt = 1; ; attempt++)
        {
            try
            {
                res = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
                break;
            }
            catch (java.io.IOException e)
            {
                if (!unreachable(e) || System.nanoTime() + retryEvery.toNanos() > deadline)
                {
                    throw new IllegalStateException(method + " " + base + path + ": the agent cannot be reached: "
                        + why(e) + (attempt > 1 ? " (" + attempt + " attempts)" : ""), e);
                }
                logger.info("{} {}: the agent cannot be reached ({}), attempt {}: trying again in {} s", method,
                    base + path, why(e), attempt, retryEvery.toSeconds());
            }
            catch (InterruptedException e)
            {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(method + " " + base + path + " interrupted", e);
            }
            sleep(retryEvery);
        }
        if (res.statusCode() / 100 != 2)
        {
            throw new IllegalStateException(method + " " + base + path + " failed: HTTP " + res.statusCode() + " " + res.body());
        }
    }

    /**
     * Whether the call failed without the agent answering: the connection refused or reset, or no answer in time.
     * Any other failure (a certificate refused, say) is not tried again.
     */
    static boolean unreachable(Throwable e)
    {
        for (Throwable t = e; t != null; t = t.getCause())
        {
            if (t instanceof ConnectException || t instanceof HttpTimeoutException)
            {
                return true;
            }
            if ((t instanceof SocketException || t.getClass() == java.io.IOException.class) && t.getMessage() != null
                && t.getMessage().toLowerCase(java.util.Locale.ROOT).contains("connection reset"))
            {
                return true;
            }
        }
        return false;
    }

    private void sleep(Duration d)
    {
        try
        {
            Thread.sleep(d.toMillis());
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("calling the scheduler agent at " + base + " interrupted", e);
        }
    }

    /** An exception's message, or its class when it has none (a ConnectException's is null). */
    static String why(Throwable e)
    {
        return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
    }

    /**
     * A TLS context whose trust manager accepts every certificate. It is an X509ExtendedTrustManager, so JSSE does not
     * wrap it with its own host name check, as it does a plain X509TrustManager.
     */
    private static SSLContext trustingAnyCertificate()
    {
        X509ExtendedTrustManager any = new X509ExtendedTrustManager()
        {
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType, Socket socket) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType, Socket socket) { }
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType, SSLEngine engine) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType, SSLEngine engine) { }
            @Override public void checkClientTrusted(X509Certificate[] chain, String authType) { }
            @Override public void checkServerTrusted(X509Certificate[] chain, String authType) { }
            @Override public X509Certificate[] getAcceptedIssuers()
            {
                return new X509Certificate[0];
            }
        };
        try
        {
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, new javax.net.ssl.TrustManager[]{any}, new SecureRandom());
            return context;
        }
        catch (GeneralSecurityException e)
        {
            throw new IllegalStateException("cannot make a TLS context that accepts any certificate", e);
        }
    }

    private static String enc(String s)
    {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
