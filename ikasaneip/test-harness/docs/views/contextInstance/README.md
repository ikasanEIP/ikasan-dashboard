![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan instance

| | |
|---|---|
| **Route** | `/contextInstance/<instance id>_scheduledContextInstance` |
| **Dashboard class** | `ui/scheduler/view/ContextInstanceView.java` (its content is `ui/scheduler/component/ContextInstanceWidget.java`) |
| **How a user gets here** | It is not in the side menu. On the Scheduler view's Job Plans tab, the "Create a new instance of the job plan." icon of a plan opens the new instance in a new browser tab. An existing instance is opened from the management view's Job Plan Instances tab ("Open in New Window"), from its id on the monitoring view, or from the job search of the Scheduler view. Reset Job Plan opens the replacement instance the same way. |

The view shows one instance of a job plan: its details and status in a header, and the tabs Job Plan Tree, Job Plan Visualisation, DAG View, Job Plan Raw JSON, Job Instances, Audit and Dead Letter Queue. An operator acts on single jobs from the Job Instances grid (hold, release, skip, disable, submit, reset, acknowledge an error, view the log and the history), and on the whole instance from the header's buttons and its Actions popup (hold or release all jobs, disable or enable the scheduled jobs, ignore the plan's duration, end, change the parameters, reset). A user without scheduler access is sent to their landing page.

## Tests

43 test methods.

