package org.ikasan.testharness.junit;

import org.ikasan.testharness.support.Timeouts;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.pages.LoginPage;
import org.ikasan.testharness.scheduler.FakeSchedulerAgent;
import org.ikasan.testharness.scheduler.SchedulerApi;
import org.ikasan.testharness.support.DashboardApi;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.support.Baseline;
import org.ikasan.testharness.support.Compose;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * State shared by every test in the run: the configuration, the baseline (established once), the Playwright
 * browser and the logged-in session that tests reuse. Closed by JUnit when the run ends.
 * <p>
 * {@code HARNESS_SKIP_BASELINE=true} (or {@code -Dharness.skipBaseline=true}) reuses whatever is running, which
 * is handy while writing tests.
 */
public final class HarnessSession implements AutoCloseable
{
    private static final Logger logger = LoggerFactory.getLogger(HarnessSession.class);
    private static volatile HarnessSession current;

    private final HarnessConfig config;
    private final Clock clock;
    private final Map<String, Integer> seeded;
    private final Playwright playwright;
    private final Browser browser;
    private final String authenticatedState;
    private final SchedulerApi schedulerApi;
    private final FakeSchedulerAgent fakeAgent;
    private String storeVersion;
    private final Map<String, String> personaStates = new java.util.HashMap<>();
    /** The job plans the run's tests used, disabled at its end (scheduler.disablePlansWhenDone). */
    private final java.util.Set<String> plansUsed = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private org.ikasan.testharness.support.Personas.Definitions personas;

