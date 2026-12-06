---
name: check-and-run
description: Check expectation files, run the tests, and decide what a failure means. Use after writing or changing expectations, and whenever a test fails.
---

# Check, run, and read a failure

**Use this when** you have written or changed expectations, or a test has failed.

## 0. Find out which way this project runs

A run takes one of two ways (`README.md`, "Choose how the tests run"). Find out which before you run anything:

1. Look in `pom.xml` for `<harness.env>`, and in `config/harness.yaml` for an uncommented `ssh:`, `stopCommand` or `restartCommand`.
2. `compose-mongo` or `compose-solr`: **with Docker**. The harness starts a throwaway datastore and dashboard.
3. `remote-solr` or `remote-mongo`, or one of those settings: **without Docker**. The run wipes the datastore of an installed dashboard and restarts the dashboard and its agent.
4. If neither says, the harness has not been set up for this project: follow `skills/set-up-the-harness/SKILL.md` first, with the person, then come back here.

Write down the environment name. Every command below that runs or checks something takes it as `-Dharness.env=<name>`.

## 1. Check without running anything

```bash
mvn -q exec:java -Dexec.args="validate"
```

Seconds, starts nothing, connects to nothing. It reads the configuration, the dataset, the personas, every expectations file and every job plan, and checks each run scenario against its plan.

- `nothing wrong found`: go on.
- A line `dashboard jar not there yet` is not a problem. The jar is fetched when the tests are run with Docker.
- A line `agents        the job plans run on [...]` (without Docker) lists the agents that must be registered with the dashboard. Note them for step 1b.
- A `PROBLEM` line names a file and what is wrong. Fix it and run `validate` again. Repeat until it is clean.

Typical problems and what to do:

| Message contains | Do |
|---|---|
| `has no job '...'` | Use a name from `describe plan <NAME>`. The message lists them |
| `is more than one job` | Write the job as `CHILD-PLAN/name` |
| `is not a command job` | `outcomes`, `before` and `sent` take command jobs only |
| `is not a step` / `is not known` | Check the spelling against `skills/reference/plan-runs.md` |
| `unknown pattern` | A value starts with `@`. Quote it, or define the pattern |
| a YAML error with a line number | Fix the indentation or quoting on that line |

## 1b. Without Docker only: check the installed dashboard

```bash
mvn -q exec:java -Dexec.args="check" -Dharness.env=remote-solr     # the environment from step 0
```

It changes nothing and restarts nothing. It needs the urls and credentials in the environment (`README.md`, "Settings"); if they are missing, it fails to connect: tell the person which settings it named, and do not ask for the passwords themselves.

- `nothing wrong found`: go on.
- `REFUSED  a run would not wipe it`: the datastore holds data the harness has not claimed. **Ask the person** whether this datastore may be wiped before every run. Only if they say yes, and ask you to, add the `allowWipe` line it printed to `config/harness.yaml`.
- `PROBLEM  no way to restart the dashboard is set`: **ask the person** for the commands that stop and start their dashboard on its host, and the ssh host, user and key file to reach it (`README.md`, "What to prepare").
- `PROBLEM  ssh to ...`: ssh could not log in. `the login was refused` means the password or the key; `the host's key is not in known_hosts` means the person must log in once by hand to record the host's key. Tell the person what it printed; do not change any ssh or key file yourself.
- `PROBLEM  '... ps' printed: ...`: the running pattern does not find the dashboard or agent running although it is up. Show the person the printed line and **ask** which part shows it running; only change the pattern in `config/harness.yaml` if they ask you to.
- `... is encrypted (ENC(...)) and secrets.privateKeyLocation is not set`: tell the person; never ask for, or write down, the password itself. To encrypt one, the person runs `mvn -q exec:java -Dexec.args="encrypt <public-key.pem>"` (`README.md`, "Encrypted passwords").
- `PROBLEM  scheduler agent '...' is not registered`: an agent a job plan names is not known to the dashboard. Tell the person: the agent is not running, or has another name than the plan says.
- Any other `PROBLEM` or `REFUSED`: report it to the person as it is.

