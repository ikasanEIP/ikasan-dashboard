package org.ikasan.testharness.config;

import java.util.List;
import java.util.Map;

/**
 * Typed view of the harness configuration (config/harness.default.yaml, layered by {@link ConfigLoader}).
 *
 * @param env          name of the active environment (config/environments/&lt;env&gt;.yaml)
 * @param dashboard    the dashboard under test
 * @param backend      datastore the dashboard runs on: {@code mongo} or {@code solr}
 * @param mongo        Mongo connection, used by the seeder
 * @param solr         Solr connection, used by the seeder
 * @param compose      the docker compose stack the harness can run itself
 * @param dashboardProcess the dashboard run by the harness as a local java process (no docker), on a datastore
 *                     that is already running
 * @param seed         baseline dataset settings
 * @param expectations where externalised expectations are read from
 * @param run          browser and test selection settings
 * @param report       test reports
 */
public record HarnessConfig(
    String env,
    Dashboard dashboard,
    Backend backend,
    Mongo mongo,
    Solr solr,
    Compose compose,
    DashboardProcess dashboardProcess,
    Seed seed,
    Scheduler scheduler,
    Expectations expectations,
    Run run,
    Report report)
{
    /**
     * @param reportingLabs write the Reporting Labs HTML report (target/reporting-labs/index.html), which then captures
     *                      each test's steps and a failed test's screenshot and trace; when off (or when the run does
     *                      not register its JUnit extension, e.g. from an IDE), the harness keeps its own trace and
     *                      screenshots of failed tests under target/playwright/
     */
    public record Report(boolean reportingLabs) {}

    public enum Backend
    {
        mongo, solr;

        public Backend other()
        {
            return this == mongo ? solr : mongo;
        }
    }

    public record Dashboard(String url, String username, String password, String restUsername, String restPassword,
                            int startupTimeoutSeconds) {}

    public record Mongo(String uri, String database, String collection, boolean applyIndexes, boolean atlasSearch) {}

    public record Solr(String url, String core, String username, String password) {}

    /**
     * @param store  start the datastore container too; false runs only the dashboard in docker, against a datastore
     *               that is already running (mongo.uri / solr.url)
     * @param images other docker images than the compose file's, by name: {@code jre} (dashboard), {@code agentJre},
     *               {@code mongo}, {@code solr}; e.g. the same images in a private registry
     */
    public record Compose(boolean enabled, boolean store, String file, String project, boolean teardown, String dashboardJar,
                          Map<String, String> images) {}

    /**
     * Whether the harness starts the datastore itself, in docker: a throwaway one. Otherwise the datastore is one
     * somebody runs, and the harness wipes it only when it has claimed it (StoreGuard).
     */
    public boolean storeInCompose()
    {
        return compose.enabled() && compose.store();
    }

    /**
     * The dashboard as a local java process, for machines without docker: the datastore (Solr, or MongoDB Atlas) is
     * already running and the harness starts, restarts (after seeding) and stops the dashboard jar itself.
     *
     * @param enabled      run the dashboard as a local process
     * @param java         the java executable; empty = the one running the harness
     * @param dashboardJar the dashboard jar (relative to the harness module)
     * @param jvmArgs      extra JVM arguments, e.g. -Xmx2g
     * @param log          the dashboard's console log (relative to the harness module)
     */
    public record DashboardProcess(boolean enabled, String java, String dashboardJar, List<String> jvmArgs, String log)
    {
        public List<String> jvmArgs()
        {
            return jvmArgs == null ? List.of() : jvmArgs;
        }
    }

    /**
     * @param enabled       wipe the datastore and load the dataset before the run
     * @param dataset       dataset name from data/baseline/manifest.yaml
     * @param clockAnchor   ISO-8601 instant time tokens resolve against; empty means the run start
     * @param preserveTypes document types (or ids) the wipe leaves alone
     * @param allowWipe     datastores the harness may claim although they hold data: {@code host/database/collection}
     *                      or {@code solrUrl/core}, exactly as StoreGuard names them
     * @param productionPattern a datastore whose name matches this (case-insensitive regex) is never wiped
     */
    public record Seed(boolean enabled, String dataset, String clockAnchor, List<String> preserveTypes,
                       List<String> allowWipe, String productionPattern) {}

    /**
     * @param agent         fake | real | none - who runs the command jobs of job plan instances
     * @param agentName     the scheduler agent's name (job plans refer to it)
     * @param fakeAgentPort port of the in-JVM fake agent
     * @param fakeAgentHost host name the dashboard container uses to reach the harness JVM
     * @param realAgentUrl  url the dashboard calls the real agent on (the compose service, in real mode)
     * @param realAgentJar  the scheduler-agent Spring Boot jar the real agent container runs
     * @param fakeOutcomes  how the fake agent ends a job no test scripted: commandLine (exit N, sleep S) | succeed
     * @param checkEveryPlan whether JobPlanRunIT uploads every plan of data/jobplans and checks its provisioning
     */
    public record Scheduler(String agent, String agentName, int fakeAgentPort, String fakeAgentHost,
                            String realAgentUrl, String realAgentJar, String fakeOutcomes, boolean checkEveryPlan)
    {
        public boolean outcomesFromCommandLine()
        {
            return !"succeed".equalsIgnoreCase(fakeOutcomes);
        }

        public boolean fake()
        {
            return "fake".equalsIgnoreCase(agent);
        }

        public boolean real()
        {
            return "real".equalsIgnoreCase(agent);
        }

        /** The url the dashboard calls the fake agent on. */
        public String fakeAgentUrl()
        {
            return "http://" + fakeAgentHost + ":" + fakeAgentPort + "/scheduler-agent";
        }
    }

    public record Expectations(List<String> paths) {}

    /**
     * @param browser               chromium | firefox | webkit
     * @param headless              run the browser headless
     * @param slowMoMillis          slow every Playwright action down (handy when watching a headed run)
     * @param timeoutSeconds        default Playwright action/navigation timeout
     * @param expectTimeoutSeconds  default timeout for web-first assertions
     * @param include               only run tests/scenarios with at least one of these tags (empty = all)
     * @param exclude               skip tests/scenarios with any of these tags
     * @param traceOnFailure        keep a Playwright trace + screenshot for failed tests
     * @param timezone              browser and time-token time zone; empty = the system default
     * @param timeoutScale          multiplies every timeout and wait (Playwright's and the harness's own); 0 or unset =
     *                              automatic: 3 on a CI server (environment variable CI=true, as Travis sets), else 1
     */
    public record Run(String browser, boolean headless, int slowMoMillis, int timeoutSeconds, int expectTimeoutSeconds,
                      List<String> include, List<String> exclude, boolean traceOnFailure, String timezone,
                      double timeoutScale)
    {
        /**
         * The configured time zone, or the system default. Every name for UTC (Etc/UTC, as Linux and CI servers
         * report it, Zulu, GMT, ...) becomes "UTC": the browser reports all of them as UTC, and the dashboard shows
         * the zone the browser reports, so expected times must use the same name.
         */
        public java.time.ZoneId zone()
        {
            java.time.ZoneId zone = timezone == null || timezone.isBlank()
                ? java.time.ZoneId.systemDefault() : java.time.ZoneId.of(timezone);
            return zone.normalized().equals(java.time.ZoneOffset.UTC) ? java.time.ZoneId.of("UTC") : zone;
        }
    }
}