    /** @param env the harness environment (e.g. compose-solr), or null for the process's (HARNESS_ENV, ...) */
    HarnessSession(String env)
    {
        this.config = ConfigLoader.get(env);
        logger.info("harness env '{}', backend {}, dashboard {}", config.env(), config.backend(), config.dashboard().url());

        boolean skipBaseline = "true".equalsIgnoreCase(System.getenv("HARNESS_SKIP_BASELINE"))
            || Boolean.getBoolean("harness.skipBaseline");
        if (skipBaseline && ("all".equals(System.getenv("HARNESS_ENV")) || "all".equals(System.getProperty("harness.env"))))
        {
            // the stack holds one backend at a time: after a run on both, only the last one's is still up
            throw new IllegalStateException("HARNESS_SKIP_BASELINE cannot be used with -Dharness.env=all: the stack only "
                + "holds the last backend. Reuse a stack with a single backend (-Dharness.env=compose-mongo|compose-solr).");
        }
        if (skipBaseline)
        {
            logger.info("HARNESS_SKIP_BASELINE set: using the running environment as is");
            if (org.ikasan.testharness.support.DashboardProcess.enabled(config) && !config.compose().enabled())
            {
                // a dashboard process ends with the JVM that started it: start one on the seeded data if none is up
                org.ikasan.testharness.support.DashboardProcess.ensureRunning(config);
                org.ikasan.testharness.support.DashboardApi.waitForDashboard(config);
            }
            // reuse the anchor the running data was seeded with, so exact timestamps in expectations still match
            this.clock = Baseline.seededClock(config);
            this.storeVersion = Baseline.storeVersion(config);
            logger.info("time tokens anchored at {}", java.time.Instant.ofEpochMilli(clock.anchor()));
            this.seeded = Map.of();
        }
        else
        {
            Baseline.Result result = Baseline.establish(config);
            this.clock = result.clock();
            this.seeded = result.seeded();
            this.storeVersion = result.storeVersion();
        }

        // Scheduler agent: it must be registered before any job plan instance exists, because an instance captures
        // the agents' urls when it is built.
        this.schedulerApi = new SchedulerApi(new DashboardApi(config));
        HarnessConfig.Scheduler scheduler = config.scheduler();
        this.schedulerApi.reachAgents(agentRest(config, schedulerApi));
        if (!scheduler.real() && config.compose().enabled())
        {
            new Compose(config).removeAgent();
        }
        if (scheduler.fake())
        {
            this.fakeAgent = new FakeSchedulerAgent(scheduler.agentName(), scheduler.fakeAgentPort(),
                config.dashboard().restUsername(), config.dashboard().restPassword(), new DashboardApi(config)).start();
            this.fakeAgent.outcomesFromCommandLine(scheduler.outcomesFromCommandLine());
            // the fake agent stands in for every agent the project's job plans name (data/jobplans), under the name
            // each runs as here (scheduler.agents)
            java.util.Set<String> agents = new java.util.TreeSet<>(java.util.Set.of(scheduler.agentName()));
            org.ikasan.testharness.scheduler.PlanBundle.plans().forEach(plan ->
                org.ikasan.testharness.scheduler.PlanBundle.read(plan).agents().forEach(a -> agents.add(scheduler.agent(a))));
            agents.forEach(agent ->
                schedulerApi.registerAgent(agent, scheduler.fakeAgentUrl(), "Test harness fake scheduler agent"));
            logger.info("fake scheduler agent registered as {} at {}", agents, scheduler.fakeAgentUrl());
        }
        else
        {
            this.fakeAgent = null;
            if (scheduler.real())
            {
                if (config.compose().enabled() && !skipBaseline)
                {
                    new Compose(config).upAgent();
                }
                // the agent registers itself (with its flows) on start; wait for that rather than overwrite it
                // plans uploaded as they are (planAgents: keep) need every agent they name
                java.util.Set<String> agents = org.ikasan.testharness.scheduler.PlanBundle.agentsNeeded(scheduler);
                boolean restarted = !config.compose().enabled() && !skipBaseline && config.seed().enabled();
                if (restarted)
                {
                    // an installed agent (remote-*): the wipe removed its registration, and it registers on start
                    org.ikasan.testharness.support.RestartCommand.restartAgent(config,
                        () -> schedulerApi.missingAgents(agents, scheduler.realAgentUrl()).isEmpty());
                }
                schedulerApi.awaitAgentsRegistered(agents, scheduler.realAgentUrl(),
                    Timeouts.of(java.time.Duration.ofSeconds(Math.max(120, config.dashboard().restartTimeoutSeconds()))));
                logger.info("real scheduler agents {} registered{}", agents,
                    scheduler.realAgentUrl().isBlank() ? "" : " at " + scheduler.realAgentUrl());
                if (restarted)
                {
                    awaitAgentsAnswer(config, agents, agentRest(config, schedulerApi));
                }
            }
        }

        PlaywrightAssertions.setDefaultAssertionTimeout(Timeouts.millis(config.run().expectTimeoutSeconds() * 1000.0));
        this.playwright = Playwright.create();
        BrowserType type = switch (config.run().browser())
        {
            case "firefox" -> playwright.firefox();
            case "webkit" -> playwright.webkit();
            default -> playwright.chromium();
        };
        this.browser = type.launch(new BrowserType.LaunchOptions()
            .setHeadless(config.run().headless())
            .setSlowMo(config.run().slowMoMillis()));
        this.authenticatedState = login();
        current = this;
    }

    /**
     * The session of this run. Available once the first {@link HarnessTest} class has started, which includes
     * static {@code @MethodSource} factories (JUnit calls them after the extension's beforeAll).
     */
    public static HarnessSession current()
    {
        if (current == null)
        {
            throw new IllegalStateException("No harness session yet - is the test class annotated with @HarnessTest?");
        }
        return current;
    }

    /** Log in through the UI once; tests start from this session instead of logging in themselves. */
    private String login()
    {
        checkBrowserZone();
        return login(config.dashboard().username(), config.dashboard().password());
    }

