---
name: set-up-the-harness
description: Set the harness up for this project, or change how it runs - with Docker or without, on Solr or MongoDB, against which dashboard, datastore and agents. Asks the person for every setting, writes the ones that are not secret to config/harness.yaml and pom.xml, and tells them which to set in the environment. Use first in a new project, and whenever the way it runs changes.
---

# Set the harness up

**Use this when** the project is new (copied from the template), when `config/harness.yaml` says nothing about how the tests run, or when the person wants to change it: another datastore, Docker or not, another dashboard or host.

**You write** `config/harness.yaml` and, only where step 9 says so, `pom.xml`. The person asked for this, so rule 5 of `AGENTS.md` allows it. You write nothing else, and **never a secret**: a password, a key, or a url that holds a password is never written to a file, never asked for, and never repeated in your report. The person sets those in the environment themselves (step 10). A password may be written to `config/harness.yaml` only encrypted, as `ENC(...)` that the person made with the `encrypt` command and pasted.

**Every setting** of `config/harness.default.yaml` is in this skill: asked for in the steps, or listed under "Settings left as they are" with the reason. The file is in the harness jar; every setting is described there.

Keep a list as you go, in two parts: **for config/harness.yaml** (setting and value) and **for the environment** (variable name, no value). A setting `section.key` is the environment variable `HARNESS_SECTION_KEY`, e.g. `dashboard.restPassword` is `HARNESS_DASHBOARD_RESTPASSWORD`. A list is comma separated there.

## Steps

### 1. See what is there

```bash
mvn -q exec:java -Dexec.args="validate"
```

Read `config/harness.yaml` and the `<harness.env>` line of `pom.xml`. If settings are already there, tell the person what they say, and ask whether to keep them or go through the steps again. Go on only with the steps whose answers change.

If `validate` fails before printing anything from the harness (a Java version error, a dependency that cannot be found), stop: the machine needs Java 25, Maven, and a Maven repository that holds `org.ikasan:ikasan-test-harness` at the version in `pom.xml`. Tell the person what it printed.

### 2. Ask the questions that decide the rest

**Ask the person:**
0. **Which system runs the tests: Windows, Linux or macOS, and which shell (bash, `cmd`, PowerShell)?** The harness runs the same on each; you need the answer to give commands and environment lines in the form their shell takes (README.md, "On Windows"): in PowerShell every `-D` argument is quoted whole, e.g. `mvn -q exec:java "-Dexec.args=check"`. Use that form in everything you tell them from here on. On Linux, the browser needs system libraries (step 6).
1. **Does this machine have Docker, and may the tests use it?** (`docker compose version` shows whether it is installed. On Windows, Docker is Docker Desktop, with Linux containers.)
2. **Solr or MongoDB?** The datastore the dashboard under test uses: `backend: solr` or `backend: mongo`. With MongoDB it must have Atlas Search.
3. **Which dashboard?** Choose with them:

| Answer | Environment | Go to |
|---|---|---|
| Docker; a throwaway dashboard and datastore, started by the harness | `compose-solr` or `compose-mongo` | step 3 |
| Docker for the dashboard only, on a datastore of theirs set aside for testing | `hybrid-solr` or `hybrid-mongo` | step 3, then step 5 |
| No Docker; an installed dashboard, its datastore and its scheduler agent, set aside for testing | `remote-solr` or `remote-mongo` | step 4 |
| No Docker; the harness runs the dashboard jar on this machine, on a datastore of theirs | `local-solr` or `local-mongo` | step 3 (questions 3 and 4 only), then step 5 |
| An installed dashboard used exactly as it is: nothing wiped or loaded | `external` | step 4 (questions 1, 2 and 7 only) |

Say plainly what each wipes: every environment but `external` deletes the datastore's events, job plans and job plan instances before every run. Write the environment down; `backend` goes in the list for config/harness.yaml.

### 3. With Docker (`compose-*`, `hybrid-*`), and the dashboard jar (`local-*`)

