package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.support.Timeouts;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A scheduler agent's REST endpoints, called as the dashboard calls them when an operator clicks Submit Job
 * (JobInitiationServiceImpl, with HTTP Basic auth as ModuleRestService sends it):
 * <ul>
 *     <li>{@code PUT /rest/schedulerJobInitiation}: run a command job now (a SchedulerJobInitiationEvent)</li>
 *     <li>{@code GET /rest/scheduler/{agent}/{jobName_planName}/{instanceId}}: fire a scheduled or file job now</li>
 *     <li>{@code PUT /rest/dryRun/jobmode}: a file job's dry run, so firing it does not wait for its file</li>
 * </ul>
 */
public class AgentRest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final String base;
    private final String authorization;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Timeouts.seconds(10)).build();

    /** @param url the agent's url, e.g. http://localhost:18080/scheduler-agent */
    public AgentRest(String url, String username, String password)
    {
        this.base = url.replaceAll("/$", "");
        this.authorization = username == null || username.isBlank() ? null : "Basic " + Base64.getEncoder()
            .encodeToString((username + ":" + (password == null ? "" : password)).getBytes(StandardCharsets.UTF_8));
    }

    public String url()
    {
        return base;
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
     * @param flowName  the job's flow on the agent: {@code jobName_planName} (SchedulerJob#getAggregateJobName)
     */
    public void fireNow(String agentName, String flowName, String contextInstanceId)
    {
        send("GET", "/rest/scheduler/" + enc(agentName) + "/" + enc(flowName) + "/" + enc(contextInstanceId), null);
    }

    /** Set a file job's dry run mode (by its flow name, as {@link #fireNow}). */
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
        try
        {
            res = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        }
        catch (java.io.IOException e)
        {
            throw new IllegalStateException(method + " " + base + path + ": the agent cannot be reached: " + e.getMessage(), e);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(method + " " + base + path + " interrupted", e);
        }
        if (res.statusCode() / 100 != 2)
        {
            throw new IllegalStateException(method + " " + base + path + " failed: HTTP " + res.statusCode() + " " + res.body());
        }
    }

    private static String enc(String s)
    {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