    /**
     * Stop at the start, with the fix, when the browser names its time zone differently from the harness: the
     * dashboard shows the browser's name in every timestamp, so every expected timestamp would differ. The browser
     * renames old zone names (US/Eastern becomes America/New_York); UTC is handled by {@link HarnessConfig.Run#zone()}.
     */
    private void checkBrowserZone()
    {
        String expected = config.run().zone().getId();
        try (BrowserContext context = newContext(null))
        {
            Object reported = context.newPage().evaluate("Intl.DateTimeFormat().resolvedOptions().timeZone");
            if (!expected.equals(reported))
            {
                throw new IllegalStateException("The browser reports the time zone " + expected + " as '" + reported
                    + "', and the dashboard would show that name in every timestamp. Set run.timezone (or HARNESS_RUN_TIMEZONE) to '"
                    + reported + "'.");
            }
        }
    }

    private String login(String username, String password)
    {
        try (BrowserContext context = newContext(null))
        {
            Page page = context.newPage();
            LoginPage loginPage = new LoginPage(page).open();
            loginPage.login(username, password);
            page.waitForURL(url -> !url.contains("/login"));
            return context.storageState();
        }
    }

    /**
     * The logged in browser state of a persona ({@code data/personas.yaml}): the personas are written to the store the
     * first time one is asked for (the dashboard has created its baseline policies by then), and each logs in once.
     */
    public synchronized String authenticatedState(String persona)
    {
        if (personas == null)
        {
            personas = org.ikasan.testharness.support.Personas.load();
            org.ikasan.testharness.support.Personas.seed(config, personas);
            logger.info("seeded personas {}", personas.personas().keySet());
        }
        if (!personas.personas().containsKey(persona))
        {
            throw new IllegalArgumentException("Unknown persona '" + persona + "'; " + org.ikasan.testharness.support.Personas.FILE
                + " defines " + personas.personas().keySet());
        }
        return personaStates.computeIfAbsent(persona, name -> login(name, personas.password()));
    }

    /**
     * Make a test's browser context the persona's, before its first navigation: for tests that take the persona from
     * a scenario, which {@link LoginAs} (an annotation) cannot name. The persona's session cookies replace the
     * context's.
     */
    public void loginAs(BrowserContext context, String persona)
    {
        tools.jackson.databind.JsonNode state = tools.jackson.databind.json.JsonMapper.builder().build()
            .readTree(authenticatedState(persona));
        java.util.List<com.microsoft.playwright.options.Cookie> cookies = new java.util.ArrayList<>();
        for (tools.jackson.databind.JsonNode c : state.path("cookies"))
        {
            com.microsoft.playwright.options.Cookie cookie = new com.microsoft.playwright.options.Cookie(
                c.path("name").asString(), c.path("value").asString())
                .setDomain(c.path("domain").asString()).setPath(c.path("path").asString())
                .setHttpOnly(c.path("httpOnly").asBoolean(false)).setSecure(c.path("secure").asBoolean(false));
            if (c.path("expires").asDouble(-1) > 0)
            {
                cookie.setExpires(c.path("expires").asDouble());
            }
            String sameSite = c.path("sameSite").asString("");
            if (!sameSite.isEmpty())
            {
                cookie.setSameSite(com.microsoft.playwright.options.SameSiteAttribute.valueOf(sameSite.toUpperCase(java.util.Locale.ROOT)));
            }
            cookies.add(cookie);
        }
        context.clearCookies();
        context.addCookies(cookies);
    }

