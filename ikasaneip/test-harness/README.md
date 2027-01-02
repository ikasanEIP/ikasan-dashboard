# Ikasan Dashboard Test Harness

End-to-end tests for the Ikasan Dashboard, written with **Playwright for Java** and **JUnit 5**. They run against a real dashboard and a real datastore (MongoDB or Solr). The datastore is baselined with a known dataset before every run.

- **Repeatable:** each run wipes the datastore, loads the baseline dataset, then (re)starts the dashboard against it.
- **Configurable:** YAML config, layered by environment and overridable with `-Dharness.*` or `HARNESS_*`.
- **Externalised expectations:** test inputs and expected results live in `expectations/**/*.yaml`, not in code.
- **Both backends:** one backend-neutral dataset is loaded into Mongo or Solr.

## Prerequisites

- Docker. The harness runs `docker compose` itself. (Without Docker, see [Without Docker](#without-docker).)
- Java 25 and Maven.
- The dashboard jar, `org.ikasan:ikasan-dashboard`, in the Maven repository (local, or a remote one such as the snapshots repository). The build copies it to `target/ikasan-dashboard.jar`, which the stack runs. `-am` builds and installs it, or install it once yourself:
  ```
  mvn -Pall install -pl visualisation/dashboard -DskipTests
  ```
  To run another jar: `-Ddashboard.copy.skip=true -Dharness.compose.dashboardJar=/path/to/it.jar`.

The harness takes nothing from the rest of the repository by path, so it also builds and runs in its own folder: `cd test-harness && mvn clean install` (the end-to-end tests on `compose-mongo`; add `-DskipITs` for the build alone). What it bundles for the datastores comes from the Maven repository too (the MongoDB indexes, from the `ikasan-mongo` jar), or from its own sources (the Solr configset, a copy of `persistence/solr/solr-distribution`'s that the audit keeps in step).

Playwright downloads its browser on first use, on the machine that runs the tests. Each Playwright version uses one browser build: 1.63.0 uses Chrome for Testing 153 (`chromium-1243`, `chromium_headless_shell-1243`), so changing the version (in `pom.xml`, which says why it is not newer) means a new download everywhere. On Linux it also needs system libraries (`check` lists any that are missing; `mvn -q exec:java -Dexec.args="browser install-deps"` installs them on Debian or Ubuntu, as root).

The harness runs on Linux, macOS and Windows. Commands here are written for a Unix shell; in PowerShell quote each `-D` argument whole (`mvn verify "-Dharness.env=compose-solr"`). Commands it runs itself (`dashboard.stopCommand` and the like, without ssh) go to `sh -c`, or `cmd /s /c` on Windows; `~` in a path setting is the user's home folder on each.

For the real scheduler agent (optional, see [Scheduler](#scheduler)) you also need the `scheduler-agent` jar in your Maven repository (`org.ikasan:scheduler-agent:5.0.0`) and the `eclipse-temurin:26-jre` image, which compose pulls on first use.

## Running

Run from `ikasaneip`. The harness is not part of the default build.

```bash
mvn -Pall,e2e verify -pl test-harness                                    # Mongo (default)
mvn -Pall,e2e verify -pl test-harness -Dharness.env=compose-solr         # Solr
mvn -Pall,e2e verify -pl test-harness -Dharness.env=all                  # Mongo, then Solr, in one run and one report
mvn -Pall,e2e verify -pl test-harness -Dharness.include=smoke            # only tests/scenarios tagged smoke
mvn -Pall,e2e verify -pl test-harness -Dit.test=SearchIT                 # one test class
mvn -Pall,e2e verify -pl test-harness -Dharness.run.headless=false -Dharness.run.slowMoMillis=250   # watch it
mvn -Pall,e2e verify -pl test-harness -Dharness.include=scheduler        # the scheduler tests (fake agent)
mvn -Pall,e2e verify -pl test-harness -Dharness.include=scheduler -Dharness.scheduler.agent=real   # on the real agent
mvn -Pall,e2e verify -pl test-harness -Dharness.include=slow             # slow tests (CronStartIT, ~3 minutes)
mvn -Pall,e2e verify -pl test-harness -Dharness.include=rest             # the REST api tests (no browser)
```

- Every Maven `-P` flag disables the `activeByDefault` profile `all`, so always pass `all` explicitly.
- `mvn -Pall,e2e test -pl test-harness` runs only the harness's own unit tests (config, tokens, data files). These need no Docker.
- Tests can also be run from the IDE. Set the working directory to `test-harness` and choose the environment with the `HARNESS_ENV` env var.
- A full run of the scheduler tests takes about ten minutes per backend, most of it the baseline and the dashboard start.
- **Both backends in one run** (`-Dharness.env=all`, profile `all-backends` in `pom.xml`):
  - Failsafe runs `it/MongoBackendSuite` and then `it/SolrBackendSuite`, in one JVM.
  - Each suite is a JUnit Platform suite that runs every `*IT` with its own environment, so each gets its own baseline, stack, login and scheduler agent.
  - One Reporting Labs report covers both: each test appears once per backend, with a `backend` chip and filter.
  - It takes about as long as the two single-backend runs together.
  - Select tests with tags (`-Dharness.include=smoke`). `-Dit.test` names test classes directly, which bypasses the suites.
  - `HARNESS_SKIP_BASELINE` is refused, because the stack only holds the last backend.

### While writing tests

Run these from `test-harness`:

```bash
mvn -q exec:java -Dexec.args="seed"          # stack up, baseline loaded, dashboard up
HARNESS_SKIP_BASELINE=true <run tests>       # iterate without re-seeding
mvn -q exec:java -Dexec.args="stack down"    # remove the stack (and its volumes)
```

- `HARNESS_SKIP_BASELINE=true` reuses the running containers as they are. After rebuilding the dashboard jar, do one full run (or `seed`) first: the running container still has the old jar open and misbehaves (for example the login page hangs).
- Data a test creates is still there on the next skip-baseline run: write tests that tolerate it (unique names, `ensureUploaded`, rows that may be present but are not exact).

## How a run works

`@HarnessTest` (the `HarnessExtension`) sets up the following once per run (`HarnessSession`):

1. **The baseline.** `support/Baseline`:
   1. Starts the datastore with `docker compose --profile <backend>`.
   2. Wipes it and loads the dataset, then checks the document count per type.
      For Mongo it also applies the index definitions (`mongo/indexes/apply-indexes.js` of the `ikasan-mongo` jar, bundled in the harness) and waits for Atlas Search to be queryable.
   3. (Re)starts the dashboard container so its in-memory caches load from the fresh store.
      The wipe removes the `dashboardPlatformSetup` marker, so the dashboard re-creates the baseline security data on start-up. That gives the user `admin` / `admin`.
   4. Waits for `/actuator/health`.
2. **One browser and one UI login.** Each test then gets a fresh browser context that starts already logged in, unless it is marked `@Unauthenticated`.
3. **Who is logged in:** admin, unless the test or class says `@Unauthenticated` or `@LoginAs("<persona>")`.
4. **Parameters injected into test methods:** `Page`, `BrowserContext`, `HarnessConfig`, `Clock`, `DashboardApi`, `HarnessSession`, `SchedulerApi`, `FakeSchedulerAgent`, and the page objects registered in `HarnessExtension.PAGE_OBJECTS` (a new page object must be added there).
5. **Report and failures:** each run writes an HTML report, `target/reporting-labs/index.html` (see [Reports](#reports)), with every test's Playwright steps, and a failed test's screenshot and trace.
   With the report switched off, or when running from an IDE, a failed test instead leaves a Playwright trace and a screenshot of every open tab in `target/playwright/`.
   Open a trace with `mvn exec:java -Dexec.mainClass=com.microsoft.playwright.CLI -Dexec.args="show-trace <zip>"`, or drop it onto https://trace.playwright.dev.
6. **Mutating tests:** classes tagged `@Tag("mutating")` run after all the others (`MutatingLastClassOrderer`).
7. **The scheduler agent:** the fake agent is started and registered, or the real agent container started and awaited (see [Scheduler](#scheduler)).
8. **Conditional tests:** tests tagged `slow` run only when included by name (`-Dharness.include=slow`), and tests tagged `real-agent` only with the real agent.

The stack uses host ports 27117 (Mongo), 8993 (Solr), 9190 (dashboard), 18080 (real scheduler agent) and 18090 (the fake scheduler agent, in the harness JVM) and 18091 (the fake Ikasan module used by the exclusion and replay tests, also in the harness JVM; `-Dharness.fakeModulePort`). They are deliberately not the defaults, so a local development Mongo or Solr is never touched.

Each `docker compose` command the harness runs may take at most 10 minutes (`-Dharness.compose.timeoutMinutes`). Past that the run fails instead of hanging. Docker has been seen to create a container and never start it. If that happens, `docker ps -a` shows it as `Created`: remove it with `docker rm -f <name>`, or restart Docker Desktop.

## Reports

End-to-end runs write a [Reporting Labs](https://reportinglabs.dev) report: **`target/reporting-labs/index.html`**, one self-contained file to open in a browser or archive.
- It holds every test (display name, tags, outcome, duration, error), each test's Playwright steps (navigate, click, fill, expect; typed passwords are masked), and, for a failed test, a full-page screenshot and a Playwright trace.
- The report is written locally only: nothing is uploaded, and no account or API key is needed.
- Trends: the run history is kept in `target/reporting-labs-history.json`, so `mvn clean` starts it afresh. In CI, archive `target/reporting-labs/`, and keep the history file between builds if you want the trend chart.
- **Settings:** `src/test/resources/reporting-labs.properties` sets screenshots and traces on failure, steps always, no video and no PDF. `pom.xml` (failsafe) sets the title, environment and output folder. Any `reporting-labs.*` setting can be overridden with `-D`, for example `-Dreporting-labs.playwright.trace=always`.
- **Off:** `-Dharness.report.reportingLabs=false` (or `report.reportingLabs: false`) writes no report, and the harness goes back to its own failure capture in `target/playwright/`.
- **How it is wired:**
  - The Reporting Labs JUnit extension is registered for failsafe only, through `junit.jupiter.extensions.autodetection.enabled`, so the harness's own unit tests are not reported.
  - `HarnessExtension` attaches each test's browser context with `RlPlaywright.attach`, because tests get `Page` and page objects as parameters, which Reporting Labs' field scan cannot see. That also covers tabs a test opens, such as a job plan instance.
  - A browser context can record only one trace, so the harness starts its own trace only when Reporting Labs is off.
- **Screenshots of passed tests:** set the Playwright screenshot mode to `always` (every test) or `only-on-pass`, for one run:
  ```bash
  REPORTING_LABS_PLAYWRIGHT_SCREENSHOT=always mvn verify ...      # or -Dreporting-labs.playwright.screenshot=always
  ```
  Use the `playwright.` key: `reporting-labs.properties` sets `reporting-labs.playwright.screenshot`, which Reporting Labs reads before the general `reporting-labs.screenshot`. Reporting Labs 0.1.35 takes a failed test's screenshot itself but never a passed one's, so `HarnessExtension.afterTestExecution` asks it to (`RlPlaywright.captureNow`, which applies the mode) as each passed test ends. That is one full-page image per tab per test, so the report grows with the run.
  - An IDE run that doesn't set the autodetection parameter keeps the `target/playwright/` capture.

### Tests that cannot run here (`run.reportSkipped`)

Against an installed dashboard many tests cannot run: on a real agent, the plan-run scenarios that decide how jobs end, and the tests that drive the fake agent. By default (`run.reportSkipped: true`) each is reported as skipped, e.g. "Tests run: 74, Skipped: 54", in Surefire's and Failsafe's reports, Bamboo's test tab and the Reporting Labs report. With `run.reportSkipped: false` (`-Dharness.run.reportSkipped=false`, `HARNESS_RUN_REPORT_SKIPPED=false`) they are left out of the run instead, and the build log says what was left out and why:
- **Scenarios** of every scenario-driven test (`Scenarios.load`, as JobPlanRunIT, SearchIT, the access and admin tests use it) are not generated when they have `skip:`, when their `backends:` do not include this backend, when `run.include` / `run.exclude` leave out their tags, or when the test says they cannot run here: JobPlanRunIT's that decide how jobs end (`outcomes`, `outcome`, `complete`) without the fake agent, and all of them without an agent (`PlanRun.cannotRunHere`). One INFO line per scenario (`left out scenario '<name>' of expectations/<file>.yaml: <why>`), then `left out N scenarios that cannot run here`. A test whose scenarios are all left out passes with none (`allowZeroInvocations`).
- **Tests** the harness would skip as they start (`HarnessExtension.whyNotRun`): those that drive the fake agent when it is not running, `real-agent` tests without the real agent, `slow` tests not asked for, and tests whose tags the run does not select. They are left out as the tests are discovered (`junit/CannotRunHereFilter`, a JUnit launcher filter registered by the harness jar): `left out test <Class>.<method>: <why>`, then `left out N tests that cannot run here`. The filter reads the environment as `-Dharness.env` / `HARNESS_ENV` give it.
- **Tests that skip themselves** (an assumption) still count as skipped in Surefire and Failsafe, but are left out of the Reporting Labs report (`left out of the Reporting Labs report: <test> (<why>)`; `HarnessExtension.afterTestExecution` drops the test's slot, `RlInternal.discard`, before Reporting Labs' own `afterTestExecution` ends it as skipped). They are:
  - `SchedulerNavigationIT` "registered agent is listed": only with the fake agent, whose description is known;
  - `JobPlanProvisioningIT`: needs the fake agent to see what the dashboard provisions;
  - `EventDetailsIT`'s tests (`Scenarios.portable`): the project has no `expectations/search/event-details.yaml`, no such scenario, or it has `skip:`;
  - with `run.reportSkipped: true` only, the scenario tests' own skips: a scenario with `skip:`, and JobPlanRunIT's that need an agent or the fake agent.

## Configuration

Settings are layered; later layers win (`config/ConfigLoader`):

1. `config/harness.default.yaml`. Every setting is documented here. (A project without one gets the copy bundled in the harness jar; likewise the environment files.)
2. `config/environments/<env>.yaml`, where the env comes from `-Dharness.env` or `HARNESS_ENV`: `compose-mongo` (default), `compose-solr`, `hybrid-*` and `local-*` (see [Your own MongoDB and Solr](#your-own-mongodb-and-solr)), or `remote-*` and `external` (see [Without Docker](#without-docker)).
3. `config/harness.yaml`. Optional: the project's own settings, for every environment (see [Running on your own data](#running-on-your-own-data)).
   Then `config/local.yaml`. Optional and git-ignored: one person's settings.
4. `-Dharness.<section>.<key>=value`, for example `-Dharness.dashboard.url=http://host:9090`.
5. `HARNESS_<SECTION>_<KEY>` environment variables, for example `HARNESS_RUN_INCLUDE=smoke,search` or `HARNESS_MONGO_URI=...`.

### Your own MongoDB and Solr

The harness can run against datastores you already run, instead of the docker ones it starts: a MongoDB Atlas deployment or your own MongoDB, and your Solr server. It uses **a database and a core set aside for testing** on those servers, because it deletes everything in them before each run.

| Environment | Datastore | Dashboard |
|---|---|---|
| `compose-mongo`, `compose-solr` (default) | docker, started by the harness, throwaway | docker |
| `hybrid-mongo`, `hybrid-solr` | yours | docker (only the dashboard container is started) |
| `local-mongo`, `local-solr` | yours | a local Java process (no docker at all) |

```bash
# MongoDB: a database of its own
HARNESS_MONGO_URI='mongodb+srv://user:password@cluster.example.com/' HARNESS_MONGO_DATABASE=ikasan_harness \
  mvn -Pall,e2e verify -pl test-harness -Dharness.env=hybrid-mongo        # or local-mongo

# Solr: a core of its own
HARNESS_SOLR_URL=http://solrhost:8983/solr HARNESS_SOLR_CORE=ikasan_harness HARNESS_SOLR_USERNAME=... HARNESS_SOLR_PASSWORD=... \
  mvn -Pall,e2e verify -pl test-harness -Dharness.env=hybrid-solr         # or local-solr

# both backends in one run, as -Dharness.env=all does with docker
... mvn -Pall,e2e verify -pl test-harness -Dharness.env=all -Dharness.stack=hybrid     # or -Dharness.stack=local

mvn -q exec:java -Dexec.args="check" -Dharness.env=local-mongo           # can it be used, and would it be wiped? Changes nothing
```

**What to prepare**
- *MongoDB:* a database for the tests, and a user who may read and write it, create indexes, and list and create Atlas Search indexes. The dashboard's searches need Atlas Search, so the deployment must have it. The harness applies the Ikasan indexes and search index itself, and waits until the search index can be queried.
- *Solr:* a standalone Solr with a core created from the Ikasan configset, and a user who may read and update it. `mvn -q exec:java -Dexec.args="export solr-configset <dir>"` writes the configset the harness carries; create the core from it (for example `bin/solr create -c ikasan_harness -d <dir>`).
- SolrCloud, and MongoDB without Atlas Search, are not supported.

**The harness only wipes a datastore it has claimed** (`seed/StoreGuard`). The baseline deletes every document of the collection or core, so before its first write to a datastore it did not start, the harness decides:

1. A host, database, collection or core whose name looks like production (`seed.productionPattern`: `prod`, `production`, `prd` or `live` as a word) is **refused**, whatever else is set.
2. One that holds the harness's marker (a document of type `harnessClaim`, written on an earlier run) is wiped.
3. An empty one is claimed: the marker is written, and it is wiped from then on.
4. One that holds data is **refused**. The message gives the number of documents and the exact line to add to `config/harness.yaml` if this really is the test datastore:
   ```yaml
   seed:
     allowWipe: ["mongo.example.com:27017/ikasan_harness/ikasan"]
   ```
   With that line the harness claims it and wipes it.

The wipe keeps the marker, and `capture` leaves it out. Personas (users and roles for the access tests) are only written to a claimed datastore too. The docker datastores the harness starts are not guarded: they are throwaway by construction, on ports of their own.

**Before a run**, the harness checks the datastore and says in words what is wrong: it cannot connect or log in, there is no Atlas Search, the core does not exist or was not made from the Ikasan configset. The server's version is logged, and shown on every test in the report (`mongo version`, `solr version`), so a report says what it was run against.

**Credentials** come from the environment (`HARNESS_MONGO_URI`, `HARNESS_SOLR_USERNAME`, `HARNESS_SOLR_PASSWORD`), not from files in the repository. The harness passes them to the dashboard in its environment, never on a command line, and leaves them out of its messages.
- *TLS:* for MongoDB, `tls=true` in the connection string (Atlas's `mongodb+srv` turns it on itself). The Java driver ignores `tlsCAFile`: with a private certificate authority, MongoDB, like Solr over HTTPS, needs a JVM trust store: `-Djavax.net.ssl.trustStore=...` for the harness (in `MAVEN_OPTS`, or failsafe's `argLine`) and in `dashboardProcess.jvmArgs` for the dashboard.

**The dashboard**
- *`hybrid-*`:* the dashboard container is started against your datastore. An address on this machine (`localhost`) is passed to the container as `host.docker.internal`.
- *`local-*`:* the dashboard jar runs as a local Java process with the same harness properties as the container (`dashboardProcess`), on the port of `dashboard.url`. It runs `target/ikasan-dashboard.jar`, which the build copies from the Maven repository, or the jar `dashboardProcess.dashboardJar` names. It runs on the harness's JVM unless `dashboardProcess.java` names another `java`. Its console output goes to `target/dashboard-<backend>.log`, and its last lines are logged if it fails to start.
  It is told to report to itself on that port (`ikasan.dashboard.extract.base.url`), or its own system events and flow states never arrive.
  Everything it writes stays in `target/dashboard-<backend>/` (its scheduler queues and transaction store, emptied at each start, and its logs). The dashboard's own default for the queues is a fixed path, `/opt/data/bigqueue`, which a dashboard really installed on the machine uses too; the harness overrides it (`DashboardProcessTest`).
- Either way the harness restarts the dashboard after seeding, and stops it when the run ends.
- The fake scheduler agent and fake modules run in the test JVM; a local dashboard reaches them on `localhost`. With `local-*`, the real agent (`scheduler.agent: real`) needs one already running: set `scheduler.realAgentUrl` to its URL.

### Slow machines and CI

Every timeout and wait is multiplied by `run.timeoutScale` (`support/Timeouts`). That covers:
- Playwright's action, navigation and assertion timeouts;
- the tests' waits for asynchronous work, such as search indexing, job states and module calls;
- the dashboard start-up timeout and HTTP timeouts.

A job plan run's waits are the exception: each `expect`, and a new instance becoming `WAITING`, wait up to `run.planRunTimeoutSeconds` (default 180), as it is set, not scaled (`HARNESS_RUN_PLAN_RUN_TIMEOUT_SECONDS`).

On a real agent, a plan run scenario does not start until the one before it has finished. Its instance must be `ENDED` or `COMPLETE`, or no longer live, within `run.planRunTimeoutSeconds`; otherwise a WARN names it and the run goes on. Then the harness waits `scheduler.settleSeconds` more (default 0, not scaled; `HARNESS_SCHEDULER_SETTLE_SECONDS`), so that a busy dashboard or agent has caught up with one scenario before the next starts. Raise it when, on a loaded installed dashboard, the scenario after a large one fails while the dashboard is still working through the large one.

Opening a view (`Vaadin.gotoRoute`, which `JobPlansPage.open` and the other page objects use) waits only until the dashboard has answered, not for the page's `load` event, and then until Vaadin is ready: the Flow client that draws the view (`ROOT` in `window.Vaadin.Flow.clients`) has started, and no client has a round trip in flight. The client-side router's `TypeScript` client registers first and is idle at once, so it alone does not count: counting it let `ContextInstanceTabsIT` read the tabs of a view not yet drawn. A busy dashboard held `load` back for over 120 s straight after a large plan run on remote-solr, while the page could already be used. If the view is not ready within the normal timeout, it is loaded once more, with a WARN "... was not ready after N s; loading it again once"; only a second time out fails the test.

The default of `0` means automatic: `3` when the environment variable `CI` is `true` (GitHub Actions sets it), otherwise `1`. Raise it if a CI machine is slower still, with `HARNESS_RUN_TIMEOUT_SCALE=5` or `-Dharness.run.timeoutScale=5`. Locally, a failing wait still fails at the usual speed.

In CI the harness runs on GitHub Actions (`.github/workflows/end-to-end.yml` at the repository root), beside the workflow that builds and deploys (`.github/workflows/build-and-deploy.yml`). It runs on pull requests to the maintained branches and on release tags, in two jobs side by side: `End-to-end tests (mongo)` and `End-to-end tests (solr)`. Each job builds the dashboard and the harness, installs Chromium and its system libraries with the Playwright CLI, and runs `verify`. Branch protection requires both checks before a pull request is merged. The build needs the repository secret `VAADIN_PRO_KEY`, which a pull request from a fork does not get: the check then stops at its first step, and the pull request is run from a branch of the repository instead. Each run keeps the Reporting Labs report, the failsafe reports and any screenshots and traces for 14 days, as the artifact `end-to-end-<backend>` on the run's page.

When `CI` is `true`, a failed test also prints into the build log the page it was on, the dialogs open there, the page's push websockets (when each opened, its connection id, how many messages it received and when the last one came, whether it closed; the dashboard logs each push connection's opening and closing with the same id, as the harness's dashboard runs with `PushHandler` at DEBUG), the dialogs and notifications after the page asks the dashboard for changes it has not pushed (Vaadin's poll: if the page changes then, the dashboard did its part and the push was lost), the last 400 lines of the dashboard's log and 100 of the datastore's (the mongo or solr container), and the dashboard's threads that are in Ikasan, Vaadin or Atmosphere code, from a thread dump (`docker compose kill -s QUIT`, which the dashboard survives: its container runs Java under an init process). The threads show what background work such as provisioning is doing or waiting for, and what holds up a change on its way to the browser (Vaadin's session lock, server push). The whole dump is kept as `target/playwright/<test>-threads.txt`, which the GitHub workflow keeps with the report.

When a job action on an instance's page fails (its icon cannot be found, the click never reaches the dashboard, or a plan run's submit does not change the job's status), the failure and the log, whether in CI or not, list every row of that job in the Job Instances grid, with its child plan, status and action icons, and the job's status before and after. Two WARN lines show the harness working round a lost click: "waiting for notification" (a job action waits for open notifications to close, and one was still open 6 s later, so it clicked anyway) and "clicking again" (the click never reached the dashboard).

Only waits are scaled, never data. Seeded events and expectations resolve their time tokens against one anchor taken at seeding, so a long run doesn't move them out of their search windows.

Tests check notifications with `Vaadin.expectNotification`. Its first argument is the page; the second, the notification's text. It checks every notification the page has shown, not just the ones still open. The dashboard closes notifications after 5 seconds, and a slow machine can spend that long between an action and its check.

When writing tests:
- wait through `Timeouts` (`Timeouts.seconds(30)`), never a bare `Duration`;
- check notifications with `Vaadin.expectNotification`, not by locating `vaadin-notification-card`.

### Without Docker

Three environments use no Docker at all. They differ in who runs the dashboard and the scheduler agent:

| Environment | The dashboard | The datastore | The job plans' agents | Seeded |
|---|---|---|---|---|
| `local-mongo`, `local-solr` | the harness runs the jar as a local Java process | yours | the fake agent, in the harness JVM | yes |
| `remote-mongo`, `remote-solr` | yours, installed and running | the one it uses | yours, real, on the dashboard's host | yes |
| `external` | yours, installed and running | the one it uses | the fake agent, unless set otherwise | no |

`remote-*` is the one for a customer without Docker: an installed dashboard, its MongoDB Atlas or Solr, and its scheduler agent, **set aside for testing**. The harness starts nothing; every run reloads the datastore and restarts the dashboard and the agent with the project's own commands. `customer-template/README.md` ("Without Docker") is the customer's guide; this section is how it works.

**Settings.** `config/environments/remote-*.yaml` sets: `compose.enabled` and `dashboardProcess.enabled` false, `seed.enabled` true, the dashboard's security documents in `seed.preserveTypes` (as `external`), `scheduler.agent: real`, `scheduler.planAgents: keep`, and empty `scheduler.realAgentUrl` and `scheduler.agentRestUrl` (an agent may register with any url, and is called on the url it registered). The project gives the rest, the urls and credentials in the environment:

| Setting | What it is |
|---|---|
| `dashboard.url`, `username`, `password`, `restUsername`, `restPassword` | the installed dashboard and the user the tests log in as (browser, and `/authenticate`) |
| `ssh.host`, `ssh.user`, `ssh.port` | the dashboard's host and the user to log in as. The harness speaks ssh itself (JSch, `support/HostCommand`): no ssh client is needed, and nothing is ever asked. Empty `host`: the commands run in this machine's shell (`sh -c`, `cmd /c` on Windows) |
| `ssh.password` or `ssh.identityFile` | the user's password (written `ENC(...)`), or a private key on this machine (OpenSSH or PEM, no passphrase, `~` expanded). Each is offered once: a wrong one fails at once |
| `ssh.knownHosts` | the known_hosts file the host's key is checked against (default `~/.ssh/known_hosts`). An unknown or changed host key is refused |
| `secrets.privateKeyLocation` | the private key (PEM, PKCS#8) that decrypts every `ENC(...)` setting, see below |
| `dashboard.stopCommand`, `dashboard.startCommand` | run on that host, e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard` and `... start-dashboard` |
| `dashboard.statusCommand`, `dashboard.runningPattern` | optional and better: e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh ps`, and a regular expression found in its output while the dashboard's process runs (`ikasan-dashboard running on PID`) |
| `scheduler.agentStopCommand`, `agentStartCommand`, `agentStatusCommand`, `agentRunningPattern` | the agent's, the same way |
| `dashboard.restartCommand`, `scheduler.agentRestartCommand` | instead of a stop and a start: one command each, a program and its arguments run on this machine without a shell (comma separated in the environment) |
| `dashboard.restartTimeoutSeconds` | how long a restart may take, the dashboard's and the agent's (default 300, scaled by `run.timeoutScale`) |
| `solr.*` or `mongo.*` | the datastore the dashboard uses. `solr.username` empty: no authentication header |
| `seed.allowWipe` | that datastore's name, once: see below |
| `run.ignoreHttpsErrors` | the browser accepts a dashboard certificate it cannot check, and the harness's calls to an agent's REST accept any agent certificate and host name |

**A run** (`support/Baseline`, `junit/HarnessSession`, `support/RestartCommand`):
1. A datastore whose name looks like production is refused. A seeded installed dashboard with no way to restart it (neither a stop and a start command, nor a restart command) stops the run here, before anything is wiped: the dashboard keeps job plans, agents and modules in memory, and would go on serving what the wipe removes.
2. StoreGuard decides whether the datastore may be wiped (see [Your own MongoDB and Solr](#your-own-mongodb-and-solr)). An installed dashboard's datastore is never empty (it holds the dashboard's users and setup), so the first time it is refused, with the `seed.allowWipe` line to add; the run then claims it.
3. The wipe keeps the security documents and the marker; the dataset is loaded (and, on MongoDB, the indexes and the Atlas Search index applied).
4. The dashboard is restarted (`RestartCommand.restartDashboard`).
   - *Stop, then start, with a status command:* the stop command runs to its end. `ikasan.sh` only signals the process and returns, so the harness then waits until the status command no longer finds the process (`runningPattern`, asked every 3 seconds) and `/actuator/health` no longer reports UP. It runs the start command once, and waits until health reports UP; if meanwhile the status shows the process not running, the run stops at once (it did not start, or died while starting).
   - *Stop, then start, without one:* after the stop, the harness waits until health no longer reports UP, runs the start command, and while the dashboard is not up and the last start has ended, runs it again every 20 seconds: a start while the old process is still exiting is refused ("already running, will not start"), and a later one starts it.
   - A stop or start that exits non-zero, a dashboard still running or answering after its stop, or one not up within `restartTimeoutSeconds`, fails the run with what the commands printed.
   - *One restart command:* the harness polls `/actuator/health` from the moment it starts, and the restart counts once health has left UP and come back. A command that fails, that ends without the dashboard ever stopping, or a dashboard not back in time, fails the run.
   - Either way a command still running once the dashboard is up (an ssh session held open by a process it started without redirecting its output) is left running. What the commands printed is kept in `target/restart-dashboard.log`.
5. Once the dashboard is up, the agent is restarted the same way (output in `target/restart-agent.log`): the wipe removed the agents' registrations, and an agent registers itself with the dashboard when it starts, so its registration is what "up" means. With its status command the harness waits after the stop until its process has gone and starts it once; without, its stop is not waited for and its start is run again every 20 seconds until the agents have registered.
6. The harness waits until every agent the plans of `data/jobplans` name is registered (`PlanBundle.agentsNeeded`; `scheduler.agentName` when there are no plans). A timeout names the agents missing. Registered is not yet ready: the harness then waits until each agent's REST url answers an HTTP request, any status ("the scheduler agent answers at <url>"), and 5 s more; one that does not answer within `dashboard.restartTimeoutSeconds` fails the run with the last error.
7. The tests run. The job plans are uploaded as they are (`planAgents: keep`), so their jobs run on the agents they name, and the scripts their commands call must be on those agents' host. Tests that need the fake agent, or this repository's fixtures, are skipped; see [Your own job plans](#your-own-job-plans) for what a run scenario checks on a real agent.

**Check first.** `mvn -q exec:java -Dexec.args="check" -Dharness.env=remote-solr` changes nothing and restarts nothing. It starts the browser (downloading it if it is not there, as a run would; on failure it says why: Linux libraries missing, or no browser and no internet), checks the datastore (it answers, its version, whether a run may wipe it), and for an installed dashboard it reports: `/actuator/health`, the REST login, whether ssh logs in to `ssh.host` (it runs `echo` there), what the status commands print and whether the running patterns find the dashboard and agent running (they are up, so a pattern that does not match is wrong), the stop and start commands a run would use (not run), and whether each agent the plans need is registered. `validate` lists those agents too (`agents        the job plans run on [...]`), and reports a seeded installed dashboard with no way to restart it, a stop command without its start command, a status command without its pattern, a pattern that is not a regular expression, and an `ssh.identityFile` that does not exist. `stack up|down` refuses an environment without Docker.

**What the machine running the tests needs.** Java 25, Maven, a browser for Playwright (see "Without internet" under [Running on your own data](#running-on-your-own-data); `check` starts it), and access to the dashboard's url, the datastore, and ssh on the dashboard's host (no ssh client is needed). Nothing connects back to it: there is no fake agent or fake module in `remote-*`, so no port on it needs to be open. The dashboard's `/actuator/health` must answer without a login, as it does by default.

**Encrypted settings.** Any setting may be written `ENC(...)` (`config/Encryption`), as Ikasan modules encrypt their properties (the Ikasan developer guide, "Encrypting Clear Text Passwords": jasypt-spring-boot's asymmetric encryptor). The value is the UTF-8 text encrypted with an RSA public key (`Cipher` `RSA`, PKCS#1 padding), Base64 encoded. `ConfigLoader` decrypts every one after the layers are merged, with `secrets.privateKeyLocation`: a PEM private key in PKCS#8 form, as `openssl genpkey -algorithm RSA` writes it. A setting written `ENC(...)` with no key, or the wrong one, stops the run, naming the setting and never its value. `mvn -q exec:java -Dexec.args="encrypt <public-key.pem>"` makes a value: it reads it from the console without showing it, or from the first line of the input, never from the command line. Values and key pairs are interchangeable with Ikasan modules': checked both ways against jasypt-spring-boot 3.0.3, with a key pair made by `openssl`.

**HTTPS with a private certificate authority.** The harness's calls to the dashboard use the JVM's trust store (`-Djavax.net.ssl.trustStore=...` in `MAVEN_OPTS`); the browser does not, so install the authority where the machine's browsers trust it, or set `run.ignoreHttpsErrors: true`. That setting also covers the harness's calls to a scheduler agent's REST (`scheduler/AgentRest`, submitting jobs): with it true they accept any certificate, for any host name; with it false they use the JVM's trust store too, and an agent whose certificate it cannot check fails with "the agent cannot be reached: PKIX path building failed".

**`external`** uses an installed dashboard exactly as it is: nothing is wiped, loaded or restarted, so only tests that do not depend on the dataset can pass. Seeding it (`seed.enabled: true`) behaves as `remote-*` does: it needs a way to restart the dashboard, and the datastore must be claimed.

**How `remote-*` was checked.** On a machine with Docker, the compose stack stood in for the installed system (Solr or MongoDB Atlas Local, the dashboard, and the real agent container renamed `orders-agent` with the template plan's two scripts), and the template was run against it with `-Dharness.env=remote-solr` and `remote-mongo`.
- The stop, status and start sequence was run, with and without status commands, with commands that behave as `ikasan.sh` does: `docker kill -s TERM` returns at once, `docker start` does nothing while the container is still there, and `docker inspect` is the status.
- ssh was checked against a throwaway OpenSSH server container, with a fake `ikasan.sh` (`stop-dashboard` signals a process that takes 3 seconds to exit, `start-dashboard` refuses while it is there, `ps` prints its state): login with an `ENC(...)` password and with a key, the stop, status and start sequence over ssh, and a wrong password, a wrong key, an unknown host key and a missing known_hosts file failing at once.
- Not checked: the two together (a dashboard really stopped and started over ssh), the customer's own `ikasan.sh`, SolrCloud, and a remote Atlas cluster.

## Running on your own data

The harness is also a binary. A project of its own, with **no Java**, can run it on its own baseline data and expectations: for example a customer checking a dashboard release against data shaped like theirs. `customer-template/` is such a project; copy it out of this repository to start one.

```
my-dashboard-tests/
  pom.xml                       # the harness jars, the dashboard jar, failsafe: from the template
  config/harness.yaml           # the project's settings (the dataset to load, image registry, ports)
  data/baseline/manifest.yaml   # its datasets (NDJSON, time tokens), see Datasets
  data/personas.yaml            # optional: users with narrower access, for the access tests
  expectations/**.yaml          # its scenarios
```

```bash
mvn -q exec:java -Dexec.args="validate"     # read every file of the project and report problems; starts nothing
mvn verify                                  # stack up, data loaded, portable tests run, report written
mvn verify -Dharness.env=compose-solr
```

- **What the project gets from the harness.** Two artifacts: `org.ikasan:ikasan-test-harness` (page objects, seeders, the JUnit extension) and its `tests` jar (the `*IT` classes, which failsafe runs with `dependenciesToScan`).
  The main jar also carries, under `harness-defaults/`, what a project need not supply: `config/harness.default.yaml` and the environments, the docker stack (`docker/**`), the Mongo index definitions and the Solr configset.
  A file of the same path in the project wins (`ConfigLoader#resolveOrDefault`), except the datastore definitions, which are always the bundled ones (`ConfigLoader#bundled`). Otherwise the bundled copy is used, unpacked to `target/harness-defaults/` because docker mounts real files.
- **What is never bundled.** Baseline data, personas, job plans and expectations are read from the project only. This repository's baseline cannot leak into another project's run.
- **The dashboard under test.** With Docker (and `local-*`), the template fetches `org.ikasan:ikasan-dashboard` at `ikasan.version` from the Maven repository. To use a jar on disk: `-Ddashboard.jar=/path/to.jar -Ddashboard.copy.skip=true`. Without Docker (`remote-*`, `external`), the dashboard is the installed one, and the template's profiles of the same names skip the jar.
  Keep the harness and the dashboard at the same version: the harness finds elements by that dashboard's ids.
- **Which tests run.** Only the **portable** tests (`harness.include=portable`, set in the template): those that take every input and expected value from the project's expectation files. A test whose file the project does not have is skipped, so a project writes only the files it wants checked.

  | Test | Expectations file | Checks |
  |---|---|---|
  | `search/SearchIT` | `search/wiretap.yaml`, `error.yaml`, `exclusion.yaml`, `replay.yaml`, `combined.yaml` | searches: totals and complete grid rows |
  | `search/EventLifeIdIT` | `search/event-life-id.yaml` | the `eventLifeId/{id}` view |
  | `search/EventDetailsIT` | `search/event-details.yaml` | the wiretap, error and exclusion dialogs; CSV and ZIP exports |
  | `access/AccessViewsIT` | `access/views.yaml` | per persona: the views offered and refused |
  | `access/AccessSearchIT` | `access/search.yaml` | per persona: types, modules and actions offered in search |
  | `rest/RestContractIT` | `rest/endpoints.yaml` | REST reads: content, 401 without a token, 403 for a persona without REST access |
  | `admin/AdminGridsIT`, `admin/AdminNavigationIT` | `admin/grids.yaml`, `admin/navigation.yaml` | the administration views |
  | `auth/LoginIT` | `auth/login.yaml`, `auth/deep-links.yaml` | login, logout, links restored after login |
  | `scheduler/JobPlanRunIT` | `scheduler/plan-runs/*.yaml`, with `data/jobplans` | the project's job plans upload and run as stated (see [Your own job plans](#your-own-job-plans)) |

  The files in this repository's `expectations/` are worked examples of each. Every other test (the scheduler, the exclusion and replay lifecycles, ingestion, business streams, the admin changes) needs this repository's fixtures and fake modules, and is not run by other projects.
  `PortableTestsTest` fails this module's build when a portable test names a value of our baseline in Java.
- **Getting data.** Write NDJSON by hand, or capture it from an environment that has it: `mvn -q exec:java -Dexec.args="capture my-dataset wiretap,error"` (see Datasets). Captured data is the project's to review before it is committed.
- **Where the data goes.** Nowhere: the stack, the report (`target/reporting-labs/index.html`), its screenshots and traces are all local, and they do contain the project's data.
- **Your own MongoDB and Solr.** The `hybrid-*` and `local-*` environments run against datastores you already run, in a database and a core set aside for testing: see [Your own MongoDB and Solr](#your-own-mongodb-and-solr).
- **Without docker hub.** `compose.images` (in `config/harness.yaml`) names the same images in another registry.
- **Without Docker at all.** `remote-mongo` / `remote-solr` run against an installed dashboard, its datastore and its real agent; `local-mongo` / `local-solr` run the dashboard jar as a local process. See [Without Docker](#without-docker).
- **Without internet.** Playwright downloads its browser on first use (`browser install` does it at once), into `~/.cache/ms-playwright` (Linux), `~/Library/Caches/ms-playwright` (macOS) or `%LOCALAPPDATA%\ms-playwright` (Windows). Copy that whole folder (headless runs use its `chromium_headless_shell-*`) from a machine of the same system and harness version, and set `PLAYWRIGHT_BROWSERS_PATH` to it, with `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`.
- **Publishing the harness.** `mvn -Pall,e2e install -pl test-harness -Dharness.skip=true` installs both jars locally; `deploy` publishes them. The module is only in the build with the `e2e` profile, so the deploy jobs of `.github/workflows/build-and-deploy.yml` (snapshots from the maintained branches, releases from tags) name it: `-Pall,e2e`.

### Writing expectations with an AI agent

The template carries skills an AI agent can follow to write expectations for a project's data and job plans: `customer-template/AGENTS.md` (the entry point) and `customer-template/skills/`.

- **Model agnostic.** They are plain Markdown with numbered steps, and assume only that the agent can read and write files and run a shell command. They name no vendor, model or agent tool (`SkillsTest` fails the build if one appears). `AGENTS.md` is the only entry point: there is no file named for one vendor's agent, so an agent that does not read `AGENTS.md` by itself is told to once.
- **`describe` gives the agent facts, so it does not interpret raw files** (`cli/Describe`). Nothing is started.
  ```bash
  mvn -q exec:java -Dexec.args="describe"               # datasets, job plans, personas, and gaps: data with no expectations yet
  mvn -q exec:java -Dexec.args="describe dataset"       # each event as its search grid row (time tokens in |table form) and its dialog
  mvn -q exec:java -Dexec.args="describe plan <NAME>"   # each job, and what it waits for: AND(a, b), OR(b, c); how a run starts
  mvn -q exec:java -Dexec.args="describe personas"      # each persona's policies
  ```
  The output is YAML, so a grid row can be copied into an expectations file as it is; `--json` gives JSON.
- **`validate` is the agent's check after every file.** Besides the formats, it now reports a search row that is not an event of the dataset (a made-up value, or a dataset that changed), and it checks each run scenario against its plan.
- **The skills:** `set-up-the-harness` (asks for every setting of the way the project runs, Docker or not, and writes the ones that are not secret; `SkillsTest` checks that it names every setting of `harness.default.yaml`), `write-search-expectations` (a dataset), `write-job-plan-runs` (a job plan: happy path, failure and recovery, AND and OR, parameters, derived from what each job waits for), `write-access-expectations` (personas) and `check-and-run`.
  - They tell the agent to **ask the person** where the data cannot say what is intended: which failures matter, who may see what.
  - `check-and-run` forbids editing an expectation to make a test pass. A failure is first classified: the expectation was wrong about the data, or the dashboard did something else (a finding, left failing), or it cannot be told (ask).
- **Kept true by `SkillsTest`:** the commands and expectation files the skills name exist; their job plan examples parse against the template's sample plan with the real parser; their search examples only use events of the sample dataset; the list of dashboard views they carry is this repository's own.

### Your own job plans

A project can bring its own scheduler job plans and say what must happen when they run (`scheduler/JobPlanRunIT`, portable).

```
data/jobplans/NIGHTLY-SETTLEMENT.zip        # a plan as a dashboard exports it (plain, not "with tokens"),
data/jobplans/DAILY-ORDERS/                 # or unpacked: context/<PLAN>.json, jobs/<type>/<job>.json
expectations/scheduler/plan-runs/*.yaml     # the runs: any number of files, e.g. one per plan
```

A folder is a plan when it holds `context/`; the harness zips it when it uploads it (`target/jobplans/`). When a plan is there both ways, the folder is used. The template's sample plan is unpacked: a change to a job then shows line by line in a review.

- **Every plan is uploaded** through the Job Plans grid, and its jobs must be provisioned to their agents. This needs no expectations (`scheduler.checkEveryPlan`).
- **Each scenario is one run** of an instance of its plan:

  ```yaml
  scenarios:
    - name: settlement recovers after the extract fails
      input:
        plan: NIGHTLY-SETTLEMENT
        parameters: { BUSINESS_DATE: "2026-01-02" }   # optional: the instance is created with these values
        outcomes:                                     # how these jobs end; a job not listed succeeds
          extractTrades: { fail: 2 }                  # with return code 2
          reconcile: running                          # stays RUNNING until a 'complete' step
        steps:
          - fire: startOfDay                          # a job the agent itself triggers (a scheduled or file job)
          - expect: { jobs: { loadTrades: COMPLETE, extractTrades: ERROR }, notRun: [publish] }
          - reset: extractTrades
          - outcome: { extractTrades: succeed }
          - submit: extractTrades
          - complete: reconcile
      expect:
        instance: ENDED
        jobs: { publish: COMPLETE }
        otherJobs: COMPLETE                           # every job not named above
        before: [[loadTrades, extractTrades], [reconcile, publish]]   # sent to the agent in this order
        notRun: []
        sent: { publish: { parameters: { BUSINESS_DATE: "2026-01-02" } } }   # what the agent received with the job
  ```

  | Step | What it does |
  |---|---|
  | `fire: job` | the agent fires a scheduled or file job, as it would when its time or file comes |
  | `submit: job` | an operator submits the job by hand (through the instance's page) |
  | `hold`, `release`, `skip`, `disable`, `reinstate`, `reset: job` | that operator action on the job |
  | `holdAll`, `releaseAll: CHILD-PLAN` (or `true` for every child plan) | hold or release every job |
  | `globalEvent: name` | raise a global event |
  | `outcome: { job: succeed \| running \| { fail: N } }` | change how a job ends from now on |
  | `complete: job` (or `{ job: x, fail: N }`) | end a job that is `running` |
  | `expect: { instance, jobs, notRun }` | wait until these are so (up to a minute), then go on |

- **Naming a job:** by its name, or `CHILD-PLAN/name` when several child plans use the name. The agent, the child plan and the job's type are read from the bundle.
- **Statuses** are written as the REST api gives them: `WAITING`, `RUNNING`, `COMPLETE`, `ERROR`, `ON_HOLD`, `SKIPPED`, `DISABLED`, ... (`ON HOLD` is read as `ON_HOLD`). An instance that has ended is `ENDED`.
- **A failure says where the run stands:** every job with its status, and the jobs sent to the agent in order.
- **`validate` checks the scenarios against the bundles** without starting anything: a plan with no bundle, an unknown job, a name that is more than one job, an unknown step or key, an outcome for a job the agent never runs.
- **What runs the jobs.**
  - *The fake agent* (default). No command is run. The harness registers itself as **every agent the plans name** (each under the name `scheduler.agents` gives it), and a job ends as the scenario says. Set `scheduler.fakeOutcomes: succeed` (the template does), so that a job no scenario mentions succeeds: the default reads `exit 3` and `sleep 300` in command lines, which only suits this repository's fixtures.
    This tests the **plan**: dependencies, order, parameters, recovery. It does not test the scripts.
  - *A real agent.* The commands really run: on the stack's one agent container (`-Dharness.scheduler.agent=real`, see [Agent modes](#agent-modes-scheduleragent)), or on an installed dashboard's own agents (`remote-*`, see [Without Docker](#without-docker)).
    - On the container, a plan that names several agents is uploaded with every job moved to that one agent (`scheduler.planAgents: one`, `JobPlans.zip(plan, agent)`). On installed agents the plan is uploaded as it is (`planAgents: keep`), and every agent it names must be registered.
- **Agent names are configuration, not code.** The plan files keep the agent names they were written with. `scheduler.agents` in `config/harness.default.yaml` maps each name the plans use to the name it runs as on the dashboard (by default its own: `scheduler-agent` and `second-agent`). The harness applies the map everywhere:
  - it renames the agents as it uploads a plan (`JobPlans.zip(plan, scheduler)`), each job's `agentName` and identifier in one pass;
  - the fake agent registers under the mapped names;
  - real-mode checks wait for the mapped names;
  - the tests get a name with `scheduler.agent("<name in the plans>")` (`Instances.agent()` for the harness's own plans);
  - an expectation file writes it `{{agent:<name in the plans>}}`, e.g. `{{agent:scheduler-agent}}-okA`.

  A name the map does not hold is kept. On the Docker stack's real agent (`planAgents: one`) every name is `scheduler.agentName`. Change the map in `config/harness.yaml` or an environment file (one key of a map cannot be set with `-D` or an environment variable), and keep `scheduler.agentName` one of its names.
    - Scenarios that decide outcomes (`outcomes`, `outcome`, `complete`) are skipped, `fire` submits the job by hand, and `before` and `sent` are not checked (the harness cannot see what a real agent was sent).
    - The commands need their scripts: on an installed agent, on its host; on the container, a project adds them with a `docker/compose.agent.yml`, which is merged over the stack's compose file. Write its paths with `${HARNESS_ROOT}` (the project's folder), because compose resolves relative paths against the stack's own file:
      ```yaml
      services:
        scheduler-agent:
          volumes:
            - ${HARNESS_ROOT}/scripts:/opt/orders/bin:ro
          environment:
            ORDERS_ENV: test
      ```
- This repository's `expectations/scheduler/plan-runs/` uses every step on its own fixtures, on both backends.

## Datasets (`data/baseline`)

- `manifest.yaml` defines the datasets. A dataset can `extends` others, and documents with the same id are overridden.
- Each dataset is a directory of NDJSON files, one document per line.
  - Field names are the shared Ikasan entity fields (`org.ikasan.spec.entity.EntityFields`).
  - The primary key is in `id`. The Mongo seeder stores it as `_id`.
  - `payloadRaw` (a replay event's raw bytes) is written as base64; the Mongo seeder stores it as BSON binary.
- The `core` dataset holds wiretaps, errors, exclusions (one per error whose `errorAction` is `ExcludeEvent`; the id is `<module>:exclusion:<errorUri>` and the exclusion dialog reads that error) and replay events, over two modules.
- Time values can use **time tokens**: `{{now}}`, `{{now-5m}}`, `{{now+30d}}`, `{{today@09:00}}`, `{{now-1d|iso}}`. Expectation files can also use **agent tokens**, `{{agent:scheduler-agent}}`: the name that agent of the job plans runs as here (`scheduler.agents`).
  Tokens resolve against a clock anchor: the run start, or `seed.clockAnchor`. Date-based behaviour therefore gives the same results on any day.
- **Capturing state:** to add data that is easier to create through the dashboard (job plans, business streams, configuration):
  ```bash
  mvn -q exec:java -Dexec.args="seed"
  # ... create the state in the dashboard UI or via its REST api ...
  mvn -q exec:java -Dexec.args="capture my-dataset scheduledContext,jobLockCache"
  ```
  This writes one NDJSON file per type, with timestamps turned into tokens, and prints the manifest entry to add.

## Personas (`data/personas.yaml`)

Users with narrower access than admin, for the role-based access tests (`it/access`). Each persona is a user with a role of the same name holding exactly the listed policies (the dashboard's baseline policies, whose names are the authorities the UI checks), optionally scoped to modules and job plans.

- `support/Personas` writes their `securityRole`, `securityPrincipal` and `securityUser` documents straight into the store (the same fields in Mongo and Solr) the first time a test asks for a persona, after the dashboard has created its baseline policies. The password is `{noop}` + `password` from the file.
- A test (or class) logs in as one with `@LoginAs("access-reader")`; each persona logs in once per session.
- A test that takes the persona from a scenario calls `session.loginAs(context, persona)` before its first navigation (`AccessViewsIT`, `AccessSearchIT`).
- Seeding personas adds users and roles, so classes that use them are tagged `mutating` and run after the read-only classes (e.g. `AdminGridsIT`, which lists every user and role).
- `Vaadin.isShown(locator)` answers "is this offered to the user": rendered and not hidden by `setVisible(false)`, regardless of a collapsed menu.

## Expectations (`expectations/`)

Each feature has YAML scenario files. A `@ParameterizedTest` loops over the scenarios, so adding a case needs no code:

```yaml
scenarios:
  - name: wiretaps by payload term
    tags: [wiretap]                 # selection via run.include / run.exclude
    backends: [mongo, solr]         # optional
    skip: false                     # or a reason string
    input:  { from: "{{now-1d}}", to: "{{now+1h}}", types: [wiretap], term: "expedite" }
    expect: { total: 1, visibleText: [harness-module-a] }
```

```java
static Stream<Scenario> scenarios() { return Scenarios.load("search/wiretap", "search"); }

@ParameterizedTest(name = "{0}") @MethodSource("scenarios")
void search(Scenario s, SearchPage page) { page.open().search(s.input(SearchInput.class)); ... }
```

- `Scenario.input(Type.class)` and `expect(Type.class)` bind the YAML to records.
- A top-level `defaults: { input: {...}, expect: {...} }` is what every scenario of that file starts from (`rest/endpoints.yaml` names the refused persona once that way).
- A test tagged `portable` is skipped when its file, or its named scenario, is missing (`Scenarios.load(..., Scenarios.PORTABLE)`, `Scenarios.portable(file, name)`). Any other test fails.

### Grid rows

Grid expectations list complete rows (`support/GridRows`):

```yaml
patterns:                                   # named regexes for values that genuinely vary
  timestamp: '/\d{2}/\d{2}/\d{4} \d{2}:\d{2}:\d{2}\.\d{3} \[.+ - .+\]/'
scenarios:
  - name: all errors in the last day
    expect:
      rowsExact: true                       # the grid holds exactly these rows (any order)
      rows:
        - { "Entity Type": error, "Module Name": harness-module-a, "Flow Name": Order Flow, "Component Name": orderProducer,
            "Event Id / Error URI": "EVT-ERR-001 / err-0001", "Timestamp": "{{now-7m|table}}" }
        - { ..., "Last Access": "@timestamp" }   # a named pattern
```

- `Grid.rows()` reads **every** row, scrolling through the virtualised grid, as `header -> cell text`.
  - Columns without a header (checkboxes, action buttons) are left out.
  - The search results' type icon is reported as `Entity Type`.
- Each expected row must give a value for **every** column, otherwise the test fails, so an expectation can't quietly check only part of a row.
- A value matches exactly. A value written as `/regex/` must match the whole cell, and `"@name"` uses a pattern from the file's `patterns:` map.
- `{{…|table}}` renders a time token the way grids display it (`dd/MM/yyyy HH:mm:ss.SSS [zone - abbreviation]`). This works because the browser's time zone is pinned to `run.timezone` (default: this machine's zone). The zone name is the one the browser reports, since the dashboard shows that: every name for UTC (`Etc/UTC` on Linux and CI servers, `Zulu`, `GMT`) is used as `UTC`. The browser also renames old zone names such as `US/Eastern`; the harness then stops at the start and says which name to set.
- The search and role/policy expectations are complete copies of the baseline data: `data/baseline/core/*.ndjson`, and `baseline-security/*.json` in persistence-initialisation. Change both together.
- A seed records its clock anchor in `target/harness-clock-anchor`. `HARNESS_SKIP_BASELINE=true` runs reuse it, so exact timestamps still match.
- `expectations/env/<env>/...` is layered over the defaults, matching on file and scenario name. Use it to adjust individual values for one environment.

## Scheduler

The scheduler tests run job plan instances end to end: upload a plan, create an instance from the Job Plans grid, start its root job, and follow the dashboard sending command jobs to a scheduler agent and the agent reporting back, to completion; plus the operator actions on running instances.

### Agent modes (`scheduler.agent`)

| Mode | What runs the jobs | Use |
|---|---|---|
| `fake` (default) | `scheduler/FakeSchedulerAgent`, an HTTP server inside the harness JVM | fast and deterministic; outcomes can be scripted |
| `real` | the Ikasan `scheduler-agent` jar in a container (compose service `scheduler-agent`, profile `agent`), or an installed dashboard's own agents (`remote-*`) | real commands, real logs, kill |
| `none` | nothing | job plans can be managed, but command jobs never run |

**Fake agent.** `HarnessSession` starts it after the baseline and registers it with the dashboard as a `SCHEDULER_AGENT` module at `http://host.docker.internal:18090/scheduler-agent` (an agent must be registered before an instance is created: the instance keeps the agents' urls).
- It answers every call the dashboard makes to an agent (job provisioning, context instances, initiations, kill, ...) and records them: `calls()`, `initiations(instanceId)`, `awaitInitiation(...)`, `awaitFireNow(...)`.
- An initiated job "runs" and reports back to `PUT /rest/event/scheduled`: a starting event, then the outcome. The outcome comes from the job's command line, the way a real agent would end it: `exit N` (N &ne; 0) fails with return code N, `sleep S` runs for S seconds, anything else succeeds (`echo X` is its output). A job initiated as skipped is reported as skipped without running, as the real agent does.
- Tests can override that: `script(job, Outcome.fail(3) | succeed() | runUntilCompleted())`, then `complete(instanceId, job, outcome)`. `script(instanceId, job, outcome)` does so for one instance only.
- It stands in for every agent named by the plans of `data/jobplans`: each is registered at the fake agent's url when the session starts.
- `scheduler.fakeOutcomes: succeed` makes every unscripted job succeed, whatever its command (for a project's own plans).
- Scheduled (quartz) and file jobs are fired by the agent itself, so tests fire them with `fireJob(plan, instanceId, job, childContexts, outcome)`.
- Tests that take a `FakeSchedulerAgent` parameter are skipped in the other modes.

**Real agent.** `-Dharness.scheduler.agent=real`. After the baseline the harness (re)starts the `scheduler-agent` container and waits until the agent has registered itself with the dashboard.
- The jar is `scheduler.realAgentJar` (default `~/.m2/repository/org/ikasan/scheduler-agent/5.0.0/scheduler-agent-5.0.0.jar`); 5.x targets Java 26, hence `eclipse-temurin:26-jre`.
- The 5.x jars ship without `application.properties`: `docker/agent/application.properties` is the last committed one (from the ikasan repo), and `docker/agent/application-harness-agent.properties` adapts it to the container (in-memory H2, state under `/tmp/agent`, the url it publishes, the dashboard at `http://dashboard:9090`).
- The agent refuses to run jobs until its start-up recovery of live instances from the dashboard has completed (`context.instance.recovery.active`, keep it `true`).
- Its log is in the container: `docker exec ikasan-harness-scheduler-agent-1 cat /tmp/agent/logs/application.log`; job output is under `/tmp/agent/process-logs`.
- Tests tagged `real-agent` only run in this mode.
- A job plan run's `fire` and `submit` steps submit the job by hand. With `scheduler.submitVia: rest`, the default, the harness calls the agent's REST endpoints as the dashboard's Submit Job does (`SchedulerApi.submitJob`, `scheduler/AgentRest`). A command job is sent its initiation event, built from the live instance (`GET /rest/contextMachine/{id}/context`) with the instance's parameters. A scheduled job is fired now, and a file job is fired now in dry run, which is turned off again 3 s later; either is fired by its flow on the agent, `jobName_<top-level plan name>`, whatever child plan it is in (see the Hold All fault under [Things to know](#things-to-know)). Unlike Submit Job, nobody is recorded under Manually Submitted By, and job locks are not consulted. With `ui`, the harness clicks Submit Job on the instance's page instead.
- The harness reaches the agent at `scheduler.agentRestUrl`: by default `http://localhost:18080/scheduler-agent`, the container's host port, because the url the agent registers is on the compose network. Set it when `HARNESS_AGENT_PORT` changes the port. It authenticates as `scheduler.agentRestUsername` / `agentRestPassword` (HTTP Basic), or, when they are empty, as `dashboard.restUsername` / `restPassword`, as the dashboard sends its own REST user (`rest.module.username`).
- A call that cannot reach the agent (connection refused, timed out or reset) is tried again every 3 s, for up to `scheduler.agentRetrySeconds` (default 120, not scaled by `run.timeoutScale`; 0 = no retry), each attempt logged at INFO ("the agent cannot be reached (...), attempt N: trying again in 3 s"); after that the step fails with "the agent cannot be reached: ...". A call the agent answered is never tried again, whatever its status.
- In the other modes the harness removes a `scheduler-agent` container left from an earlier real run: it would keep re-registering itself under the same name and take the jobs away from the fake agent.

**Installed agents** (`remote-*`). The same mode, `real`, on an installed dashboard's own agents, which the harness neither starts nor stops: after the dashboard's restart it stops and starts them with `scheduler.agentStopCommand` / `agentStartCommand` over ssh (or runs `scheduler.agentRestartCommand`), if set, and waits until every agent the plans name is registered, with any url (`realAgentUrl` empty). An agent registers some seconds before its REST takes connections, so the harness then waits until each agent's url answers an HTTP request (any status; every 2 s, with the agent's TLS settings and user, within `dashboard.restartTimeoutSeconds`), logs "the scheduler agent answers at <url>", and waits 5 s more. A plan run submits to each agent at the url it registered (`agentRestUrl` empty). See [Without Docker](#without-docker).

### Job plan fixtures (`data/jobplans/<PLAN>`)

Each fixture is an unpacked job plan bundle, or a `<PLAN>.zip` as a dashboard exports it. Here they are unpacked: (`context/<PLAN>.json`, `jobs/{internal,quartz,global,file}/*.json`, and optionally `notification/` and `notification_details/`); `scheduler/JobPlans.zip(plan)` zips it for the upload dialog. All use agent `scheduler-agent`, a yearly time window (`0 0 0 1 1 ? *`, so instances start only when a test creates them), a one day duration, and may run concurrently.

| Plan | Shape | Used for |
|---|---|---|
| `E2E-CHAIN` | quartz `trigger` &rarr; `okA` (`echo alpha`) &rarr; `okB` (`echo beta`); ends when complete | the happy path |
| `E2E-FAILURE` | `trigger` &rarr; `failJob` (`echo boom; exit 3`) &rarr; `after` | errors, acknowledge, reset |
| `E2E-LOGIC` | `trigger` &rarr; `a`, `b`, `c`; `d` = AND(a, b); `e` = OR(b, c) | dependency logic, hold/release all |
| `E2E-SLOW` | `trigger` &rarr; `slowJob` (`sleep 300`) &rarr; `next` | running jobs, kill |
| `E2E-PARAMS` | `trigger` &rarr; `paramJob` (`echo $GREETING`); plan parameter `GREETING=hello` | parameters |
| `E2E-GLOBAL` | global event `e2e-go` &rarr; `afterGlobal` | global events |
| `E2E-NESTED` | child plans `STEP-1` and `STEP-2` joined by a terminal and a start job | nested plans |
| `E2E-CRON` | time window every minute, 90 second duration, not concurrent | automatic start and end (`CronStartIT`) |
| `E2E-TOGGLE`, `E2E-SCHEDULED` | copies of `E2E-CHAIN` | tests that change a plan's state, so other expectations are unaffected |
| `E2E-LOCKS` | `trigger` &rarr; `lockedJob`, under job lock `E2E-LOCK` (one holder) | job locks (`JobLocksIT`) |
| `E2E-NOTIFY` | copy of `E2E-CHAIN` with `notification/` and `notification_details/` (okA errors) | email notification settings (`EmailNotificationIT`), which deletes it |
| `E2E-JOBTYPES` | child `FILE`: file watcher `fileJob` &rarr; `afterFile`, and local event `fileSeen`; child `WAIT`: `trigger` and `fileSeen` &rarr; `waiter` (days of week, return codes 0 and 3) | job types (`JobTypesIT`) |
| `E2E-CHILDREN` | copy of `E2E-CHAIN` | `JobPlanChildIT`, which adds child plans to it (it deletes and uploads it again first) |
| `E2E-PREPARED` | copy of `E2E-CHAIN` | `PreparedInstancesIT`, which disables and enables it |
| `E2E-FUTURE-NESTED` | child `E2E-FUTURE-NESTED-STEP-1`: `trigger` &rarr; `futureFirstJob`; child `E2E-FUTURE-NESTED-STEP-2`, after a terminal and a start job: `futureSecondJob` &rarr; `futureThirdJob` | `PreparedInstancesIT`, which skips, disables and reinstates jobs of its prepared instance (and disables and enables it when it has none) |
| `E2E-EDITOR` | child `E2E-EDITOR-1`: `trigger` &rarr; `okA` &rarr; `okB` | the visual job plan editor (`JobPlanEditorIT`), which changes it |
| `E2E-DEEP` | child `E2E-DEEP-1`, with no jobs of its own, holding child `E2E-DEEP-1-1`: `trigger` &rarr; `okA` | the editor on a child plan that holds only child plans (`JobPlanEditorIT`); hold and release all from the Job Plan Tree on such a child plan (`ContextInstanceTabsIT`) |
| `E2E-AGENTS` | `E2E-CHAIN` with `okB` on a second agent, `second-agent` | a plan whose jobs are on two agents (`JobPlanRunIT`) |
| `E2E-PARAMEDIT` | copy of `E2E-PARAMS` | `JobPlanParametersIT`, which changes the plan's parameters (it deletes and uploads it again first) |

Fixture rules learnt the hard way:
- **The plans a run used are disabled when it ends** (`scheduler.disablePlansWhenDone`, on by default). Once every test has finished, the harness disables each plan its tests uploaded or found uploaded through `JobPlansPage` (`upload(plan)`, `ensureUploaded`). It does this on the Job Plans tab, because the dashboard has no REST call for it. A disabled plan starts no instances: the dashboard ends its live ones and removes its jobs from the agents. This runs before the fake agent stops, because the dashboard tells the agents. The log ends with `disabled job plans [...]`, plus a WARN for a plan that could not be disabled; the run's result is unchanged either way. On a dashboard that keeps its data (an installed one, or a skip-baseline run), the first `ensureUploaded` of a run enables a disabled plan again (`enabling job plan ... again`). Nothing is disabled when the run tears its docker stack down (`compose.teardown`). Plans a test makes in other ways, such as the editor's or a new plan's, are left as the test leaves them.
- Jobs reference their plan with `contextName` and `childContextNames` (not the older `contextId`/`childContextIds`), and every root job needs its own entry in `jobDependencies`; otherwise nothing downstream is ever initiated.
- A job only receives the plan parameters it declares in its own `contextParameters`.
- The zip's first entry must be the root directory.
- A plan's description must not contain another plan's name (e.g. "a copy of E2E-CHAIN"): grid rows are found by their text. `JobPlansPage` now matches the name cell exactly, but other helpers still match any cell.

### Helpers

- `scheduler/PlanBundle` reads a plan's jobs (agent, type, child plans) from its folder or zip; `scheduler/PlanRun` reads and runs a run scenario.
- `scheduler/SchedulerApi`: register an agent, `planExists`, live `instances()`, `instanceStatus`/`jobStatus` (from the context machine, `ENDED` once it has left), `waitForInstance`/`waitForJob` (poll, never sleep), `raiseGlobalEvent`. Operator actions under test go through the UI.
- Page objects in `pages/scheduler`: `SchedulerPage`, `JobPlansPage` (upload, new plan, enable/disable, export, create instance), `ContextInstancePage` (job grid, job and instance actions, submit/acknowledge dialogs, log viewer), `MonitoringPage`.
- An instance opens in a new browser tab; use `instance.page()` for its notifications and dialogs. Failure screenshots include every open tab (`<test>-tab2.png`, ...).

### Things to know

- **Atlas Search lags behind writes** (about a second). The dashboard's free-text grid filters use it on Mongo, so filtering a grid straight after creating a row can find nothing: the page objects wait for the row's text instead of filtering.
- Job statuses are shown with spaces in the grids (`ON HOLD`), and with underscores over REST (`ON_HOLD`).
- Reset Job puts a job back to `WAITING`; it does not run it again (submit it).
- **Dashboard fault: Hold All renames a child plan's jobs.** Hold All, Release All, Disable All and Enable All on a child plan (`PUT /rest/contextMachine/{id}/holdAllJobs` and the others; `SchedulerJobInstanceServiceImpl.holdOrDisableJobsWithinContext` and `getJobsToReleaseOrEnableWithinContext`) call `ContextHelper.enrichJobs` on the child plan as if it were the top-level plan, so on the live instance each job of that child plan gets the child plan's name as its `contextName` (`E2E-CHAIN-1` instead of `E2E-CHAIN`), and keeps it: the instance is saved. `GET /rest/contextMachine/{id}/context` returns it so. The agent registers a scheduled or file job's flow as `jobName_<top-level plan name>`, so a flow name built from the live instance's job after Hold All names a flow the agent does not have (HTTP 400 "Could not get flow from module container"). The dashboard's own Submit Job fires `jobName_` + the `contextName` of the job's stored record (`SchedulerJobInstanceRecord`, `JobInitiationServiceImpl`), which Hold All does not rename, so by the code it is not affected; what else reads the live instance's `contextName` after Hold All has not been checked. The harness does not depend on it: `SchedulerApi.submitJob` names the flow after the instance's top-level plan, and sends a command job's event with the plan's name as the job's `contextName`.
- **The Job Plans grid outgrows the screen.** Its rows are virtualised, so `JobPlansPage` finds a plan's row with `Grid#inRowWithCell`, which scrolls until a row whose cell is exactly the plan's name is rendered.
- **Uploading asks "provision?" a moment after Save**, sometimes over a second on a loaded machine. `JobPlansPage#upload` waits for that question, or for a notification, before answering it. Looking only once leaves the plan unprovisioned and the dialogs open over the page.
- **Dialogs:** the hosts of `vaadin-dialog` and `vaadin-confirm-dialog` have no box of their own. Wait for them to be attached, not visible, and read a confirm dialog's header from its `aria-label`.
- **Tests share one login per persona** (the saved storage state), so they share one HTTP session and one Vaadin session on the dashboard. The pages of earlier tests are closed, but their server-side UIs live on until they expire.

## Layout

| Path | Contents |
|---|---|
| `src/main/java/.../config` | `HarnessConfig` (typed config) and `ConfigLoader` |
| `src/main/java/.../seed` | `Clock` (time tokens), `Dataset`, the `Seeder` interface, `MongoSeeder`, `SolrSeeder`, `StoreGuard` (which datastores may be wiped) |
| `src/main/java/.../support` | `Baseline`, `Compose`, `DashboardApi` (JWT REST client), `Expectations`/`Scenario`, `TagFilter`, `Vaadin` and `Grid` helpers |
| `src/main/java/.../pages` | page objects, one per view (`DesignerPage` reads the draw2d diagram of the business stream designer and viewer in the browser) |
| `src/main/java/.../junit` | `@HarnessTest`, `HarnessExtension`, `HarnessSession`, `Scenarios`, `@Unauthenticated` |
| `src/main/java/.../scheduler` | `FakeSchedulerAgent`, `SchedulerApi`, `JobPlans` |
| `src/main/java/.../module` | `FakeIkasanModule`: stands in for integration modules (exclusion resubmit/ignore, replay targets, flows and their states) |
| `data/jobplans/` | job plan fixtures |
| `src/main/java/.../cli` | `HarnessCli`: `validate`, `describe`, `check`, `seed`, `stack up`/`down`, `capture`, `export solr-configset`, `encrypt`, `browser install`/`install-deps`; `Describe`; `Browser` (the browser check) |
| `docs/views/` | what is tested, view by view: one README per dashboard view and area (see [Coverage](#coverage)) |
| `customer-template/` | a project that runs the harness binary on its own data (see [Running on your own data](#running-on-your-own-data)), with `AGENTS.md` and `skills/` for AI agents |
| `src/test/java/.../it` | the end-to-end tests (`*IT`, run by failsafe) |
| `docker/` | the compose stack (the dashboards get a copy of `docker/dashboard/images`, `target/dashboard-images`, as the designer's integrated system images, as users upload to that directory), the dashboard's harness property overrides, with an [endpoint rule](../../docs/endpoint-rules.md), and the real scheduler agent's configuration (`docker/agent`) |

## Coverage

**What is tested is described view by view in [`docs/views/`](docs/views/README.md):** one README for each of the dashboard's 28 views, and for the four areas that are not a view (access by persona, the REST api, ingestion, job plan runs). Each says what every test does and what must be true afterwards, which tests of other views pass through it, and what it does not cover. The index there shows the views that have no tests.

- The harness has 231 test methods in 52 classes. 12 are data-driven and run 87 YAML scenarios between them.
- **These READMEs are written by hand. Keep them true:** when a test is added, changed or removed, update the README of the view it is about, and the counts in the index. A new view of the dashboard gets a folder and a row in the index. The steps are in the project skill [`document-the-tests`](../../skills/document-the-tests/SKILL.md).
- **`audit` says what is out of date.** It reads the sources and changes nothing. It is run by hand, not by the build, so a lagging README never fails a build:
  ```bash
  mvn -q exec:java -Dexec.args="audit"      # from test-harness
  ```
  - *Out of date:* a view with no README, a test or scenario not described, a description of a test that is gone, a wrong count, a broken link; a text missing from the English or Japanese translations; a project skill that names a file or command that does not exist.
  - *Out of date, continued:* the totals stated here and in the index (views, test methods, test classes, scenarios); a copy the harness keeps that differs from its original (the Solr configset, `src/main/resources/harness-defaults/solr-conf/`, against `persistence/solr/solr-distribution`'s).
  - *To look at* (prompts, not verdicts): an element id a test uses that nothing under `visualisation/` sets; a view with a route and no check of the user's authorities that it can find. A view that is meant to be open says `Open to every logged in user on purpose` in its class comment, and is then not listed.
- **Working on the dashboard with an AI agent:** the repository's [`AGENTS.md`](../../AGENTS.md) and [`skills/`](../../skills) say how to change the dashboard and then bring these tests and READMEs in line. They are for work on this repository; `customer-template/` has its own, for customers.

What is not covered is listed under each view. Across the harness, most gaps have one of three causes:
- they need a system the harness does not run: an LDAP server (LDAP Test and Synchronise, LDAP groups), a mail server (sending notification emails), a running module (module log downloads);
- the dashboard does not offer the action: users, groups and policies cannot be edited or deleted, cloning a job plan is switched off, and the instance Statistics tab is left out;
- the harness cannot set the state up yet: a message on an instance's dead letter queue, a reset that fails.

Each run creates uniquely named users and roles, and the next baseline removes them.

Access questions seen but not decided (no test asserts either way):
- The `visualisation` (module graph) and `map` views check no authorities, and the Swagger view (`csrf`) admits the user directory authorities rather than an administration or REST one.
- The `eventLifeId/<id>` deep link checks no authorities on entry, and shows the wiretaps, errors and exclusions of that event. The `exclusion/<id>` link was restricted for the same reason (see the bugs below); this one has not been, and no test opens it as a persona.
- The `visualisationTab/<type>:<name>` deep link checks no authorities either: it only turns away a link with no name.

Scheduler bugs seen but not covered by a failing test:
- When a config server is configured but refuses to encrypt, `SpringCloudConfigRefreshServiceImpl#encrypt` returns its error text as the result, so the Encrypt dialog shows "Issue encrypting the value ..." in the Encrypted Value box as if it were a cipher (the harness has no config server, so it only covers the "not configured" path).
- Intermittent (seen once in about ten runs, on Mongo): after a job was skipped, every job of the instance finished (`SKIPPED_COMPLETE`, `COMPLETE`) but its child plan stayed `RUNNING` in the context machine, so the instance never ended (`JobInstanceActionsIT#skippedJobIsNotRunAndTheChainContinues`).

Found by `audit` and by reading the code for the view READMEs, and not fixed:
- A policy's profile has a grid for the roles that hold the policy, which is never filled: `PolicyManagementDialog#updateRolesGrid` is commented out ("todo reinstate this feature after rebase").
- An unknown address shows the not-found page outside the dashboard's layout: there is no menu and no way back.

Smaller inconsistencies the tests show:
- The Quartz Scheduler and Session Management grids display times in the server's zone (`Etc/UTC`), while every other grid uses the user's zone.
- In the baseline security data, the `AdminUser` and `WriteUser` roles have the same description as `RESTAccess`.

Bugs these tests found that are now fixed:
- **Delete in the designer left the icon behind** (`DesignerItemsIT#theDeleteButtonRemovesAnIconWithItsLabel`): the button above the canvas deleted only the group an icon and its label are in, so both stayed on the canvas and could no longer be selected. The Delete key deleted all of it. The button now does what the key does.
- **The designer's menu did nothing after a user had once stayed** (`DesignerUnsavedWorkIT#theMenuAsksEachTimeAndLeavesOnceTheUserGoesOn`): leaving with unsaved changes asks first, and after **Cancel** every later choice in the menu was ignored until the page was refreshed. `Designer#beforeLeave` postponed the navigation and never cancelled it, which Vaadin needs to let the next one through. It now does.
- **Skipping or disabling a job of a prepared instance moved the instance to WAITING** (`PreparedInstancesIT#preparedInstanceStaysPreparedWhenAJobIsSkippedAndEnabled`, `#preparedInstanceStaysPreparedWhenAJobIsDisabledAndReinstated`): the instance left the Prepared Future Job Plan Instances tab, though its time window had not opened. A skip of a job that waits on another command job made `ContextMachineImpl` work out which jobs could run next. That walks the child plans and re-evaluates the root after each one, so it moved the root to WAITING when the job was in any child plan but the first (in the first, an exception, ignored, ends the walk before the root is reached); disable and reinstate set the root to WAITING outright. `setContextStatus` now leaves a PREPARED instance as it is, and disable and reinstate set WAITING only on an instance that is not PREPARED. The unit tests are in `ContextMachinePreparedStatusTest`.
- **Release all on a child plan with no jobs of its own released nothing** (`ContextInstanceTabsIT#treeHoldsAndReleasesTheJobsOfNestedChildPlans`): the Job Plan Tree's "Release all nested command execution jobs" counted the held jobs whose child plan was the clicked one, so held jobs in plans nested under it were not counted, and the dashboard answered "There are not jobs to release!" (also misspelt). `ContextInstanceTreeViewWidget` now counts the held jobs of the whole instance before asking, and the release itself still acts on the clicked plan and the plans nested in it. The confirmation no longer states a count, and the notification reads "There are no jobs to release!" (`treeReleaseAllWithNothingHeldSaysThereIsNothingToRelease`).
- **After a job plan upload, "Provisioning Jobs…" could stay on screen and the outcome never show** (on GitHub Actions only, late in a run, on Mongo and Solr: `JobPlanRunIT`, `PreparedInstancesIT`, `JobTypesIT`, `JobPlanProvisioningIT`): the dashboard had provisioned the plan, closed the dialog and shown the notification, but the push of those changes did not reach the page. The page's push websocket stayed open and received nothing more, and the changes reached the browser only with its next request. Why the push was held back is not known: no dashboard thread was stuck, nothing was logged as an error, and removing Atmosphere's pooled broadcaster factory did not stop it. The dashboard now no longer depends on the push alone: while a `ProgressIndicatorDialog` is open, its page asks for changes every second, so the outcome reaches the user within a second either way. `JobPlanProvisioningIT#anUploadsOutcomeIsShownWhenItCannotBePushed` holds the page's push connection back on purpose: it failed before the change, as on GitHub Actions, and passes after it. A push lost by other screens (a background update without a progress dialog) is not covered.
- **Enabling or disabling a job plan could leave "Enabling Context Template…" on screen for good** (`PreparedInstancesIT`, intermittently, on a busy run): the background thread closed the progress dialog itself, outside `ui.access`, which changed it on the server without telling the browser, and made the `finally` block, which closes it correctly, skip it. Whether the browser ever heard depended on timing. The stray close is removed from both paths in `ContextTemplateWidget`. The same mistake, on the failure path only, is fixed in `SchedulerAgentManagementDialog` (synchronise all jobs), `ContextTemplateManagementWidget` (synchronise a plan's jobs) and `ContextInstanceWidget` (end an instance by hand): there the dialog is now closed in the same `access` call that shows the error.
- **In English, the name field of a policy's profile was labelled with a raw key**, `text-field.policy-name` (found by `audit`; now checked by `PoliciesIT#openAPolicyProfile`, which finds the profile's fields by their labels): `ikasanapp_en.properties` had the key misspelt as `test-field.policy-name`. The key is corrected, and the stray copy of the misspelt key is removed from the Japanese file.
- **Two texts had no Japanese translation**, so a Japanese user was shown their keys (found by `audit`): `error.not-active-context-disable` and `error.disable-general-error`, shown when a job cannot be disabled. Both are added. They were written to match their neighbours and have not been checked by a Japanese speaker.
- **`GET /isAuthenticated` could not work** (`RestContractIT`, scenario "is authenticated"): the path is outside `/rest`, where `JwtRequestFilter` reads tokens, so a caller with a valid token was redirected to the login page; and `JwtAuthenticationController#isAuthenticated` built its ok response without returning it (always 400), and required a body on a GET. The path is now open in `SecurityConfiguration` and the controller checks the token: 200 with the token, 401 without a valid one; the body is optional (when it names a user, the token must be theirs).
- **On Solr, an instance's Audit tab only showed command jobs' events** (`ContextInstanceTabsIT#auditRecordsEachEventAndTheJobsItRaised`): `SolrScheduledContextInstanceAuditAggregateDaoImpl` always queried `status:*`, and only command jobs' audit records have a status, so a scheduled job firing, a global event and so on were saved but never shown. The status clause is now only added when a status is asked for, as on Mongo.
- **Anyone logged in could open an exclusion by its link** (`RoutingIT#exclusionLinkIsRefusedToUsersWhoMayNotSearchExclusions`): `HospitalView` (`exclusion/<id>`) checked no authorities, so a user without search access was shown the excluded event and its payload. It now sends users who may not search exclusions, or not of that module, to their landing page, as Search would hide it from them.
- **An unknown route showed Vaadin's bare "Could not navigate to ..." text** (`RoutingIT#unknownRouteIsNotFound`), with no layout or way back; `RouteNotFoundView` now shows the dashboard's page-not-found page: its image and message. (It is not inside the dashboard's layout, so there is still no menu or way back from it. The http status stays 200: Vaadin answers every address with its application shell and resolves the route afterwards.)
- **A job's System Events were never found on Mongo** (`JobHistoryIT#operatorActionsAreListedForTheInstanceAndTheJob`): the dialog searches for "&lt;job name&gt; &lt;instance id&gt;", which Solr treats as two words that must both match, but `MongoSystemEventDaoImpl` matched as one substring, which no event contains. Each word must now match, as on Solr.
- **Refreshing a job plan's management page doubled it** (`JobPlanChildIT`): the view is preserved on refresh, and `ContextTemplateManagementWidget#onAttach` built and added every component again next to the first copy, which still showed the plan as first opened. It now clears itself and rebuilds from the stored plan when attached.
- **Duplicate role names** (`RolesIT#duplicateRoleNameIsRejected`): role ids are derived from the name, so a duplicate used to overwrite the existing role. `NewRoleDialog` now checks the name first.
- **Duplicate usernames** (`UsersIT#duplicateUsernameIsRejected`): user ids are derived from the username, so creating an existing username used to overwrite that user (for example `admin`). `NewUserDialog` now checks the username first.
- **Solr user filters** (`UsersIT#filterUsersByFullUsername`): values containing `-`, `@` or spaces never matched. `SolrUserDaoImpl.containsClause` now splits them the way the index tokenizer does.
- **Deep links:** they were lost after login.
- **Another user's session details could not be opened** (`SessionsIT#showAnotherUserSessionDetails`): `SessionDetailsDialog` read that session's locale, which Vaadin 25 only lets the session itself read. Sessions now also record their locale in the HTTP session (`SessionLocale`), which the dialog reads for other sessions. Sessions logged in before the change show no locale. The dialog's Browser field still reads the other session directly; that is only an assertion in production mode, but could fail in Vaadin development mode.
- **The `eventLifeId`/`exclusion` views:** they failed to open on Mongo because of an ambiguous `ESBSearchService` bean.
- **Enabling a job plan without jobs failed** (`JobPlanLifecycleIT#newEmptyJobPlanCanBeEnabled`) with "The following unknown agents were encountered - ": `JobProvisionServiceImpl#provisionJobs` looked up the agents for an empty list of names, which matches every agent. It now returns when there is nothing to provision.
- **Enabling scheduled jobs showed the "disabled" message** (`JobPlanLifecycleIT#scheduledJobsCanBeDisabledAndEnabled`), in `ContextTemplateWidget` and `SchedulerJobGridWidget`.
- **"Manually Submitted By" was lost** (`JobInstanceActionsIT#commandJobCanBeSubmittedByHand`): every submit path (command, file, scheduled, global and local event jobs; grid, tree view and job dialogs) sent the job first and then saved its own, out of date copy of the row, which the context machine's saves overwrote (or which could put an old status back). They now record the submitter on the current row before sending (`ManualJobSubmission`).
- **A new job plan could overwrite an existing one** (`JobPlanLifecycleIT#newJobPlanCannotReuseAnExistingName`): a plan's name is its id, and `ContextTemplateDialog#saveNew` did not check it. It now refuses an existing name on the name field.
- **Saving a new job plan reported success after an error**, and closed the dialog. It now reports the error only and keeps the dialog open.
- **An empty Duration Hours/Days/Minutes threw a `NullPointerException`** (`JobPlanLifecycleIT#emptyDurationIsAValidationError`) in `ContextTemplateDialog#validate`; it is now a validation error. The same method checked Duration Hours twice and never Duration Days, so an invalid Duration Days was ignored.
- **The management view's "Download Job Plan Bundle With Tokens" exported without tokens** (`JobPlanManagementIT#exportsWithAndWithoutTokens`): both of its links passed `withTokens=false` (`ContextTemplateManagementWidget`).
- **The job plan grid's Enabled/Disabled buttons were both clickable** (`JobPlanLifecycleIT`): the button of the plan's current state was disabled and then enabled again by the security check that follows (`ComponentSecurityVisibility.applyEnabledSecurity`); the state is now applied after it (`ContextTemplateWidget`).
- **Job plan instances on Mongo** (`JobPlanInstanceRunIT`, `JobInstanceActionsIT`, `ContextInstanceMonitoringIT`): jobs were left RUNNING or marked KILLED after completing, start/end times were not saved, instances never ended, and status counts were wrong. Causes and fixes:
  - The Mongo job instance DAO answered every lookup with Atlas Search, which indexes about a second after a write, while the scheduler reads back what it has just written. Lookups scoped to one instance now query the collection (`MongoSchedulerJobInstanceDaoImpl`, `AtlasSearchQueryHelper#searchWithoutIndex`).
  - `SchedulerJobInstanceServiceImpl#update` took the first job whose name *contained* the job's name (job `e` matched `trigger`), failed silently when it found none, and did not save start/end times. It now matches exactly, logs a missing row, and saves the times.
  - `JobLogicMachine` handed state changes to its listeners on five threads, so a job's RUNNING update could be saved after its COMPLETE update. They are now delivered in order, and a failing listener is logged instead of lost.
  - A new instance's context machine is built from the jobs just created instead of reading them back (`ContextInstanceServiceBase`).
  - `AggregateStatusCollector` (the active instances grid) could keep an ended instance when two rebuilds of its list overlapped; it now only reports instances that are still live.

## Selectors and dashboard ids

Prefer ids set in the dashboard code with `setId(...)`, plus state attributes such as `aria-pressed` and `data-*`. When a test needs an element that has no stable hook, add one to the dashboard view, keeping existing ids that the Karibu tests use.

Hooks added for the harness so far:

- `loginForm` and `loginLanguageSelect`.
- Search form fields (`searchForm*`) and the `aria-pressed` state on the type toggles.
- `searchResultsGrid`, and `searchResultsCountLabel[data-result-count]`.
- `data-entity-type` on result rows.
- Scheduler: `jobPlanGrid`, `newJobPlanButton`, `uploadJobPlanButton`, `refreshJobPlanGridButton`, `refreshJobParametersButton`; `jobPlanUpload`, `jobPlanUploadSaveButton`, `jobPlanUploadCancelButton`; `validateJobPlanButton`, `synchroniseJobsButton`, `jobTemplateGrid`, `jobTemplateGridRefreshButton`; `jobInstanceGrid`, `jobInstanceGridRefreshButton`; `instanceTreeGrid`, `instanceTreeRefreshButton`, `instanceAuditGrid`, `instanceAuditRefreshButton`, `instanceDlqGrid`, `instanceDlqRefreshButton`, `instanceDlqUnavailable`; `jobPlanInstanceGrid` (the management view's Job Plan Instances tab); `contextInstanceParametersButton`, `contextInstanceSystemEventsButton`, `systemEventHistoryGrid`, `jobExecutionHistoryGrid`; `jobSearchField`, `jobSearchButton`, `jobSearchGrid`; `data-param-field` (name/value) and `data-param` (the parameter's name) on the fields of both parameters dialogs; and ids on the management (`jobPlan*Tab`) and instance (`instance*Tab`) tabs.
- Home dashboard, business streams widget: `businessStreamSearchField`, `businessStreamSearchGrid`.
- Business stream designer, on the right-click menus: `addConnectedFlowsButton`, `connectionDetailsButton`, `acceptSuggestedLinkButton`, `removeSuggestedLinkButton`. In the connection details: `connectionsGrid`, `unrecognisedComponentsGrid`. Its questions: `keptDrawingDialog`, `replaceBusinessStreamDialog`, `businessStreamChangedDialog`, `businessStreamDeletedDialog`. The upload of a stream: `uploadBusinessStreamButton`, `businessStreamUpload`, `businessStreamUploadSaveButton`. The upload of an image: `integratedSystemUpload`, `integratedSystemUploadSaveButton`, `integratedSystemUploadCancelButton`.
- Row actions in the scheduler grids are found by their icon's `title` (the tooltip text), which every action icon already has.
