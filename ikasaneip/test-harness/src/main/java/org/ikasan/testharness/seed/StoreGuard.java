package org.ikasan.testharness.seed;

import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.config.HarnessConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Keeps the harness from wiping a datastore that is not its own. The baseline deletes everything in the configured
 * Mongo collection or Solr core; that is harmless for the docker datastore the harness starts itself, and fatal when
 * the configuration points at somebody's data by mistake.
 * <p>
 * A datastore the harness did not start is only written to once it is <em>claimed</em>: it holds the harness's marker
 * document. The harness claims one that is empty, or one named in {@code seed.allowWipe}. A datastore whose name
 * looks like production ({@code seed.productionPattern}) is refused whatever else is set.
 */
public final class StoreGuard
{
    private static final Logger logger = LoggerFactory.getLogger(StoreGuard.class);

    /** The id and type of the marker document. The wipe keeps it, and capture leaves it out. */
    public static final String MARKER = "harnessClaim";

    private StoreGuard() {}

    /**
     * @param allowed whether the harness may write to the datastore
     * @param claim   whether it must first write its marker
     * @param reason  why, for the log or the refusal
     */
    public record Verdict(boolean allowed, boolean claim, String reason) {}

    /** Whether the datastore is one the guard watches: any the harness did not start itself in docker. */
    public static boolean guards(HarnessConfig config)
    {
        return !config.storeInCompose();
    }

    /**
     * How the datastore is named, in messages and in {@code seed.allowWipe}: {@code host[,host]/database/collection}
     * for Mongo, {@code url/core} for Solr. Never with credentials.
     */
    public static String name(HarnessConfig config)
    {
        if (config.backend() == HarnessConfig.Backend.mongo)
        {
            String hosts;
            try
            {
                hosts = String.join(",", new com.mongodb.ConnectionString(config.mongo().uri()).getHosts());
            }
            catch (RuntimeException e)
            {
                hosts = mask(config.mongo().uri());
            }
            return hosts + "/" + config.mongo().database() + "/" + config.mongo().collection();
        }
        return mask(config.solr().url().replaceAll("/$", "")) + "/" + config.solr().core();
    }

    /** A connection string or message with the credentials of any url in it replaced. */
    public static String mask(String text)
    {
        return text == null ? null : text.replaceAll("(://)[^/@\\s]+@", "$1***@");
    }

    /** The decision, from what is known of the datastore. Nothing is read or written here. */
    static Verdict decide(String name, long documents, boolean marker, List<String> allowWipe, String productionPattern)
    {
        if (productionPattern != null && !productionPattern.isBlank()
            && Pattern.compile(productionPattern, Pattern.CASE_INSENSITIVE).matcher(name).find())
        {
            return new Verdict(false, false, "its name looks like a production datastore (seed.productionPattern: "
                + productionPattern + "). The harness never wipes one, whatever seed.allowWipe says. If this is a test "
                + "datastore, give it a name that says so, or change seed.productionPattern.");
        }
        if (marker)
        {
            return new Verdict(true, false, "the harness claimed it on an earlier run");
        }
        if (documents == 0)
        {
            return new Verdict(true, true, "it is empty");
        }
        if (allowWipe != null && allowWipe.contains(name))
        {
            return new Verdict(true, true, "it is named in seed.allowWipe");
        }
        return new Verdict(false, false, "it holds " + documents + " document(s) and the harness has not claimed it. "
            + "The baseline would delete them all. If this is the datastore to test on, and its content may be lost, "
            + "allow it in config/harness.yaml:\n\n  seed:\n    allowWipe: [\"" + name + "\"]\n");
    }

    /**
     * Refuse a datastore whose name looks like production, before anything connects to it.
     *
     * @throws IllegalStateException when it does
     */
    public static void refuseProduction(HarnessConfig config)
    {
        if (guards(config))
        {
            // documents and marker do not matter to this rule: it comes first
            Verdict verdict = decide(name(config), 0, true, List.of(), config.seed().productionPattern());
            if (!verdict.allowed())
            {
                throw new IllegalStateException("The harness will not use " + config.backend() + " " + name(config) + ": "
                    + verdict.reason());
            }
        }
    }

    /** What the guard would decide now. Changes nothing. */
    public static Verdict check(HarnessConfig config, Seeder seeder)
    {
        if (!guards(config))
        {
            return new Verdict(true, false, "the harness started this datastore itself (docker): it is a throwaway one");
        }
        return decide(name(config), seeder.total(), seeder.count(MARKER) > 0, config.seed().allowWipe(),
            config.seed().productionPattern());
    }

    /**
     * Claim the datastore, or refuse to go on. Call before the first write of a run.
     *
     * @throws IllegalStateException when the harness may not write to it, saying why and what to do
     */
    public static void claimOrRefuse(HarnessConfig config, Seeder seeder)
    {
        if (!guards(config))
        {
            return;
        }
        Verdict verdict = check(config, seeder);
        String name = name(config);
        if (!verdict.allowed())
        {
            throw new IllegalStateException("The harness will not wipe " + config.backend() + " " + name + ": "
                + verdict.reason());
        }
        if (verdict.claim())
        {
            Map<String, Object> marker = new LinkedHashMap<>();
            marker.put("id", MARKER);
            marker.put("type", MARKER);
            marker.put("payload", "Claimed by the Ikasan dashboard test harness (" + ConfigLoader.harnessRoot().getFileName()
                + ") on " + Instant.now() + ": everything else in here is deleted before each test run.");
            marker.put("timestamp", System.currentTimeMillis());
            seeder.load(List.of(marker));
            logger.warn("claimed {} {} for the harness ({}): it is wiped before every run from now on", config.backend(),
                name, verdict.reason());
        }
        else
        {
            logger.info("{} {} may be wiped: {}", config.backend(), name, verdict.reason());
        }
    }

    /**
     * Refuse to write to a datastore the harness has not claimed: for writers that run after the baseline (personas),
     * which on a run that skips the baseline is the only check there is.
     */
    public static void requireClaimed(HarnessConfig config, Seeder seeder)
    {
        if (guards(config) && seeder.count(MARKER) == 0 && !decide(name(config), 1, false, config.seed().allowWipe(),
            config.seed().productionPattern()).allowed())
        {
            throw new IllegalStateException("The harness will not write to " + config.backend() + " " + name(config)
                + ": it has not claimed it. Run once with the baseline (seed.enabled) so that it is checked and claimed, "
                + "or name it in seed.allowWipe.");
        }
    }

    /** The types the wipe must leave alone: the configured ones, and the marker of a guarded datastore. */
    public static List<String> preserve(HarnessConfig config)
    {
        List<String> preserve = new ArrayList<>(config.seed().preserveTypes());
        if (guards(config))
        {
            preserve.add(MARKER);
        }
        return preserve;
    }
}
