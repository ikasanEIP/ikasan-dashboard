![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Module integration

The two directions of traffic between the dashboard and the Ikasan modules it watches. A scheduler agent is a module, and has some calls of its own.

## What modules send

All inbound calls are `PUT` with a JSON body, and need the authority `WebServiceAdmin` or `ALL`.

| Endpoint | Carries |
|---|---|
| `/rest/harvest/wiretaps` | Copies of messages |
| `/rest/harvest/errors` | Errors |
| `/rest/harvest/exclusions` | Excluded messages |
| `/rest/harvest/replay` | Recorded events that can be replayed |
| `/rest/harvest/metrics` | Flow invocation metrics |
| `/rest/harvest/systemevents` | System events, for the audit view |
| `/rest/module/metadata` | The module, its flows and components, its url and version |
| `/rest/configuration/metadata` | Component configuration |
| `/rest/flowStates/cache`, `/rest/flowStatesAll/cache` | Current flow states |
| `/rest/event/scheduled`, `/rest/event/globalScheduled` | Agents only: job events, global events |

The path inside the dashboard is controller (`rest/rest-dashboard`) → converter → service (`esb/service`) → DAO (MongoDB or Solr). Search on MongoDB and Solr is not immediate: a saved event can be found a moment later.

### Setting up a module

In the module's own `application.properties`:

```properties
ikasan.dashboard.extract.enabled=true
ikasan.dashboard.extract.base.url=http://dashboard-host:9090
ikasan.dashboard.extract.username=
ikasan.dashboard.extract.password=
```

The code that sends is in the core repository. The user needs the role `RESTAccess`, or another with `WebServiceAdmin`. The dashboard is an Ikasan module too, and reports to itself with the same settings.

## What the dashboard calls

The client is `rest/rest-module-client`. The scheduler's is `job-orchestration/rest/rest-module-client`. The address is the url in the module's metadata, so **a module the dashboard has no metadata for cannot be controlled**. All calls use one user, `rest.module.username` and `rest.module.password`, which must exist on every module.

| Path on the module | For |
|---|---|
| `/rest/moduleControl/**` | Flow states, start, stop, start-up mode, activation |
| `/rest/configuration/**` | Reading and changing configuration |
| `/rest/metadata/**` | Module and flow metadata |
| `/rest/wiretap/trigger/**` | Wiretap triggers |
| `/rest/resubmission` | Resubmit or ignore an exclusion |
| `/rest/replay` | Replay an event |
| `/rest/scheduler/**` | Fire a scheduled flow now |
| `/rest/logs/**` | List and download log files |
| `/rest/big/queue/**` | Look into the module's queues |

And on agents:

| Path on the agent | For |
|---|---|
| `/rest/jobProvision`, `/rest/jobProvision/remove` | Give the agent a plan's jobs, or take them away |
| `/rest/contextInstance` | Tell it which instances are live |
| `/rest/schedulerJobInitiation` | Run a job |
| `/rest/jobUtils/kill/{pid}` | Stop a running job |
| `/rest/dryRun/jobmode` | Switch dry run |

Time limits are `module.rest.connection.*`.

## Changing a payload

Modules and agents are deployed on their own, and a dashboard serves several versions of them at once. Add fields rather than renaming or removing them, and let old senders leave them out. The types are mostly in the core repository (`ikasan-spec-*`).

To send data to a dashboard without a module, see the harness's ingestion tests ([Ingestion](../ikasaneip/test-harness/docs/views/ingestion/README.md)); they do it with fake modules.