**Ask the person:**
1. **Can this machine pull images from Docker Hub?** If not, which registry holds the same images? Each goes under `compose.images`: `jre` (the dashboard's Java image, `eclipse-temurin:25-jre`), `mongo` (`mongodb/mongodb-atlas-local:7.0.14`), `solr` (`solr:9.10.1`), `agentJre` (the real agent's, `eclipse-temurin:26-jre`).
2. **Are the ports free?** The stack uses 9190 (dashboard), 27117 (MongoDB), 8993 (Solr), 18080 (real agent), 18090 and 18091 (the harness's stand-ins). If one is taken, tell the person: something else on the machine must give it up.
3. **Which dashboard jar?** By default the run fetches `org.ikasan:ikasan-dashboard` at `ikasan.version` from the Maven repository. If they have a jar on disk instead: `dashboard.jar` in `pom.xml` set to its path, and `dashboard.copy.skip` set to `true` (step 9). `pom.xml` passes that jar to both `compose.dashboardJar` and `dashboardProcess.dashboardJar`: neither is set in config/harness.yaml.
4. For `local-*` only: **which Java runs the dashboard?** Empty `dashboardProcess.java` is the one running the tests. **More memory?** `dashboardProcess.jvmArgs` (default `[-Xmx1g]`). The dashboard is reached on the port of `dashboard.url` (default `http://localhost:9190`): ask if that port is free.
5. **Who runs the jobs of the job plans?** (Only if `data/jobplans/` has plans.)
   - The harness stands in for the agents (`scheduler.agent: fake`, the default): no command runs, every job succeeds unless a scenario says otherwise. Keep `scheduler.fakeOutcomes: succeed`, as the template has it.
   - The real scheduler agent in a container (`scheduler.agent: real`, not with `local-*`): the commands really run. Ask where its jar is, if not `~/.m2/repository/org/ikasan/scheduler-agent/5.0.0/scheduler-agent-5.0.0.jar` (`scheduler.realAgentJar`), and where the scripts the commands call are: they are added with a `docker/compose.agent.yml` (harness README, "Your own job plans").

For `compose-*` go to step 6.

### 4. Without Docker: an installed dashboard (`remote-*`, `external`)

**Ask the person:**
1. **The dashboard's url**, e.g. `https://dashboard-test.example.com:9090` (`dashboard.url`). Its `/actuator/health` must answer without a login, as it does by default.
2. **The user the tests log in as**, for the browser and the REST api: usually the dashboard's admin user. `dashboard.username` and `dashboard.restUsername` go in the list for config/harness.yaml; their passwords, `dashboard.password` and `dashboard.restPassword`, as `HARNESS_DASHBOARD_PASSWORD` and `HARNESS_DASHBOARD_RESTPASSWORD` in the list for the environment (or written `ENC(...)`, see 5).
3. **The dashboard's host, and how to log in to it with ssh** (for `remote-*`). After the datastore is reloaded, the harness stops and starts the dashboard and its agent there. The tests may run on another machine.
   - `ssh.host`, `ssh.user`, and `ssh.port` if it is not 22.
   - **Password or key?** A password: `ssh.password`, encrypted (see 5). A key: `ssh.identityFile`, the path of a private key on this machine, without a passphrase, whose public key is in that user's `authorized_keys`.
   - **Is the host's key known on this machine?** It must be in `~/.ssh/known_hosts` (on Windows `%USERPROFILE%\.ssh\known_hosts`; or the file in `ssh.knownHosts`). `~` in a setting is the user's home folder on every system. If not, the person logs in once by hand (`ssh user@host`) and checks the fingerprint with whoever runs the host. You do not do this for them.
   - If the tests run on the dashboard's own host, leave `ssh.host` empty: the commands then run in this machine's shell (`sh`, or `cmd` on Windows).
   - **Is the dashboard's host Linux or Windows?** The commands run in the shell of the user ssh logs in as, so they are written as that user would type them there: `ikasan.sh` on Linux, the dashboard's own scripts on Windows (through its OpenSSH server).
4. **The commands that stop, start and show the dashboard and its agent**, as that user would type them on the host:
   - `dashboard.stopCommand` and `dashboard.startCommand`, e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard` and `... start-dashboard`;
   - `dashboard.statusCommand`, e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh ps`, and `dashboard.runningPattern`: **ask the person to run the status command on the host and show you what it prints while the dashboard runs.** Take the part of the running line that names the dashboard, e.g. `ikasan-dashboard running on PID` (a regular expression; leave out the process number);
   - the same four for the agent: `scheduler.agentStopCommand`, `scheduler.agentStartCommand`, `scheduler.agentStatusCommand`, `scheduler.agentRunningPattern`, with the agent's own actions, folder or running line;
   - **how long a restart may take**, if more than 5 minutes: `dashboard.restartTimeoutSeconds`.
   - Only if they restart it some other way, with one command on this machine: `dashboard.restartCommand` and `scheduler.agentRestartCommand`, each a program and its arguments, e.g. `[sudo, systemctl, restart, ikasan-dashboard]`, instead of the stop and start commands.
5. **Encrypted passwords** (if any password is to be written in config/harness.yaml rather than set in the environment). Ask whether they have an Ikasan key pair already (`jasypt.encryptor.private-key-location` of their modules); its values work here. Otherwise they make one (README.md, "Encrypted passwords"). Then:
   - `secrets.privateKeyLocation`: the private key's path on this machine, outside the project. It goes in the list for the environment as `HARNESS_SECRETS_PRIVATEKEYLOCATION`, or in config/harness.yaml if they prefer: it is a path, not the key.
   - `secrets.publicKeyLocation`: the public key's path, if they want `encrypt` to find it without being told.
   - **The person runs** `mvn -q exec:java -Dexec.args="encrypt <public-key.pem>"` for each password and pastes you the `ENC(...)` it prints. Write that value; never ask for the password itself.
6. **The scheduler agents.** Run `validate` again: its `agents` line lists the agents the job plans name. Ask whether each is installed on the host and registered with that dashboard, and whether the scripts their commands call are there. The plans are uploaded as they are (`scheduler.planAgents: keep`); you do not rename agents in a plan. If an agent is registered under another name than the one the plans use, write the pair in `config/harness.yaml` under `scheduler.agents` (`<name in the plans>: <name on the dashboard>`); the harness renames it as it uploads the plans, and an expectation names it `{{agent:<name in the plans>}}`.
   - **Does each agent accept the dashboard's REST user?** A job plan run submits jobs by calling the agent's REST endpoints itself, as the dashboard does, with the dashboard's REST user unless told otherwise. If the agents have a user of their own (`rest.module.username` in the dashboard's settings is not the REST user), `scheduler.agentRestUsername` goes in the list for config/harness.yaml and its password as `HARNESS_SCHEDULER_AGENTRESTPASSWORD` in the list for the environment (or `scheduler.agentRestPassword: ENC(...)`).