- [`scheduler/JobPlanInstanceRunIT`](#schedulerjobplaninstancerunit)
- [`scheduler/JobInstanceActionsIT`](#schedulerjobinstanceactionsit)
- [`scheduler/ContextInstanceTabsIT`](#schedulercontextinstancetabsit)
- [`scheduler/JobHistoryIT`](#schedulerjobhistoryit)
- [`scheduler/JobPlanResetIT`](#schedulerjobplanresetit)
- [`scheduler/JobTypesIT`](#schedulerjobtypesit)
- [`scheduler/AgentSynchronisationIT`](#scheduleragentsynchronisationit)
- [`scheduler/RealAgentIT`](#schedulerrealagentit)
- [`scheduler/JobPlanParametersIT`](#schedulerjobplanparametersit)

Unless its description says otherwise, a test starts by creating an instance of its job plan from the Job Plans grid of the Scheduler view (the fixture is uploaded first when the plan is missing). The instance opens in a new browser tab, and the test waits until it is `WAITING` (`Instances.start`). With the fake agent, a test "fires" the plan's scheduled job `trigger` itself, as an agent would, and reads the jobs the dashboard sent to the agent from the fake agent. Statuses "over REST" are those of the context machine, read through `SchedulerApi`. The agents, the job plan fixtures and the way an instance is run are explained in [Scheduler](../../../README.md#scheduler).

### `scheduler/JobPlanInstanceRunIT`

Runs of an instance from start to finish: the dashboard sends each command job to the agent once the jobs before it are done, and the agent reports back.

#### `chainRunsToCompletion`

The Job Instances grid of the new instance must hold exactly the scenario's rows: `trigger`, `okA` and `okB`, all `WAITING` with no start or end time. The test fires `trigger`, and the instance must end with `okA` then `okB` sent to the agent, in that order. Every row must then be `COMPLETE` with a start time, an end time and `ContextMachine` under Modified By.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Expectations:** `expectations/scheduler/instance-run.yaml`, scenario `chain runs to completion`
- **Job plan:** `E2E-CHAIN` (`trigger`, then `okA`, then `okB`; the instance ends when all are complete)
- **Agent:** needs the fake scheduler agent

#### `andOrDependencies`

The fake agent is told to keep `b` running. After `trigger` fires, `e` and `a` must complete while `b` is still `RUNNING`, and `d` must not be sent to the agent. Once the test completes `b`, `d` must complete: the agent must have been sent exactly `a`, `b`, `c`, `d` and `e`, with `d` after both `a` and `b`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-LOGIC` (`trigger` starts `a`, `b` and `c`; `d` needs `a` AND `b`; `e` needs `b` OR `c`)
- **Agent:** needs the fake scheduler agent

#### `planParametersAreSentWithTheJob`

Fires `trigger` and waits for the request the dashboard sends the agent to run `paramJob`. The request must contain `GREETING` and `hello`, and the instance must end.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-PARAMS` (`paramJob` runs `echo $GREETING`; the plan has the parameter `GREETING=hello`)
- **Agent:** needs the fake scheduler agent

#### `nestedChildPlansRunInOrder`

Fires `trigger` in the first child plan, `E2E-NESTED-STEP-1`. The instance must end, with `step1Job` then `step2Job` sent to the agent, in that order.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-NESTED` (two child plans joined by a terminal and a start job)
- **Agent:** needs the fake scheduler agent

#### `globalEventStartsEveryWaitingInstance`

Creates two instances of the plan, then raises the global event `e2e-go` over REST. In each instance `afterGlobal` must complete, and it must be the only job sent to the agent for that instance.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-GLOBAL` (the global event `e2e-go` starts `afterGlobal`)
- **Agent:** needs the fake scheduler agent

### `scheduler/JobInstanceActionsIT`

Operator actions on a live instance: the action icons of a job's row in the Job Instances grid, and the buttons of the instance's Actions popup. Each test runs its own instance. Statuses are checked over REST and in the grid, which shows them with spaces (`ON HOLD`) where REST has underscores (`ON_HOLD`).

#### `heldJobWaitsUntilReleased`

Clicks Hold Job on `okA`, which must be `ON_HOLD` over REST and `ON HOLD` in the grid. After `trigger` fires and completes, `okA` must still be on hold and must not have been sent to the agent. Clicking Release Job must let the instance end, with `okA` then `okB` sent to the agent.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `skippedJobIsNotRunAndTheChainContinues`

Clicks Skip Job on `okA`, which must become `SKIPPED`, then fires `trigger`. The instance must end. The agent must have been sent `okA` flagged as skipped, then `okB`, and the grid must still show `okA` as `SKIPPED`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `disabledJobCanBeReinstated`

Clicks Disable Job on `okB`. The job must be `DISABLED` over REST and in the grid, and its row must offer Reinstate Disabled Job. Clicking that must put the job back to `WAITING`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`

#### `failedJobIsAcknowledgedAndReset`

After `trigger` fires, `failJob` must be in `ERROR`, `after` must not be sent to the agent, and the row of `failJob` must offer Acknowledge Error and Reset Job. The test acknowledges the error in its dialog (ticket id and reason), after which Acknowledge Error must no longer be offered. Reset Job must put the job back to `WAITING` without running it. The fake agent is then told to let `failJob` succeed and the test submits it by hand: `after` must complete, the agent must have been sent `failJob`, `failJob`, `after`, and the instance must be `COMPLETE`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FAILURE` (`trigger`, then `failJob`, which exits with code 3, then `after`)
- **Agent:** needs the fake scheduler agent

#### `commandJobCanBeSubmittedByHand`

Submits the waiting job `okB` from its row: Submit Job, then Submit Job in the Command Execution Job Submission dialog. The job must be sent to the agent and complete. The grid must show it as `COMPLETE` with `admin` under Manually Submitted By, and `okB` must be the only job sent to the agent.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `scheduledJobSubmitAsksTheAgentToFireIt`

Clicks Submit Job on the scheduled job `trigger` and confirms. The notification "Job submitted successfully!" must be shown, and the agent must be asked to fire `trigger` now for this instance.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `jobsSubmittedOverTheAgentsRestRun`

Checks the harness's own submit over the agent's REST endpoints (`SchedulerApi.submitJob`), which job plan runs on a real agent use, against the fake agent. Submitting the command job `okB` sends the agent an initiation event, built from the live instance the dashboard returns, with this plan and instance. Only `okB` may be sent to the agent, and it must reach `COMPLETE`. Submitting the scheduled job `trigger` must ask the agent to fire it now for this instance. This is not the dashboard's Submit Job, so nobody is recorded under Manually Submitted By.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `submitWhileANotificationIsOpenIsNotLost`

Submits `trigger`, and while its notification "Job submitted successfully!" is still on screen (checked), submits `okB` from its row in `E2E-CHAIN-1` as a plan run does. The submit of `okB` must take a single click, and `okB` must be sent to the agent once, complete, and show `admin` under Manually Submitted By. On a real dashboard, clicks made while that notification was open were lost: the harness waits for open notifications to close before a job action, and counts a click as delivered only when the browser sent a click to the dashboard (or a dialog, confirmation or notification opened).

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `runningJobIsShownUntilItCompletes`

The fake agent is told to keep `slowJob` running. After `trigger` fires, the grid must show `slowJob` as `RUNNING` with a Start Time and `N/A` as its End Time, and the fake agent must list the job as running. Once the test completes the job, `next` must complete.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-SLOW` (`trigger`, then `slowJob`, then `next`)
- **Agent:** needs the fake scheduler agent

#### `holdAllAndReleaseAllCommandJobs`

Clicks Hold All Jobs in the Actions popup. The command jobs `a` to `e` must all be `ON_HOLD`, while the scheduled job `trigger` stays `WAITING`. Release All Held Jobs must put them back to `WAITING`, and after `trigger` fires the instance must reach `COMPLETE`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-LOGIC`
- **Agent:** needs the fake scheduler agent

#### `scheduledJobsOfAnInstanceCanBeDisabledAndEnabled`

Clicks Disable Scheduled Jobs in the Actions popup: the notification "All scheduled jobs have been successfully disabled." must be shown and `trigger` must be `DISABLED`. Enable Scheduled Jobs must then show "All scheduled jobs have been successfully enabled." and put `trigger` back to `WAITING`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`

#### `instanceCanBeEndedByHand`

Clicks Ignore Job Plan Duration in the Actions popup, which must answer "The job plan duration has been successfully ignored". The test then clicks Manually End Job Plan: "This job plan instance has ended successfully" must be shown and the instance must be `ENDED`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`

### `scheduler/ContextInstanceTabsIT`

The tabs of an instance other than Job Instances, and the management view's Job Plan Instances tab. Most tests look at an instance of `E2E-FAILURE` after its `trigger` has completed and its `failJob` has failed: it stays live, with jobs in three states.

#### `instanceOffersItsTabs`

Reads the labels of the instance's tabs. They must be exactly, in this order: Job Plan Tree, Job Plan Visualisation, DAG View, Job Plan Raw JSON, Job Instances, Audit, Dead Letter Queue.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `instance tabs`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `treeShowsEachJobUnderItsChildPlanWithItsStatus`

Opens the Job Plan Tree tab, refreshes it and opens every collapsed row. The tree must have the scenario's columns and a row for the child plan `E2E-FAILURE-1`. The rows of the jobs must show `trigger` as `COMPLETE`, `failJob` as `ERROR` and `after` as `WAITING`.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `tree`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `treeHoldsAndReleasesTheJobsOfNestedChildPlans`

Opens the Job Plan Tree tab of an `E2E-DEEP` instance and clicks "Hold all nested command execution jobs" in the row of the child plan `E2E-DEEP-1`, which has no jobs of its own, then confirms. "All jobs have successfully placed on hold." must be shown, `okA` in the nested child plan `E2E-DEEP-1-1` must be `ON_HOLD` over REST, and the scheduled job `trigger` must stay `WAITING`. "Release all nested command execution jobs" in the same row must then ask for confirmation with "This will release all held jobs in the job plan and all nested child job plans."; once confirmed, "All held jobs have been successfully released." must be shown and `okA` must be `WAITING` again.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `tree hold and release all nested jobs`
- **Job plan:** `E2E-DEEP` (child `E2E-DEEP-1`, with no jobs, holding child `E2E-DEEP-1-1`: `trigger`, then `okA`)

#### `treeReleaseAllWithNothingHeldSaysThereIsNothingToRelease`

On a new `E2E-DEEP` instance, with no job held, clicks "Release all nested command execution jobs" in the tree row of the child plan `E2E-DEEP-1`. "There are no jobs to release!" must be shown, no confirmation may be asked, and `okA` must still be `WAITING` over REST.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `tree release all with nothing held`
- **Job plan:** `E2E-DEEP`

#### `visualisationDagAndRawJsonShowTheInstance`

Opens three tabs in turn. The Job Plan Visualisation canvas must draw the plan and its child plan, each with a status figure. The DAG View must have a node for the child plan `E2E-FAILURE-1` under `E2E-FAILURE`, coloured red (`#ef5350`) for its job in error; the view is opened again until the colour has caught up. The Job Plan Raw JSON must contain the instance's id and the names of its three jobs.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `visualisation and dag`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `auditRecordsEachEventAndTheJobsItRaised`

Opens the Audit tab, which must have the scenario's columns, and refreshes it until it lists both source events. The row of `trigger` must name `failJob` under Job Raise Event/s, and the row of `failJob` must name no job. Both rows must have a Created Date/Time.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `audit`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `deadLetterQueueIsManagedOnlyWhileTheInstanceIsLive`

Opens the Dead Letter Queue tab of the live `E2E-FAILURE` instance: it must show the grid `instanceDlqGrid` with the columns Message Id, Message Payload and Timestamp, and no rows. The test then runs an `E2E-CHAIN` instance to its end and opens it by its link. Its Dead Letter Queue tab must show, in place of the grid, "No Dead Letter Queue management available for context instances that have ended."

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `dead letter queue`
- **Job plan:** `E2E-FAILURE` (the live instance) and `E2E-CHAIN` (the ended one)
- **Agent:** needs the fake scheduler agent

#### `managementViewListsThePlansInstances`

Runs an instance of `E2E-CHAIN` to its end. The test then opens the management view of the plan, `/contextTemplateManagement/E2E-CHAIN` (see [`contextTemplateManagement`](../contextTemplateManagement/README.md)), and its Job Plan Instances tab. The grid there must list the instance with the status `ENDED`. Apart from creating the instance, this test does not use the instance view.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/instance-tabs.yaml`, scenario `job plan instances tab`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

### `scheduler/JobHistoryIT`

What the dashboard has recorded about an instance and its jobs: the system events (operator actions), a job's execution history, and the job search of the Scheduler view. History is found by a search that can trail the write by a moment, so the tests close and open a dialog again until it has caught up.

#### `newInstanceListsOnlyItsCreationAndAnUntouchedJobHasNoSystemEvents`

Opens the System Events dialog of a new instance from the button in its header. There must be at least one event, and every event listed must be the instance's creation ("Manually Created"). The System Events button in the row of `okB`, a job nobody has acted on, must answer with "No System Events".

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`

#### `operatorActionsAreListedForTheInstanceAndTheJob`

Holds and then releases `okA` from the grid. The System Events dialog of the instance must list at least two events that name `okA`. The System Events dialog of the job itself must also list at least two events, naming `okA` and never `okB`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`

#### `jobExecutionHistoryListsEachRunWithItsStatus`

On an `E2E-FAILURE` instance whose `failJob` has failed, clicks "View job execution history" in the row of `failJob`. The dialog's grid must have the columns Fire Time, Completion Time and Status. It must list exactly one run, with the status `ERROR`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `jobSearchFindsJobsByNameAcrossPlans`

This test is on the Scheduler view (`/scheduler`, see [`scheduler`](../scheduler/README.md)); it creates no instance. Searching with an empty field must mark the field as invalid. Searching for `failJob` must open a grid with the columns Job Name, Job Type and Job Plan and a row for `failJob` of `E2E-FAILURE`. Searching for a name no job has must show "No jobs found!".

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-FAILURE` (uploaded when missing)

### `scheduler/JobPlanResetIT`

Reset Job Plan in the Actions popup: the instance ends and a new one replaces it, opened in a new browser tab. The dialog's three options are covered: hold every command job of the new instance, start it with the same parameters, or set its parameters first.

#### `resetEndsTheInstanceAndAFreshOneRunsAgain`

Lets `failJob` fail, then resets the instance with no option ticked. The replacement must have a different id, the first instance must be `ENDED`, and the replacement must be `WAITING` with `trigger`, `failJob` and `after` all `WAITING`. Firing `trigger` on the replacement must send `failJob` to the agent again and leave it in `ERROR`.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `resetCanHoldEveryCommandJob`

Resets a waiting instance with "Hold All Command Execution Jobs" ticked, then fires `trigger` on the replacement. `okA` must be `ON_HOLD` and must not be sent to the agent.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `resetKeepsTheInstanceParametersWhenAsked`

Creates an instance with its own value `GREETING=bonjour`, then resets it with "Initiate New Job Plan Instance with the Same Parameters" ticked. After `trigger` fires on the replacement, the request the agent receives for `paramJob` must contain `GREETING` and `bonjour`, and the replacement must end.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-PARAMEDIT` (a copy of `E2E-PARAMS`: `paramJob` runs `echo $GREETING`)
- **Agent:** needs the fake scheduler agent

#### `resetCanSetNewParameters`

Resets a waiting instance with "Update Parameters Prior to Initiating New Job Plan Instance" ticked, and sets `GREETING` to `ciao` in the parameters dialog that follows. After `trigger` fires on the replacement, the request the agent receives for `paramJob` must contain `GREETING` and `ciao`, and the replacement must end.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-PARAMEDIT`
- **Agent:** needs the fake scheduler agent

### `scheduler/JobTypesIT`

Job types other than command and scheduled jobs: a file watcher job, which the agent watches and fires, and a local event job. The fixture is uploaded afresh for these tests, after deleting an older copy of the plan.

#### `fileJobAndCommandJobSettingsAreProvisionedToTheAgent`

Deletes the plan if it exists and uploads it again from the Job Plans tab of the Scheduler view; it creates no instance. The job provisioning requests this upload makes to the fake agent (not those of earlier uploads in the run) must contain the file watcher `fileJob` with its directory `/tmp/harness/inbound` and its file name pattern, and the command job `waiter` with its days of the week (1 to 5) and its successful return codes (0 and 3). The local event job `fileSeen` must not be among them: it stays with the dashboard.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-JOBTYPES`
- **Agent:** needs the fake scheduler agent

#### `fileJobsLocalEventReleasesTheJobWaitingInASiblingChildPlan`

Fires `trigger` in the child plan `E2E-JOBTYPES-WAIT`: it must complete, and `waiter` must not be sent to the agent yet. The test then fires the file watcher `fileJob` in the child plan `E2E-JOBTYPES-FILE`. `afterFile` and `waiter` must both be sent to the agent, they must be the only jobs sent, and the instance must end.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-JOBTYPES` (child plan `FILE`: `fileJob`, then `afterFile`, and the local event `fileSeen`; child plan `WAIT`: `waiter` needs `trigger` and `fileSeen`)
- **Agent:** needs the fake scheduler agent

### `scheduler/AgentSynchronisationIT`

Sending the dashboard's state to the agent again: one instance from the instance view, and the jobs of every enabled plan from the agent's dialog on the Scheduler view. What arrives is read from the fake agent.

#### `instanceIsPublishedToItsAgent`

Clicks Synchronise Plan with Agent in the header of a waiting instance. The notification "Successfully synchronised the job plan instance with the agent." must be shown. The fake agent must then receive a request whose body holds the instance's id and the plan's name.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `synchroniseAllProvisionsTheJobsOfEnabledPlans`

This test is on the Scheduler view (`/scheduler`, see [`scheduler`](../scheduler/README.md)); it creates no instance. It double-clicks the agent to open its Scheduler Agent Management dialog, clicks Synchronise All Enabled Agent Jobs and confirms. The fake agent must then receive job provisioning requests (`PUT /rest/jobProvision`) that contain `okA`, `okB` and `failJob`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN` and `E2E-FAILURE` (uploaded when missing)
- **Agent:** needs the fake scheduler agent

### `scheduler/RealAgentIT`

Instances run by the real Ikasan scheduler agent in its container. The test submits the scheduled job `trigger` from the grid (Submit Job, answered by "Job submitted successfully!"), the agent fires it and runs the plan's real command lines, and the job logs hold their output. A log is opened with "View log file" in the job's row, which opens a log viewer dialog on the instance view.

#### `chainRunsOnTheAgentAndLogsItsOutput`

Submits `trigger` and waits for the instance to end. The grid must show `trigger`, `okA` and `okB` as `COMPLETE`, and the log of `okA` must contain `alpha`.

- **Tags:** `scheduler`, `real-agent`, `mutating`, `smoke`
- **Job plan:** `E2E-CHAIN` (`okA` runs `echo alpha`)
- **Agent:** runs only with the real scheduler agent

#### `failingCommandPutsTheJobInError`

Submits `trigger` and waits for `failJob` to be in `ERROR`. The grid must show the job after it, `after`, as `WAITING`, and the log of `failJob` must contain `boom`.

- **Tags:** `scheduler`, `real-agent`, `mutating`
- **Job plan:** `E2E-FAILURE` (`failJob` runs `echo boom; exit 3`)
- **Agent:** runs only with the real scheduler agent

#### `planParameterReachesTheCommand`

Submits `trigger` and waits for the instance to end. The log of `paramJob` must contain `hello`, the value of the plan's parameter.

- **Tags:** `scheduler`, `real-agent`, `mutating`
- **Job plan:** `E2E-PARAMS` (`paramJob` runs `echo $GREETING`; `GREETING=hello`)
- **Agent:** runs only with the real scheduler agent

#### `endingTheInstanceKillsARunningJob`

Submits `trigger` and waits for `slowJob` to be `RUNNING`. The test then clicks Ignore Job Plan Duration and Manually End Job Plan in the Actions popup: "This job plan instance has ended successfully" must be shown and the instance must be `ENDED`. The grid must show `slowJob` as `KILLED` and `next` as `WAITING`.

- **Tags:** `scheduler`, `real-agent`, `mutating`
- **Job plan:** `E2E-SLOW` (`slowJob` runs `sleep 300`)
- **Agent:** runs only with the real scheduler agent

### `scheduler/JobPlanParametersIT`

Only the two tests about the parameters of an instance are described here. The tests of this class about the parameters of the plan, on the management view, are in [`contextTemplateManagement`](../contextTemplateManagement/README.md). What the job received is read from the request the dashboard sends the fake agent to run `paramJob`.

#### `instanceParametersCanBeChangedBeforeTheJobRuns`

Opens Parameters in the Actions popup of a waiting instance, sets `GREETING` to `bonjour` and saves. The notification "The job plan instance parameters have been successfully updated." must be shown. After `trigger` fires, the request for `paramJob` must contain `GREETING` and `bonjour`, and the instance must end.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/parameters.yaml`, scenario `change an instance's parameters`
- **Job plan:** `E2E-PARAMEDIT` (`paramJob` runs `echo $GREETING`)
- **Agent:** needs the fake scheduler agent

#### `instanceCanBeCreatedWithItsOwnParameterValues`

Creates the instance from the Job Plans grid with "Update Parameters Prior to Initiating New Job Plan Instance" ticked, and sets `GREETING` to `hola` in the parameters dialog that follows. After `trigger` fires, the request for `paramJob` must contain `GREETING` and `hola`, and the instance must end.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/parameters.yaml`, scenario `create an instance with parameters`
- **Job plan:** `E2E-PARAMEDIT`
- **Agent:** needs the fake scheduler agent

## Also exercised by

- [`job-plan-runs`](../job-plan-runs/README.md): `JobPlanRunIT.planRun` creates the instance of each scenario from the Job Plans grid, submits jobs from the Job Instances grid (from the row of the job's own child plan, judged by the job's status, not by the notification), reads the job statuses from it, and ends an instance that is still live from the Actions popup.
- [`contextInstanceMonitoring`](../contextInstanceMonitoring/README.md): `ContextInstanceMonitoringIT` creates its instances from the Job Plans grid, so each opens here; its checks are on the monitoring view.
- [`contextInstanceMonitoring`](../contextInstanceMonitoring/README.md): `PreparedInstancesIT` opens a prepared instance here and skips, enables, disables and reinstates a job in its Job Instances grid; the instance must stay prepared.
- [`jobLockView`](../jobLockView/README.md): `JobLocksIT` creates two instances of `E2E-LOCKS` the same way; its checks are on the job locks view and over REST.
- [`contextTemplateManagement`](../contextTemplateManagement/README.md): `JobPlanParametersIT.planParametersAreValidatedSavedAndUsedByTheNextInstance` creates an instance to check that it uses the plan's saved parameters.
- [`access`](../access/README.md): `AccessSchedulerIT.schedulerPagesTurnAwayUsersWithoutSchedulerAccess` opens `contextInstance/no-such-instance` as a persona without scheduler access, and must land on the dashboard.

## Not covered

- The tree view's expand level and display names: no fixture sets them, and the tests open the tree's rows themselves.
- A reset that fails (`error.reset-context`).
- Resubmitting or deleting dead letters (the harness has no way to put a message on an instance's dead letter queue).
- The instance Statistics tab: the dashboard does not offer it (`ContextInstanceWidget` leaves it out), which `instanceOffersItsTabs` confirms.
- A file watcher job's replacement pairs and SpEL settings.
- Links that open the instance on a given tab for one job or one job status (`/contextInstance/job/<id>/<tab>/<job name>` and `/contextInstance/<id>/<tab>/<job status>`), as the monitoring view and the job search build them.
- Job row actions no test clicks: Enable Job, View error log file, Job statistics, Download Job, Open Visualisation, the scheduled process event and process execution details, and the job dialog opened by double-clicking a row.
- The Job Plan Tree tab's other actions on a child plan (skip, enable, disable or reinstate all its jobs), and its Collapse button.
- The Job Locks and Help buttons of the instance.
