package org.ikasan.testharness.scheduler;

import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent.Outcome;
import org.ikasan.testharness.scheduler.PlanBundle.JobRef;
import org.ikasan.testharness.support.Scenario;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * One run of a job plan instance, as a scenario of expectations/scheduler/plan-runs/*.yaml describes it (README,
 * "Your own job plans"): which jobs fire, how chosen jobs end, operator steps on the way, and what must have happened.
 * <pre>
 * input:
 *   plan: NIGHTLY
 *   parameters: { BUSINESS_DATE: "2026-01-02" }
 *   outcomes: { extract: { fail: 2 }, reconcile: running }      # jobs not listed succeed
 *   steps:
 *     - fire: startOfDay
 *     - expect: { jobs: { extract: ERROR }, notRun: [publish] }
 *     - reset: extract
 *     - outcome: { extract: succeed }
 *     - submit: extract
 *     - complete: reconcile
 * expect:
 *   instance: ENDED
 *   jobs: { publish: COMPLETE }
 *   otherJobs: COMPLETE
 *   before: [[extract, publish]]
 *   notRun: []
 *   sent: { publish: { parameters: { BUSINESS_DATE: "2026-01-02" }, contains: [some text] } }
 * </pre>
 * {@link #parse} checks a scenario against the plan's bundle without running anything (it is what {@code validate}
 * reports); {@link #execute} runs it against a live instance.
 */
public final class PlanRun
{
    /** Operator actions on one job, by step name, and the REST action each is ({@code /rest/contextMachine/{id}/...}). */
    private static final Map<String, String> JOB_ACTIONS = Map.of("hold", "hold", "release", "release", "skip", "skip",
        "disable", "disable", "reinstate", "reinstateDisabled", "reset", "reset");
    private static final Set<String> STEPS = Set.of("fire", "submit", "hold", "release", "skip", "disable", "reinstate",
        "reset", "holdAll", "releaseAll", "globalEvent", "outcome", "complete", "expect");
    /** Statuses of a job the agent was never asked to run. */
    private static final Set<String> RAN = Set.of("RUNNING", "COMPLETE", "ERROR");

    /** What the run needs of the instance's page: the parts of the dashboard that have no REST call. */
    public interface Ui
    {
        /** Submit a job by hand from the Job Instances grid. */
        void submit(JobRef job);

        /** The status of every job as the Job Instances grid shows it, by {@code CHILD/jobName}. */
        Map<String, String> statuses();
    }

    /**
     * How a run waits and submits.
     *
     * @param timeout       how long each wait for statuses lasts (run.planRunTimeoutSeconds, not scaled)
     * @param submitViaRest on a real agent, whether fire and submit steps call the agent's REST endpoints
     *                      (SchedulerApi#submitJob) rather than click Submit Job (scheduler.submitVia)
     */
    public record Settings(Duration timeout, boolean submitViaRest)
    {
        public static Settings of(org.ikasan.testharness.config.HarnessConfig config)
        {
            return new Settings(config.run().planRunTimeout(), config.scheduler().submitViaRest());
        }
    }

    /** @param outcome null for an action that has none */
    public record Step(String action, JobRef job, String text, Map<JobRef, Outcome> outcomes, Outcome outcome, Check check) {}

    /** @param sent what the agent received with a job: text its initiation must contain */
    public record Check(String instance, Map<JobRef, String> jobs, String otherJobs, List<List<JobRef>> before,
                        List<JobRef> notRun, Map<JobRef, List<String>> sent) {}

    private final String name;
    private final PlanBundle bundle;
    private final Map<String, String> parameters = new LinkedHashMap<>();
    private final Map<JobRef, Outcome> outcomes = new LinkedHashMap<>();
    private final List<Step> steps = new ArrayList<>();
    private Check expect;
    private final List<String> problems = new ArrayList<>();

    private PlanRun(String name, PlanBundle bundle)
    {
        this.name = name;
        this.bundle = bundle;
    }

    public String plan()
    {
        return bundle.plan();
    }

    public PlanBundle bundle()
    {
        return bundle;
    }

    /** The parameters the instance is created with; empty for the plan's own. */
    public Map<String, String> parameters()
    {
        return parameters;
    }

