![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Access

| | |
|---|---|
| **Route** | none |
| **What it is** | What each persona may open and do, across views. |
| **How a user gets here** | By logging in as a user whose roles hold fewer policies than admin's. |

These tests log in as personas and check what the dashboard offers them. A persona is a user with narrower access than admin, defined in `data/personas.yaml`: a user and a role of the same name, where the role holds exactly the listed policies and may be limited to some modules and job plans. The harness writes a persona to the store the first time a test logs in as one. A test names its persona with `@LoginAs("<name>")`, or takes it from a scenario.

## Tests

9 test methods, 13 scenarios.

### `access/AccessViewsIT`

Which views each persona may open, and whether the side menu offers exactly those. The views checked are the `views:` list of `expectations/access/views.yaml`: the dashboard, `Search`, `scheduler`, the ten administration views, `moduleDesigner` and `contextInstanceMonitoring`, each with its menu item (if it has one) and a marker that only that view shows. The class's other test, about a user with no landing page, is described in [`noaccess`](../noaccess/README.md).

#### `aPersonaIsOfferedExactlyTheViewsItMayOpen` (data-driven)

Logs in as the scenario's persona and opens the dashboard. For every view with a menu item, the item must be shown if and only if the persona may open the view. The test then follows a link to every view: the view's marker must be shown when the persona may open it, and hidden otherwise. All the faults of a persona are reported together.

- **Tags:** `access`, `mutating`, `portable` (the class is not tagged `portable`, because its other test is not; this test selects its scenarios with that tag, so a run limited to `portable` includes it)
- **Expectations:** `expectations/access/views.yaml`. A scenario's name is its persona, and its `views` are the routes that persona may open.
- **Scenarios:**
  - `access-reader` (`smoke`): the dashboard, `Search`, `scheduler`, `quartzSchedulerView`, `sessionsView`, `jobLockView`, `contextInstanceMonitoring`
  - `access-operator`: the same views as `access-reader`
  - `access-wiretaps`: the dashboard and `Search`
  - `access-module-a`: the dashboard and `Search`
  - `access-no-modules`: the dashboard and `Search`
  - `access-admin-reader`: the dashboard, `adminSupportView`, `adminSearchView`, `userManagement`, `groupManagement`, `roleManagement`, `policyManagement`
  - `access-search-writer`: the dashboard and `Search`
  - `access-module-designer`: the dashboard and `moduleDesigner`

### `access/AccessSearchIT`

What each persona may search and do in the search view. Nothing is actioned: the tests only check whether an action is offered. Every search covers the last day.

#### `aPersonaSearchesAndActionsWhatItMay` (data-driven)

Logs in as the scenario's persona and opens the search view. It checks whichever of these the scenario gives. The entity type toggles shown must be exactly the types the persona may search. A search of every type it may must find the expected total, and every row must be of the expected types or modules. A search of exclusions alone, and one of replay events alone, must find the expected total; the bulk buttons (resubmit all and ignore all, or replay all) and the buttons of the dialog opened from the named row (`Resubmit` and `Ignore`, or `Replay`) must be offered, or not, as the scenario says.

- **Tags:** `access`, `mutating`, `search`, `portable`
- **Expectations:** `expectations/access/search.yaml`. The persona is the scenario's `input.persona`.
- **Data:** the `core` baseline: its 12 wiretaps, 3 exclusions and 4 replay events, the 8 wiretaps and 3 errors of `harness-module-a`, the exclusion `EVT-ERR-001` and the replay event `EVT-RPL-001`.
- **Scenarios:**
  - `a reader searches everything but cannot action exclusions or replay` (`smoke`): `access-reader` has all four type toggles, finds 3 exclusions and 4 replay events, and is offered no action on them
  - `an operator may action exclusions and replay`: `access-operator` has all four type toggles, and is offered the exclusion and replay actions
  - `a wiretap searcher sees only wiretaps`: `access-wiretaps` has the wiretap toggle only, and finds 12 events, all wiretaps
  - `a module scoped searcher sees only its module`: `access-module-a` has the wiretap and error toggles, and finds 11 events, all of `harness-module-a`
  - `a searcher without modules finds nothing`: `access-no-modules` finds 0 events

### `access/AccessAdminIT`

A user who may read, but not change, users and roles sees the administration grids without the controls that change them. Nothing is changed.

#### `anAdministrationReaderCannotAddUsers`

Opens `userManagement` and waits for the user `admin` to be listed. The plus button that adds a user must not be shown.

- **Tags:** `access`, `mutating`, `admin`, `smoke`
- **Persona:** `access-admin-reader`

#### `anAdministrationReaderCannotAddOrDeleteRoles`

Opens `roleManagement` and waits for the role `ADMIN` to be listed. Neither the plus button that adds a role nor any trash icon in the grid must be shown.

- **Tags:** `access`, `mutating`, `admin`
- **Persona:** `access-admin-reader`

### `access/AccessSchedulerIT`

The job plan and agent controls offered to a persona that may read the scheduler and to one that may write to it, and the scheduler pages reached by link. Before each test the job plan `E2E-CHAIN` is uploaded as admin if it is missing.

#### `aSchedulerReaderMayOnlyLookAndStartInstances`

Opens the Job Plans grid of the scheduler view and waits for `E2E-CHAIN`. The upload button, the new job plan button and the delete icon must not be shown. The new instance icon and the export icon must be shown. Neither the `Enabled` nor the `Disabled` button of the plan can be pressed.

- **Tags:** `access`, `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-CHAIN`
- **Persona:** `access-reader`

#### `aSchedulerWriterMayChangePlansButNotDeleteThem`

Opens the Job Plans grid and waits for `E2E-CHAIN`. The upload button, the new job plan button and the new instance icon must be shown, and one of the plan's `Enabled` and `Disabled` buttons can be pressed. The delete icon must not be shown.

- **Tags:** `access`, `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`
- **Persona:** `access-operator`

#### `aSchedulerReaderCannotSynchroniseAnAgentOrDownloadItsLog`

Opens the scheduler view and double-clicks the configured agent to open the `Scheduler Agent Management` dialog. The buttons `Synchronise All Enabled Agent Jobs` and `Download Log File` must not be shown.

- **Tags:** `access`, `scheduler`, `mutating`
- **Persona:** `access-reader`

#### `aSchedulerWriterMaySynchroniseAnAgentAndDownloadItsLog`

Opens the same dialog. Both buttons must be shown. Neither is clicked.

- **Tags:** `access`, `scheduler`, `mutating`
- **Persona:** `access-operator`

#### `schedulerPagesTurnAwayUsersWithoutSchedulerAccess`

Follows a link to each of five scheduler pages: the job plan management page and the job plan editor of `E2E-CHAIN`, a job plan instance and a job log file (both with ids that do not exist), and the instance monitoring view. Each time the user must land on the dashboard, which is recognised by its `Flow Status` widget.

- **Tags:** `access`, `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN`, for the two job plan routes
- **Persona:** `access-wiretaps`

## Also exercised by

- [`noaccess`](../noaccess/README.md): the `AccessViewsIT` test of a user with no landing page (`access-nothing`).
- [`exclusion`](../exclusion/README.md): `RoutingIT` opens an exclusion link as `access-admin-reader`, `access-exclusions-no-modules` and `access-exclusions-module-a`.
- [`designer`](../designer/README.md): `BusinessStreamIT` checks that the designer turns `access-reader` away.
- [`jobTemplateManagement`](../jobTemplateManagement/README.md): `JobPlanEditorIT` opens a job plan in the editor as `access-reader`.
- [`rest-api`](../rest-api/README.md) and [`ingestion`](../ingestion/README.md): `RestContractIT` and `IngestionIT` call the REST API as `access-reader`, which must be refused.

## Not covered

- A user whose landing page is the scheduler: every persona with a scheduler policy also holds `dashboard-read`.
- Access limited to some job plans: no persona lists job plans.
- Opening `userDirectories` as anyone but admin: no persona holds a user directory policy.
