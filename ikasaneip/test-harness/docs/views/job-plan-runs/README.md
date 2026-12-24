![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan runs

| | |
|---|---|
| **Route** | none |
| **What it is** | Runs of job plan instances, written as YAML scenarios in `expectations/scheduler/plan-runs/` and carried out by one test class. |
| **How a user gets here** | Not a view. A run uploads its plan and creates its instance on the Job Plans tab of the [Scheduler view](../scheduler/README.md), and follows the instance on the [instance view](../contextInstance/README.md), as an operator would. |

This area is how a project tests its own job plans without writing Java: it brings the plans (`data/jobplans`) and says in YAML what must happen when they run. The format is described in [Your own job plans](../../../README.md#your-own-job-plans).

A run scenario is one run of one instance of a plan. Its `input` names the plan, may give the instance its own parameter values, may say how chosen jobs end (a job not named succeeds), and lists the steps on the way: jobs fired or submitted, operator actions such as hold, skip and reset, global events, and checks part way through. Its `expect` says what must be so at the end: the status of the instance and of its jobs, the order in which jobs were sent to the agent, the jobs that must not have run, and what the agent received with a job.

## Tests

2 test methods, 12 scenarios.

### `scheduler/JobPlanRunIT`

Uploads job plans and runs the scenarios. Nothing in the class names a plan or a job: the plans come from `data/jobplans` and the runs from the scenario files, so the class works on any project's plans.

#### `jobPlanUploadsAndIsProvisioned` (data-driven)

Runs once for each plan of `data/jobplans`, when `scheduler.checkEveryPlan` is true. It uploads the plan through the Upload Job Plan dialog unless the dashboard already holds it. The REST API must then know the plan and the Job Plans grid must list it. When the test did the upload and the fake agent runs, the provisioning calls the dashboard made to the agent must name every job of the plan, global event jobs aside.

- **Tags:** `scheduler`, `mutating`, `portable`
- **Job plan:** every folder or zip of `data/jobplans`. This repository sets `scheduler.checkEveryPlan: false` (`config/harness.yaml`), so here the test runs for no plan: the fixtures are uploaded by the tests that use them.
- **Agent:** the check of what was provisioned is made only with the fake scheduler agent

#### `planRun` (data-driven)

Checks the scenario against the plan's bundle first: an unknown job, step or key fails the test before anything runs. It then uploads the plan if it is missing, creates an instance from the Job Plans grid (through the parameters dialog when the scenario gives parameter values) and waits until the instance is `WAITING`. The steps are taken in order. The fake agent fires a job and ends jobs as the scenario says. With the real agent, a `fire` or `submit` step submits the job by hand. By default (`scheduler.submitVia: rest`) the harness calls the agent's REST endpoints as the dashboard's Submit Job does, for the job in its own child plan; with `ui` it clicks Submit Job as below. With the fake agent, a job is submitted by hand on the instance's page, from the row of the job in its own child plan (a job shared by several child plans has a row in each, all with the same name), and the submit is judged by the job's status leaving the one it had (the notification "Job submitted successfully!" is not needed); each click waits for open notifications to close first, and counts as sent only when the browser sent a click to the dashboard (or a dialog or notification opened); a click the browser did not send is clicked again only while the job's status is unchanged and nobody is shown under Manually Submitted By, and when a submit fails, every row of the job, with its child plan, status and action icons, is written into the failure and the build log; the other operator actions and global events are sent over REST. Each `expect`, and the new instance becoming `WAITING`, waits up to `run.planRunTimeoutSeconds` (default 180 s, not multiplied by `run.timeoutScale`). When the run is over, the test ends the instance if it is still live, so the next run of the plan starts from nothing. With a real agent it then waits until the instance has finished (`ENDED` or `COMPLETE`, or gone), up to `run.planRunTimeoutSeconds`, and `scheduler.settleSeconds` more (default 0), so that one scenario's backlog does not land on the next; an instance still going then is logged as a WARN, not failed.

- **Tags:** `scheduler`, `mutating`, `portable`
- **Expectations:** every file of `expectations/scheduler/plan-runs/`
- **Agent:** needs a scheduler agent, fake or real. With the real agent a `fire` step submits the job by hand (over the agent's REST endpoints, or with `scheduler.submitVia: ui` on the instance's page), the order of jobs and what the agent received are not checked, and the scenarios that decide how jobs end are skipped (here `a failed job is reset and resubmitted` and `AND waits for a running job while OR goes ahead`). With `run.reportSkipped: false` they, and scenarios with `skip:`, are left out of the run instead, each named in the log with why (`left out scenario ...`).
- **Scenarios:**
  - `chain.yaml`, on `E2E-CHAIN` (`trigger`, then `okA`, then `okB`):
    - `chain completes in order` (`smoke`): the instance ends with every job complete, and `okA` is sent to the agent before `okB`
    - `a held job waits until it is released`: `okA` is held, stays on hold after the trigger fires, and the instance ends once it is released
    - `a skipped job is not run and the chain continues`: `okA` is skipped and never sent to the agent, and `okB` completes
    - `a disabled job can be reinstated`: `okB` is disabled, then reinstated to `WAITING`, and the instance ends with every job complete
    - `every job held, then released`: every job is held, `okA` is not run after the trigger fires, and the instance ends once the jobs of `E2E-CHAIN-1` are released
  - `failure.yaml`, on `E2E-FAILURE` (`trigger`, then `failJob`, then `after`):
    - `a failed job is reset and resubmitted`: `failJob` fails with return code 3 and `after` is not run; `failJob` is reset, told to succeed and submitted by hand, and both jobs complete
  - `logic.yaml`, on `E2E-LOGIC` (`d` needs `a` and `b`; `e` needs `b` or `c`):
    - `AND waits for a running job while OR goes ahead`: while `b` runs, `e` completes and `d` is not run; `d` completes once `b` is completed
  - `other.yaml`:
    - `a global event starts the plan`: on `E2E-GLOBAL`, raising the global event `e2e-go` completes `afterGlobal`
    - `the plan's parameter reaches the job`: on `E2E-PARAMS`, the agent is sent `paramJob` with `GREETING` as `hello`
    - `an instance's own parameter value reaches the job`: on `E2E-PARAMS`, an instance created with `GREETING` as `bonjour` sends that value with `paramJob`
    - `nested plans run in order`: on `E2E-NESTED`, `step1Job` is sent to the agent before `step2Job` of the child plan `E2E-NESTED-STEP-2`
    - `jobs of two agents run in one plan`: on `E2E-AGENTS`, where `okB` is on a second agent, the instance ends with every job complete and `okA` is sent before `okB`

## Also exercised by

Nothing else.

## Not covered

- The upload and provisioning check of every plan (`jobPlanUploadsAndIsProvisioned`) does not run in this repository, where `scheduler.checkEveryPlan` is false.
- The commands of the jobs. With the fake agent no command is run: a job ends as the scenario says, so a run tests the plan and not its scripts.
- With the real agent: the order in which jobs are sent, what the agent receives with a job, and every scenario that decides how jobs end.
