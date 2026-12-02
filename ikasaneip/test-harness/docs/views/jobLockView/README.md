![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job Lock Management

| | |
|---|---|
| **Route** | `/jobLockView` |
| **Dashboard class** | `ui/administration/view/JobLockManagementView.java` |
| **How a user gets here** | The side menu: Administration, then Job Lock Management (`jobLockMenuItem`). The item is shown to users who hold any scheduler policy or `ALL`, when the dashboard runs as a scheduler instance (`is.ikasan.enterprise.scheduler.instance`, true unless set otherwise). |

The view lists the job locks of the job plans. For each lock it shows the environment, the lock name, the lock count, the jobs that hold the lock now and the jobs queued for it. A holder can be released, a queued job can be removed from the queue, and a whole lock can be reset.

## Tests

5 test methods, 2 scenarios.

### `scheduler/JobLocksIT`

A job lock that one job plan instance holds at a time. These tests also drive job plan instances: each one uploads `E2E-LOCKS` if it is missing and creates two instances of it from the Job Plans grid of [`scheduler`](../scheduler/README.md), each opening in [`contextInstance`](../contextInstance/README.md). The fake agent keeps the first instance's `lockedJob` running, so that instance holds the lock `E2E-LOCK`. The second instance's `lockedJob` must then be `LOCK_QUEUED` and must not be sent to the agent. Job and instance states are read through the scheduler's REST API. After each test, every job still running at the agent is completed.

#### `secondInstanceWaitsForTheLockAndRunsWhenItIsFreed`

Opens the view and finds the row of the lock `E2E-LOCK`. The row must show a button for the instance that holds the lock and a button for the queued instance; each button carries its instance id in its tooltip. The holder's job is then completed at the agent: the first instance must end, the queued job must be sent to the agent, and once that job completes the second instance must end too.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-LOCKS`: `trigger`, then `lockedJob` under the job lock `E2E-LOCK`, which has one holder at a time
- **Agent:** needs the fake scheduler agent

#### `releasingTheHolderStartsTheQueuedJob`

With one instance holding the lock and one queued, clicks `Release` in the lock's row and confirms. The queued instance's `lockedJob` must be sent to the agent and become `RUNNING`.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-LOCKS`
- **Agent:** needs the fake scheduler agent

#### `removingTheQueuedJobPutsItBackToWaiting`

With one instance holding the lock and one queued, clicks `Remove` in the lock's row and confirms. A notification containing `has been successfully removed from the job lock cache queue!` must be shown. The queued instance's `lockedJob` must go back to `WAITING` and must not be sent to the agent.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-LOCKS`
- **Agent:** needs the fake scheduler agent

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `job lock view columns` (`joblocks`): the columns Environment, Lock Name, Lock Count, Current Lock holders and Queued Jobs Waiting For Lock. The rows are not checked here, because they depend on the job plans uploaded so far; `JobLocksIT` checks them.

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Job Lock Management` (`smoke`): menu item `jobLockMenuItem`, route `jobLockView`, heading `Job Lock Management`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- Resetting a whole job lock (`Reset`).
- The `Refresh` button and the column filters.