7. **HTTPS with their own certificate authority?** Then:
   - the harness's own calls need it in a Java trust store, given to Maven: `MAVEN_OPTS="-Djavax.net.ssl.trustStore=<file> -Djavax.net.ssl.trustStorePassword=..."`, in the list for the environment;
   - the browser needs it installed where the machine's browsers trust it, or `run.ignoreHttpsErrors: true`, which makes the browser accept the dashboard's certificate unchecked, and the harness's calls to the agents' REST accept theirs. Say that; let them choose.

Then step 5 (their datastore).

### 5. Their datastore (`hybrid-*`, `local-*`, `remote-*`, `external`)

**Ask the person:**
1. **Solr:** `solr.url` (e.g. `https://solr-test.example.com:8983/solr`) and `solr.core` (the core the dashboard uses; for `hybrid-*` and `local-*` a core of its own, created from the Ikasan configset: `mvn -q exec:java -Dexec.args="export solr-configset <dir>"` writes it). `solr.username` in the list for config/harness.yaml, empty if Solr has no authentication; `HARNESS_SOLR_PASSWORD` in the list for the environment (or `solr.password: ENC(...)`).
2. **MongoDB:** the connection string holds the password, so `HARNESS_MONGO_URI` goes in the list for the environment (e.g. `mongodb+srv://user:password@cluster.example.net/`), or `mongo.uri: ENC(...)` in config/harness.yaml. `mongo.database` (and `mongo.collection`, default `ikasan`) in the list for config/harness.yaml. The user must be able to create indexes and Atlas Search indexes: the harness applies them (`mongo.applyIndexes`, `mongo.atlasSearch`, both `true`; leave them).
3. **Is this the datastore to wipe before every run?** It is never wiped unless the harness may: a name with `prod`, `production`, `prd` or `live` in it is refused whatever is set (`seed.productionPattern`). One that already holds data, as an installed dashboard's always does, needs its name in `seed.allowWipe`: `check` (step 11) prints the exact line. Only write it when the person says this datastore's events and job plans may be lost.

### 6. The data and the run

