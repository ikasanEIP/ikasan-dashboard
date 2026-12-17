# Dashboard acceptance tests

Runs the Ikasan Dashboard test harness on this project's own data. There is no Java here: the tests come from the harness jar, and this project supplies the data and what to expect of it.

You need Java 25 and Maven, and a Maven repository that has `org.ikasan:ikasan-test-harness` at the version in `pom.xml` (`ikasan.version`). The tests drive a browser (Chromium) on this machine: see [The browser](#the-browser). The tests run on Windows, Linux and macOS: the commands below are written for a Unix shell, and [On Windows](#on-windows) gives the forms that differ.

## Choose how the tests run

Choose once, for this project (or let an AI agent take you through it: see [Using an AI agent](#using-an-ai-agent)):

| | **With Docker** | **Without Docker** |
|---|---|---|
| The dashboard | a throwaway one the harness starts, from `org.ikasan:ikasan-dashboard` | your own installed dashboard, set aside for testing |
| The datastore | a throwaway MongoDB or Solr the harness starts | the Solr core or MongoDB Atlas database of that dashboard |
| Who runs the job plans' jobs | the harness stands in for the agents: no command runs | your own scheduler agent, on the dashboard's host: the commands really run |
| Environment | `compose-mongo` (default), `compose-solr` | `remote-solr`, `remote-mongo` |

Both wipe the datastore before each run and load this project's dataset, so every run starts from the same data.

## With Docker

Docker on Windows is Docker Desktop, with Linux containers (the default).

```bash
mvn -q exec:java -Dexec.args="validate"     # check this project's files; starts nothing
mvn verify                                  # MongoDB
mvn verify -Dharness.env=compose-solr       # Solr
```

A run starts a throwaway datastore and dashboard, wipes the datastore, loads the dataset, runs the tests and writes `target/reporting-labs/index.html`. The report has a screenshot of each failed test. For a screenshot of every test, passed ones too, set `REPORTING_LABS_SCREENSHOT=always` in the environment for that run (`export`, `set` or `$env:`, as in the table under [On Windows](#on-windows)), or give `-Dreporting-labs.screenshot=always`, in quotes in PowerShell. For every run, add `<reporting-labs.screenshot>always</reporting-labs.screenshot>` to the `systemPropertyVariables` in `pom.xml`. Each screenshot is a full-page image, so the report grows with the number of tests. The Maven repository must also hold `org.ikasan:ikasan-dashboard`: the run fetches it.

## Without Docker

The harness starts nothing. It uses a dashboard, its datastore and its scheduler agent that are already installed and running, and that are **set aside for testing**: every run deletes the datastore's events, job plans and job plan instances.

### What to prepare

1. **A dashboard set aside for testing**, at the version in `pom.xml`, on Solr or on MongoDB Atlas (with Atlas Search). Its `/actuator/health` must be reachable without a login, as it is by default.
2. **Its datastore**: the Solr core, or the MongoDB database, that this dashboard uses. The harness connects to it directly to wipe it and load the dataset, so it needs a user that may delete and write documents (on MongoDB, also create indexes and Atlas Search indexes). A datastore whose host, database, collection or core contains `prod`, `production`, `prd` or `live` is never wiped.
3. **The scheduler agents** that the job plans in `data/jobplans/` name, on the dashboard's host, registered with that dashboard. The plans are uploaded as they are, so their commands really run there: the scripts they call must exist on that host. The sample plan, `DAILY-ORDERS`, needs an agent named `orders-agent` with `/opt/orders/bin/load-orders.sh` and `/opt/orders/bin/publish-orders.sh`.
4. **ssh from the test machine to the dashboard's host**, as a given user, with a password or a key. The dashboard keeps job plans, agents and modules in memory, so after the datastore is reloaded the harness stops and starts it, and the agent, with `ikasan.sh` on that host. The test machine may be another box. The harness speaks ssh itself: no ssh client is needed, and it never asks for anything (it fails at once instead).
   - **With a password:** the user's password, encrypted (see [Encrypted passwords](#encrypted-passwords)), never in clear in a file.
   - **Or with a key:** a key pair made on the test machine for this, with no passphrase (`ssh-keygen -t ed25519 -f ~/.ssh/ikasan_test`; Windows 10 and later have `ssh-keygen` and `ssh`), its public key added to that user's `~/.ssh/authorized_keys` on the dashboard's host.
   - **The host's key must be known**: log in once by hand from the test machine (`ssh ikasan@dashboard-host`), and check the fingerprint it shows with whoever runs the host, so that the host's key is in the test machine's `~/.ssh/known_hosts` (on Windows `%USERPROFILE%\.ssh\known_hosts`, where Windows' own `ssh` writes it; or the file `ssh.knownHosts` names). An unknown or changed host key is refused.
   - That user must be allowed to run `ikasan.sh` for the dashboard and the agent.
5. **The commands that stop, start and show them**, as that user would type them on the dashboard's host:
   - stop and start, e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard` and `... ./ikasan.sh start-dashboard`;
   - the status, `cd /opt/ikasan/dashboard && ./ikasan.sh ps`, and a pattern found in what it prints while the dashboard runs, and not otherwise, e.g. `ikasan-dashboard running on PID`. `ikasan.sh` stops a process by signalling it and returns at once; with the status the harness waits until the process has really gone before it starts it again, and knows at once if it dies while starting;
   - the same three for the agent, with its own actions, install folder or pattern.

   They run in the shell of the user ssh logs in as. A dashboard on a Windows host, reached through its OpenSSH server, takes its own commands there (its start and stop scripts, and e.g. `tasklist` for the status); the harness only needs each to end, and the status to print something the pattern finds.
6. **A login for the tests**: the dashboard's admin user, or a user with the same rights, for the browser and for the REST api. Its users, roles and policies are kept by every run.

### Settings

Give the urls, the restart commands and every credential in the environment, not in a file in this project. A list is comma separated.

| Environment variable | What it is |
|---|---|
| `HARNESS_DASHBOARD_URL` | the dashboard, e.g. `https://dashboard-test.example.com:9090` |
| `HARNESS_DASHBOARD_USERNAME`, `HARNESS_DASHBOARD_PASSWORD` | the browser login |
| `HARNESS_DASHBOARD_RESTUSERNAME`, `HARNESS_DASHBOARD_RESTPASSWORD` | the REST login (`/authenticate`): usually the same user |
| `HARNESS_SSH_HOST`, `HARNESS_SSH_USER` | the dashboard's host, and the user to log in as (`HARNESS_SSH_PORT` if not 22) |
| `HARNESS_SSH_PASSWORD` | that user's password, encrypted: `ENC(...)` |
| `HARNESS_SSH_IDENTITYFILE` | or a private key on the test machine, e.g. `~/.ssh/ikasan_test` |
| `HARNESS_SSH_KNOWNHOSTS` | the known_hosts file, if not `~/.ssh/known_hosts` |
| `HARNESS_SECRETS_PRIVATEKEYLOCATION` | the private key that decrypts every `ENC(...)` value, e.g. `~/.ikasan/harness.pem` |
| `HARNESS_DASHBOARD_STOPCOMMAND`, `HARNESS_DASHBOARD_STARTCOMMAND` | run on that host, e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh stop-dashboard` |
| `HARNESS_DASHBOARD_STATUSCOMMAND`, `HARNESS_DASHBOARD_RUNNINGPATTERN` | e.g. `cd /opt/ikasan/dashboard && ./ikasan.sh ps` and `ikasan-dashboard running on PID` |
| `HARNESS_SCHEDULER_AGENTSTOPCOMMAND`, `...AGENTSTARTCOMMAND`, `...AGENTSTATUSCOMMAND`, `...AGENTRUNNINGPATTERN` | the agent's, the same way |
| `HARNESS_SOLR_URL`, `HARNESS_SOLR_CORE` | Solr, e.g. `https://solr-test.example.com:8983/solr` and `ikasan` |
| `HARNESS_SOLR_USERNAME`, `HARNESS_SOLR_PASSWORD` | Solr's basic authentication; leave the username empty for none |
| `HARNESS_MONGO_URI`, `HARNESS_MONGO_DATABASE` | MongoDB Atlas, e.g. `mongodb+srv://user:password@cluster.example.net/` and `ikasan_test` |

In a setting, `~` is the home folder of the user running the tests, on every system (`C:\Users\<you>` on Windows), and a path may use `/` or, on Windows, `\`.

The ssh settings, the commands and encrypted passwords hold nothing secret without the private key, so they can go in `config/harness.yaml` instead (`ssh`, `dashboard.stopCommand`, ...), which shows them commented out. The keys themselves (the ssh key, and the private key that decrypts) stay on the test machine, outside this project, readable only by the user running the tests.

### Encrypted passwords

Any setting can be written encrypted, `ENC(...)`: the ssh password, and also the dashboard's, Solr's or MongoDB's. It is the same encryption Ikasan modules use for their properties (the Ikasan developer guide, "Encrypting Clear Text Passwords"): an RSA key pair, the public key to encrypt, the private key to decrypt. An existing Ikasan key pair, and values already encrypted with it, work here unchanged.

1. Make a key pair once, on the test machine, outside this project (or use your Ikasan one):
   ```bash
   openssl genpkey -algorithm RSA -out ~/.ikasan/harness.pem -pkeyopt rsa_keygen_bits:2048
   openssl rsa -pubout -in ~/.ikasan/harness.pem -out ~/.ikasan/harness_pub.pem
   chmod 600 ~/.ikasan/harness.pem
   ```
   On Windows, `openssl` comes with Git for Windows (Git Bash runs the lines above as they are). There, instead of `chmod`, let only yourself read the key: `icacls %USERPROFILE%\.ikasan\harness.pem /inheritance:r /grant:r "%USERNAME%:R"`.
2. Encrypt a password. It asks for it without showing it (or reads it from the input), so it never appears on a command line:
   ```bash
   mvn -q exec:java -Dexec.args="encrypt ~/.ikasan/harness_pub.pem"
   ```
   It prints `ENC(...)`: use that as the value, e.g. `ssh.password: ENC(...)` in `config/harness.yaml`, or `HARNESS_SSH_PASSWORD='ENC(...)'`.
3. Tell the harness where the private key is: `HARNESS_SECRETS_PRIVATEKEYLOCATION=~/.ikasan/harness.pem` (or `secrets.privateKeyLocation`). Without it, a run with an `ENC(...)` setting stops at once and names the setting.

The private key must be in PKCS#8 form (`-----BEGIN PRIVATE KEY-----`), as `openssl genpkey` writes it; an older `-----BEGIN RSA PRIVATE KEY-----` file is converted with `openssl pkcs8 -topk8 -nocrypt -in old.pem -out harness.pem`.

Without ssh (the tests run on the dashboard's own host), leave `ssh.host` empty: the commands then run in the test machine's shell, `sh` on Linux and macOS, `cmd` on Windows. A dashboard restarted some other way can use one command instead of the two, run on the test machine: `dashboard.restartCommand` and `scheduler.agentRestartCommand`, each a program and its arguments (comma separated in the environment, e.g. `sudo,systemctl,restart,ikasan-dashboard`).

### First: check

```bash
mvn -q exec:java -Dexec.args="check" -Dharness.env=remote-solr     # or remote-mongo
```

`check` changes nothing and restarts nothing. It says whether the browser starts on this machine, whether the datastore answers and whether a run may wipe it, whether the dashboard is up and the REST login works, whether ssh logs in to the dashboard's host (it runs `echo` there), what the status commands print and whether their patterns find the dashboard and agent running (they are up, so they must), which stop and start commands a run would use, and whether every agent the job plans name is registered.

The first time, it refuses the datastore: it already holds the dashboard's own data, and the harness never wipes data it has not been allowed to. If this datastore is the one to test on, and its events and job plans may be lost, add the line it prints to `config/harness.yaml`:

```yaml
seed:
  allowWipe: ["https://solr-test.example.com:8983/solr/ikasan"]
```

The first run then claims it (it writes a marker document), and wipes it before every run from then on.

### Run

```bash
mvn verify -Dharness.env=remote-solr       # or remote-mongo
```

To make one of them this project's default, set `harness.env` and `dashboard.copy.skip=true` in `pom.xml`.

A run:
1. checks the datastore may be wiped, and stops before touching anything if no way to restart the dashboard is set;
2. wipes the datastore, except the dashboard's users, roles, policies and setup, and loads the dataset;
3. runs the dashboard's stop command over ssh, waits until the status command no longer finds it running and it has stopped answering, then runs its start command once, and waits until it is up (all within `dashboard.restartTimeoutSeconds`, 300 by default). If the status shows it not running while it starts, the run stops at once. (Without a status command, the start is run again every 20 seconds until the dashboard is up, which relies on the start doing nothing while the old process is still there.)
4. stops and starts the agent the same way, until every agent the job plans name has registered;
5. runs the tests, and writes `target/reporting-labs/index.html`.

The commands' output (what `ikasan.sh` printed) is kept in `target/restart-dashboard.log` and `target/restart-agent.log`.

**On a real agent** the commands of the job plans really run, so a run checks the plan and the scripts together. A run scenario cannot choose how a job ends: the scenarios that set outcomes (`outcomes`, `outcome`, `complete`) are skipped, `fire` submits the job by hand, and `before` and `sent` are not checked. See `skills/reference/plan-runs.md`.

**Personas** (`data/personas.yaml`) are written into the dashboard's own users and roles, on a datastore the harness has claimed, and stay there between runs.

### HTTPS with your own certificate authority

- The harness's own calls (the REST api, Solr, MongoDB) trust what Java trusts. Add your authority to a trust store and pass it to Maven in `MAVEN_OPTS`: `-Djavax.net.ssl.trustStore=/path/truststore.jks -Djavax.net.ssl.trustStorePassword=...` (the password in the environment, not in a file). For MongoDB, this is also how `tls=true` trusts the server: the Java driver ignores `tlsCAFile`.
- The browser does not use Java's trust store. Either install the authority where the machine's browsers trust it, or set `HARNESS_RUN_IGNOREHTTPSERRORS=true` so that the browser accepts the dashboard's certificate without checking it.

### When a run without Docker fails before the tests

| It says | What to do |
|---|---|
| `neither dashboard.stopCommand with dashboard.startCommand nor dashboard.restartCommand is set` | set the stop and start commands. Nothing was wiped. |
| `ssh to ...: the login was refused` | a wrong password, a host that allows no password logins, or a key not in that user's `authorized_keys`. |
| `ssh to ...: the host's key is not in known_hosts` / `the known_hosts file ... does not exist` | log in once by hand from the test machine to record the host's key. |
| `ssh to ...: the host's key is not the one recorded in known_hosts` | the host was reinstalled, or this is another host: check with whoever runs it before removing the old key. |
| `... is encrypted (ENC(...)) and secrets.privateKeyLocation is not set` / `cannot decrypt` | give the private key, the one whose public key encrypted the value. |
| `the dashboard is up, but its running pattern ... is not found` (from `check`) | the pattern does not match what the status command prints: copy a part of the running line it shows. |
| `the dashboard's process is not running after its start command` | it did not start, or died while starting: look at its own log on its host. |
| `The harness will not wipe ...` | the datastore holds data the harness has not claimed: see [First: check](#first-check). |
| `... looks like production` | the datastore's name contains `prod`, `production`, `prd` or `live`. Use one set aside for testing. |
| `the dashboard's stop command ... failed` / `start command ... failed with exit code` | the command could not run: its output follows (e.g. a wrong folder), and is in `target/restart-dashboard.log`. |
| `the dashboard is still running` / `still answering ... after its stop command` | the stop command ran but the dashboard kept running: check what the command does. |
| `the dashboard was not up ...` | it did not come up within `dashboard.restartTimeoutSeconds`: look at the dashboard's own log on its host. |
| `scheduler agents not registered with the dashboard` | the named agents did not register: check the agent's log, its dashboard url, and the agent names in the plans. |

### Other ways without Docker

- `-Dharness.env=local-solr` or `local-mongo`: the harness runs the dashboard jar itself, as a Java process on this machine, on your own datastore. The job plans then run on the harness's stand-in agent, as with Docker.
- `-Dharness.env=external`: an installed dashboard used exactly as it is: nothing is wiped, loaded or restarted. Only tests that do not depend on this project's dataset can pass there.

## On Windows

Everything runs the same on Windows; the commands differ only in how a shell takes them:

| | Unix shell (bash) | Windows `cmd` | PowerShell |
|---|---|---|---|
| A setting in the environment | `export HARNESS_SSH_HOST=dash-test` | `set HARNESS_SSH_HOST=dash-test` | `$env:HARNESS_SSH_HOST = "dash-test"` |
| A value with spaces or `&&` | `export X='cd /opt && ./ikasan.sh ps'` | `set "X=cd /opt && ./ikasan.sh ps"` | `$env:X = 'cd /opt && ./ikasan.sh ps'` |
| A Maven `-D` argument | `mvn verify -Dharness.env=remote-solr` | the same | in quotes: `mvn verify "-Dharness.env=remote-solr"` |
| A command | `mvn -q exec:java -Dexec.args="check"` | the same | `mvn -q exec:java "-Dexec.args=check"` |

PowerShell splits an unquoted `-Dname.with.dots=value` at its dots, and Maven then sees the wrong argument; quoting the whole argument avoids that. A setting given with `set` or `$env:` lasts as long as that window; for every window, use the system's Environment Variables settings (for the user, not the machine, if it holds a password).

## Using an AI agent

An AI coding agent can set the harness up with you, asking for every setting for the way you run it (`skills/set-up-the-harness/SKILL.md`: with Docker or without, the datastore, the dashboard, ssh, the stop and start commands, encrypted passwords), and write the expectations for data and job plans you add. Tell it to read `AGENTS.md`: it lists the skills in `skills/`, which are plain Markdown steps any agent can follow, whichever model or tool it is. It needs only to read and write files here and run the commands below.

```bash
mvn -q exec:java -Dexec.args="describe"               # what is here, and what has no expectations yet
mvn -q exec:java -Dexec.args="describe dataset"       # every event as the dashboard shows it
mvn -q exec:java -Dexec.args="describe plan <NAME>"   # a job plan's jobs and what each waits for
```

Review what it writes. Expectations state what you want the dashboard to do: the agent can read that from the data for searches, but for job plan failures and for who may see what, it is told to ask you.

## What is here

| Path | What it is |
|---|---|
| `config/harness.yaml` | this project's settings: the dataset to load, the restart commands, images from another registry |
| `data/baseline/manifest.yaml` | the datasets; each is a folder of NDJSON files, one document per line |
| `data/personas.yaml` | optional: users with narrower access than admin, for the access tests |
| `data/jobplans/` | optional: job plans, unpacked as the sample `DAILY-ORDERS/` is (`context/<PLAN>.json`, `jobs/<type>/<job>.json`), or as zips exported from a dashboard |
| `expectations/` | the scenarios: what to search for or open, and what must be shown |
| `AGENTS.md`, `skills/` | instructions for AI agents: how to write and check expectations |
| `expectations/scheduler/plan-runs/` | runs of the job plans: what fires, how chosen jobs end, operator steps, and what must have happened |

The dataset `sample` and its expectations are a starting point: replace them with your own.

- **Times** are written as tokens (`{{now-5m}}`, `{{today@09:00}}`), so the data is always recent. `{{now-5m|table}}` in an expectation is that time as the grids show it.
- **Each test reads one expectations file** and is skipped when the file is not here. The harness README lists them ("Running on your own data"), and its own `expectations/` folder has a worked example of each.
- **Grid rows** in an expectation give a value for every column, so a row cannot be half checked.
- **Job plans** can be kept unpacked, one folder per plan (a folder is a plan when it holds `context/`), or as the zip a dashboard exports; the harness zips a folder when it uploads it. Unpacked, a change to a job shows line by line in a review. To unpack an export: `unzip NIGHTLY-SETTLEMENT.zip -d data/jobplans`, then `chmod -R u+rwX data/jobplans/NIGHTLY-SETTLEMENT` (some zips store their folders without the permission to open them, and the harness then cannot read the plan). On Windows: `tar -xf NIGHTLY-SETTLEMENT.zip -C data\jobplans`, or the Explorer's Extract All, into `data\jobplans`; no permissions to fix.
- **Job plans** with Docker run without running any command: the harness stands in for the plans' agents, and a scenario says how jobs end. That checks the plan (dependencies, order, recovery), not the scripts. Without Docker they run on your agent. `daily-orders.yaml` shows the format; the harness README ("Your own job plans") lists every step.
- **Capturing data** from an environment that has it: `mvn -q exec:java -Dexec.args="capture my-dataset wiretap,error"` writes `data/baseline/my-dataset/` and prints the manifest entry. Review it before committing.

## The browser

The browser runs on the machine that runs the tests; nothing is needed on the dashboard's host. Playwright downloads it the first time, into a folder of the user's own, and uses it from then on. Each harness version uses one browser build (this one: Playwright 1.63.0, Chrome for Testing 153, in the folders `chromium-1243` and `chromium_headless_shell-1243`), so a newer harness downloads it again, and a copied folder must be copied again:

| System | The folder | What else it needs |
|---|---|---|
| Windows 10 or later, Windows Server 2016 or later | `%LOCALAPPDATA%\ms-playwright` | nothing |
| macOS | `~/Library/Caches/ms-playwright` | nothing |
| Linux | `~/.cache/ms-playwright` | system libraries (below) |

**On Linux** Chromium needs libraries a server often lacks (`libnss3`, `libatk`, `libgbm`, ...). `check` starts the browser, and if any is missing it lists them. Install them once, as root: on Debian or Ubuntu with the `apt-get install` line `check` prints, or `sudo mvn exec:java -Dexec.args="browser install-deps"` (Playwright's own installer, without Node.js; root needs the same Maven settings as you), on other distributions (Red Hat, ...) with their own packages, by the names `check` lists.

To download the browser before the first run (on the machine that runs the tests, or on one with internet to copy from): `mvn -q exec:java -Dexec.args="browser install"`.

## No internet

Copy Playwright's whole browser folder (from the table above: it holds `chromium-*` and `chromium_headless_shell-*`, and the tests use both) from a machine of the same system that has downloaded it at the same harness version. Set `PLAYWRIGHT_BROWSERS_PATH` to the copy, and `PLAYWRIGHT_SKIP_BROWSER_DOWNLOAD=1`; `check` then says whether it starts. The Maven repository must hold the harness (and, with Docker, the dashboard); with Docker the images must come from a registry this machine can reach (`config/harness.yaml`, `compose.images`).

Nothing leaves this machine. The report, its screenshots and traces contain this project's data.
