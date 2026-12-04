---
name: write-job-plan-runs
description: Write run scenarios for a job plan under data/jobplans, from the plan's jobs and what each waits for. Use when a job plan was added or changed, or when `describe` says a plan has no run scenario.
---

# Write run scenarios for a job plan

**Use this when** a job plan was added or changed under `data/jobplans/`, or `describe` says a plan has no run scenario.

**You write** one file per plan: `expectations/scheduler/plan-runs/<plan name in lower case>.yaml`. You change nothing else.

**Format reference:** `skills/reference/plan-runs.md`. Read all of it before step 3. It is short.

## What a scenario is for

A scenario runs one instance of the plan and states what must happen. With Docker, no command is really run: the harness stands in for the agents, and every job succeeds unless your scenario says otherwise. So you are checking the plan's **logic**: the order, what waits for what, what a failure blocks, how it recovers.

## Without Docker: the plan runs on a real agent

Find out which way the project runs (`skills/check-and-run/SKILL.md`, step 0). Without Docker (`remote-solr`, `remote-mongo`) the plan is uploaded as it is, to an installed dashboard, and its jobs run on the real agents the plan names: **the commands really run**, on the dashboard's host. The same scenario file serves both ways, but on a real agent:

| In a scenario | On a real agent |
|---|---|
| `outcomes`, an `outcome` step or a `complete` step | the whole scenario is **skipped**: the commands decide how jobs end |
| `fire: job` | the job is submitted by hand (an agent fires a scheduled job only when its time comes) |
| `jobs`, `instance`, `otherJobs`, `notRun` | checked, from the jobs' statuses |
| `before`, `sent` | **not checked**: the harness cannot read what a real agent was sent |

So write the scenarios exactly as the steps below say, whichever way the project runs. On a real agent the happy path and the parameters scenario run, without their `before` and `sent` checks; the failure, AND and OR scenarios set `outcomes`, so they run with Docker only. Then, without Docker:

- **Tell the person** which scenarios will be skipped on their agent, and that a happy path now also checks the scripts: a script that fails on the agent fails the scenario.
- The plan's agent names are kept. Each agent the plan names must be registered with the dashboard: `validate` lists them (`agents        the job plans run on [...]`). **Ask the person** whether those agents exist on their test dashboard. Do not rename the agents in the plan.
- The scripts the plan's commands call must exist on the agent's host. You cannot check that: say so in your report.

## Steps

### 1. Read the plan

```bash
mvn -q exec:java -Dexec.args="describe plan <NAME>"
```

Read these parts of the output:

| Part | What it tells you |
|---|---|
| `jobs` | every job: `name`, `type`, and `waitsFor` |
| `waitsFor` | `nothing`: the job starts a chain. `a`: it runs after `a`. `AND(a, b)`: after both. `OR(a, b)`: after either |
| `startARunWith` | the first step(s) of every scenario, ready to copy |
| `endsByItself` | `true`: a finished instance is `ENDED`. `false`: it stays `COMPLETE` |
| `parameters` | the plan's parameters and their default values |
| `writeWithTheChildPlan` | names used in several child plans: write them `CHILD-PLAN/name` |
| `otherLinks` | how child plans are joined. You do not name these in scenarios |

Only jobs of `type: command` can be given an outcome or named in `before` and `sent`.

### 2. List the scenarios, then check the list with the person

Write the list down before writing YAML. Derive it from `waitsFor`.

**Always write these.** The plan itself says what must happen, so nobody needs to be asked:

| For | Write a scenario |
|---|---|
| the plan | **Happy path.** Everything runs, in order (step 3) |
| each job that waits for `AND(a, b)` | **AND**: with `b` still running, the job has not run; when `b` completes, it runs (step 5) |
| each job that waits for `OR(a, b)` | **OR**: with one input still running, the job runs as soon as the other completes (step 5) |

**Write these after asking.** They depend on what the person wants checked:

| For | Write a scenario |
|---|---|
| a command job that other jobs wait for | **Its failure**: what must not run, and that the plan carries on after `reset` and `submit` (step 4) |
| a plan with `parameters` | **Parameters**: the value reaches the job that uses it (step 6) |

**Ask the person**, and show them the list:
- "The plan has N jobs that others wait for. Which failures matter to you?" If there are more than 5, do not write a failure scenario for every one without their answer.
- "Which job uses each parameter, and what value should reach it?" The plan does not say which job uses a parameter.
- "Is there behaviour you rely on that these scenarios do not cover?" For example a job an operator normally holds or skips.

**If you cannot ask:** write the happy path, every AND and OR scenario, and **one** failure scenario, for the first command job that others wait for. Write no parameters scenario. Say in your report which failure scenarios you did not write.

### 3. Write the happy path

```yaml
# Runs of the job plan data/jobplans/DAILY-ORDERS/. With Docker no command is really run: see skills/reference/plan-runs.md.
scenarios:
  - name: the day's orders are loaded, then published
    input:
      plan: DAILY-ORDERS
      steps:
        - fire: startOfDay            # every entry of startARunWith, in that order
    expect:
      instance: ENDED                 # ENDED when endsByItself is true, COMPLETE when it is false
      otherJobs: COMPLETE
      before: [[loadOrders, publishOrders]]
```

