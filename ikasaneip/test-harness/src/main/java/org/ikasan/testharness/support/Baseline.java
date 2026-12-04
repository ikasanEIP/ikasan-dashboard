package org.ikasan.testharness.support;

import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.seed.Clock;
import org.ikasan.testharness.seed.Dataset;
import org.ikasan.testharness.seed.Seeder;
import org.ikasan.testharness.seed.StoreGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.Map;

/**
 * Brings the environment to the baseline state:
 * <ol>
 *     <li>start the datastore (compose)</li>
 *     <li>wipe it, load the dataset and verify the count per type</li>
 *     <li>(re)start the dashboard so its in-memory caches - and the security baseline it creates when the
 *     {@code dashboardPlatformSetup} marker is missing - load from the fresh store</li>
 *     <li>wait for {@code /actuator/health}</li>
 * </ol>
 */
public final class Baseline
{
    private static final Logger logger = LoggerFactory.getLogger(Baseline.class);

    /**
     * @param clock  the clock the dataset's time tokens were resolved with; expectations must use the same
     * @param seeded documents seeded per type (empty when seeding is disabled)
     * @param storeVersion the datastore server's version, or null when it could not be asked
     */
    public record Result(Clock clock, Map<String, Integer> seeded, String storeVersion) {}

    /** The datastore server's version, or null when it cannot be asked (it is only for the log and the report). */
    public static String storeVersion(HarnessConfig config)
    {
        try (Seeder seeder = Seeder.create(config))
        {
            return seeder.serverVersion();
        }
        catch (RuntimeException e)
        {
            logger.warn("cannot read the {} server's version: {}", config.backend(), StoreGuard.mask(String.valueOf(e.getMessage())));
            return null;
        }
    }

    /** Where the clock anchor of the last seed is kept, so a later run against the same data can reuse it. */
    public static final String ANCHOR_FILE = "target/harness-clock-anchor";

    private Baseline() {}

    /**
     * The clock the current data was seeded with: the anchor recorded by the last seed if there is one,
     * else the configured anchor (or now). Used when the baseline is skipped, so exact timestamps still line up.
     */
    public static Clock seededClock(HarnessConfig config)
    {
        java.nio.file.Path file = org.ikasan.testharness.config.ConfigLoader.resolve(ANCHOR_FILE);
        if (config.seed().clockAnchor().isBlank() && java.nio.file.Files.exists(file))
        {
            try
            {
                return Clock.anchoredAt(java.nio.file.Files.readString(file).trim(), config.run().zone());
            }
            catch (java.io.IOException e)
            {
                logger.warn("cannot read {}, using now", file, e);
            }
        }
        return Clock.anchoredAt(config.seed().clockAnchor(), config.run().zone());
    }

