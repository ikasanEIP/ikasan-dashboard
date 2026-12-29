![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Job plan instance monitoring

| | |
|---|---|
| **Route** | `/contextInstanceMonitoring` |
| **Dashboard class** | `ui/scheduler/view/ContextInstanceMonitoringView.java` |
| **How a user gets here** | The job plan instances widget on the Scheduler Dashboard tab of the [Scheduler view](../scheduler/README.md) has a button, "open dashboard in new tab", that opens this view in a new browser tab. The tests open it by its route. |

The monitoring view shows the job plan instances on a page of their own, on three tabs. Active Job Plan Instances lists the live instances with a count of their jobs per status. Prepared Future Job Plan Instances lists the instances that wait for their plan's next time window. Completed Job Plan Instances lists the instances that have ended, with their start and end times.

The fake scheduler agent, the job plan fixtures (`E2E-...`) and how an instance is run are explained in [Scheduler](../../../README.md#scheduler).

## Tests

8 test methods.

### `scheduler/ContextInstanceMonitoringIT`

The active and completed tabs. Each test creates its own instances from the Job Plans grid and has the fake agent fire the plan's `trigger`.

#### `activeGridShowsTheLiveInstanceWithItsJobCounts`

Runs an instance of `E2E-FAILURE` until `failJob` is in error, then opens the active tab and refreshes it. The grid's headers must include Job Plan Name, Job Plan Instance Id, Job Status Counts and Repeating Jobs, in that order. The instance's row must name the plan and the instance, and show "not applicable" for repeating jobs. Its count buttons must read, in order: 1 WAITING, 1 COMPLETE, 0 RUNNING, 0 QUEUED, 0 ON HOLD, 0 SKIPPED, 0 DISABLED, 1 ERROR, 0 ACKED.

- **Tags:** `scheduler`, `mutating`, `smoke`
- **Job plan:** `E2E-FAILURE` (`trigger`, then `failJob`, which fails, then `after`)
- **Agent:** needs the fake scheduler agent

#### `aRowsCountsChangeWhileThePageIsOpen`

Creates an instance of `E2E-FAILURE` and opens the active tab, where the instance's row must read 3 WAITING. With the page left open, the fake agent fires `trigger` and the test waits until `failJob` is in error over REST. Without the grid being refreshed, the row's count buttons must come to read, in order: 1 WAITING, 1 COMPLETE, 0 RUNNING, 0 QUEUED, 0 ON HOLD, 0 SKIPPED, 0 DISABLED, 1 ERROR, 0 ACKED.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FAILURE`
- **Agent:** needs the fake scheduler agent

#### `errorFilterShowsOnlyInstancesWithErrors`

Runs an instance of `E2E-FAILURE` until `failJob` is in error, and creates an instance of `E2E-CHAIN` that stays waiting. On the active tab the test switches on the error status filter. The grid must list the failed instance and must not list the waiting one.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FAILURE`, `E2E-CHAIN`
- **Agent:** needs the fake scheduler agent

#### `completedGridListsEndedInstances`

Runs an instance of `E2E-CHAIN` to its end. The active tab must no longer list it. The completed tab's headers must include Job Plan Name, Job Plan Instance Id, Start Date/Time and End Date/Time, in that order, and the instance's row must name the plan and show a start and an end time in the grid's timestamp format.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-CHAIN` (`trigger`, then `okA`, then `okB`; the instance ends when its jobs are complete)
- **Agent:** needs the fake scheduler agent

### `scheduler/PreparedInstancesIT`

The Prepared Future Job Plan Instances tab, on plans whose time window opens once a year, so their prepared instances never start during a run.

#### `preparedInstanceFollowsThePlansEnabledState`

Uploads the plan if it is missing, enables it if it is disabled, and waits until the REST API reports a prepared instance of it. The prepared tab's headers must include Job Plan Name, Job Plan Instance Id and Context Instance Start Date/Time, in that order, and the tab must list exactly one row for the plan, with that instance's id and a start time. The test disables the plan on the Job Plans grid: the REST API must report no prepared instance and the tab must list none for the plan. It enables the plan again: a prepared instance with a new id must appear, and the tab must list exactly that one.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-PREPARED` (a copy of `E2E-CHAIN`, kept for this test)

#### `preparedInstanceStaysPreparedWhenAJobIsSkippedAndEnabled`

Uploads and enables the plan if need be, and waits for its prepared instance; if none comes, it disables and enables the plan to prepare a new one. Its jobs `futureSecondJob` and `futureThirdJob` must be `WAITING`. The test opens the prepared instance and clicks Skip Job on `futureThirdJob`, which waits on `futureSecondJob`, then Enable Job. After each, the job must reach `SKIPPED`, then `WAITING`, over REST, the instance must still be `PREPARED` over REST, and the prepared tab must list exactly that instance for the plan.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FUTURE-NESTED` (child plan `E2E-FUTURE-NESTED-STEP-1`, with `trigger`, then `futureFirstJob`; child plan `E2E-FUTURE-NESTED-STEP-2`, with `futureSecondJob`, then `futureThirdJob`)

#### `preparedInstanceStaysPreparedWhenAJobIsDisabledAndReinstated`

Gets the prepared instance of the plan as the test above does. It clicks Disable Job on `futureThirdJob`, then Reinstate Disabled Job. After each, the job must reach `DISABLED`, then `WAITING`, over REST, the instance must still be `PREPARED` over REST, and the prepared tab must list exactly that instance for the plan.

- **Tags:** `scheduler`, `mutating`
- **Job plan:** `E2E-FUTURE-NESTED`

### `scheduler/CronStartIT`

An instance started and ended by its plan's own time window, with nobody creating it. The test takes about three minutes, so it runs only when the tag `slow` is included (`-Dharness.include=slow`).

#### `timeWindowStartsAndEndsAnInstance`

Uploads the plan if it is missing and waits, up to 90 seconds, until the REST API reports a live instance of it. The instance must be `WAITING`. The test then waits, up to 150 seconds, for the instance to end, and opens the completed tab: it must list the instance with the plan's name and a start and an end time. Whatever happens, the test disables the plan at the end, so that it stops starting an instance every minute.

- **Tags:** `scheduler`, `slow`, `mutating`
- **Job plan:** `E2E-CRON` (its time window opens every minute and lasts 90 seconds; it does not run concurrently)

## Also exercised by

- [`access`](../access/README.md): `AccessSchedulerIT` opens the route as a user without scheduler access, who must land on their dashboard instead.

## Not covered

- A prepared instance leaving the prepared tab and becoming active when its time window opens. `CronStartIT` sees an instance start by its time window, but only over REST, and `PreparedInstancesIT` uses a window that never opens during a run.
- The status filters other than the error filter, and Clear Filters.
- Pressing a status count button of the active tab, which opens the instance in a dialog at its jobs of that status.
- Opening an instance from the active tab by its instance id button.
- The column filters of the three grids (plan name, instance id, dates): the tests read every row and pick out their own.
- The counts of the Repeating Jobs column (the one row checked reads "not applicable").
