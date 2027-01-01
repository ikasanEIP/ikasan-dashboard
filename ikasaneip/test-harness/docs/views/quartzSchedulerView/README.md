![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Quartz Scheduler

| | |
|---|---|
| **Route** | `/quartzSchedulerView` |
| **Dashboard class** | `ui/administration/view/QuartzSchedulerView.java` |
| **How a user gets here** | The side menu: Administration, then Quartz Scheduler (`quartzSchedulerViewMenuItem`). The item is shown to users who hold any scheduler policy or `ALL`. |

The view lists the jobs of the dashboard's own Quartz scheduler, which harvest, remove old data and read what links the flows of business streams (this last one only when these [are active](../../../../../docs/features.md#when-business-streams-are-active)), with each job's group and its next and previous fire times. The list can be filtered by job name and job group, and refreshed. Nothing can be changed here.

## Tests

2 test methods, 2 scenarios.

No test class is written for this view alone. It is covered by one scenario of each of the two data-driven classes below.

### `admin/AdminGridsIT`

The columns and rows of the administration views that are a list. One data-driven method covers all of them. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `grid` (data-driven)

Opens the scenario's route and waits for its grid to load. It then checks what the scenario gives: the number of rows, the column headers in their order, and the rows. Each expected row must match a row of the grid in every column, and with `rowsExact` the grid must hold no other rows.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/grids.yaml`
- **Scenarios:**
  - `quartz scheduler view lists the dashboard jobs` (`quartz`): the columns Job Name, Job Group, Next Fire Time and Previous Fire Time, and exactly seventeen jobs, nine of group `harvest`, seven of group `housekeeping` and one of group `business-stream`. Fire times move, so they are matched by pattern, and a previous fire time may be empty.

### `admin/AdminNavigationIT`

Every item of the Administration menu opens its view. One data-driven method covers all the items. Only the scenario for this view is listed here; the others are in the READMEs of their views.

#### `menuItemOpensView` (data-driven)

Opens the dashboard, expands the Administration menu and clicks the scenario's menu item. The browser must be on the scenario's route, and the heading text of the view must be shown.

- **Tags:** `admin`, `portable`
- **Expectations:** `expectations/admin/navigation.yaml`
- **Scenarios:**
  - `Quartz Scheduler` (`smoke`): menu item `quartzSchedulerViewMenuItem`, route `quartzSchedulerView`, heading `Quartz Scheduler Jobs`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks which personas are offered this view and may open it.

## Not covered

- The job name and job group filters.
- The `Refresh` button.