    public static Result establish(HarnessConfig config)
    {
        Clock clock = Clock.anchoredAt(config.seed().clockAnchor(), config.run().zone());
        Compose compose = new Compose(config);
        Map<String, Integer> seeded = Map.of();

        if (config.storeInCompose())
        {
            logger.info("starting {} datastore", config.backend());
            compose.upStore();
        }
        else if (config.compose().enabled())
        {
            // only the dashboard is in docker; both backends' dashboards publish the same host port
            compose.removeOtherDashboard();
        }
        // before anything connects to it: a datastore that looks like production is never touched
        StoreGuard.refuseProduction(config);
        if (config.seed().enabled() && config.dashboardInstalled() && !config.dashboard().canRestart())
        {
            // an installed dashboard would keep serving what the wipe removes: stop before anything is wiped
            throw new IllegalStateException(RestartCommand.missingDashboardCommand(config));
        }
        String storeVersion = null;
        if (DashboardProcess.enabled(config))
        {
            // the datastore is already running; the dashboard caches it, so it is (re)started after seeding
            DashboardProcess.stop();
        }
        if (config.seed().enabled())
        {
            Dataset dataset = Dataset.load(config.seed().dataset(), clock);
            logger.info("seeding dataset '{}' ({} documents) into {}, clock anchor {}", dataset.name(),
                dataset.documents().size(), config.backend(), Instant.ofEpochMilli(clock.anchor()));
            try (Seeder seeder = Seeder.create(config))
            {
                if (StoreGuard.guards(config))
                {
                    // somebody's datastore: say what is wrong with it now, in words, and never wipe one that is not ours
                    java.util.List<String> problems = seeder.problems();
                    if (!problems.isEmpty())
                    {
                        throw new IllegalStateException("The " + config.backend() + " datastore cannot be used:\n  "
                            + String.join("\n  ", problems));
                    }
                    StoreGuard.claimOrRefuse(config, seeder);
                }
                storeVersion = seeder.serverVersion();
                logger.info("{} {} is version {}", config.backend(), StoreGuard.name(config), storeVersion);
                seeded = Seeder.seedAndVerify(seeder, dataset, StoreGuard.preserve(config));
            }
            logger.info("seeded {}", seeded);
            try
            {
                java.nio.file.Path file = org.ikasan.testharness.config.ConfigLoader.resolve(ANCHOR_FILE);
                java.nio.file.Files.createDirectories(file.getParent());
                java.nio.file.Files.writeString(file, Instant.ofEpochMilli(clock.anchor()).toString());
            }
            catch (java.io.IOException e)
            {
                logger.warn("cannot record the clock anchor in {}", ANCHOR_FILE, e);
            }
        }
        if (config.compose().enabled())
        {
            logger.info("starting dashboard");
            compose.restartDashboard();
        }
        else if (DashboardProcess.enabled(config))
        {
            DashboardProcess.start(config);
        }
        else if (config.seed().enabled())
        {
            // an installed dashboard (remote-*): it reloads what it keeps in memory only when it starts
            RestartCommand.restartDashboard(config);
        }
        logger.info("waiting for dashboard at {}", config.dashboard().url());
        try
        {
            DashboardApi.waitForDashboard(config);
        }
        catch (RuntimeException e)
        {
            logger.error("dashboard log tail:\n{}", dashboardLogTail(config, 150));
            throw e;
        }
        logger.info("dashboard is up");
        return new Result(clock, seeded, storeVersion != null ? storeVersion : storeVersion(config));
    }

    /** A thread dump of the dashboard in its container (every thread); empty when none could be taken. Never throws. */
    public static String dashboardThreadDump(HarnessConfig config)
    {
        if (!config.compose().enabled())
        {
            return "";
        }
        try
        {
            return new Compose(config).threadDump("dashboard-" + config.backend());
        }
        catch (RuntimeException e)
        {
            return "";
        }
    }

    /**
     * The last lines of the datastore's log (the mongo or solr container): best effort, for a failure report. Says why
     * when there is none rather than throw.
     */
    public static String storeLogTail(HarnessConfig config, int lines)
    {
        if (!config.compose().enabled())
        {
            return "(only kept for a datastore in a container)";
        }
        try
        {
            return new Compose(config).logs(config.backend().name(), lines);
        }
        catch (RuntimeException e)
        {
            return "(could not read the " + config.backend() + " log: " + e.getMessage() + ")";
        }
    }

    /**
     * The last lines of the dashboard's log, from its container or its local process: best effort, for a failure
     * report. Empty-handed it says why rather than throw.
     */
    public static String dashboardLogTail(HarnessConfig config, int lines)
    {
        try
        {
            if (config.compose().enabled())
            {
                return new Compose(config).logs("dashboard-" + config.backend(), lines);
            }
            if (DashboardProcess.enabled(config))
            {
                return DashboardProcess.logTail(lines);
            }
            return "(the dashboard is not run by the harness, so its log is not to hand)";
        }
        catch (RuntimeException e)
        {
            return "(could not read the dashboard log: " + e.getMessage() + ")";
        }
    }
}
