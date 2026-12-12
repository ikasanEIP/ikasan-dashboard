![IKASAN](../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# What is tested, view by view

One README for each view of the dashboard, and for each area that is not a view. Each describes the functional tests of the harness for it: what every test does and what must be true afterwards.

- **Counts.** The harness has 224 test methods. 14 of them are data-driven: one method run once for each scenario of a YAML file. The "Scenarios" column counts those: 107 in all.
- **Two tests appear under several views.** `AdminGridsIT.grid` and `AdminNavigationIT.menuItemOpensView` each have one scenario per administration view, so each is listed under every view it has a scenario for. Every other test is described in exactly one README.
- **"No tests"** means no test is about that view. Its README says which tests of other views pass through it, if any.
- **Keeping these true.** They are written by hand. When a test is added, changed or removed, update the README of its view, and the counts here. A new view of the dashboard gets a folder and a row. The steps are in [`skills/document-the-tests`](../../../../skills/document-the-tests/SKILL.md), and `mvn -q exec:java -Dexec.args="audit"` (run in `test-harness`) lists what is out of date.

## Views

| View | Route | What it is | Tests | Scenarios |
|---|---|---|---|---|
| [Login](login/README.md) | `/login` | The login page, with the language choice. | 4 | 5 |
| [Home dashboard](dashboard/README.md) | `/` (empty route) | The home dashboard: flow states, modules, business streams and the exclusion and error charts. | 6 |  |
| [Search](Search/README.md) | `/Search` | Event search: wiretaps, errors, exclusions and replay events, their dialogs, exports, and the exclusion and replay actions. | 22 | 13 |
| [Event life id](eventLifeId/README.md) | `/eventLifeId/<id>` | Deep link to everything recorded for one event life id. | 1 | 2 |
| [Exclusion](exclusion/README.md) | `/exclusion/<id>` | Deep link to one exclusion. | 5 |  |
| [Business stream designer](designer/README.md) | `/designer` | The business stream designer, and the business stream view. | 7 |  |
| [Module designer](moduleDesigner/README.md) | `/moduleDesigner` | A no-code designer of Ikasan modules, one flow at a time. Built in phases. | 41 | 19 |
| [Visualisation](visualisation/README.md) | `/visualisation` | The module graph. It has no menu item. | 1 |  |
| [Visualisation deep link](visualisationTab/README.md) | `/visualisationTab/<type>:<name>` | Deep link to the graph of one module or business stream. | **no tests** |  |
| [Map](map/README.md) | `/map` | A map drawn in the browser. It has no menu item. | **no tests** |  |
| [Swagger view](csrf/README.md) | `/csrf` | The route behind the name Swagger. The view itself is empty. | **no tests** |  |
| [Page not found](pageNotFound/README.md) | `/pageNotFound` | What an unknown address shows. | 1 |  |
| [No access](noaccess/README.md) | `/noaccess` | Where a user lands whose roles give no part of the dashboard. | 1 |  |
| [Audit](adminSearchView/README.md) | `/adminSearchView` | Administration: the audit of system events. | 4 | 1 |
| [Support](adminSupportView/README.md) | `/adminSupportView` | Administration: support downloads. | 2 | 5 |
| [Users](userManagement/README.md) | `/userManagement` | Administration: users and their roles. | 7 | 2 |
| [Groups](groupManagement/README.md) | `/groupManagement` | Administration: LDAP groups. | 2 | 2 |
| [Roles](roleManagement/README.md) | `/roleManagement` | Administration: roles, their policies and users. | 6 | 2 |
| [Policies](policyManagement/README.md) | `/policyManagement` | Administration: policies. | 4 | 2 |
| [LDAP Configuration](userDirectories/README.md) | `/userDirectories` | Administration: LDAP directories. | 3 | 1 |
| [Session Management](sessionsView/README.md) | `/sessionsView` | Administration: the sessions of logged in users. | 4 | 2 |
| [Quartz Scheduler](quartzSchedulerView/README.md) | `/quartzSchedulerView` | Administration: the dashboard's own scheduled jobs. | 2 | 2 |
| [Job Lock Management](jobLockView/README.md) | `/jobLockView` | Administration: job locks, their holders and queues. | 5 | 2 |
| [Scheduler](scheduler/README.md) | `/scheduler` | The Scheduler view: agents, the Job Plans grid, uploading, creating and enabling plans, job search. | 20 |  |
| [Job plan management](contextTemplateManagement/README.md) | `/contextTemplateManagement/<plan>` | One job plan: its settings, jobs, parameters, child plans and exports. | 9 |  |
| [Job plan editor](jobTemplateManagement/README.md) | `/jobTemplateManagement/<plan>/<child plan>` | The visual editor of a job plan's jobs and dependencies. | 14 |  |
| [Job plan instance](contextInstance/README.md) | `/contextInstance/<instance id>_scheduledContextInstance` | One job plan instance: its jobs, the operator actions on them, its tabs and history. | 41 |  |
| [Job plan instance monitoring](contextInstanceMonitoring/README.md) | `/contextInstanceMonitoring` | The live, prepared and completed job plan instances. | 6 |  |
| [Scheduler job log file](schedulerJobLogFile/README.md) | `/schedulerJobLogFile/<...>` | A job's log file, reached from a notification email. | **no tests** |  |

## Areas that are not a view

| Area | Route | What it is | Tests | Scenarios |
|---|---|---|---|---|
| [Access](access/README.md) | none | What each persona (a user with narrower access than admin) may open and do, across views. | 9 | 13 |
| [REST API](rest-api/README.md) | `/rest/...`, `/authenticate`, `/isAuthenticated` | The REST api: what each endpoint answers, and who is refused. | 4 | 22 |
| [Ingestion](ingestion/README.md) | `PUT /rest/harvest/...` | Data sent to the dashboard as modules send it, and where it then shows. | 6 |  |
| [Job plan runs](job-plan-runs/README.md) | none | Runs of job plans written as YAML scenarios, including a project's own plans. | 2 | 12 |

## Views with no tests of their own

| View | Why, and what touches it |
|---|---|
| [Map](map/README.md), [Swagger view](csrf/README.md) | Not in the menu. One test of [Visualisation](visualisation/README.md) opens each and checks only that it opens. |
| [Visualisation deep link](visualisationTab/README.md) | Opened by tests of the [designer](designer/README.md) and checked as a link by the [home dashboard](dashboard/README.md). |
| [Scheduler job log file](schedulerJobLogFile/README.md) | Reached from notification emails, which the harness does not send. One [access](access/README.md) test checks it turns away a user without scheduler access. |

## Related

- How the harness runs, its data and its expectation files: [the harness README](../../README.md).
- Bugs these tests found: [the harness README](../../README.md#coverage).
