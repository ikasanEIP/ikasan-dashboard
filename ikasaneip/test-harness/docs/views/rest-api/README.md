![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# REST API

| | |
|---|---|
| **Route** | `/rest/...`, `/authenticate`, `/isAuthenticated` |
| **What it is** | The dashboard's REST controllers (`rest/rest-dashboard`): what modules, agents and other systems call. |
| **How a user gets here** | A client posts a username and password to `/authenticate`, and sends the token it gets back as a Bearer token with each call. |

These tests call the API directly. The caller is the harness's REST user (`dashboard.restUsername` in the harness configuration) unless a test says otherwise.

## Tests

4 test methods, 22 scenarios.

### `rest/RestContractIT`

The endpoints that read, one by one: what the REST user gets, and that a caller without a token and a dashboard user without a REST authority are refused.

#### `endpoint` (data-driven)

Calls the scenario's method and path as the REST user. The status must be the scenario's (200 when it gives none), and the body must contain, and must not contain, the texts the scenario lists. The same call without a token must be answered 401. The same call as the persona the scenario names in `refusedAs` must be answered 403; the file's default is `access-reader`, which holds no REST authority. A scenario with `refusesOtherUsers: false` leaves the 403 check out.

- **Tags:** `rest`, `portable`
- **Expectations:** `expectations/rest/endpoints.yaml`. `{from}` and `{to}` in a path are 30 days ago and tomorrow, in epoch milliseconds.
- **Data:** the `core` baseline: the modules `harness-module-a` and `harness-module-b`, and the error `err-0001`.
- **Scenarios:**
  - `is authenticated`: `GET /isAuthenticated`. The body must hold a token. It answers any caller with a valid token, so the 403 check is left out.
  - `modules`: `GET /rest/modules`
  - `users`: `GET /rest/users`. The body must hold `"admin"`.
  - `one user`: `GET /rest/user?username=admin`. The body must hold `"admin"`.
  - `metrics`: `GET /rest/metrics/{from}/{to}`
  - `metrics count`: `GET /rest/metrics/count/{from}/{to}`
  - `metrics paged`: `GET /rest/metrics/paged/{from}/{to}/0/10`
  - `metrics of a module`: `GET /rest/metrics/harness-module-a/{from}/{to}`
  - `metrics of a flow`: `GET /rest/metrics/harness-module-a/Order%20Flow/{from}/{to}`
  - `shared wiretaps`: `GET /rest/data-sharing/wiretap` with a limit of 50. The body must hold `harness-module-a`.
  - `shared wiretaps of a module`: `GET /rest/data-sharing/wiretap` with `moduleNames=harness-module-b`. The body must hold `harness-module-b` and not `harness-module-a`.
  - `shared wiretap count`: `GET /rest/data-sharing/wiretap/count`
  - `shared errors`: `GET /rest/data-sharing/errors`. The body must hold `err-0001`.
  - `shared error count`: `GET /rest/data-sharing/errors/count`
  - `shared exclusions`: `GET /rest/data-sharing/exclusions`. The body must hold `"errorUri":"err-0001"` and `harness-module-b`.
  - `shared exclusion count`: `GET /rest/data-sharing/exclusions/count`
  - `shared replays`: `GET /rest/data-sharing/replays`
  - `shared replay count`: `GET /rest/data-sharing/replays/count`
  - `shared module metadata`: `GET /rest/data-sharing/module-metadata?moduleNames=harness-module-a`
  - `shared flow states`: `GET /rest/data-sharing/flowstates`
  - `job contexts of an agent`: `GET /rest/jobContext/getByAgentName?agentName={{agent:scheduler-agent}}` (the name the plans' agent runs as; by default `scheduler-agent`)
  - `dashboard log download`: `GET /rest/logs/dashboard/zip`, asked for as `application/octet-stream`

### `rest/RestRoundTripIT`

Endpoints that change data, read back through the API. Each test uses a module with a unique name, so nothing else is affected. An answer is asked for again, for up to 30 seconds, until it holds what is expected, because the stores index a write a moment later.

#### `registeredModuleIsListed`

Registers a module's metadata with `PUT /rest/module/metadata`. The module must then be listed by `GET /rest/modules`, and `GET /rest/data-sharing/module-metadata` for that module must hold its flow `Rest Flow`. Metadata that is not valid JSON must be refused with 400.

- **Tags:** `rest`, `mutating`, `smoke`

#### `harvestedMetricsAreQueriedByModuleAndFlow`

Sends two flow invocation metrics of one module, for the flows `Rest Flow` and `Other Flow`, with `PUT /rest/harvest/metrics`. The metrics of the module must hold both flows and their final actions `Publish` and `Filter`. The metrics of the flow `Rest Flow` must not hold `Other Flow`. The count for the module must be 2, and a first page of one must hold exactly one of the two flows. Metrics that are not valid JSON must be refused with 400.

- **Tags:** `rest`, `mutating`

#### `moduleIsAssignedToRoles`

Registers a module, then assigns it to the role `AdminUser` with `POST /rest/security/module/roles`, which must answer 200. The role is then read from the datastore (no endpoint reads a role's modules back) and must list the module, which it did not before. The same call for an unknown module must be refused with 400 and a body containing `does not exist`. An unknown role, and an empty list of roles, must each be refused with 400.

- **Tags:** `rest`, `mutating`

## Also exercised by

- Every test that calls the API first gets its token from `POST /authenticate`.
- [`ingestion`](../ingestion/README.md): `IngestionIT` sends data with `PUT /rest/harvest/...`, and checks the answers 400, 401 and 403.
- [`dashboard`](../dashboard/README.md): `HomeDashboardIT` reports flow states with `PUT /rest/flowStates/cache`.
- [`designer`](../designer/README.md): `BusinessStreamIT` reports flow states with `PUT /rest/flowStates/cache`, and component configuration with `PUT /rest/configuration/metadata`.
- [`jobLockView`](../jobLockView/README.md) and the scheduler views: tests that run job plan instances read instance and job states over REST through the helper `SchedulerApi`.

## Not covered

- `/rest/dashboard/bigQueue` and `/rest/module/bigQueue`: no test calls them.
- `POST /rest/security/jobplan/roles`.
- `GET /rest/data-sharing/configuration`.
- `PUT /rest/configuration/metadata` with a body that is not valid.
- `PUT /rest/flowStatesAll/cache`.
- `GET /rest/logs/module/zip`, `GET /rest/logs/solr/zip` and `GET /rest/systemevents/last24hours/zip`.
- The metric counts and pages of one flow (`/rest/metrics/count/<module>/<flow>/...` and `/rest/metrics/paged/<module>/<flow>/...`).
