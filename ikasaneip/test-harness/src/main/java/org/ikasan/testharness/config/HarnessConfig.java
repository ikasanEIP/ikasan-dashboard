package org.ikasan.testharness.config;

import java.util.List;
import java.util.Map;

/**
 * Typed view of the harness configuration (config/harness.default.yaml, layered by {@link ConfigLoader}).
 *
 * @param env          name of the active environment (config/environments/&lt;env&gt;.yaml)
 * @param dashboard    the dashboard under test
 * @param ssh          how the harness reaches the host of an installed dashboard and its agent, to stop and start them
 * @param secrets      the keys of encrypted settings, {@code ENC(...)} (see {@link Encryption})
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
    Ssh ssh,
    Secrets secrets,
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

    /**
     * @param restartCommand        for a dashboard the harness neither runs in docker nor as a local process (the
     *                              {@code remote-*} environments): the command that restarts it, run after seeding so
     *                              the dashboard reloads what it keeps in memory; a program and its arguments, run
     *                              without a shell; empty = none
     * @param restartTimeoutSeconds how long the restart may take, until /actuator/health reports UP again
     * @param stopCommand           instead of restartCommand: the command that stops the dashboard, run on the
     *                              {@link Ssh} host (or, without one, by this machine's shell), e.g.
     *                              {@code cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard}; it may return before
     *                              the dashboard has stopped
     * @param startCommand          the command that starts it again. Without a statusCommand it is run again until
     *                              the dashboard is up, so it must do nothing while the dashboard is still running (as
     *                              ikasan.sh does)
     * @param statusCommand         optional: a command that says whether the dashboard's process runs, e.g.
     *                              {@code cd /opt/ikasan/dashboard && ./ikasan.sh ps}; the harness then waits after the
     *                              stop until the process has gone, starts it once, and stops at once if it dies
     * @param runningPattern        a regular expression found in statusCommand's output while the dashboard's process
     *                              runs, and not otherwise, e.g. {@code ikasan-dashboard running on PID}
     */
    public record Dashboard(String url, String username, String password, String restUsername, String restPassword,
                            int startupTimeoutSeconds, List<String> restartCommand, int restartTimeoutSeconds,
                            String stopCommand, String startCommand, String statusCommand, String runningPattern)
    {
        /** Whether the dashboard's process can be seen with {@link #statusCommand} and {@link #runningPattern}. */
        public boolean hasStatus()
        {
            return statusCommand != null && !statusCommand.isBlank() && runningPattern != null && !runningPattern.isBlank();
        }

        public List<String> restartCommand()
        {
            return restartCommand == null ? List.of() : restartCommand;
        }

        /** Whether the dashboard is stopped and started with {@link #stopCommand} and {@link #startCommand}. */
        public boolean stopsAndStarts()
        {
            return stopCommand != null && !stopCommand.isBlank() && startCommand != null && !startCommand.isBlank();
        }

        /** Whether the harness has a way to restart an installed dashboard. */
        public boolean canRestart()
        {
            return stopsAndStarts() || !restartCommand().isEmpty();
        }
    }

    /**
     * The host of an installed dashboard and its agent, where its stop, start and status commands run. The harness logs
     * in with ssh itself (JSch: no ssh client is needed, and nothing is ever asked), as {@code user}, with the key
     * {@code identityFile} or the {@code password}, which may be encrypted ({@code ENC(...)}, see {@link Encryption}). The
     * host's key must be in {@code knownHosts}: an unknown or changed host key is refused.
     *
     * @param host         the host; empty = the commands run on this machine, in its shell
     * @param user         the user to log in as
     * @param port         the ssh port
     * @param identityFile a private key on this machine, OpenSSH or PEM, without a passphrase ({@code ~} is expanded)
     * @param password     the user's password, instead of a key or as well; ENC(...) to keep it encrypted
     * @param knownHosts   the known_hosts file the host's key is checked against
     */
    public record Ssh(String host, String user, int port, String identityFile, String password, String knownHosts)
    {
        public boolean enabled()
        {
            return host != null && !host.isBlank();
        }

        /** {@code user@host}, or the host alone. */
        public String destination()
        {
            return user == null || user.isBlank() ? host : user + "@" + host + (port > 0 && port != 22 ? ":" + port : "");
        }
    }

    /**
     * @param privateKeyLocation the private key (PEM, PKCS#8) that decrypts every {@code ENC(...)} setting, as an
     *                           Ikasan module's {@code jasypt.encryptor.private-key-location}; {@code ~} is expanded
     * @param publicKeyLocation  the public key (PEM) the {@code encrypt} command encrypts with
     */
    public record Secrets(String privateKeyLocation, String publicKeyLocation) {}

    /**
     * Whether the dashboard is one the harness neither starts nor restarts on its own: not in docker, not a local
     * process. After seeding it is restarted with {@link Dashboard#restartCommand()}.
     */
    public boolean dashboardInstalled()
    {
        return !compose.enabled() && !dashboardProcess.enabled();
    }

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
     * @param dashboardJar the dashboard jar (relative to the harness root; the build copies it to target/ikasan-dashboard.jar)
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
     * @param planAgents    real mode: {@code one} moves every job of an uploaded plan onto {@code agentName} (the one
     *                      agent container of the docker stack); {@code keep} uploads plans as they are, so every
     *                      agent they name must be registered with the dashboard
     * @param agentRestartCommand real mode, for an agent the harness does not run: the command that restarts it, run
     *                      once the dashboard is up again after seeding (the agent registers itself when it starts); a
     *                      program and its arguments, run without a shell; empty = none, the harness only waits for
     *                      the agents to register
     * @param agentStopCommand  instead of agentRestartCommand: the command that stops the agent, run on the ssh host
     *                      as dashboard.stopCommand is
     * @param agentStartCommand the command that starts it; without a status command, run again until the agents
     *                      have registered
     * @param agentStatusCommand  optional, as dashboard.statusCommand: says whether the agent's process runs
     * @param agentRunningPattern found in agentStatusCommand's output while the agent's process runs
     * @param agents        the agents the job plans of data/jobplans name, each with the name it runs as here: the
     *                      plans are rewritten to these names when they are uploaded, the fake agent registers as
     *                      them, and tests and expectations ({@code {{agent:<name in the plans>}}}) use them. A name
     *                      the map does not hold is kept.
     * @param submitVia     how a job plan run submits a job by hand on a real agent (its fire and submit steps):
     *                      {@code rest}, calling the agent's REST endpoints as the dashboard's Submit Job does, or
     *                      {@code ui}, clicking Submit Job on the instance's page
     * @param agentRestUrl  the url the harness calls a real agent's REST endpoints on (in the docker stack, the host
     *                      port of the agent container); empty = the url the agent registered with the dashboard
     * @param agentRestUsername the user the harness sends to the agent (HTTP Basic); empty = dashboard.restUsername,
     *                      as the dashboard sends its own REST user (rest.module.username)
     * @param agentRestPassword its password; empty = dashboard.restPassword
     * @param agentRetrySeconds how long a call to an agent's REST that cannot reach it (refused, timed out, reset) is
     *                      tried again, every 3 s, before it fails: an agent refuses for some seconds after it has
     *                      registered. Not multiplied by run.timeoutScale; 0 = not tried again
     * @param disablePlansWhenDone whether the job plans the run's tests used (uploaded, or found already uploaded) are
     *                      disabled once every test has finished, so that none goes on starting instances and running
     *                      jobs on the dashboard and its agents after the run. A plan a test finds disabled is enabled
     *                      again first. Not done when the run tears its docker stack down (nothing is left running)
     * @param settleSeconds real mode: after each JobPlanRunIT scenario, once its instance has ended, how long to wait
     *                      before the next one, so the dashboard and agent catch up with one scenario's work before
     *                      the next starts. Not multiplied by run.timeoutScale; 0 = no wait
     */
    public record Scheduler(String agent, String agentName, int fakeAgentPort, String fakeAgentHost,
                            String realAgentUrl, String realAgentJar, String fakeOutcomes, boolean checkEveryPlan,
                            String planAgents, List<String> agentRestartCommand, String agentStopCommand,
                            String agentStartCommand, String agentStatusCommand, String agentRunningPattern,
                            Map<String, String> agents, String submitVia, String agentRestUrl,
                            String agentRestUsername, String agentRestPassword, int agentRetrySeconds,
                            boolean disablePlansWhenDone, int settleSeconds)
    {
        /** How long to wait after a scenario's instance has ended on a real agent (settleSeconds, not scaled). */
        public java.time.Duration settle()
        {
            return java.time.Duration.ofSeconds(Math.max(0, settleSeconds));
        }

        /** How long an agent's REST that cannot be reached is tried again (agentRetrySeconds, not scaled). */
        public java.time.Duration agentRetry()
        {
            return java.time.Duration.ofSeconds(Math.max(0, agentRetrySeconds));
        }

        /** Whether a plan run on a real agent submits jobs over the agent's REST endpoints (submitVia: rest). */
        public boolean submitViaRest()
        {
            return !"ui".equalsIgnoreCase(submitVia);
        }

        public Map<String, String> agents()
        {
            return agents == null ? Map.of() : agents;
        }

        /**
         * The name an agent the job plans name (data/jobplans) runs as here: in real mode with {@code planAgents: one},
         * {@link #agentName}, which every plan is moved onto; otherwise as {@link #agents} maps it, or the name itself.
         */
        public String agent(String nameInPlans)
        {
            String one = uploadAgent();
            return one != null ? one : agents().getOrDefault(nameInPlans, nameInPlans);
        }

        /** Whether the agent's process can be seen with {@link #agentStatusCommand} and {@link #agentRunningPattern}. */
        public boolean agentHasStatus()
        {
            return agentStatusCommand != null && !agentStatusCommand.isBlank() && agentRunningPattern != null
                && !agentRunningPattern.isBlank();
        }

        /** Whether the agent is stopped and started with {@link #agentStopCommand} and {@link #agentStartCommand}. */
        public boolean agentStopsAndStarts()
        {
            return agentStopCommand != null && !agentStopCommand.isBlank() && agentStartCommand != null
                && !agentStartCommand.isBlank();
        }

        public List<String> agentRestartCommand()
        {
            return agentRestartCommand == null ? List.of() : agentRestartCommand;
        }

        /** Whether uploaded plans keep the agents they name (otherwise, in real mode, all go to {@code agentName}). */
        public boolean keepPlanAgents()
        {
            return "keep".equalsIgnoreCase(planAgents);
        }

        /** The agent to move every job of an uploaded plan onto, or null to upload the plan as it is. */
        public String uploadAgent()
        {
            return real() && !keepPlanAgents() ? agentName : null;
        }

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
     *                              automatic: 3 on a CI server (environment variable CI=true, as GitHub Actions sets), else 1
     * @param ignoreHttpsErrors     let the browser accept a dashboard certificate it cannot check (e.g. one signed by a
     *                              private certificate authority), and the calls to an agent's REST (AgentRest) any
     *                              agent certificate and host name; the harness's calls to the dashboard still use the
     *                              JVM's trust store
     * @param planRunTimeoutSeconds how long a job plan run waits for an instance or its jobs to reach a status (an
     *                              expect, a new instance becoming WAITING); not multiplied by timeoutScale
     * @param reportSkipped         true: a test or scenario that cannot run here is reported as skipped; false: it is
     *                              left out of the run, with an INFO line in the log saying why (Scenarios,
     *                              CannotRunHereFilter), and a test skipped by an assumption is left out of the Reporting
     *                              Labs report (it still counts as skipped in Surefire's and Failsafe's)
     */
    public record Run(String browser, boolean headless, int slowMoMillis, int timeoutSeconds, int expectTimeoutSeconds,
                      List<String> include, List<String> exclude, boolean traceOnFailure, String timezone,
                      double timeoutScale, boolean ignoreHttpsErrors, int planRunTimeoutSeconds,
                      boolean reportSkipped)
    {
        /** {@link #planRunTimeoutSeconds} as a duration, as configured (timeoutScale does not apply). */
        public java.time.Duration planRunTimeout()
        {
            return java.time.Duration.ofSeconds(planRunTimeoutSeconds);
        }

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