    /** What is wrong with the scenario; empty when it can be run. */
    public List<String> problems()
    {
        return problems;
    }

    /** Why a plan run scenario cannot run with no scheduler agent at all. */
    public static final String NEEDS_AN_AGENT = "needs a scheduler agent (scheduler.agent)";
    /** Why a plan run scenario that decides how jobs end cannot run without the fake agent. */
    public static final String NEEDS_THE_FAKE_AGENT =
        "the scenario decides how jobs end (outcomes, outcome, complete): on a real agent the commands decide";

    /**
     * Why a plan run scenario cannot run here, or null when it can: with no agent, none can; without the fake agent,
     * one that decides how jobs end ({@link #scriptsOutcomes}) cannot. A scenario that cannot be read (no plan, a
     * problem) is null: the test runs it and reports what is wrong.
     *
     * @param fakeAgent whether the fake agent runs (scheduler.agent: fake)
     */
    public static String cannotRunHere(Scenario scenario, HarnessConfig.Scheduler scheduler, boolean fakeAgent)
    {
        if (fakeAgent)
        {
            return null;
        }
        if (!scheduler.real())
        {
            return NEEDS_AN_AGENT;
        }
        String plan = planOf(scenario);
        if (plan == null)
        {
            return null;
        }
        try
        {
            PlanRun run = parse(scenario, PlanBundle.read(plan).asUploaded(scheduler));
            return run.problems().isEmpty() && run.scriptsOutcomes() ? NEEDS_THE_FAKE_AGENT : null;
        }
        catch (RuntimeException e)
        {
            return null;
        }
    }

    /** Whether the scenario decides how jobs end, which only the fake agent can do. */
    public boolean scriptsOutcomes()
    {
        return !outcomes.isEmpty() || steps.stream().anyMatch(s -> s.action().equals("outcome") || s.action().equals("complete"));
    }

    // --------------------------------------------------------------------------------------------------- parsing

    /** The plan a scenario names ({@code input.plan}), or null. */
    public static String planOf(Scenario scenario)
    {
        Object plan = scenario.input().get("plan");
        return plan == null ? null : String.valueOf(plan);
    }

    /** Read a scenario against its plan's bundle. Problems are collected ({@link #problems()}), not thrown. */
    @SuppressWarnings("unchecked")
    public static PlanRun parse(Scenario scenario, PlanBundle bundle)
    {
        PlanRun run = new PlanRun(scenario.name(), bundle);
        Map<String, Object> input = scenario.input();
        for (String key : input.keySet())
        {
            if (!Set.of("plan", "parameters", "outcomes", "steps").contains(key))
            {
                run.problems.add("input." + key + " is not known (plan, parameters, outcomes, steps)");
            }
        }
        if (input.get("parameters") instanceof Map<?, ?> parameters)
        {
            parameters.forEach((k, v) -> run.parameters.put(String.valueOf(k), String.valueOf(v)));
        }
        run.outcomes.putAll(run.outcomes("input.outcomes", input.get("outcomes")));

        Object steps = input.get("steps");
        if (steps != null && !(steps instanceof List<?>))
        {
            run.problems.add("input.steps must be a list");
        }
        else if (steps != null)
        {
            int n = 0;
            for (Object o : (List<Object>) steps)
            {
                n++;
                String where = "step " + n;
                if (!(o instanceof Map<?, ?> step) || step.size() != 1)
                {
                    run.problems.add(where + " must be one action, e.g. '- fire: jobName': " + o);
                    continue;
                }
                String action = String.valueOf(step.keySet().iterator().next());
                Object value = step.values().iterator().next();
                where += " (" + action + ")";
                if (!STEPS.contains(action))
                {
                    run.problems.add(where + " is not a step; the steps are " + new java.util.TreeSet<>(STEPS));
                    continue;
                }
                run.steps.add(run.step(where, action, value));
            }
        }
        run.expect = run.check("expect", scenario.expect(), true);
        return run;
    }

