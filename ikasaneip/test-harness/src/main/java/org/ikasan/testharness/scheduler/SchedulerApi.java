package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.support.DashboardApi;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * The dashboard's scheduler REST api, for test set-up, waiting and assertions (JWT via {@link DashboardApi}).
 * Operator actions under test go through the UI; this is for what the UI cannot do or would make slow.
 * <ul>
 *     <li>{@code PUT /rest/module/metadata}: register a scheduler agent</li>
 *     <li>{@code /rest/contextMachine/{id}/...}: status of a live instance (404 once it has left the cache, e.g. ended)</li>
 *     <li>{@code GET /rest/contextStatus/json/allInstance}: live instances</li>
 *     <li>{@code PUT /rest/event/globalScheduled}: raise a global event</li>
 *     <li>{@code GET /rest/contextMachine/{id}/context}: a live instance as a whole, for {@link #submitJob}, which
 *     then calls the job's agent itself ({@link AgentRest})</li>
 * </ul>
 */
public class SchedulerApi
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(SchedulerApi.class);

    /** How long after firing a file job its dry run is turned off again (file.job.submission.wait.time.seconds). */
    private static final Duration FILE_JOB_DRY_RUN = Duration.ofSeconds(3);

    private final DashboardApi api;
    private java.util.function.Function<String, AgentRest> agents;

    public SchedulerApi(DashboardApi api)
    {
        this.api = api;
    }

    /**
     * How {@link #submitJob} reaches an agent, by the agent's name. Without it, submitJob cannot be used.
     */
    public SchedulerApi reachAgents(java.util.function.Function<String, AgentRest> agents)
    {
        this.agents = agents;
        return this;
    }

    public DashboardApi dashboard()
    {
        return api;
    }

    private static String enc(String s)
    {
        return URLEncoder.encode(s, StandardCharsets.UTF_8).replace("+", "%20");
    }

    // ------------------------------------------------------------------------------------------------- agents

    /** Register (or update) a scheduler agent: module metadata of type SCHEDULER_AGENT pointing at the agent's url. */
    public void registerAgent(String name, String url, String description)
    {
        java.net.URI uri = java.net.URI.create(url);
        Map<String, Object> metadata = new LinkedHashMap<>();
        metadata.put("name", name);
        metadata.put("type", "SCHEDULER_AGENT");
        metadata.put("url", url);
        metadata.put("protocol", uri.getScheme());
        metadata.put("host", uri.getHost());
        metadata.put("port", uri.getPort());
        metadata.put("context", uri.getPath().replaceFirst("^/", ""));
        metadata.put("description", description);
        metadata.put("flows", List.of());
        api.request("PUT", "/rest/module/metadata", JSON.writeValueAsString(metadata));
    }

    /**
     * Wait until an agent has registered itself (module metadata, read with
     * {@code GET /rest/data-sharing/module-metadata}) with the given url, or with any url when it is blank. The real
     * agent registers itself on start.
     */
    public void awaitAgentRegistered(String name, String url, Duration timeout)
    {
        awaitAgentsRegistered(java.util.Set.of(name), url, timeout);
    }

    /**
     * Wait until every one of the agents has registered itself, with the given url or, when it is blank, any url.
     * A timeout names the agents still missing.
     */
    public void awaitAgentsRegistered(java.util.Collection<String> names, String url, Duration timeout)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true)
        {
            Map<String, String> missing = missingAgents(names, url);
            if (missing.isEmpty())
            {
                return;
            }
            if (System.nanoTime() >= deadline)
            {
                throw new AssertionError("scheduler agents not registered with the dashboard within " + timeout
                    + (url == null || url.isBlank() ? "" : " at " + url) + ": " + missing);
            }
            sleep(1000);
        }
    }

    /**
     * The agents not registered (with the given url, or any when it is blank), each with what was found instead.
     * Empty when every one is.
     */
    public Map<String, String> missingAgents(java.util.Collection<String> names, String url)
    {
        Map<String, String> missing = new java.util.TreeMap<>();
        for (String name : names)
        {
            String registered = registeredUrl(name);
            boolean ok = registered != null && (url == null || url.isBlank() || url.equals(registered));
            if (!ok)
            {
                missing.put(name, registered == null ? "<not registered>" : "registered at " + registered);
            }
        }
        return missing;
    }

    /** The url an agent is registered with, or null when it is not registered. */
    public String registeredUrl(String name)
    {
        HttpResponse<String> res = api.call("GET", "/rest/data-sharing/module-metadata?moduleNames=" + enc(name), null);
        if (res.statusCode() != 200)
        {
            throw new IllegalStateException("GET /rest/data-sharing/module-metadata failed: HTTP " + res.statusCode());
        }
        for (JsonNode module : JSON.readTree(res.body()).path("data"))
        {
            if (name.equals(module.path("name").asString()))
            {
                return module.path("url").asString();
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------- job plans

    /** Does a job plan of this name exist? ({@code GET /rest/export/context/{name}}) */
    public boolean planExists(String name)
    {
        return api.call("GET", "/rest/export/context/" + enc(name), null).statusCode() == 200;
    }

    // ------------------------------------------------------------------------------------------------- instances

    /** A live instance as reported by {@code /rest/contextStatus/json/allInstance}. */
    public record Instance(String contextName, String contextInstanceId, String instanceStatus) {}

    /** Live instances (including PREPARED ones when asked). */
    public List<Instance> instances(boolean includePrepared)
    {
        HttpResponse<String> res = api.call("GET", "/rest/contextStatus/json/allInstance?includePrepared=" + includePrepared, null);
        List<Instance> out = new ArrayList<>();
        if (res.statusCode() != 200 || res.body().isBlank())
        {
            return out;
        }
        JsonNode root = JSON.readTree(res.body());
        collectInstances(root, out);
        return out;
    }

    private static void collectInstances(JsonNode node, List<Instance> out)
    {
        if (node.isArray())
        {
            node.forEach(n -> collectInstances(n, out));
        }
        else if (node.isObject())
        {
            if (node.has("contextInstanceId"))
            {
                out.add(new Instance(node.path("contextName").asString(), node.path("contextInstanceId").asString(),
                    node.path("instanceStatus").asString()));
            }
            else
            {
                node.forEach(n -> collectInstances(n, out));
            }
        }
    }

    /** Status of a live instance (e.g. WAITING, RUNNING, COMPLETE, ERROR); empty when it is no longer live (ended). */
    public Optional<String> instanceStatus(String contextInstanceId)
    {
        HttpResponse<String> res = api.call("GET", "/rest/contextMachine/" + enc(contextInstanceId) + "/instanceStatus", null);
        if (res.statusCode() != 200)
        {
            return Optional.empty();
        }
        // {"contextName":..,"instanceStatus":"WAITING","contextInstanceStatuses":[..child contexts..],...}
        JsonNode root = JSON.readTree(res.body());
        return Optional.of(root.isObject() ? root.path("instanceStatus").asString() : unquote(res.body()));
    }

    /**
     * Status of a job in a live instance.
     *
     * @param childContextName the (child) context the job is in
     * @param jobIdentifier    agentName-jobName, e.g. scheduler-agent-okA
     */
    public Optional<String> jobStatus(String contextInstanceId, String childContextName, String jobIdentifier)
    {
        HttpResponse<String> res = api.call("GET", "/rest/contextMachine/" + enc(contextInstanceId) + "/jobStatus/"
            + enc(childContextName) + "/" + enc(jobIdentifier), null);
        return res.statusCode() == 200 ? Optional.of(unquote(res.body())) : Optional.empty();
    }

    private static String unquote(String body)
    {
        return body.trim().replaceAll("^\"|\"$", "");
    }

    /** Wait until the job reaches the status. */
    public void waitForJob(String contextInstanceId, String childContextName, String jobIdentifier, String status,
                           Duration timeout)
    {
        waitFor(() -> jobStatus(contextInstanceId, childContextName, jobIdentifier).orElse("<not live>"), status,
            "job " + jobIdentifier + " of instance " + contextInstanceId, timeout);
    }

    /**
     * Wait until the instance reaches the status. {@code ENDED} means it has left the live cache, not that the live
     * instance says ENDED: the dashboard sets ENDED on the live instance, then stores it, then removes it from the
     * cache, so a live "ENDED" can come before the store has it (on Solr, with its commit, long enough for a view
     * opened then to show the instance as still running).
     */
    public void waitForInstance(String contextInstanceId, String status, Duration timeout)
    {
        waitFor(() -> instanceStatus(contextInstanceId).map(live -> "ENDED".equals(live) ? "ENDED (not yet stored)" : live)
            .orElse("ENDED"), status, "instance " + contextInstanceId, timeout);
    }

    /** Has an instance with this live status finished: ENDED or COMPLETE, or no longer live (empty)? */
    public static boolean finished(Optional<String> liveStatus)
    {
        return liveStatus.map(s -> "ENDED".equals(s) || "COMPLETE".equals(s)).orElse(true);
    }

    /**
     * Wait until the instance has finished ({@link #finished}), polling every 250 ms. Returns whether it did within
     * the timeout, and does not fail when it did not: the caller decides.
     */
    public boolean awaitInstanceFinished(String contextInstanceId, Duration timeout)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true)
        {
            if (finished(instanceStatus(contextInstanceId)))
            {
                return true;
            }
            if (System.nanoTime() >= deadline)
            {
                return false;
            }
            sleep(250);
        }
    }

    private static void waitFor(Supplier<String> current, String wanted, String what, Duration timeout)
    {
        long deadline = System.nanoTime() + timeout.toNanos();
        String last = null;
        while (System.nanoTime() < deadline)
        {
            last = current.get();
            if (wanted.equals(last))
            {
                return;
            }
            sleep(250);
        }
        throw new AssertionError(what + " did not reach " + wanted + " within " + timeout + " (last status: " + last + ")");
    }

    // ------------------------------------------------------------------------------------------------- events

    /** Raise a global event: every live instance with a GLOBAL_EVENT-&lt;name&gt; job receives it. */
    public void raiseGlobalEvent(String name)
    {
        api.request("PUT", "/rest/event/globalScheduled", name);
    }

    /**
     * An operator action on one job of a live instance via {@code PUT /rest/contextMachine/{id}/{action}}, e.g.
     * hold, release, skip, disable, reinstateDisabled, reset. For test set-up only - the actions under test use the UI.
     */
    public void jobAction(String contextInstanceId, String action, String jobIdentifier, String childContextName)
    {
        Map<String, Object> dto = new LinkedHashMap<>();
        dto.put("jobIdentifier", jobIdentifier);
        dto.put("childContextName", childContextName);
        dto.put("skipFlag", "skip".equals(action));
        api.request("PUT", "/rest/contextMachine/" + enc(contextInstanceId) + "/" + action, JSON.writeValueAsString(dto));
    }

    // ------------------------------------------------------------------------------------------------- submitting

    /** A live instance as a whole ({@code GET /rest/contextMachine/{id}/context}): its child plans, jobs, parameters. */
    public JsonNode context(String contextInstanceId)
    {
        HttpResponse<String> res = api.call("GET", "/rest/contextMachine/" + enc(contextInstanceId) + "/context", null);
        if (res.statusCode() != 200)
        {
            throw new IllegalStateException("GET /rest/contextMachine/" + contextInstanceId + "/context failed: HTTP "
                + res.statusCode() + " (the instance is not live?)");
        }
        return JSON.readTree(res.body());
    }

    /**
     * Submit a job of a live instance by hand, as the dashboard's Submit Job does, by calling the job's agent: a
     * command job is sent its initiation event (built as the submission dialog builds it, with the instance's
     * parameters), a scheduled job is fired now, and a file job is fired now in dry run (so it does not wait for its
     * file), its dry run being turned off again 3 s later. Unlike Submit Job, nobody is recorded under Manually
     * Submitted By, and job locks are not consulted.
     *
     * @param childContextName the child plan the job is in (a shared job is in several)
     * @param jobIdentifier    agentName-jobName
     * @param type             the job's type: {@link PlanBundle#COMMAND}, {@link PlanBundle#SCHEDULED} or {@link PlanBundle#FILE}
     */
    public void submitJob(String contextInstanceId, String childContextName, String jobIdentifier, String type)
    {
        if (agents == null)
        {
            throw new IllegalStateException("submitJob: no way to reach the agents was given (SchedulerApi.reachAgents)");
        }
        JsonNode instance = context(contextInstanceId);
        JsonNode job = job(instance, childContextName, jobIdentifier);
        String agentName = job.path("agentName").asString();
        AgentRest agent = agents.apply(agentName);
        String jobName = job.path("jobName").asString();
        String flow = flowName(instance, job);
        logger.info("submitting {} job {}/{} of instance {} to agent {} at {}", type, childContextName, jobName,
            contextInstanceId, agentName, agent.url());
        switch (type)
        {
            case PlanBundle.COMMAND -> {
                String registered = registeredUrl(agentName);
                agent.initiate(initiationEvent(instance, job, registered != null ? registered : agent.url()));
            }
            case PlanBundle.SCHEDULED -> agent.fireNow(agentName, flow, contextInstanceId);
            case PlanBundle.FILE -> {
                agent.dryRun(flow, true);
                agent.fireNow(agentName, flow, contextInstanceId);
                Thread.ofPlatform().daemon().name("file-job-dry-run-off").start(() -> {
                    sleep(FILE_JOB_DRY_RUN.toMillis());
                    try
                    {
                        agent.dryRun(flow, false);
                    }
                    catch (RuntimeException e)
                    {
                        logger.warn("could not turn the dry run of {} off again: {}", flow, e.getMessage());
                    }
                });
            }
            default -> throw new IllegalArgumentException("a " + type + " job cannot be submitted to an agent: "
                + childContextName + "/" + jobName);
        }
    }

    /**
     * A scheduled or file job's flow on its agent: {@code jobName_<top-level plan name>}. The agent registers each
     * such job's flow under the plan's name (SchedulerJob#getAggregateJobName, as the plan was uploaded), whatever
     * child plans the job is in. The job's own {@code contextName} is not used: on the live instance the dashboard's
     * Hold All, Release All, Disable All and Enable All on a child plan set it to the child plan's name.
     */
    static String flowName(JsonNode instance, JsonNode job)
    {
        String plan = instance.hasNonNull("name") && !instance.path("name").asString().isBlank()
            ? instance.path("name").asString() : job.path("contextName").asString();
        return job.path("jobName").asString() + "_" + plan;
    }

    /**
     * The job of the instance (as {@link #context} gives it) with the identifier, in the child plan of that name
     * (any depth; the instance itself when it has that name).
     */
    static JsonNode job(JsonNode instance, String childContextName, String jobIdentifier)
    {
        JsonNode child = findContext(instance, childContextName);
        if (child == null)
        {
            throw new IllegalStateException("no child plan " + childContextName + " in instance " + instance.path("id").asString());
        }
        for (JsonNode job : child.path("scheduledJobs"))
        {
            String identifier = job.hasNonNull("identifier") ? job.path("identifier").asString()
                : job.path("agentName").asString() + "-" + job.path("jobName").asString();
            if (jobIdentifier.equals(identifier))
            {
                return job;
            }
        }
        throw new IllegalStateException("no job " + jobIdentifier + " in " + childContextName + " of instance "
            + instance.path("id").asString());
    }

    private static JsonNode findContext(JsonNode context, String name)
    {
        if (name.equals(context.path("name").asString()))
        {
            return context;
        }
        for (JsonNode child : context.path("contexts"))
        {
            JsonNode found = findContext(child, name);
            if (found != null)
            {
                return found;
            }
        }
        return null;
    }

    /**
     * The SchedulerJobInitiationEvent the dashboard's command job submission dialog sends the agent
     * (InternalEventDrivenJobSubmissionDialog#createSchedulerJobInitiationEvent): the job itself, the plan and
     * instance, and for each parameter the job takes the instance's parameter of that name, else the job's default.
     *
     * @param instance the instance, as {@link #context} gives it
     * @param job      the command job, one of its scheduledJobs
     * @param agentUrl the url the agent is registered with
     */
    static String initiationEvent(JsonNode instance, JsonNode job, String agentUrl)
    {
        Map<String, JsonNode> instanceParameters = new LinkedHashMap<>();
        instance.path("contextParameters").forEach(p -> instanceParameters.put(p.path("name").asString(), p));
        List<Object> parameters = new ArrayList<>();
        for (JsonNode p : job.path("contextParameters"))
        {
            String name = p.path("name").asString();
            if (instanceParameters.containsKey(name))
            {
                parameters.add(instanceParameters.get(name));
            }
            else
            {
                Map<String, Object> parameter = new LinkedHashMap<>();
                parameter.put("name", name);
                parameter.put("value", p.hasNonNull("defaultValue") ? p.path("defaultValue").asString() : null);
                parameters.add(parameter);
            }
        }
        Object children;
        if (job.hasNonNull("childContextNames") && job.path("targetResidingContextOnly").asBoolean(false))
        {
            children = List.of(job.path("childContextName").asString());
        }
        else
        {
            children = job.hasNonNull("childContextNames") ? job.path("childContextNames") : null;
        }
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("agentName", job.path("agentName").asString());
        event.put("jobName", job.path("jobName").asString());
        event.put("contextName", instance.path("name").asString());
        event.put("contextInstanceId", instance.path("id").asString());
        event.put("contextParameters", parameters);
        event.put("agentUrl", agentUrl);
        // the job as it is, but with the plan's name as its contextName: after a Hold All on its child plan, the live
        // instance has the child plan's name there (see flowName)
        JsonNode sent = job;
        if (instance.hasNonNull("name") && job instanceof tools.jackson.databind.node.ObjectNode object)
        {
            sent = object.deepCopy().put("contextName", instance.path("name").asString());
        }
        event.put("internalEventDrivenJob", sent);
        event.put("childContextNames", children);
        return JSON.writeValueAsString(event);
    }

    private static void sleep(long millis)
    {
        try
        {
            Thread.sleep(millis);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        }
    }
}
