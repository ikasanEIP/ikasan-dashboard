![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan management

| | |
|---|---|
| **Route** | `/contextTemplateManagement/<plan>` |
| **Dashboard class** | `ui/scheduler/view/ContextTemplateManagementView.java` |
| **How a user gets here** | The "Open in new window" action of a plan's row in the Job Plans grid of the [Scheduler view](../scheduler/README.md), which opens it in a new browser tab. The results of the Scheduler view's job search also link to it, at the plan of the job found. The tests open it by its link. |

The management view shows one job plan under the heading "Job Plan Template Management" and the plan's name. Its tabs show the plan as a diagram (Job Plan Visualisation), as stored (Job Plan Raw JSON), its instances (Job Plan Instances) and its jobs (Job Templates). From here the plan is validated, child plans are added to it, and its Actions menu edits the plan, manages its parameters and downloads its bundles.

The fake scheduler agent and the job plan fixtures (`E2E-...`) are explained in [Scheduler](../../../README.md#scheduler).

## Tests

9 test methods.

### `scheduler/JobPlanManagementIT`

What the management view shows of a plan, and the bundles it exports. Each test uploads `E2E-CHAIN` first if the dashboard does not hold it.

#### `managementViewShowsAndValidatesThePlan`

Opens the plan's management view. The scenario's heading must be shown, and the view's tabs must be exactly Job Plan Visualisation, Job Plan Raw JSON, Job Plan Instances and Job Templates. The test presses Validate Job Plan, and the dashboard must report that the plan is valid.

- **Tags:** `scheduler`
- **Expectations:** `expectations/scheduler/management.yaml`, scenario `management view shows the plan`
- **Job plan:** `E2E-CHAIN` (`trigger`, then `okA`, then `okB`)

#### `jobTemplatesGridListsThePlansJobs`

Opens the Job Templates tab. The grid must have the scenario's column headers in that order, and hold exactly its three rows: the scheduled job `trigger` and the command execution jobs `okA` and `okB`, all in the child plan `E2E-CHAIN-1`. Every column of each row is checked.

- **Tags:** `scheduler`
- **Expectations:** `expectations/scheduler/management.yaml`, scenario `job templates grid`
- **Job plan:** `E2E-CHAIN`

#### `rawJsonTabShowsThePlan`

Opens the Job Plan Raw JSON tab and reads the text of its editor. It must contain each piece of text the scenario lists: a `"name"` field, the child plan `E2E-CHAIN-1` and the job identifier of `okA` on the plans' `scheduler-agent` (`{{agent:scheduler-agent}}-okA`; by default `scheduler-agent-okA`).

- **Tags:** `scheduler`
- **Expectations:** `expectations/scheduler/management.yaml`, scenario `raw json shows the plan`
- **Job plan:** `E2E-CHAIN`

#### `exportsWithAndWithoutTokens`

From the Actions menu, opens Download Job Plan Bundle and Download Job Plan Bundle With Tokens in turn, and downloads the file behind each of the two links of each dialog (the bundle and the split bundle). In the plain downloads every job must name its agent: the name the plans' `scheduler-agent` runs as (`scheduler.agents`; by default `scheduler-agent`). In the downloads with tokens every job must name the token `[[agent.name]]` in its place.

- **Tags:** `scheduler`
- **Expectations:** `expectations/scheduler/management.yaml`, scenario `exports with and without tokens`
- **Job plan:** `E2E-CHAIN`

#### `gridExportWithTokens`

Does not open the management view: it exports the plan from the Job Plans grid of the [Scheduler view](../scheduler/README.md), with the row action "Export jobs and associated artifacts with tokens". In both downloads every job must name the token `[[agent.name]]` as its agent, as the management view's export with tokens does.

- **Tags:** `scheduler`
- **Expectations:** `expectations/scheduler/management.yaml`, scenario `exports with and without tokens`
- **Job plan:** `E2E-CHAIN`

### `scheduler/JobPlanChildIT`

Adding a child job plan with the Add Job Plan button of the Job Plan Visualisation tab.

#### `childJobPlanIsValidatedDrawnAndSaved`

Deletes the plan if it exists, uploads it and opens the Add Child Job Plan dialog. Pressing Add with the form empty must show that a name and a description are required. The test then adds the child plan `E2E-CHILDREN-2`: the dialog must close and the diagram must draw the new child. After the view is opened again, the raw JSON of the plan must contain the new child's name.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHILDREN` (a copy of `E2E-CHAIN`, kept for this class)

#### `childJobPlanNameMustBeUniqueWithinThePlan`

Notes the plan's raw JSON, then tries to add a child plan named `E2E-CHILDREN-1`, which the plan already has. A dialog headed "Cannot add new job plan!" must say that a context of this name already exists. After the view is opened again, the raw JSON must be the same as before.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHILDREN`

### `scheduler/JobPlanParametersIT`

The plan's own parameters, managed from the Actions menu. This class also has two tests about the parameters of an instance; they are described in [`contextInstance`](../contextInstance/README.md).

#### `planParametersAreValidatedSavedAndUsedByTheNextInstance`

Deletes the plan if it exists, uploads it and opens Manage Job Plan Parameters from the Actions menu. The dialog must show `GREETING` with the value `hello`. A new parameter without a name must be refused on OK, and so must a second parameter named `GREETING`; the dialog stays open both times. The test renames the new parameter to `FAREWELL` with the value `bye`, changes `GREETING` to `hi` and presses OK, and the dialog must close. Opened again, the dialog must show both saved values. The test then creates an instance of the plan and fires its `trigger`: the request the agent receives to run `paramJob` must contain `GREETING` and `hi`.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/parameters.yaml`, scenario `manage plan parameters`
- **Job plan:** `E2E-PARAMEDIT` (`trigger`, then `paramJob`, which runs `echo $GREETING`; plan parameter `GREETING=hello`)
- **Agent:** needs the fake scheduler agent

#### `encryptingWithoutAConfigServerIsRefused`

Opens Encrypt Job Plan Parameters Values from the Actions menu, types a value and presses Encrypt. The dashboard must show the scenario's notification that it is unable to encrypt values, and the encrypted value field must stay empty. The harness runs no Spring Cloud Config server, which the encryption needs.

- **Tags:** `scheduler`, `mutating`
- **Expectations:** `expectations/scheduler/parameters.yaml`, scenario `encrypt without a config server`
- **Job plan:** `E2E-PARAMEDIT`

## Also exercised by

- [`jobTemplateManagement`](../jobTemplateManagement/README.md): `ContextViewsIT` opens this view's Job Plan Views menu and chooses a view saved from the editor; the Job Plan Visualisation tab must then draw that child plan and not its sibling.
- [`contextInstance`](../contextInstance/README.md): `ContextInstanceTabsIT` opens the Job Plan Instances tab and checks the row of an instance that has ended (`managementViewListsThePlansInstances`).
- [`access`](../access/README.md): `AccessSchedulerIT` opens the link as a user without scheduler access, who must land on their dashboard instead.

## Not covered

- Edit Job Plan in the Actions menu, which changes the plan's settings, among them its blackout windows; and the grid of blackout windows the view shows for a plan that has some.
- Manage Job Locks, Upload Job Template and Create New Job in the Actions menu.
- The Synchronise Jobs button.
- Views Shared By Others in the Job Plan Views menu.
- Opening a child plan's editor by double-clicking the child in the diagram (the tests open the [editor](../jobTemplateManagement/README.md) by its link).
- The link from the job search results, which opens the view at one job.
- Encrypting a parameter value with a Spring Cloud Config server in place.