    /**
     * A new browser context with the harness settings (base url, viewport, timeouts). Pass null for a context
     * that is not logged in. The caller closes it.
     */
    public BrowserContext newContext(String storageState)
    {
        Browser.NewContextOptions options = new Browser.NewContextOptions()
            .setBaseURL(config.dashboard().url())
            .setViewportSize(1600, 1000)
            .setAcceptDownloads(true)
            // the dashboard shows times in the browser's zone (captured at login); pin it so expectations are exact
            .setTimezoneId(config.run().zone().getId())
            // opt-in: a dashboard certificate the browser cannot check (run.ignoreHttpsErrors)
            .setIgnoreHTTPSErrors(config.run().ignoreHttpsErrors());
        if (storageState != null)
        {
            options.setStorageState(storageState);
        }
        BrowserContext context = browser.newContext(options);
        context.addInitScript(org.ikasan.testharness.support.Vaadin.NOTIFICATION_RECORDER);
        context.addInitScript(org.ikasan.testharness.support.Vaadin.PUSH_RECORDER);
        context.setDefaultTimeout(Timeouts.millis(config.run().timeoutSeconds() * 1000.0));
        context.setDefaultNavigationTimeout(Timeouts.millis(config.run().timeoutSeconds() * 1000.0));
        return context;
    }

    public HarnessConfig config()
    {
        return config;
    }

    /** The clock the dataset was seeded with: resolve expectation time tokens with it. */
    public Clock clock()
    {
        return clock;
    }

    public Map<String, Integer> seeded()
    {
        return seeded;
    }

    public String authenticatedState()
    {
        return authenticatedState;
    }

    /** The dashboard's scheduler REST api. */
    /**
     * How SchedulerApi#submitJob reaches an agent: the fake agent in this JVM; otherwise scheduler.agentRestUrl, or
     * when it is empty the url the agent registered with the dashboard. As the user, scheduler.agentRestUsername /
     * agentRestPassword, or when empty the dashboard's REST user (the dashboard sends its own, rest.module.username).
     */
    static java.util.function.Function<String, org.ikasan.testharness.scheduler.AgentRest> agentRest(HarnessConfig config,
                                                                                                    SchedulerApi api)
    {
        HarnessConfig.Scheduler s = config.scheduler();
        String user = blank(s.agentRestUsername()) ? config.dashboard().restUsername() : s.agentRestUsername();
        String password = blank(s.agentRestPassword()) ? config.dashboard().restPassword() : s.agentRestPassword();
        return name -> {
            String url;
            if (s.fake())
            {
                url = "http://localhost:" + s.fakeAgentPort() + "/scheduler-agent";
            }
            else if (!blank(s.agentRestUrl()))
            {
                url = s.agentRestUrl();
            }
            else
            {
                url = api.registeredUrl(name);
                if (url == null)
                {
                    throw new IllegalStateException("agent " + name + " is not registered with the dashboard, and"
                        + " scheduler.agentRestUrl is empty: the harness does not know where to reach it");
                }
            }
            return new org.ikasan.testharness.scheduler.AgentRest(url, user, password, config.run().ignoreHttpsErrors(),
                s.agentRetry());
        };
    }

    /** How often a restarted agent's url is asked whether it answers, and how long after it first does to go on. */
    static final java.time.Duration ANSWER_EVERY = java.time.Duration.ofSeconds(2);
    static final java.time.Duration ANSWER_SETTLE = java.time.Duration.ofSeconds(5);

    /**
     * After a restart, an agent registers with the dashboard some seconds before its REST takes connections: wait
     * until each agent's url (as plan runs call it) answers, within the restart timeout (dashboard.restartTimeoutSeconds).
     */
    static void awaitAgentsAnswer(HarnessConfig config, java.util.Collection<String> agents,
                                  java.util.function.Function<String, org.ikasan.testharness.scheduler.AgentRest> rest)
    {
        java.time.Duration timeout = Timeouts.seconds(config.dashboard().restartTimeoutSeconds());
        agents.forEach(agent -> rest.apply(agent).awaitAnswering(timeout, ANSWER_EVERY, ANSWER_SETTLE));
    }

    private static boolean blank(String s)
    {
        return s == null || s.isBlank();
    }

    public SchedulerApi schedulerApi()
    {
        return schedulerApi;
    }

    /** The in-JVM fake scheduler agent, when {@code scheduler.agent} is {@code fake}. */
    /** The datastore server's version (for the report), or null when it could not be asked. */
    public String storeVersion()
    {
        return storeVersion;
    }