## 2. Run the tests

**Ask the person first.** A run takes several minutes.
- With Docker, it starts a datastore and a dashboard on this machine.
- Without Docker, it **wipes the installed dashboard's datastore** and **restarts the dashboard and its agent**. Say so when you ask.

```bash
mvn verify                                  # with Docker, MongoDB: everything that has expectations
mvn verify -Dharness.env=compose-solr       # with Docker, Solr
mvn verify -Dharness.env=remote-solr        # without Docker (or remote-mongo)
mvn verify -Dit.test=SearchIT               # one test class; add the -Dharness.env of this project
```

| To run only | Use `-Dit.test=` |
|---|---|
| `expectations/search/{wiretap,error,exclusion,replay,combined}.yaml` | `SearchIT` |
| `expectations/search/event-details.yaml` | `EventDetailsIT` |
| `expectations/search/event-life-id.yaml` | `EventLifeIdIT` |
| `expectations/scheduler/plan-runs/` | `JobPlanRunIT` |
| `expectations/access/views.yaml` | `AccessViewsIT` |
| `expectations/access/search.yaml` | `AccessSearchIT` |

The end of the output says `BUILD SUCCESS`, or lists the failures. Many tests are reported as skipped: they are tests this project has no expectations for. That is normal. Without Docker, the job plan run scenarios that set how jobs end (`outcomes`, `outcome`, `complete`) are skipped too: a real agent decides that.

## 3. Read a failure

Each failed test has a file `target/failsafe-reports/<test class>.txt` with the message. The report `target/reporting-labs/index.html` has the steps and a screenshot.

A job plan run failure prints where the run stood:

```
step 2 (expect): after 60s
  DAILY-ORDERS-1/publishOrders is COMPLETE, expected WAITING
instance ... of DAILY-ORDERS is ENDED; its jobs:
  DAILY-ORDERS-1/loadOrders: COMPLETE
  ...
sent to the agent, in order: [loadOrders, publishOrders]
```

## 4. Decide what the failure means

**Do not change an expectation just to make the test pass.** First decide which of these it is:

**A. The expectation is wrong about the data or the plan.** You can show it from `describe` output: the dataset has 3 wiretaps and the file said `total: 2`; the plan says `d` waits for `OR(a, b)` and the scenario listed `d` under `notRun`.
→ Fix the expectation. Tell the person what was wrong and what you changed.

**B. The expectation states what was asked for, and the dashboard did something else.** `describe` agrees with the expectation.
→ This is a finding about the dashboard. Leave the expectation as it is. Leave the test failing. Report to the person: the scenario, what was expected, what happened, and the report file.

**C. You cannot tell.** The data does not settle it, or it is about intent (who should have access, whether a failure should block a job).
→ Stop and ask the person. Show them the scenario and what happened.

**D. The run itself broke**, before any test ran. The message says which:
- every way: the browser did not start (run `check`: it says why, e.g. Linux libraries missing or no browser downloaded without internet; README.md, "The browser");
- with Docker: Docker is not running, a port is in use, the dashboard did not start;
- without Docker: no way to restart the dashboard is set, `The harness will not wipe`, ssh could not log in, a stop or start command failed, the dashboard did not stop or did not come back up (what the commands printed is in `target/restart-dashboard.log` and `target/restart-agent.log`), or `scheduler agents not registered with the dashboard`. `README.md`, "When a run without Docker fails before the tests", says what each means.

→ Do not touch the expectations. Tell the person what the message says.

A test that fails for reason B is the harness doing its job.

## 5. Report

Say which way the tests ran (the environment), what you ran, how many tests passed, failed and were skipped, and for each failure which of A, B, C or D it was and what you did.
