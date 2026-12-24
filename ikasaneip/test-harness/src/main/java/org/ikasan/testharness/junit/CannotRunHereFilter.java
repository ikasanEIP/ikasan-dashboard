package org.ikasan.testharness.junit;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.engine.FilterResult;
import org.junit.platform.engine.TestDescriptor;
import org.junit.platform.engine.TestTag;
import org.junit.platform.engine.support.descriptor.MethodSource;
import org.junit.platform.launcher.LauncherDiscoveryListener;
import org.junit.platform.launcher.LauncherDiscoveryRequest;
import org.junit.platform.launcher.PostDiscoveryFilter;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * With {@code run.reportSkipped: false}, the harness tests that cannot run here are left out of the run as the tests
 * are discovered, instead of being reported as skipped (Surefire, Failsafe and Reporting Labs would each list them):
 * the reasons are {@link HarnessExtension#whyNotRun}'s, one INFO line per test, and a total once discovery ends.
 * Parameterized tests and test factories are kept: their scenarios are chosen by {@link Scenarios}.
 * <p>
 * Registered through its services entries (META-INF/services), so it applies wherever the harness jar is on the test
 * class path. It reads the configuration as {@link ConfigLoader#get()} does (-Dharness.env, HARNESS_ENV), without its
 * cache, and only once it meets a harness test, so other tests are not touched: a launcher
 * filter cannot see JUnit configuration parameters, so a per-backend suite's own {@code harness.env} is not used here.
 * With run.reportSkipped true, or a configuration that does not load, it keeps every test.
 */
public class CannotRunHereFilter implements PostDiscoveryFilter, LauncherDiscoveryListener
{
    private static final org.slf4j.Logger logger = org.slf4j.LoggerFactory.getLogger(CannotRunHereFilter.class);

    /** Tests left out in this discovery (the filter and the listener are separate instances). */
    private static final AtomicInteger LEFT_OUT = new AtomicInteger();

    /**
     * The run's configuration, read once by this filter when it first meets a harness test, and not through
     * {@link ConfigLoader#get()}: its cache would hold what discovery saw (a unit test that moves the harness root
     * would then read the wrong one).
     */
    private HarnessConfig config;

    @Override
    public FilterResult apply(TestDescriptor descriptor)
    {
        if (!(descriptor.getSource().orElse(null) instanceof MethodSource source))
        {
            return FilterResult.included("not a test method");
        }
        String why;
        try
        {
            if (!AnnotationSupport.isAnnotated(source.getJavaClass(), HarnessTest.class))
            {
                return FilterResult.included("not a harness test");
            }
            if (config == null)
            {
                config = ConfigLoader.load(System.getenv(), System.getProperties());
            }
            why = whyLeftOut(config, source.getJavaClass(), source.getJavaMethod(),
                descriptor.getTags().stream().map(TestTag::getName).collect(Collectors.toSet()));
        }
        catch (RuntimeException e)
        {
            // the run reports a configuration that does not load, or a method it cannot find, itself
            return FilterResult.included("not decided here: " + e.getMessage());
        }
        if (why == null)
        {
            return FilterResult.included("can run here");
        }
        LEFT_OUT.incrementAndGet();
        logger.info("left out test {}.{}: {}", source.getJavaClass().getSimpleName(), source.getMethodName(), why);
        return FilterResult.excluded(why);
    }

    /**
     * Why a test is left out of the run, or null to keep it: only with run.reportSkipped false, only a harness test
     * ({@link HarnessTest}), and not a parameterized test or a test factory.
     */
    static String whyLeftOut(HarnessConfig config, Class<?> testClass, Method method, Set<String> tags)
    {
        if (config.run().reportSkipped() || !AnnotationSupport.isAnnotated(testClass, HarnessTest.class)
            || AnnotationSupport.isAnnotated(method, ParameterizedTest.class)
            || AnnotationSupport.isAnnotated(method, TestFactory.class))
        {
            return null;
        }
        return HarnessExtension.whyNotRun(config, method, tags);
    }

    @Override
    public void launcherDiscoveryFinished(LauncherDiscoveryRequest request)
    {
        int n = LEFT_OUT.getAndSet(0);
        if (n > 0)
        {
            logger.info("left out {} tests that cannot run here (run.reportSkipped: false)", n);
        }
    }
}
