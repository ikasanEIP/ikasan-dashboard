![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Getting started

From a fresh checkout to a running dashboard. Run every command from `ikasaneip/` unless it says otherwise.

## What you need

| | |
|---|---|
| **Java 25** or newer | The build compiles for 25. CI uses 26 |
| **Maven** | CI uses 3.9.16 |
| **Docker** | For the test stack and the MongoDB unit tests |
| **A Vaadin Pro key** | The build uses commercial Vaadin components. CI passes it as `-Dvaadin.proKey=...`. Never put it in a file of the repository |
| **The core Ikasan jars** | `org.ikasan:*` at `ikasan.core.version` (`pom.xml`). Released versions come from Maven Central |

If Maven refuses a repository that uses http, add `--settings ../.settings.xml`, as CI does.

## 1. Build

```bash
mvn -Pall install -DskipTests
```

**Always pass `-Pall` when you pass any profile.** `all` is active by default, and naming another profile switches it off.

## 2. Run it with the test stack

The quickest way to a working dashboard with data in it. The harness starts MongoDB and the dashboard in Docker and loads its baseline data.

```bash
mvn -Pall,e2e install -pl test-harness -DskipTests -DskipITs
```
```bash
cd test-harness && mvn -q exec:java -Dexec.args="seed"
```

Open <http://localhost:9190> and log in as `admin` / `admin`, the user a new datastore starts with. For Solr, add `-Dharness.env=compose-solr`. To remove the stack and its data:

```bash
cd test-harness && mvn -q exec:java -Dexec.args="stack down"
```

The stack uses ports of its own (dashboard 9190, MongoDB 27117, Solr 8993), so it does not touch a MongoDB or Solr you already run.

## 3. Run it from your IDE

Run `org.ikasan.dashboard.Application` in `visualisation/dashboard`. The shipped `application.properties` is written for an installed dashboard and **does not start on a bare machine**: it expects

- Solr on port 8983 with the Ikasan core,
- an H2 server on port 9091,
- folders under `/opt/data` that it can write to.

Override these for development. The harness keeps suitable settings in `test-harness/docker/dashboard/`: `application-harness.properties` (H2 in memory, no cluster peers, and [business streams](features.md#when-business-streams-are-active) beside the scheduler) and one file for each datastore. With a MongoDB or Solr running, use:

| Where | Setting |
|---|---|
| VM option | `-Dmodule.name=ikasan-dashboard` |
| Argument | `--spring.config.additional-location=file:test-harness/docker/dashboard/application-harness.properties,file:test-harness/docker/dashboard/application-harness-mongo.properties` |
| Argument | `--scheduled.job.context.queue.directory=target/bigqueue` |
| Argument | `--integrated.systems.image.path=target/images` |
| Environment | `MONGODB_URI`, `MONGODB_DATABASE`, `MONGODB_ATLAS_SEARCH_ENABLED`; or `SOLR_URL`, `SOLR_USERNAME`, `SOLR_PASSWORD` |

The working directory is `ikasaneip/`. For Solr, use `application-harness-solr.properties` instead of the `-mongo` file. These are the settings the harness itself uses when it runs the jar without Docker (`DashboardProcess`).

**Do not run two dashboards on one datastore** with the scheduler on: both would run the same job plan instances. Set `context.lifecycle.active=false` on one, or stop it.

If you change `server.port`, change `ikasan.dashboard.extract.base.url` too. The dashboard reports its own system events and flow states to that address.

## 4. Test

```bash
mvn -Pall test -pl persistence/mongo
```
```bash
mvn -Pall,e2e verify -pl test-harness -Dit.test=SearchIT
```

- **Unit tests** are in each module. Views are tested without a browser, with [Karibu](https://github.com/mvysny/karibu-testing).
- **End-to-end tests** drive the installed jar, not your source. After a change, run `mvn -Pall install -pl visualisation/dashboard -DskipTests` first, or they test the old dashboard.
- **`-pl` uses the other modules as they were last installed.** After changing a module another one uses, install it.

[Build and run](../skills/build-and-run/SKILL.md) has the rest, and a table of failures and their causes.

## Making a change

1. Find the place: the [project map](../skills/reference/project-map.md), or [features](features.md) from the screen's side.
2. Follow the matching procedure in [`skills/`](../skills).
3. A change to storage is made for **both** MongoDB and Solr.
4. Bring the tests and their descriptions in line, then run the audit from `test-harness/`:
   ```bash
   mvn -q exec:java -Dexec.args="audit"
   ```
5. Start commit messages with the Jira key: `IKASAN-1234 what changed`. Pull requests go to the maintained branch, now `5.0.x`. CI runs the unit tests, and the end-to-end tests on MongoDB and on Solr. A contributor licence agreement is needed: see [CONTRIBUTING.md](../CONTRIBUTING.md).
