![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Scheduler

| | |
|---|---|
| **Route** | `/scheduler` |
| **Dashboard class** | `ui/scheduler/view/SchedulerView.java` |
| **How a user gets here** | The Scheduler item of the side menu. The item is shown to users who hold a scheduler policy, when the dashboard runs as a scheduler instance (`is.ikasan.enterprise.scheduler.instance`, true unless set otherwise). |

The Scheduler view has two tabs. Scheduler Dashboard shows the registered scheduler agents, the agents' job states and the job plan instances. Job Plans lists the job plans: here a plan is uploaded, created, enabled, disabled, exported and deleted, and an instance of it is created. A job search field above the tabs finds jobs by name across the plans.

The fake scheduler agent and the job plan fixtures (`E2E-...`) are explained in [Scheduler](../../../README.md#scheduler).

## Tests

20 test methods.

### `scheduler/SchedulerNavigationIT`

The way into the view, its tabs, and the agents grid of the Scheduler Dashboard tab.

#### `schedulerMenuOpensTheSchedulerView`

Opens the dashboard and clicks the Scheduler item of the side menu. The browser must be on `/scheduler`, with the Scheduler Dashboard tab and the Job Plans tab shown.

- **Tags:** `scheduler`, `smoke`

#### `registeredAgentIsListed`

Opens the view and reads every row of the Scheduler Agents grid. The grid must hold exactly the rows of the scenario: the agents the job plans call `scheduler-agent` and `second-agent`, under the names they run as (`scheduler.agents`; by default those names), both with the fake agent's description.

- **Tags:** `scheduler`, `smoke`
- **Expectations:** `expectations/scheduler/navigation.yaml`, scenario `registered agent is listed`
- **Agent:** skipped unless the fake scheduler agent runs (only its description is known)

#### `agentManagementDialogShowsTheAgent`

Double-clicks the configured agent's row in the Scheduler Agents grid. The Scheduler Agent Management dialog must open, with the agent's name in its name field.

- **Tags:** `scheduler`

### `scheduler/JobPlanProvisioningIT`

Uploading job plans through the Upload Job Plan dialog of the Job Plans tab, and exporting them from the grid.

#### `uploadEveryFixture`

Uploads each plan the scenario names that the dashboard does not hold yet, answering the dialog's question about provisioning. After a refresh, the Job Plans grid must hold the scenario's row for each of these plans, every column checked. Rows of other plans are allowed.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `upload every fixture`
- **Job plan:** `E2E-CHAIN`, `E2E-FAILURE`, `E2E-LOGIC`, `E2E-SLOW`, `E2E-PARAMS`, `E2E-GLOBAL`, `E2E-NESTED`

#### `uploadedCommandJobsAreProvisionedToTheAgent`

Uploads `E2E-LOGIC`, whether or not the dashboard already holds it, and reads the job provisioning calls (`PUT /rest/jobProvision`) that this upload makes to the fake agent. They must name the plan's jobs `a`, `d` and `e`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-LOGIC` (jobs `a` to `e`, joined by AND and OR dependencies)
- **Agent:** skipped unless the fake scheduler agent runs (the test reads what the dashboard sent to it)

#### `uploadWithoutAFileIsRejected`

Opens the Upload Job Plan dialog and presses Save without choosing a file. The notification of the scenario ("No input file uploaded!") must be shown.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `upload without a file`

#### `uploadingAFileThatIsNotAJobPlanFails`

Uploads a `.zip` file that holds only a line of text. The dashboard must answer with the scenario's error notification, not with a success.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `upload a file that is not a job plan`

#### `anUploadsOutcomeIsShownWhenItCannotBePushed`

The same upload as `uploadingAFileThatIsNotAJobPlanFails`, with the page's push connection held back (`Vaadin.holdPushes`): it opens and gets a handshake, but never reaches the dashboard, which keeps its changes for the page until the page's next request. The error notification must still be shown, and no dialog may be left open. While a progress dialog is open, the page asks the dashboard for changes every second (`ProgressIndicatorDialog`), so the outcome arrives without a push. On GitHub Actions the push of the outcome was sometimes held back like this, and the dialog stayed open.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `upload a file that is not a job plan`

#### `exportedBundlesContainThePlanAndItsJobs`

Opens the plan's export dialog from its row and downloads the file behind each of its two links, Download Job Plan Bundle and Download Split Job Plan Bundle. Each download must be named `E2E-CHAIN.zip`, and must contain the plan's JSON and a file for every job of the fixture.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `export round trip`
- **Job plan:** `E2E-CHAIN`

### `scheduler/JobPlanLifecycleIT`

Creating a job plan with the New Job Plan dialog, and enabling, disabling and deleting plans from the Job Plans grid. Plans the tests create get a name that is unique to the run.

#### `newJobPlanFieldsAreValidated`

Opens the New Job Plan dialog and presses Save with every field empty. The dialog must show the scenario's error for the plan's name, time window, timezone and description.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `new job plan validation`

#### `newJobPlanIsCreatedDisabled`

Fills the New Job Plan dialog from the scenario and saves. The dashboard must confirm the plan was created and list it in the grid. Its row must show it as disabled: the Disabled button is coloured and cannot be pressed, and the Enabled button can.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `job plan lifecycle`

#### `newJobPlanCanBeDeleted`

Creates a plan with the New Job Plan dialog, then deletes it with its row's delete action and confirms. The dashboard must report the deletion, the plan must leave the grid, and the REST API must no longer know it.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `job plan lifecycle`

#### `newEmptyJobPlanCanBeEnabled`

Creates a plan with the New Job Plan dialog; such a plan has no jobs. The test presses the plan's Enabled button and confirms. Its row must show it as enabled.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `job plan lifecycle`

#### `jobPlanCanBeDisabledAndEnabled`

Uploads the plan if it is missing; its row must show it as enabled. The test disables it, and the row must show it as disabled. It enables it again, and the row must show it as enabled.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `job plan can be disabled and enabled`
- **Job plan:** `E2E-TOGGLE` (a copy of `E2E-CHAIN`, kept for this test)

#### `newJobPlanCannotReuseAnExistingName`

Fills the New Job Plan dialog with the name of a plan that exists and saves. The scenario's error must be shown as a notification and in the dialog, which stays open. The grid must still hold one plan of that name, with its original description.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `a new job plan cannot reuse an existing name`
- **Job plan:** `E2E-CHAIN`

#### `emptyDurationIsAValidationError`

Fills the New Job Plan dialog but leaves Duration Hours and Duration Minutes empty, and saves. The dashboard must show the scenario's validation notification, and the dialog must show the error for Duration Hours.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `an empty duration is a validation error`

#### `scheduledJobsCanBeDisabledAndEnabled`

Clicks the plan's "Disable scheduled jobs" row action and confirms; the dashboard must report that all scheduled jobs are disabled. After a refresh it clicks "Enable scheduled jobs" and confirms; the dashboard must report that they are enabled.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/job-plans.yaml`, scenario `scheduled jobs can be disabled and enabled`
- **Job plan:** `E2E-SCHEDULED` (a copy of `E2E-CHAIN`, kept for this test)

### `scheduler/CronBuilderIT`

The Cron Builder dialog behind the time window field of the New Job Plan dialog. Neither test saves a plan.

#### `builderStartsFromTheFieldDescribesItAndWritesBackOnOk`

Types `0 30 9 ? * MON-FRI *` into the time window field and opens the Cron Builder. The builder must start from that expression and describe it in words that mention Monday. The test chooses "Every minute" on the Minutes tab, and the expression must become `0 * 9 ? * MON-FRI *`. After OK, the time window field must hold the new expression.

- **Tags:** `scheduler`, `smoke`

#### `builderDefaultsToMidnightAndCancelLeavesTheFieldAlone`

Opens the Cron Builder with the time window field empty. The builder must start from `0 0 0 ? * * *`. The test chooses "Every minute" on the Minutes tab and presses Cancel. The time window field must still be empty.

- **Tags:** `scheduler`

### `scheduler/EmailNotificationIT`

A job plan's email notification settings. The dashboard has no screen for them: they arrive with the plan's bundle, and the test reads them back over REST.

#### `notificationSettingsArriveWithThePlanLeaveWithItsExportAndGoWithIt`

Deletes the plan if it exists and uploads it. The REST API must return the plan's notification settings (its recipients, and the statuses `ERROR` and `COMPLETE`) and the settings for the errors of job `okA`. The bundle exported from the plan's row must contain a file under `notification/` and one under `notification_details/`. The test then deletes the plan, and the REST API must no longer return the recipients.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-NOTIFY` (a copy of `E2E-CHAIN` with notification settings)

## Also exercised by

- [`contextTemplateManagement`](../contextTemplateManagement/README.md): `JobPlanManagementIT` exports a plan with tokens from the Job Plans grid (`gridExportWithTokens`); its other tests, and those of `JobPlanChildIT` and `JobPlanParametersIT`, upload their plan here first.
- [`jobTemplateManagement`](../jobTemplateManagement/README.md): `JobPlanEditorIT` deletes and uploads its plan here before each test that changes it, and `ContextViewsIT` uploads its plan here if it is missing.
- [`contextInstanceMonitoring`](../contextInstanceMonitoring/README.md): `ContextInstanceMonitoringIT` creates its instances from the Job Plans grid, `PreparedInstancesIT` disables and enables its plan here, and `CronStartIT` disables its plan here when it finishes.
- [`job-plan-runs`](../job-plan-runs/README.md): `JobPlanRunIT` uploads each plan through the Upload Job Plan dialog and creates each run's instance from the Job Plans grid.
- [`contextInstance`](../contextInstance/README.md): the tests that run an instance create it with the grid's "Create a new instance of the job plan" action; `JobHistoryIT` uses the job search (`jobSearchFindsJobsByNameAcrossPlans`); `AgentSynchronisationIT` presses Synchronise All Enabled Agent Jobs in the Scheduler Agent Management dialog.
- [`jobLockView`](../jobLockView/README.md): `JobLocksIT` creates its instances from the Job Plans grid.
- [`access`](../access/README.md): `AccessSchedulerIT` checks which controls of the Job Plans tab and of the Scheduler Agent Management dialog a scheduler reader and a scheduler writer are offered.

## Not covered

- Cloning a job plan. The dashboard does not offer it (`ContextTemplateWidget`: "clone not exposed until issues resolved").
- An import of job plans other than the upload. The Job Plans grid has no separate import: the Upload Job Plan dialog is the import, and `JobPlanProvisioningIT` covers it.
- Sending notification emails (the harness runs no mail server). `EmailNotificationIT` only checks that the settings are stored, exported and deleted.
- Blackout windows in the New Job Plan dialog.
- The Refresh Job Parameters button of the Job Plans tab.
- The "Open in new window" row action of the Job Plans grid (the tests open a plan's management view by its link).
- The Scheduler Agent Job States widget of the Scheduler Dashboard tab.
- The job plan instances widget of the Scheduler Dashboard tab, and its button that opens it on a page of its own (the tests open that page, [`contextInstanceMonitoring`](../contextInstanceMonitoring/README.md), by its route).
- Downloading an agent's log file from the Scheduler Agent Management dialog (only whether the button is offered is checked).
