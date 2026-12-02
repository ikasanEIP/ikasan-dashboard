![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Scheduler job log file

| | |
|---|---|
| **Route** | `/schedulerJobLogFile/<instance id>:::<child plan>:::<job name>:::<true or false>` |
| **Dashboard class** | `ui/scheduler/view/SchedulerJobLogFileView.java` |
| **How a user gets here** | By link only. The scheduler's notification emails carry a "Log file" and an "Error log file" link to this route (`EmailNotifier` builds them from `mail.link.url`). It is not in the side menu, and no page of the dashboard links to it. |

A page without the side menu that shows one log of one job of a job plan instance. It finds the job's instance record and its agent, then opens the log viewer dialog (`SchedulerJobLogFileViewerDialog`) on the job's output log, or on its error log when the last part of the link is `true`. The log is streamed from the agent. A user without scheduler access is sent to their landing page.

## Tests

No functional tests cover this view directly.

## Also exercised by

- [`access`](../access/README.md): `AccessSchedulerIT.schedulerPagesTurnAwayUsersWithoutSchedulerAccess` opens `schedulerJobLogFile/no-such-log` as the persona `access-wiretaps`, who has no scheduler access, and must land on the dashboard. No log is shown.
- [`contextInstance`](../contextInstance/README.md): `RealAgentIT` opens a job's log with "View log file" in the Job Instances grid of an instance (`ContextInstancePage.viewLog`). That opens the same log viewer dialog on the instance view. It does not open this view's route.

## Not covered

- Opening the route for a real job as a user with scheduler access: no test shows an output log or an error log through this view.
- The log links in notification emails.
