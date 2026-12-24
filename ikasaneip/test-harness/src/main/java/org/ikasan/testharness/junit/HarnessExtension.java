package org.ikasan.testharness.junit;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Tracing;
import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.pages.AdminGridPage;
import org.ikasan.testharness.pages.AppLayout;
import org.ikasan.testharness.pages.LoginPage;
import org.ikasan.testharness.pages.SearchPage;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.support.DashboardApi;
import org.ikasan.testharness.support.TagFilter;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolutionException;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.platform.commons.support.AnnotationSupport;

import java.lang.reflect.Constructor;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * JUnit 5 extension behind {@link HarnessTest}.
 * <ul>
 *     <li>establishes the baseline and starts the browser once per run ({@link HarnessSession}, kept in the
 *     root store so every test class shares it)</li>
 *     <li>gives every test a fresh browser context and page, logged in unless {@link Unauthenticated}</li>
 *     <li>injects test parameters: {@link Page}, {@link BrowserContext}, {@link HarnessConfig}, {@link Clock},
 *     {@link HarnessSession}, {@link DashboardApi} and any page object with a {@code (Page)} constructor</li>
 *     <li>applies the run's tag selection to non-parameterized tests (scenario-driven tests are filtered by
 *     {@link org.ikasan.testharness.support.Expectations})</li>
 *     <li>reports each test's Playwright steps, and a failed test's screenshot and trace, in the Reporting Labs HTML
 *     report (target/reporting-labs/index.html), and a passed test's screenshot too when Reporting Labs' screenshot
 *     mode says so ({@code REPORTING_LABS_SCREENSHOT=always}); without it, keeps a trace and screenshots of failed
 *     tests under target/playwright/</li>
 * </ul>
 */
