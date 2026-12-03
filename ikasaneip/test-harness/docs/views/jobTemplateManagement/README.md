![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan editor

| | |
|---|---|
| **Route** | `/jobTemplateManagement/<plan>/<child plan>` |
| **Dashboard class** | `ui/scheduler/view/JobTemplateVisualisationView.java` |
| **How a user gets here** | Double-clicking a child plan in a job plan's diagram, such as the Job Plan Visualisation tab of the [management view](../contextTemplateManagement/README.md). The editor opens in a new browser tab. The tests open it by its link. |

The visual job plan editor draws one child plan of a job plan: its jobs as figures on a canvas, and the dependencies between them as connections. Jobs are added from the Add a Job menu, dependencies are drawn from job to job or grouped with AND and OR boxes, and Save stores the child plan. The child plan can also be read as raw JSON, and saved as a job plan view (Add As Context View).

The fake scheduler agent and the job plan fixtures (`E2E-...`) are explained in [Scheduler](../../../README.md#scheduler).

## Tests

14 test methods.

### `scheduler/JobPlanEditorIT`

The editor on the child plan `E2E-EDITOR-1` of the plan `E2E-EDITOR`: what it draws, adding jobs, drawing and deleting dependencies, what it refuses to save, leaving with unsaved changes, bad links, and what a scheduler reader is offered. Every test that changes the plan deletes it and uploads it again first, so each starts from the fixture. One test opens a plan that holds only child plans, `E2E-DEEP`.

#### `theEditorDrawsTheChildPlansJobsAndDependencies`

Opens the editor on the child plan. The canvas must draw the jobs `trigger`, `okA` and `okB` with their names as labels, and exactly two connections: `trigger` to `okA`, and `okA` to `okB`. A "Go to Parent - E2E-EDITOR" button must be shown. View Raw JSON must show a plan named `E2E-EDITOR-1` with exactly these three jobs.

- **Tags:** `scheduler`, `editor`, `mutating`, `smoke`
- **Job plan:** `E2E-EDITOR` (child `E2E-EDITOR-1`: `trigger`, then `okA`, then `okB`)

#### `aNewCommandJobIsValidatedSavedDrawnAndMadeToDependOnAnother`

Opens Add a Job, New Job, Job Type, Command Execution Job. Saving the empty form must show that a name, an agent and a description are required, and typing a name with a space must show that a job name cannot contain whitespace. The test then fills the form and saves: the dashboard must report the job saved, the canvas must draw it, and the Save button must turn red to show unsaved changes. The test moves the new job clear of the others, draws a connection from `okB` to it and saves the plan. The raw JSON must hold the new job with `okB` as its only dependency, and the editor opened again in a fresh browser context must draw that connection.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `anAndGroupingMakesAJobDependOnAllTheJobsInIt`

Adds a command job, then lays the canvas out so that an AND box (Add AND Grouping) surrounds `okA` and `okB`. The test connects `okA` and `okB` to the new job and saves. In the raw JSON the new job must depend on `okA` and `okB` together.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aJobConnectedFromTwoJobsDependsOnBoth`

Adds a command job and connects both `okA` and `okB` to it, without a box, and saves. In the raw JSON the new job must depend on `okA` and `okB` together, as with the AND box.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `overlappingFiguresCannotBeSaved`

Adds an AND box and an OR box, which land on the same spot, and presses Save. A dialog must say "Cannot save job plan!" and that the following items overlap.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `leavingWithUnsavedChangesAsksFirst`

Adds an AND box and clicks the Scheduler item of the side menu. A dialog must say that the diagram has unsaved changes and ask whether to continue. The test cancels, and the browser must still be on the editor's route.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aConnectionDrawnOnTheCanvasIsAnUnsavedChange`

Draws a connection from `trigger` to `okB`. The Save button must turn red, and leaving by the side menu must bring up the unsaved changes dialog, which the test cancels. After Save, the raw JSON must show `okB` depending on `okA` and `trigger` together.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aDeletedConnectionIsRemovedFromThePlan`

Deletes the connection from `okA` to `okB` by running the canvas's own delete command on it. The browser must report no errors, the connection must leave the canvas, and the Save button must turn red. After Save, the raw JSON must hold no dependency for `okB`.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aGlobalEventJobIsSavedWithThePlan`

Adds a job of the type Global Event Job with a name and a description. The dashboard must report the job saved and the canvas must draw it. The test moves it clear of the others and saves the plan, and the raw JSON must list the new job among the plan's jobs.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aScheduledJobIsAddedAndItsSaveReportedAsASuccess`

Adds a job of the type Scheduled Job with a name, an agent, a description and a cron expression, and no timezone. The notification that the job has been saved must not be styled as an error, and the canvas must draw the job.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`

#### `aPlanHoldingOnlyChildPlansOpensInTheEditorWithNothingDrawn`

Uploads `E2E-DEEP` if it is missing, then opens the editor on its child plan `E2E-DEEP-1`, which has no jobs of its own, and on the plan itself named as its own child. A "Go to Parent - E2E-DEEP" button must be shown for the child plan. For each, View Raw JSON must show that plan, with no jobs and one child plan (`E2E-DEEP-1-1` and `E2E-DEEP-1` respectively), and the canvas must draw nothing.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-DEEP` (child `E2E-DEEP-1`, with no jobs, holding child `E2E-DEEP-1-1`: `trigger`, then `okA`)

#### `badEditorLinksAreNotFound`

Opens three editor links in turn: a plan that does not exist, a plan without a child plan, and a child plan that does not exist. Each must show the page-not-found page ("That page could not be loaded.").

- **Tags:** `scheduler`, `editor`, `mutating`

#### `aSchedulerReaderSeesThePlanButCannotChangeIt`

Uploads the plan as admin if it is missing, then opens the editor as a scheduler reader. The jobs must be drawn and View Raw JSON must be offered. Save, Add AND Grouping, Add OR Grouping, Add As Context View and the Add a Job menu must not be offered.

- **Tags:** `scheduler`, `editor`, `mutating`
- **Job plan:** `E2E-EDITOR`
- **Persona:** `access-reader`

### `scheduler/ContextViewsIT`

Job plan views: a child plan saved as a view from the editor, and chosen again from the plan's management view.

#### `childPlanSavedAsAViewIsListedUnderMyViewsAndOpensThatChild`

Opens the editor on the child plan `E2E-NESTED-STEP-2` and presses Add As Context View. In the Job Plan Profile Management dialog a new profile without a name must be refused ("Profile name is required!"); with a name that is unique to the run it must be saved. The test then opens the plan's [management view](../contextTemplateManagement/README.md) and chooses Job Plan Views, My Views, `E2E-NESTED-STEP-2`. The diagram must draw that child plan and not `E2E-NESTED-STEP-1`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-NESTED` (child plans `STEP-1` and `STEP-2`)

## Also exercised by

- [`access`](../access/README.md): `AccessSchedulerIT` opens an editor link as a user without scheduler access, who must land on their dashboard instead.

## Not covered

- Sharing a job plan view with other users and groups in the Job Plan Profile Management dialog, and the views listed under Views Shared By Others.
- A file watcher job: no test adds one in the editor, so its replacement pairs and SpEL settings are not reached.
- The other entries of the Add a Job menu: an existing job, a job from a command execution job template, and local event, start, terminal and bridging jobs.
- An OR box saved as a dependency (an OR box is only added to make two figures overlap).
- Opening a job's dialog by double-clicking the job, to change it.
- The Auto-Format Layout and User Defined Layout buttons, and pressing Go to Parent (only its presence is checked).
- Opening the editor from a plan's diagram by double-clicking a child plan (the tests open it by its link).
