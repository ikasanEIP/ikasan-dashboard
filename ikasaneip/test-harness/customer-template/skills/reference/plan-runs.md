# Reference: job plan run scenarios

A file under `expectations/scheduler/plan-runs/` holds scenarios. Each scenario is **one run of one instance** of a job plan: what starts it, how chosen jobs end, what an operator does on the way, and what must have happened.

With Docker, no command of the plan is really run. The harness stands in for the plan's agents. Every job succeeds unless the scenario gives it another outcome. So a scenario checks the **plan** (what waits for what, what runs after a failure), not the scripts.

Without Docker (`remote-solr`, `remote-mongo`), the plan runs on the real agents it names, and the commands really run. Then a scenario that sets how jobs end (`outcomes`, `outcome`, `complete`) is skipped, `fire` submits the job by hand, and `before` and `sent` are not checked. Everything else is checked as below.

```yaml
scenarios:
  - name: nothing is published when the load fails, until it is run again
    input:
      plan: DAILY-ORDERS
      outcomes:
        loadOrders: { fail: 2 }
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

## `input`

| Key | Meaning |
|---|---|
| `plan` | the plan's name, as `describe` lists it. Required |
| `parameters` | values the instance is created with, e.g. `{ BUSINESS_DATE: "2026-01-02" }`. Only for parameters the plan has |
| `outcomes` | how a command job ends: `succeed`, `running` (it stays running until a `complete` step) or `{ fail: <return code> }`. A job not listed succeeds |
| `steps` | what happens, in order. A list; each entry is one step |

## Steps

| Step | Does |
|---|---|
| `- fire: job` | the agent fires a **scheduled** or **file** job, as when its time or file comes. This is how most runs start |
| `- globalEvent: name` | raises a global event. This starts a plan that waits for one |
| `- submit: job` | an operator submits the job by hand. Use it to run a **command** job again after `reset` |
| `- hold: job`, `- release: job` | an operator holds a job, so it does not run when its turn comes, or releases it |
| `- skip: job` | the job is passed over; what waits for it carries on |
| `- disable: job`, `- reinstate: job` | the job is disabled, or enabled again |
| `- reset: job` | a failed job goes back to `WAITING`. It does **not** run again by itself: follow with `submit` |
| `- holdAll: CHILD-PLAN`, `- releaseAll: CHILD-PLAN` | every job of that child plan (`true` for every child plan) |
| `- outcome: { job: succeed }` | changes how a job ends from now on (same values as `outcomes`) |
| `- complete: job` | ends a job whose outcome is `running`. Written `{ job: x, fail: 2 }` it ends it as a failure |
| `- expect: { ... }` | waits until this is so (up to a minute), then goes on. Keys: `instance`, `jobs`, `notRun` |

`describe plan <NAME>` prints the steps a run starts with, under `startARunWith`.

## `expect` (at the end of the scenario)

| Key | Meaning |
|---|---|
| `instance` | the instance's status: `ENDED` (it has finished and left), `COMPLETE`, `RUNNING`, `WAITING`, `ERROR` |
| `jobs` | the status of named jobs: `{ publishOrders: COMPLETE }` |
| `otherJobs` | the status of every job **not** named in `jobs`. `otherJobs: COMPLETE` is the usual check of a happy path |
| `before` | pairs or chains of **command** jobs in the order they were sent to the agent: `[[loadOrders, publishOrders]]` |
| `notRun` | jobs that must not have run |
| `sent` | what the agent received with a **command** job: `{ publishOrders: { parameters: { BUSINESS_DATE: "2026-01-02" } } }` |

## Job statuses

`WAITING`, `RUNNING`, `COMPLETE`, `ERROR`, `ON_HOLD`, `SKIPPED` (a skipped job the run has not reached yet), `SKIPPED_COMPLETE` (a skipped job the run has passed), `DISABLED`, `LOCK_QUEUED` (waiting for a job lock).

## Naming a job

By its name: `loadOrders`. When `describe plan` lists the name under `writeWithTheChildPlan`, several child plans use it: write `CHILD-PLAN/name`.

## Facts to rely on

- **`instance` at the end.** If `describe plan` says `endsByItself: true`, an instance whose jobs have all completed is `ENDED`. If it says `false`, it stays `COMPLETE`.
- **Only command jobs are sent to the agent.** `before`, `sent` and `outcomes` may name command jobs only. `validate` reports any other.
- **A skipped job is not run**, but the jobs that wait for it do run.
- **Each scenario gets a new instance.** Nothing carries over from one scenario to the next.
- **Do not write sleeps or waits.** A `- expect:` step waits by itself.