public class HarnessExtension implements BeforeAllCallback, BeforeEachCallback, AfterEachCallback, ParameterResolver,
    ExecutionCondition, org.junit.jupiter.api.extension.AfterTestExecutionCallback
{
    private static final ExtensionContext.Namespace NAMESPACE = ExtensionContext.Namespace.create(HarnessExtension.class);
    private static final String REPORTING_LABS = "reportingLabs";
    private static final Set<Class<?>> PAGE_OBJECTS = Set.of(LoginPage.class, SearchPage.class, AppLayout.class,
        AdminGridPage.class, org.ikasan.testharness.pages.scheduler.JobPlansPage.class,
        org.ikasan.testharness.pages.scheduler.SchedulerPage.class, org.ikasan.testharness.pages.HomePage.class,
        org.ikasan.testharness.pages.DesignerPage.class);

    /** JUnit's switch for extensions registered through their services entry, as Reporting Labs' is. */
    private static final String AUTODETECTION = "junit.jupiter.extensions.autodetection.enabled";

    /**
     * Whether Reporting Labs captures this run's tests: the harness setting is on and its JUnit extension is registered
     * (failsafe sets the autodetection parameter; a plain IDE run does not, and then the harness captures failures
     * itself). Reporting Labs records its own trace, and a browser context can only have one.
     */
    private static boolean reportingLabs(ExtensionContext context)
    {
        HarnessConfig.Report report = session(context).config().report();
        return report != null && report.reportingLabs()
            && context.getConfigurationParameter(AUTODETECTION).map(Boolean::parseBoolean).orElse(false);
    }

    /**
     * The harness environment of this execution: the JUnit configuration parameter {@code harness.env}. A per-backend
     * suite sets it (one run can then cover several environments); otherwise JUnit falls back to the
     * {@code -Dharness.env} system property. Null means {@link ConfigLoader#get()} (HARNESS_ENV, ...).
     */
    static String env(ExtensionContext context)
    {
        return context.getConfigurationParameter("harness.env").filter(env -> !env.isBlank()).orElse(null);
    }

    /**
     * The session of this execution, kept in the root context: one per run, or one per suite when per-backend suites
     * run (each suite is its own execution), and closed with it.
     */
    public static HarnessSession session(ExtensionContext context)
    {
        return context.getRoot().getStore(NAMESPACE)
            .getOrComputeIfAbsent(HarnessSession.class, k -> new HarnessSession(env(context)), HarnessSession.class);
    }

    @Override
    public void beforeAll(ExtensionContext context)
    {
        session(context);
    }

    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context)
    {
        if (context.getTestMethod().isEmpty()
            || AnnotationSupport.isAnnotated(context.getTestMethod(), ParameterizedTest.class))
        {
            return ConditionEvaluationResult.enabled("selection applies to test methods / scenarios");
        }
        String why = whyNotRun(ConfigLoader.get(env(context)), context.getRequiredTestMethod(), context.getTags());
        return why == null ? ConditionEvaluationResult.enabled("tags selected") : ConditionEvaluationResult.disabled(why);
    }

    /**
     * Why a test method of a harness test cannot run here, or null when it can. Asked as each test is about to run
     * (it is then skipped), and with run.reportSkipped: false as the tests are discovered (CannotRunHereFilter: it is
     * then left out of the run).
     *
     * @param tags the test's tags, its class's included
     */
    static String whyNotRun(HarnessConfig config, java.lang.reflect.Method method, Set<String> tags)
    {
        HarnessConfig.Scheduler scheduler = config.scheduler();
        // tests that drive the in-JVM fake agent cannot run against a real (or no) agent
        if (!scheduler.fake() && java.util.Arrays.stream(method.getParameterTypes())
            .anyMatch(org.ikasan.testharness.scheduler.FakeSchedulerAgent.class::equals))
        {
            return "needs the fake scheduler agent; scheduler.agent is '" + scheduler.agent() + "'";
        }
        if (tags.contains("real-agent") && !scheduler.real())
        {
            return "needs the real scheduler agent (-Dharness.scheduler.agent=real); scheduler.agent is '"
                + scheduler.agent() + "'";
        }
        // slow tests (minutes) only run when asked for by name
        if (tags.contains("slow") && config.run().include().stream().map(TagFilter::normalise).noneMatch("slow"::equals))
        {
            return "slow: run with -Dharness.include=slow";
        }
        TagFilter filter = TagFilter.of(config);
        return filter.isUnrestricted() || filter.accepts(tags) ? null
            : "not selected by run.include/run.exclude: " + tags;
    }

    @Override
    public void beforeEach(ExtensionContext context)
    {
        HarnessSession session = session(context);
        boolean anonymous = AnnotationSupport.isAnnotated(context.getTestMethod(), Unauthenticated.class)
            || AnnotationSupport.isAnnotated(context.getTestClass(), Unauthenticated.class);
        LoginAs loginAs = AnnotationSupport.findAnnotation(context.getTestMethod(), LoginAs.class)
            .or(() -> AnnotationSupport.findAnnotation(context.getTestClass(), LoginAs.class)).orElse(null);
        String state = anonymous ? null : loginAs != null ? session.authenticatedState(loginAs.value()) : session.authenticatedState();
        BrowserContext browserContext = session.newContext(state);
        boolean reportingLabs = reportingLabs(context);
        if (reportingLabs)
        {
            // before the first page: the context's pages, and tabs the test opens later, are all recorded. Reporting
            // Labs' extension (registered before @HarnessTest's) has already opened this test's slot.
            dev.reportinglabs.playwright.RlPlaywright.attach(browserContext);
            // which backend the test ran on: a chip and a filter in the report (reporting-labs.dimensions)
            dev.reportinglabs.core.Rl.meta("backend", session.config().backend().name());
            if (session.storeVersion() != null)
            {
                // the server the run really tested: a project's own MongoDB or Solr, or the docker one
                dev.reportinglabs.core.Rl.meta(session.config().backend().name() + " version", session.storeVersion());
            }
        }
        else if (session.config().run().traceOnFailure())
        {
            browserContext.tracing().start(new Tracing.StartOptions().setScreenshots(true).setSnapshots(true).setSources(false));
        }
        ExtensionContext.Store store = context.getStore(NAMESPACE);
        store.put(REPORTING_LABS, reportingLabs);
        store.put(BrowserContext.class, browserContext);
        store.put(Page.class, browserContext.newPage());
    }

    /**
     * A passed test's screenshot, when Reporting Labs' screenshot mode asks for one ({@code always} or
     * {@code only-on-pass}): Reporting Labs 0.1.35 takes a failed test's screenshot itself, but nothing in it takes a
     * passed one's. {@code captureNow} applies the mode, so with the default ({@code on-failure}) nothing is taken.
     * This runs as the test body ends, while its pages are open, and before Reporting Labs' own callback ends the
     * test's slot (its extension is registered first, so its "after" callbacks run last).
     * <p>
     * With run.reportSkipped: false, a test that skipped itself is dropped from the Reporting Labs report here.
     */
    @Override
    public void afterTestExecution(ExtensionContext context)
    {
        ExtensionContext.Store store = context.getStore(NAMESPACE);
        BrowserContext browserContext = store.get(BrowserContext.class, BrowserContext.class);
        boolean reportingLabs = Boolean.TRUE.equals(store.get(REPORTING_LABS, Boolean.class));
        if (reportingLabs && aborted(context) && !session(context).config().run().reportSkipped())
        {
            // run.reportSkipped: false: a test that skipped itself (an assumption) is left out of the Reporting Labs
            // report. Reporting Labs ends the test's slot in its own afterTestExecution, which runs after this one;
            // with the slot dropped there is nothing left for it to end. Surefire still counts the test as skipped.
            org.slf4j.LoggerFactory.getLogger(HarnessExtension.class).info("left out of the Reporting Labs report: {} ({})",
                context.getDisplayName(), context.getExecutionException().map(Throwable::getMessage).orElse(""));
            dev.reportinglabs.core.internal.RlInternal.discard();
            return;
        }
        if (!reportingLabs || browserContext == null || context.getExecutionException().isPresent())
        {
            return;
        }
        for (Page page : browserContext.pages())
        {
            if (!page.isClosed())
            {
                dev.reportinglabs.playwright.RlPlaywright.captureNow(page);
            }
        }
    }

    /** Whether the test skipped itself: an assumption that did not hold. */
    static boolean aborted(ExtensionContext context)
    {
        return context.getExecutionException().filter(org.opentest4j.TestAbortedException.class::isInstance).isPresent();
    }

    @Override
    public void afterEach(ExtensionContext context)
    {
        ExtensionContext.Store store = context.getStore(NAMESPACE);
        BrowserContext browserContext = store.remove(BrowserContext.class, BrowserContext.class);
        Page page = store.remove(Page.class, Page.class);
        boolean reportingLabs = Boolean.TRUE.equals(store.remove(REPORTING_LABS, Boolean.class));
        if (browserContext == null)
        {
            return;
        }
        try
        {
            if (context.getExecutionException().isPresent() && "true".equalsIgnoreCase(System.getenv("CI")))
            {
                printForCi(context, page, session(context).config());
            }
            // with Reporting Labs the screenshot and trace were taken when the test finished (before this callback)
            boolean trace = !reportingLabs && session(context).config().run().traceOnFailure();
            if (trace && context.getExecutionException().isPresent())
            {
                Path dir = ConfigLoader.harnessRoot().resolve("target/playwright");
                String name = (context.getRequiredTestClass().getSimpleName() + "-" + context.getDisplayName())
                    .replaceAll("[^A-Za-z0-9._-]+", "_");
                if (page != null && !page.isClosed())
                {
                    page.screenshot(new Page.ScreenshotOptions().setPath(dir.resolve(name + ".png")).setFullPage(true));
                }
                // tabs the test opened (e.g. a job plan instance) get their own screenshot: <name>-tab2.png, ...
                List<Page> tabs = browserContext.pages();
                for (int i = 0; i < tabs.size(); i++)
                {
                    Page tab = tabs.get(i);
                    if (tab != page && !tab.isClosed())
                    {
                        tab.screenshot(new Page.ScreenshotOptions().setPath(dir.resolve(name + "-tab" + (i + 1) + ".png"))
                            .setFullPage(true));
                    }
                }
                browserContext.tracing().stop(new Tracing.StopOptions().setPath(dir.resolve(name + ".zip")));
                System.err.println("[harness] trace: " + dir.resolve(name + ".zip")
                    + " (open with: mvn exec:java -e -D exec.mainClass=com.microsoft.playwright.CLI -D exec.args=\"show-trace <zip>\")");
            }
            else if (trace)
            {
                browserContext.tracing().stop();
            }
        }
        finally
        {
            browserContext.close();
        }
    }

    /** Lines of the dashboard's log printed for a failed test on CI. */
    private static final int CI_LOG_LINES = 400;
    private static final int CI_STORE_LOG_LINES = 100;

    /**
     * On CI the report, screenshots and traces stay on the build machine, so a failed test prints what it can into the
     * build log instead: the dialogs open in its browser page, the end of the dashboard's log, and the dashboard's
     * threads that are in Ikasan code (what its background work, such as provisioning, is doing or waiting for).
     */
    private static void printForCi(ExtensionContext context, Page page, HarnessConfig config)
    {
        String test = context.getRequiredTestClass().getSimpleName() + "." + context.getDisplayName();
        StringBuilder out = new StringBuilder("[harness] ").append(test).append(" failed\n");
        try
        {
            if (page != null && !page.isClosed())
            {
                out.append("[harness] page: ").append(page.url()).append('\n');
                // the selectors Vaadin.dialog and Vaadin.confirm use; a locator sees into shadow roots
                List<String> dialogs = page.locator("vaadin-dialog[opened], vaadin-confirm-dialog[opened]").allInnerTexts()
                    .stream().map(t -> t.replaceAll("\\s+", " ").trim())
                    .map(t -> t.length() > 300 ? t.substring(0, 300) + "..." : t).toList();
                out.append("[harness] dialogs open: ").append(dialogs).append('\n');
                // times UTC; the first message holds the push connection id, as in the dashboard's PushHandler lines
                out.append("[harness] push websockets of the page: ")
                    .append(page.evaluate("() => JSON.stringify(window.__harnessSockets || 'not recorded')")).append('\n');
                // Changes the dashboard made but did not push still reach the browser with the next request. Ask for
                // them (Vaadin's poll): if the page changes now, the server did its part and the push was lost.
                page.evaluate("() => Object.values((window.Vaadin && window.Vaadin.Flow && window.Vaadin.Flow.clients)"
                    + " || {}).forEach(c => c.poll && c.poll())");
                org.ikasan.testharness.support.Vaadin.waitForVaadin(page);
                page.waitForTimeout(1500); // the notification recorder polls every 100 ms
                List<String> after = page.locator("vaadin-dialog[opened], vaadin-confirm-dialog[opened]").allInnerTexts()
                    .stream().map(t -> t.replaceAll("\\s+", " ").trim())
                    .map(t -> t.length() > 300 ? t.substring(0, 300) + "..." : t).toList();
                out.append("[harness] after asking the dashboard for changes it has not pushed: dialogs open: ")
                    .append(after).append("; notifications shown: ")
                    .append(page.evaluate("() => (window.__harnessNotifications || []).map(n => n.text)")).append('\n');
            }
        }
        catch (RuntimeException e)
        {
            out.append("[harness] (could not read the page: ").append(e.getMessage()).append(")\n");
        }
        // the log first: the thread dump is written into it
        out.append("[harness] dashboard log, last ").append(CI_LOG_LINES).append(" lines:\n")
            .append(org.ikasan.testharness.support.Baseline.dashboardLogTail(config, CI_LOG_LINES)).append('\n');
        out.append("[harness] ").append(config.backend()).append(" log, last ").append(CI_STORE_LOG_LINES).append(" lines:\n")
            .append(org.ikasan.testharness.support.Baseline.storeLogTail(config, CI_STORE_LOG_LINES)).append('\n');
        // every thread goes to a file, kept with the screenshots; the threads in Ikasan code (background work) and in
        // Vaadin or Atmosphere code (the UI's lock, server push) are printed: those decide what reaches the browser
        String dump = org.ikasan.testharness.support.Baseline.dashboardThreadDump(config);
        String where = "";
        if (!dump.isBlank())
        {
            try
            {
                Path file = ConfigLoader.harnessRoot().resolve("target/playwright").resolve(
                    (test + "-threads.txt").replaceAll("[^A-Za-z0-9._-]+", "_"));
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, dump);
                where = " (every thread: " + file + ")";
            }
            catch (java.io.IOException e)
            {
                where = " (could not keep the full dump: " + e.getMessage() + ")";
            }
        }
        out.append("[harness] dashboard threads in Ikasan, Vaadin or Atmosphere code").append(where).append(":\n")
            .append(org.ikasan.testharness.support.Compose.threadsIn(dump, "org.ikasan", "com.vaadin", "org.atmosphere"));
        System.err.println(out);
    }

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext)
    {
        Class<?> type = parameterContext.getParameter().getType();
        return type == Page.class || type == BrowserContext.class || type == HarnessConfig.class || type == Clock.class
            || type == HarnessSession.class || type == DashboardApi.class || PAGE_OBJECTS.contains(type)
            || type == org.ikasan.testharness.scheduler.SchedulerApi.class
            || type == org.ikasan.testharness.scheduler.FakeSchedulerAgent.class;
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext)
    {
        Class<?> type = parameterContext.getParameter().getType();
        HarnessSession session = session(extensionContext);
        if (type == HarnessConfig.class)
        {
            return session.config();
        }
        if (type == Clock.class)
        {
            return session.clock();
        }
        if (type == HarnessSession.class)
        {
            return session;
        }
        if (type == DashboardApi.class)
        {
            return new DashboardApi(session.config());
        }
        if (type == org.ikasan.testharness.scheduler.SchedulerApi.class)
        {
            return session.schedulerApi();
        }
        if (type == org.ikasan.testharness.scheduler.FakeSchedulerAgent.class)
        {
            return session.fakeAgent().orElseThrow(() -> new ParameterResolutionException(
                "No fake scheduler agent: scheduler.agent is '" + session.config().scheduler().agent() + "'"));
        }
        ExtensionContext.Store store = extensionContext.getStore(NAMESPACE);
        if (type == BrowserContext.class)
        {
            return store.get(BrowserContext.class, BrowserContext.class);
        }
        Page page = store.get(Page.class, Page.class);
        if (page == null)
        {
            throw new ParameterResolutionException(type.getSimpleName() + " is only available in test methods");
        }
        if (type == Page.class)
        {
            return page;
        }
        try
        {
            Constructor<?> constructor = type.getConstructor(Page.class);
            return constructor.newInstance(page);
        }
        catch (ReflectiveOperationException e)
        {
            throw new ParameterResolutionException("Cannot create page object " + type.getName(), e);
        }
    }
}
