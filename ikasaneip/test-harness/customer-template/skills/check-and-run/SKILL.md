---
name: check-and-run
description: Check expectation files, run the tests, and decide what a failure means. Use after writing or changing expectations, and whenever a test fails.
---

# Check, run, and read a failure

**Use this when** you have written or changed expectations, or a test has failed.

## 1. Check without running anything

```bash
mvn -q exec:java -Dexec.args="validate"
```

Seconds, no Docker. It reads the configuration, the dataset, the personas, every expectations file and every job plan, and checks each run scenario against its plan.

- `nothing wrong found`: go on.
- A line `dashboard jar not there yet` is not a problem. The jar is fetched when the tests are run.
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

## 2. Run the tests

**Ask the person first.** A run takes several minutes, needs Docker, and starts a datastore and a dashboard on this machine.

```bash
mvn verify                                  # everything that has expectations
mvn verify -Dit.test=SearchIT               # one test class
mvn verify -Dharness.env=compose-solr       # on Solr; the default is MongoDB
```

| To run only | Use `-Dit.test=` |
|---|---|
| `expectations/search/{wiretap,error,exclusion,replay,combined}.yaml` | `SearchIT` |
| `expectations/search/event-details.yaml` | `EventDetailsIT` |
| `expectations/search/event-life-id.yaml` | `EventLifeIdIT` |
| `expectations/scheduler/plan-runs/` | `JobPlanRunIT` |
| `expectations/access/views.yaml` | `AccessViewsIT` |
| `expectations/access/search.yaml` | `AccessSearchIT` |

The end of the output says `BUILD SUCCESS`, or lists the failures. Many tests are reported as skipped: they are tests this project has no expectations for. That is normal.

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

**D. The run itself broke**, before any test ran: Docker is not running, a port is in use, the dashboard did not start.
→ The message says which. Do not touch the expectations. Tell the person.

A test that fails for reason B is the harness doing its job.

## 5. Report

Say what you ran, how many tests passed, failed and were skipped, and for each failure which of A, B, C or D it was and what you did.