    public java.util.Optional<FakeSchedulerAgent> fakeAgent()
    {
        return java.util.Optional.ofNullable(fakeAgent);
    }

    /** Record that a test uses the job plan (uploaded it, or found it uploaded): see {@link #plansToDisable}. */
    public void usedPlan(String plan)
    {
        plansUsed.add(plan);
    }

    /** Has no test of this run used the plan yet? */
    public boolean firstUseOfPlan(String plan)
    {
        return !plansUsed.contains(plan);
    }

    /**
     * The plans to disable once every test has finished (scheduler.disablePlansWhenDone): those the tests used, in
     * name order. None when the setting is off, or when the run tears its docker stack down (nothing is left running).
     */
    static java.util.List<String> plansToDisable(HarnessConfig config, java.util.Collection<String> used)
    {
        if (!config.scheduler().disablePlansWhenDone() || (config.compose().enabled() && config.compose().teardown()))
        {
            return java.util.List.of();
        }
        return used.stream().distinct().sorted().toList();
    }

    /**
     * Disable, on the Job Plans tab, each plan the run used that still exists and is enabled: a disabled plan starts
     * no instances, and the dashboard ends its live ones and removes its jobs from the agents. Done before the fake
     * agent stops, since the dashboard tells the agents. A plan that cannot be disabled is named in a WARN line; the
     * run's result is not changed.
     */
    private void disableUsedPlans()
    {
        java.util.List<String> plans = plansToDisable(config, plansUsed);
        if (plans.isEmpty())
        {
            return;
        }
        String health = org.ikasan.testharness.support.DashboardApi.health(config);
        if (!org.ikasan.testharness.support.DashboardApi.UP.equals(health))
        {
            logger.warn("job plans {} are left as the tests left them: the dashboard is not up ({})", plans, health);
            return;
        }
        java.util.List<String> disabled = new java.util.ArrayList<>();
        java.util.List<String> failed = new java.util.ArrayList<>();
        try (BrowserContext context = newContext(authenticatedState))
        {
            org.ikasan.testharness.pages.scheduler.JobPlansPage jobPlans =
                new org.ikasan.testharness.pages.scheduler.JobPlansPage(context.newPage()).open();
            for (String plan : plans)
            {
                try
                {
                    if (!schedulerApi.planExists(plan) || !jobPlans.isEnabled(plan))
                    {
                        continue;
                    }
                    jobPlans.setEnabled(plan, false);
                    jobPlans.refresh();
                    if (jobPlans.isEnabled(plan))
                    {
                        throw new IllegalStateException("it is still enabled after Disabled was confirmed");
                    }
                    disabled.add(plan);
                }
                catch (RuntimeException | AssertionError e)
                {
                    failed.add(plan);
                    logger.warn("could not disable job plan {}: {}", plan, e.toString());
                    jobPlans.open();
                }
            }
        }
        catch (RuntimeException e)
        {
            logger.warn("could not disable the job plans {} the run used: {}", plans, e.toString());
            return;
        }
        logger.info("every test has finished: disabled job plans {} (scheduler.disablePlansWhenDone){}", disabled,
            failed.isEmpty() ? "" : "; could not disable " + failed);
    }

    @Override
    public void close()
    {
        try
        {
            disableUsedPlans();
        }
        catch (RuntimeException e)
        {
            logger.warn("could not disable the job plans the run used: {}", e.toString());
        }
        current = null;
        try
        {
            if (fakeAgent != null)
            {
                fakeAgent.close();
            }
            browser.close();
            playwright.close();
        }
        finally
        {
            if (org.ikasan.testharness.support.DashboardProcess.enabled(config))
            {
                org.ikasan.testharness.support.DashboardProcess.stop();
            }
            if (config.compose().enabled() && config.compose().teardown())
            {
                logger.info("tearing down the compose stack");
                new Compose(config).down();
            }
        }
    }
}