**Ask the person:**
1. **Which dataset is loaded?** `seed.dataset`, a name from `data/baseline/manifest.yaml` (the template's is `sample`).
2. **Which time zone are the times shown in?** `run.timezone`; empty is this machine's. Expected times are written in it.
3. **Is this machine slow, or busy?** `run.timeoutScale` multiplies every timeout (e.g. `2`); empty or `0` is automatic (3 on a CI server).
4. **Which tests?** The template runs the portable ones (`run.include` from `harness.include` in `pom.xml`: `portable`). Narrow with e.g. `portable,search`, or exclude some (`run.exclude`). Usually leave it.
5. **Can this machine reach the internet?** The tests drive a browser on this machine (not on the dashboard's host), which Playwright downloads on the first run (README.md, "The browser"). If not: `PLAYWRIGHT_BROWSERS_PATH` (Playwright's whole browser folder, copied from a machine of the same system that has it) and `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1` in the list for the environment.
6. **On Linux only: may the browser's system libraries be installed?** A server often lacks some. `check` (step 11) lists any that are missing; installing them needs root (README.md, "The browser"). Tell the person; you do not install them.

### 7. Settings left as they are

Do not ask about these, and do not write them, unless the person raises them. If they do, the reason here is what to tell them.

| Setting | Why it is left |
|---|---|
| `compose.enabled`, `compose.store`, `dashboardProcess.enabled`, `seed.enabled`, `seed.preserveTypes`, `scheduler.planAgents`, `scheduler.realAgentUrl`, `scheduler.agentRestUrl` | the environment sets them (step 2): without Docker, each agent is called on the url it registered |
| `scheduler.agentRetrySeconds` | how long a call to an agent that cannot be reached is tried again, every 3 s (120 s, not scaled); raise it if an agent takes longer to take connections after it starts |
| `scheduler.disablePlansWhenDone` | disables the job plans the run used once every test has finished, so they start no instances on the dashboard afterwards (`true`); `false` leaves them enabled |
| `scheduler.settleSeconds` | on a real agent, how long to wait after each job plan run scenario has ended before the next one (0); raise it if a loaded dashboard is still busy with one scenario when the next starts |
| `scheduler.submitVia` | how a plan run submits a job by hand on a real agent: `rest`, the agent's REST endpoints as the dashboard's Submit Job calls them; `ui` clicks Submit Job instead |
| `compose.file`, `compose.project`, `compose.teardown`, `compose.dashboardJar`, `dashboardProcess.dashboardJar` | the harness's own stack; `pom.xml` passes the jar (step 3) |
| `dashboardProcess.log` | where the local dashboard's output goes (`target/`) |
| `dashboard.startupTimeoutSeconds` | how long a dashboard the harness starts may take; 5 minutes is enough |
| `seed.clockAnchor` | time tokens resolve against the run's start |
| `scheduler.agentName` | the fake agent's name, and the one real agent of the Docker stack |
| `scheduler.fakeAgentPort`, `scheduler.fakeAgentHost` | how a dashboard the harness starts reaches its stand-in agent |
| `scheduler.checkEveryPlan` | the harness's own plans; `JobPlanRunIT` uses the project's scenarios |
| `expectations.paths` | the project's `expectations/` folder |
| `run.browser`, `run.headless`, `run.slowMoMillis` | Chromium, unseen, at full speed: what the tests are written for |
| `run.timeoutSeconds`, `run.expectTimeoutSeconds` | scaled with `run.timeoutScale` instead (step 6) |
| `run.planRunTimeoutSeconds` | how long a plan run waits for each `expect` (180 s, not scaled); raise it only for plans whose jobs take longer |
| `run.reportSkipped` | `false` leaves tests and scenarios that cannot run here out of the run and its reports (one log line each says why) instead of reporting them as skipped; worth it on an installed dashboard, where most plan-run scenarios cannot run |
| `run.traceOnFailure`, `report.reportingLabs` | the report with screenshots and traces of failed tests, in `target/` |

### 8. Write `config/harness.yaml`

Show the person the list for config/harness.yaml and **ask them to confirm it** before you write. Then write it into `config/harness.yaml`, keeping its comments and the template's `seed.dataset` and `scheduler.fakeOutcomes` unless step 3 or 6 changed them. For example, an installed dashboard on Solr, restarted over ssh with an encrypted password:

```yaml
backend: solr

dashboard:
  url: https://dashboard-test.example.com:9090
  username: admin
  restUsername: admin
  stopCommand: "cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard"
  startCommand: "cd /opt/ikasan/dashboard && ./ikasan.sh start-dashboard"
  statusCommand: "cd /opt/ikasan/dashboard && ./ikasan.sh ps"
  runningPattern: "ikasan-dashboard running on PID"

ssh:
  host: dashboard-test.example.com
  user: ikasan
  password: ENC(the value the person pasted)

scheduler:
  agentStopCommand: "cd /opt/ikasan/scheduler-agent && ./ikasan.sh stop"
  agentStartCommand: "cd /opt/ikasan/scheduler-agent && ./ikasan.sh start"
  agentStatusCommand: "cd /opt/ikasan/scheduler-agent && ./ikasan.sh ps"
  agentRunningPattern: "scheduler-agent running on PID"

solr:
  url: https://solr-test.example.com:8983/solr
  core: ikasan
  username: ikasan

seed:
  dataset: sample
```

Then run `validate`. It must end with `nothing wrong found`; fix what it reports.

### 9. `pom.xml`, only if the person wants

**Ask the person** whether this environment should be the project's default, so that a plain `mvn verify` uses it. If yes, set `<harness.env>` in `pom.xml`. For `remote-*` and `external` also set `<dashboard.copy.skip>true</dashboard.copy.skip>`: no dashboard jar is needed. For a jar on disk (step 3), set `<dashboard.jar>` and `<dashboard.copy.skip>true</dashboard.copy.skip>`. If no, the environment is given on each run with `-Dharness.env=<name>`.

### 10. Tell the person what to set in the environment

Give them the list for the environment, as lines they complete and set themselves, in their shell profile, the system's environment variables or their CI's secret settings, never in this project. Write the lines in the form their shell takes (step 2, question 0). For example, for bash:

```
export HARNESS_DASHBOARD_PASSWORD=...           # the browser login's password
export HARNESS_DASHBOARD_RESTPASSWORD=...       # the REST login's password
export HARNESS_SOLR_PASSWORD=...
export HARNESS_SECRETS_PRIVATEKEYLOCATION=~/.ikasan/harness.pem
```

for `cmd`, `set HARNESS_SOLR_PASSWORD=...` (a value with spaces or `&&`: `set "NAME=value"`); for PowerShell, `$env:HARNESS_SOLR_PASSWORD = '...'`.

Do not ask them to tell you the values, and do not check them by reading their environment.

### 11. Check

Once the person says the environment is set:

- **Without Docker:** run `mvn -q exec:java -Dexec.args="check" -Dharness.env=<environment>`. It changes nothing and restarts nothing. Go through what it prints with the person, as `skills/check-and-run/SKILL.md` step 1b says: ssh, the status patterns (it tells you if a pattern misses the running line), the agents, and whether the datastore may be wiped (`allowWipe`, step 5). Repeat until it ends with `nothing wrong found`.
- **With Docker:** run it too. It has nothing to look at for a throwaway datastore, but checks their datastore for `hybrid-*`, and for every environment whether the browser starts on this machine.
- **The browser** (every environment): if `check` says it does not start, it says why. A browser not downloaded: `mvn -q exec:java -Dexec.args="browser install"`, or the folder from step 6 question 5. Missing Linux libraries: it lists them; the person installs them as root.

Do not start a run yourself. A run is the next step, and the person decides when: `skills/check-and-run/SKILL.md`.

### 12. Report

Say which way the tests run (the environment), what you wrote to `config/harness.yaml` and `pom.xml`, which environment variables the person must set (names only), what `check` said, and what is still open (an agent not yet installed, a host key not yet recorded, a datastore not yet allowed).

## Common mistakes

- **A password in a file.** Only `ENC(...)` values go in `config/harness.yaml`. A url with a password in it (a MongoDB connection string) is a password.
- **Asking for a password.** Ask which variable they will set, never its value.
- **A running pattern guessed, not copied.** Copy it from what the person's status command printed; `check` then confirms it.
- **`allowWipe` written without asking.** It lets every run delete that datastore's data.
- **Renaming the agents in a job plan** to match an installed one. Ask the person; the plans are theirs.
- **Changing a setting of step 7** without the person asking.
- **Unix commands for a Windows shell.** `export`, `chmod`, an unquoted `-Dexec.args=...` in PowerShell: give the form their shell takes.