How to write `before`: a pair `[x, y]` says the agent was sent `x` before `y`.
- A command job `y` that waits for one command job `x`: add `[x, y]`.
- A command job `y` that waits for `AND(a, b)`: add `[a, y]` and `[b, y]`, for the inputs that are command jobs.
- A job that waits for `OR(a, b)`: add **nothing**. It runs after whichever comes first, so neither order is certain.
- Leave out any pair that involves a scheduled, file or global event job: those are not sent to the agent.

Name the scenario for what it means to the business, not "happy path".

Run:

```bash
mvn -q exec:java -Dexec.args="validate"
```

It must end with `nothing wrong found`.

### 4. Write a failure scenario

For the failing job `J`:

1. `outcomes: { J: { fail: 1 } }`.
2. Steps: the `startARunWith` steps, then an `expect` step with `jobs: { J: ERROR }` and `notRun`.
3. `notRun` lists the jobs that cannot run now. Work it out from `waitsFor`:
   - a job that waits for `J`, or for `AND(...)` containing `J`: it cannot run. List it.
   - a job that waits for `OR(J, x)`: it still runs when `x` completes. Do **not** list it.
   - a job that waits for a job you have listed, in the same way: list it too.
4. Recovery: `- reset: J`, `- outcome: { J: succeed }`, `- submit: J`.
5. Final `expect`: `instance` as in the happy path, and `jobs` with `J: COMPLETE` and one of the jobs that was blocked `: COMPLETE`.

```yaml
  - name: nothing is published when the load fails, until it is run again
    input:
      plan: DAILY-ORDERS
      outcomes:
        loadOrders: { fail: 1 }
      steps:
        - fire: startOfDay
        - expect: { jobs: { loadOrders: ERROR }, notRun: [publishOrders] }
        - reset: loadOrders
        - outcome: { loadOrders: succeed }
        - submit: loadOrders
    expect:
      instance: ENDED
      jobs: { loadOrders: COMPLETE, publishOrders: COMPLETE }
```

Run `validate`.

### 5. Write AND and OR scenarios

For a job `d` that waits for `AND(a, b)`:

```yaml
  - name: d waits for both a and b
    input:
      plan: <NAME>
      outcomes:
        b: running                    # b starts and does not finish yet
      steps:
        - <the startARunWith steps>
        - expect: { jobs: { a: COMPLETE, b: RUNNING }, notRun: [d] }
        - complete: b
    expect:
      jobs: { d: COMPLETE }
      before: [[a, d], [b, d]]
```

For a job `e` that waits for `OR(b, c)`:

```yaml
  - name: e runs as soon as c completes, without waiting for b
    input:
      plan: <NAME>
      outcomes:
        b: running
      steps:
        - <the startARunWith steps>
        - expect: { jobs: { c: COMPLETE, e: COMPLETE, b: RUNNING } }
        - complete: b
    expect:
      jobs: { e: COMPLETE }
```

Which input to keep `running`:
- It must be a **command** job: `outcomes` can be given to command jobs only. If neither input is a command job, leave the scenario out and say so.
- When either would do, choose the one that fewest other jobs wait for. The scenario then shows one thing only.
- In the `expect` step, name the input you kept running as `RUNNING` and the other as `COMPLETE`.

Run `validate`.

### 6. Write a parameters scenario

Only when the plan has `parameters` and you know which command job uses one (ask the person).

```yaml
  - name: the business date reaches the publish job
    input:
      plan: <NAME>
      steps:
        - <the startARunWith steps>
    expect:
      instance: ENDED
      sent: { publishOrders: { parameters: { BUSINESS_DATE: "2026-01-02" } } }   # the default value from describe plan
```

To check a value other than the default, add `parameters: { BUSINESS_DATE: "2026-02-03" }` under `input` and expect that value.

Run `validate`.

### 7. Finish

```bash
mvn -q exec:java -Dexec.args="describe"
```

The plan must no longer be in `gaps`. Tell the person: the scenarios you wrote, each in one line; what you left out and why; without Docker, which of them are skipped on a real agent and which agents the plan needs. To run them, follow `skills/check-and-run/SKILL.md`.

## Common mistakes

- **A job name that is not in `describe plan`.** `validate` reports it and lists the plan's jobs.
- **A scheduled or file job in `before`, `sent` or `outcomes`.** Command jobs only.
- **`reset` without `submit`.** A reset job waits; it does not run again by itself.
- **`complete` for a job whose outcome is not `running`.** It has already finished.
- **`instance: ENDED` for a plan with `endsByItself: false`.** Such a plan stays `COMPLETE`.
- **Listing under `notRun` a job that waits for `OR(...)`.** It runs when the other input completes.
- **Writing scenarios for a real agent only.** Write them all as above: the ones a real agent cannot run are skipped there, and still check the plan with Docker.
- **One long scenario that checks everything.** Write one scenario per behaviour: a failure then says exactly what broke.