    private Step step(String where, String action, Object value)
    {
        switch (action)
        {
            case "expect":
                return new Step(action, null, null, null, null, check(where, value, false));
            case "outcome":
                return new Step(action, null, null, outcomes(where, value), null, null);
            case "globalEvent":
                return new Step(action, null, String.valueOf(value), null, null, null);
            case "holdAll", "releaseAll":
                // a child plan's name, or true for every child plan
                return new Step(action, null, Boolean.TRUE.equals(value) ? null : String.valueOf(value), null, null, null);
            case "complete":
                if (value instanceof Map<?, ?> m)
                {
                    Outcome outcome = m.containsKey("fail") ? Outcome.fail(number(where, m.get("fail"))) : Outcome.succeed();
                    return new Step(action, job(where, m.get("job")), null, null, outcome, null);
                }
                return new Step(action, job(where, value), null, null, Outcome.succeed(), null);
            default:
                JobRef job = job(where, value);
                if (action.equals("fire") && job != null && !job.job().agentFired())
                {
                    problems.add(where + ": " + job + " is not a job the agent fires (a scheduled or file job): use 'submit'");
                }
                return new Step(action, job, null, null, null, null);
        }
    }

    private JobRef job(String where, Object ref)
    {
        if (ref == null)
        {
            problems.add(where + ": no job is named");
            return null;
        }
        try
        {
            return bundle.job(String.valueOf(ref));
        }
        catch (IllegalArgumentException e)
        {
            problems.add(where + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * A job the dashboard sends to the agent: only command jobs are. The order jobs are sent in, and what is sent
     * with them, cannot be stated for a job the agent fires itself (a scheduled or file job).
     */
    private JobRef commandJob(String where, Object ref)
    {
        JobRef job = job(where, ref);
        if (job != null && !PlanBundle.COMMAND.equals(job.job().type()))
        {
            problems.add(where + ": " + job + " is not a command job, so it is never sent to the agent: name command jobs only");
            return null;
        }
        return job;
    }

    private int number(String where, Object value)
    {
        try
        {
            return Integer.parseInt(String.valueOf(value).trim());
        }
        catch (NumberFormatException e)
        {
            problems.add(where + ": '" + value + "' is not a return code");
            return 1;
        }
    }

    /** {@code job: succeed | running | { fail: N }} */
    private Map<JobRef, Outcome> outcomes(String where, Object value)
    {
        Map<JobRef, Outcome> out = new LinkedHashMap<>();
        if (value == null)
        {
            return out;
        }
        if (!(value instanceof Map<?, ?> map))
        {
            problems.add(where + " must map jobs to outcomes: succeed, running or { fail: <return code> }");
            return out;
        }
        map.forEach((ref, how) -> {
            JobRef job = job(where, ref);
            Outcome outcome;
            if (how instanceof Map<?, ?> m && m.containsKey("fail"))
            {
                outcome = Outcome.fail(number(where, m.get("fail")));
            }
            else if ("succeed".equals(how))
            {
                outcome = Outcome.succeed();
            }
            else if ("running".equals(how))
            {
                outcome = Outcome.runUntilCompleted();
            }
            else
            {
                problems.add(where + ": outcome of " + ref + " is '" + how + "'; it can be succeed, running or { fail: <return code> }");
                return;
            }
            if (job != null && !PlanBundle.COMMAND.equals(job.job().type()))
            {
                problems.add(where + ": " + job + " is not a command job, so the agent is never asked to run it");
            }
            else if (job != null)
            {
                out.put(job, outcome);
            }
        });
        return out;
    }

    private String status(String where, Object value)
    {
        String status = String.valueOf(value).trim().replace(' ', '_');
        if (!status.matches("[A-Z][A-Z_]*"))
        {
            problems.add(where + ": '" + value + "' is not a status (e.g. WAITING, RUNNING, COMPLETE, ERROR, ON_HOLD, SKIPPED_COMPLETE)");
        }
        return status;
    }

    @SuppressWarnings("unchecked")
    private Check check(String where, Object value, boolean last)
    {
        Map<JobRef, String> jobs = new LinkedHashMap<>();
        List<List<JobRef>> before = new ArrayList<>();
        List<JobRef> notRun = new ArrayList<>();
        Map<JobRef, List<String>> sent = new LinkedHashMap<>();
        if (value == null)
        {
            return new Check(null, jobs, null, before, notRun, sent);
        }
        if (!(value instanceof Map<?, ?> map))
        {
            problems.add(where + " must be a map: instance, jobs, otherJobs, before, notRun, sent");
            return new Check(null, jobs, null, before, notRun, sent);
        }
        for (Object key : map.keySet())
        {
            if (!Set.of("instance", "jobs", "otherJobs", "before", "notRun", "sent").contains(String.valueOf(key)))
            {
                problems.add(where + "." + key + " is not known (instance, jobs, otherJobs, before, notRun, sent)");
            }
        }
        String instance = map.get("instance") == null ? null : status(where + ".instance", map.get("instance"));
        String otherJobs = map.get("otherJobs") == null ? null : status(where + ".otherJobs", map.get("otherJobs"));
        if (map.get("jobs") instanceof Map<?, ?> named)
        {
            named.forEach((ref, status) -> {
                JobRef job = job(where + ".jobs", ref);
                if (job != null)
                {
                    jobs.put(job, status(where + ".jobs." + ref, status));
                }
            });
        }
        else if (map.get("jobs") != null)
        {
            problems.add(where + ".jobs must map jobs to statuses");
        }
        if (map.get("before") instanceof List<?> chains)
        {
            for (Object chain : chains)
            {
                if (!(chain instanceof List<?> names) || names.size() < 2)
                {
                    problems.add(where + ".before: each entry is a list of two or more jobs, in the order they are sent: " + chain);
                    continue;
                }
                List<JobRef> refs = new ArrayList<>();
                names.forEach(n -> refs.add(commandJob(where + ".before", n)));
                if (!refs.contains(null))
                {
                    before.add(refs);
                }
            }
        }
        if (map.get("notRun") instanceof List<?> names)
        {
            names.forEach(n -> {
                JobRef job = job(where + ".notRun", n);
                if (job != null)
                {
                    notRun.add(job);
                }
            });
        }
        if (map.get("sent") instanceof Map<?, ?> bySent)
        {
            bySent.forEach((ref, what) -> {
                JobRef job = commandJob(where + ".sent", ref);
                List<String> texts = new ArrayList<>();
                if (what instanceof Map<?, ?> w)
                {
                    if (w.get("parameters") instanceof Map<?, ?> p)
                    {
                        p.forEach((k, v) -> {
                            texts.add(String.valueOf(k));
                            texts.add(String.valueOf(v));
                        });
                    }
                    if (w.get("contains") instanceof List<?> c)
                    {
                        c.forEach(t -> texts.add(String.valueOf(t)));
                    }
                }
                if (texts.isEmpty())
                {
                    problems.add(where + ".sent." + ref + " needs parameters: { NAME: value } or contains: [text]");
                }
                else if (job != null)
                {
                    sent.put(job, texts);
                }
            });
        }
        return new Check(instance, jobs, otherJobs, before, notRun, sent);
    }

    // ------------------------------------------------------------------------------------------------- execution

    /**
     * Run the scenario against a live instance of the plan.
     *
     * @param agent the fake agent, or null when a real agent runs the jobs (the scenario then may not script outcomes)
     */
    public void execute(String instanceId, SchedulerApi api, FakeSchedulerAgent agent, Ui ui)
    {
        execute(instanceId, api, agent, ui, null);
    }

    /**
     * As {@link #execute(String, SchedulerApi, FakeSchedulerAgent, Ui)}, waiting and submitting as the settings say
     * (null: as the harness's configuration says).
     */
    public void execute(String instanceId, SchedulerApi api, FakeSchedulerAgent agent, Ui ui, Settings settings)
    {
        if (!problems.isEmpty())
        {
            throw new IllegalArgumentException("scenario '" + name + "': " + String.join("; ", problems));
        }
        Settings how = settings != null ? settings : Settings.of(org.ikasan.testharness.config.ConfigLoader.get());
        Execution run = new Execution(instanceId, api, agent, ui, how);
        try
        {
            if (agent != null)
            {
                outcomes.forEach((job, outcome) -> agent.script(instanceId, job.job().name(), outcome));
            }
            int n = 0;
            for (Step step : steps)
            {
                n++;
                run.step("step " + n + " (" + step.action() + ")", step);
            }
            run.check("expect", expect, true);
        }
        finally
        {
            if (agent != null)
            {
                // let anything still "running" finish, so no job is left holding a lock or an agent thread
                outcomes.forEach((job, outcome) -> {
                    if (outcome instanceof Outcome.RunUntilCompleted)
                    {
                        if (agent.isRunning(instanceId, job.job().name()))
                        {
                            agent.complete(instanceId, job.job().name(), Outcome.succeed());
                        }
                    }
                });
                agent.clearScripts(instanceId);
            }
        }
    }

    private final class Execution
    {
        private final Duration wait;
        private final boolean submitViaRest;
        private final String instanceId;
        private final SchedulerApi api;
        private final FakeSchedulerAgent agent;
        private final Ui ui;

        Execution(String instanceId, SchedulerApi api, FakeSchedulerAgent agent, Ui ui, Settings settings)
        {
            this.instanceId = instanceId;
            this.api = api;
            this.agent = agent;
            this.ui = ui;
            this.wait = settings.timeout();
            this.submitViaRest = settings.submitViaRest();
        }

        /**
         * Submit a job by hand: on a real agent over its REST endpoints, as Submit Job calls them (scheduler.submitVia
         * rest), otherwise by clicking Submit Job on the instance's page.
         */
        private void submit(JobRef job)
        {
            if (agent == null && submitViaRest)
            {
                api.submitJob(instanceId, job.child(), job.job().identifier(), job.job().type());
            }
            else
            {
                ui.submit(job);
            }
        }

        void step(String where, Step step)
        {
            switch (step.action())
            {
                case "fire" -> {
                    if (agent == null)
                    {
                        // a real agent fires the job itself when its time comes: submit it by hand instead
                        submit(step.job());
                    }
                    else
                    {
                        agent.fireJob(step.job().job().agent(), plan(), instanceId, step.job().job().name(),
                            step.job().job().children(), Outcome.succeed());
                    }
                }
                case "submit" -> submit(step.job());
                case "globalEvent" -> api.raiseGlobalEvent(step.text());
                case "holdAll", "releaseAll" -> {
                    List<String> children = step.text() != null ? List.of(step.text())
                        : bundle.refs().stream().map(JobRef::child).distinct().toList();
                    children.forEach(child -> api.jobAction(instanceId, step.action() + "Jobs", null, child));
                }
                case "outcome" -> step.outcomes().forEach((job, outcome) -> agent.script(instanceId, job.job().name(), outcome));
                case "complete" -> {
                    await(where, Map.of(step.job(), "RUNNING"));
                    complete(where, step.job(), step.outcome());
                }
                case "expect" -> check(where, step.check(), false);
                default -> api.jobAction(instanceId, JOB_ACTIONS.get(step.action()), step.job().job().identifier(), step.job().child());
            }
        }

        void check(String where, Check check, boolean last)
        {
            if (check.instance() != null)
            {
                try
                {
                    api.waitForInstance(instanceId, check.instance(), wait);
                }
                catch (AssertionError e)
                {
                    throw new AssertionError(where + ": " + e.getMessage() + "\n" + report(), e);
                }
            }
            Map<JobRef, String> wanted = new LinkedHashMap<>(check.jobs());
            if (check.otherJobs() != null)
            {
                bundle.refs().stream().filter(r -> !PlanBundle.GLOBAL.equals(r.job().type()))
                    .forEach(r -> wanted.putIfAbsent(r, check.otherJobs()));
            }
            await(where, wanted);

            List<String> order = sentToAgent();
            for (JobRef job : check.notRun())
            {
                if (agent != null ? order.contains(job.job().name()) : RAN.contains(status(job)))
                {
                    throw new AssertionError(where + ": " + job + " must not have run, but it did\n" + report());
                }
            }
            if (agent == null)
            {
                // a real agent keeps no record the harness can read of what it was sent, or in which order
                return;
            }
            for (List<JobRef> chain : check.before())
            {
                int previous = -1;
                for (JobRef job : chain)
                {
                    int at = order.indexOf(job.job().name());
                    if (at < 0 || at < previous)
                    {
                        throw new AssertionError(where + ": expected the agent to be sent " + chain.stream().map(j -> j.job().name()).toList()
                            + " in that order" + (at < 0 ? ", but " + job + " was not sent" : "") + "\n" + report());
                    }
                    previous = at;
                }
            }
            check.sent().forEach((job, texts) -> {
                String initiation = String.valueOf(agent.awaitInitiation(instanceId, job.job().name(), wait));
                for (String text : texts)
                {
                    if (!initiation.contains(text))
                    {
                        throw new AssertionError(where + ": what the agent was sent with " + job + " does not contain '" + text
                            + "': " + initiation);
                    }
                }
            });
        }

        /** Wait until every named job has its status. */
        private void await(String where, Map<JobRef, String> wanted)
        {
            long deadline = System.nanoTime() + wait.toNanos();
            Map<JobRef, String> wrong = new LinkedHashMap<>();
            do
            {
                wrong.clear();
                // the grid is only read when the instance has ended (the api then no longer has its jobs)
                Map<String, String> shown = null;
                for (Map.Entry<JobRef, String> e : wanted.entrySet())
                {
                    String status = api.jobStatus(instanceId, e.getKey().child(), e.getKey().job().identifier()).orElse(null);
                    if (status == null)
                    {
                        shown = shown == null ? ui.statuses() : shown;
                        status = shown.get(e.getKey().toString());
                    }
                    if (!Objects.equals(e.getValue(), status))
                    {
                        wrong.put(e.getKey(), status);
                    }
                }
                if (wrong.isEmpty())
                {
                    return;
                }
                sleep(500);
            }
            while (System.nanoTime() < deadline);
            StringBuilder message = new StringBuilder(where + ": after " + wait.toSeconds() + "s");
            wrong.forEach((job, status) -> message.append("\n  ").append(job).append(" is ").append(status)
                .append(", expected ").append(wanted.get(job)));
            throw new AssertionError(message + "\n" + report());
        }

        private void complete(String where, JobRef job, Outcome outcome)
        {
            try
            {
                // the agent waits a moment for a job it has only just been sent
                agent.complete(instanceId, job.job().name(), outcome);
            }
            catch (IllegalStateException notRunning)
            {
                throw new AssertionError(where + ": " + job + " is not running on the agent, so it cannot be completed. "
                    + "Give it the outcome 'running' (input.outcomes) so that it waits for this step.\n" + report());
            }
        }

        private String status(JobRef job)
        {
            return api.jobStatus(instanceId, job.child(), job.job().identifier()).orElseGet(() -> ui.statuses().get(job.toString()));
        }

        private List<String> sentToAgent()
        {
            return agent == null ? List.of()
                // a skipped job is still sent, flagged skipped, so that the agent reports it without running it
                : agent.initiations(instanceId).stream().filter(i -> !Boolean.TRUE.equals(i.get("skipped")))
                    .map(i -> String.valueOf(i.get("jobName"))).toList();
        }

        /** Where the instance stands: for the failure message. */
        private String report()
        {
            Map<String, String> statuses = new TreeMap<>();
            Map<String, String> shown = null;
            for (JobRef job : bundle.refs())
            {
                String status = api.jobStatus(instanceId, job.child(), job.job().identifier()).orElse(null);
                if (status == null)
                {
                    try
                    {
                        shown = shown == null ? ui.statuses() : shown;
                        status = shown.get(job.toString());
                    }
                    catch (RuntimeException | AssertionError e)
                    {
                        status = "?";
                    }
                }
                statuses.put(job.toString(), status);
            }
            StringBuilder report = new StringBuilder("instance " + instanceId + " of " + plan() + " is "
                + api.instanceStatus(instanceId).orElse("ENDED") + "; its jobs:");
            statuses.forEach((job, status) -> report.append("\n  ").append(job).append(": ").append(status));
            if (agent != null)
            {
                report.append("\nsent to the agent, in order: ").append(sentToAgent());
            }
            return report.toString();
        }

        private void sleep(long millis)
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
}
