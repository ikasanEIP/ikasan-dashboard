---
name: build-and-run
description: Build the Ikasan dashboard, start it with its test stack, and run its tests. Use when a build or a test run is needed, or when one fails for a reason that is not the code under change.
---

# Build and run

**Use this when** you need to build, run the dashboard, or run tests, or when a build or run fails for a reason that is not your change.

Run every command from `ikasaneip/`, unless a step says otherwise.

## What must be in place

- **Java 25.** The build fails on an older Java. Check with `java -version`. If it is not 25, set `JAVA_HOME` to a Java 25 installation for the commands you run. If there is none, stop and tell the person.
- **Maven.**
- **Docker**, running, for the end-to-end tests and for the MongoDB unit tests.

## The rules of this build

1. **Always pass the profile `all`.** Any `-P` switches the default profile off, so write `-Pall`, or `-Pall,e2e` when the test harness is involved. The harness is only part of the build with `e2e`.
2. **`-pl <module>` builds one module.** It uses the other modules as they were last installed in the local Maven repository, not as they are in the source.
3. **So after changing a module that another one uses, install it:**
   ```bash
   mvn -Pall install -pl <module path> -DskipTests
   ```
   Modules this applies to: `persistence/mongo`, `persistence/solr/solr-client`, `rest/rest-dashboard`, and those under `job-orchestration/`.
4. **The tests run the dashboard jar from the local Maven repository, not the source.** The harness takes nothing from the rest of the repository by path: its build copies `org.ikasan:ikasan-dashboard` from the Maven repository to `test-harness/target/ikasan-dashboard.jar`, and the MongoDB index definitions from the `ikasan-mongo` jar. So after any change to the dashboard or to a module it uses, **install** the jar (not only package it) before running end-to-end tests. It takes about ten minutes:
   ```bash
   mvn -Pall install -pl visualisation/dashboard -DskipTests
   ```
   A change to the MongoDB index definitions needs `persistence/mongo` installed the same way. A change to the test harness alone needs neither. The harness also builds on its own, in its folder: `cd test-harness && mvn clean install`.

## Steps

### 1. Run the unit tests of the module you changed

```bash
mvn -Pall test -pl <module path>                       # all of them
mvn -Pall test -pl <module path> -Dtest=<TestClass>    # one class
```

The harness has unit tests of its own, which need no Docker:

```bash
mvn -Pall,e2e test -pl test-harness
```

### 2. Run end-to-end tests

Each run starts a datastore and the dashboard in Docker, loads the baseline data, then runs the tests. Allow about five minutes for one test class, most of it starting up.

```bash
mvn -Pall,e2e verify -pl test-harness -Dit.test=SearchIT                              # one class, MongoDB
mvn -Pall,e2e verify -pl test-harness -Dit.test=SearchIT -Dharness.env=compose-solr   # the same on Solr
mvn -Pall,e2e verify -pl test-harness -Dit.test='SearchIT,EventDetailsIT'             # several classes
mvn -Pall,e2e verify -pl test-harness -Dharness.include=smoke                         # the smoke set, about five minutes
mvn -Pall,e2e verify -pl test-harness -Dharness.include=scheduler                     # the scheduler tests, about ten minutes
mvn -Pall,e2e verify -pl test-harness -Dharness.env=all                               # everything on both datastores, about twenty minutes
```

**Run what your change touches, on both datastores.** Ask the person before a run of everything.

### 3. Read the result

The end of the output says `BUILD SUCCESS`, or lists the failed tests. For each failed test:
- `test-harness/target/failsafe-reports/<test class>.txt` has the message and the stack.
- `test-harness/target/reporting-labs/index.html` has each test's steps and a screenshot.

To decide what a failure means, follow step 5 of `skills/keep-the-test-harness-current/SKILL.md`.

### 4. Check a compile quickly, without Maven

Maven takes a minute before it compiles anything. To check that harness code compiles, in seconds:

```bash
cd test-harness
mvn -q dependency:build-classpath -Dmdep.outputFile=target/cp.txt    # once, and again when dependencies change
javac -d target/jc -cp "target/classes:$(cat target/cp.txt)" $(find src/main/java -name '*.java')
javac -d target/jc-test -cp "target/jc:target/classes:$(cat target/cp.txt)" $(find src/test/java -name '*.java')
```

This only checks. Run the tests with Maven.

## When the run itself fails

| What you see | Cause and what to do |
|---|---|
| `release version 25 not supported`, or a class file version error | The wrong Java. Set `JAVA_HOME` to Java 25 |
| `did not finish within 10 minutes` naming a `docker compose` command | Docker is stuck. `docker ps -a` shows a container left as `Created`: remove it with `docker rm -f <name>`. If that does not help, ask the person to restart Docker |
| A test that passed before now cannot find something you did not touch | The dashboard jar is older than the source. Rebuild it (rule 4) |
| A change in one module has no effect in another | The changed module was not installed (rule 3) |
| `port ... is in use` | A dashboard from an earlier run is still up. Stop it; do not change the port |
| Maven compiled, but a class you changed behaves as before | Maven missed the change. Save the file again (`touch <file>`) and rerun |

## Common mistakes

- **`-Pe2e` without `all`.** Most of the build is then switched off.
- **Running end-to-end tests after a dashboard change without rebuilding the jar.** The tests run the old dashboard and tell you nothing.
- **Running on one datastore only.** MongoDB and Solr differ in how they search, and a test can pass on one and fail on the other.
- **Reporting a run as passed from memory.** Quote the result line.
