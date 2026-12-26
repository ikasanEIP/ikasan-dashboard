![IKASAN](../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# REST Module Client

The dashboard's calls **to** Ikasan modules. When a user starts a flow, changes configuration or resubmits an exclusion, the call to the module is made here.

| Service | Calls on the module |
|---|---|
| `ModuleControlRestServiceImpl` | `/rest/moduleControl/**`: flow states, start and stop, start-up mode, activation |
| `ConfigurationRestServiceImpl` | `/rest/configuration/**` |
| `MetaDataRestServiceImpl` | `/rest/metadata/**` |
| `TriggerRestServiceImpl` | `/rest/wiretap/trigger/**` |
| `ResubmissionRestServiceImpl` | `/rest/resubmission` |
| `ReplayRestServiceImpl` | `/rest/replay` |
| `SchedulerRestServiceImpl` | `/rest/scheduler/**` |
| `DownloadLogFileServiceImpl` | `/rest/logs/**` |
| `BigQueueModuleRestServiceImpl` | `/rest/big/queue/**` |

The beans are defined in `ModuleRestClientAutoConfiguration`.

```properties
# the user for every call; it must exist on each module
rest.module.username=
rest.module.password=

# time limits, in milliseconds
module.rest.connection.readTimeout=300000
module.rest.connection.connectTimeout=300000
module.rest.connection.connectionRequestTimeout=300000
```

The other direction, modules sending data to the dashboard (`ikasan.dashboard.extract.*`), is described in [module integration](../../../docs/module-integration.md). The calls to scheduler agents are in `job-orchestration/rest/rest-module-client`.
