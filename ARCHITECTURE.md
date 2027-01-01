![IKASAN](./ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Architectural overview

How the Ikasan Dashboard hangs together: what it is, what it talks to, how the code is divided, and how data moves through it. Read this first, then follow the links into the area you are working on. The index of all documentation is [docs/README.md](docs/README.md).

- [What the dashboard is](#what-the-dashboard-is)
- [System context](#system-context)
- [Vocabulary](#vocabulary)
- [Modules](#modules)
- [How the application starts](#how-the-application-starts)
- [Storage](#storage)
- [Runtime flows](#runtime-flows)
- [User interface](#user-interface)
- [Security](#security)
- [Clustering](#clustering)
- [Background jobs](#background-jobs)
- [Rules that hold the design together](#rules-that-hold-the-design-together)

## What the dashboard is

Ikasan is an integration platform. Its *modules* are separate applications that run integration *flows*. They are built on the core repository, [ikasanEIP/ikasan](https://github.com/ikasanEIP/ikasan), not on this one. The dashboard is one web application that does two jobs for them:

1. **Operations console for integration modules.** It collects what modules report (wiretapped messages, errors, excluded messages, replay events, metrics, system events, flow states, metadata), makes it searchable, and acts on modules: start and stop flows, change configuration, resubmit or ignore an excluded message, replay events.
2. **Enterprise Scheduler.** It holds *job plans*, starts an instance of each plan on its schedule, decides which jobs may run as events arrive, and tells *scheduler agents* on other hosts to run them.

The property `is.ikasan.enterprise.scheduler.instance` decides whether the second job is on. With `false` the dashboard is the console only. With `true` it is both, except that it has no business streams: `business.stream.enabled=true` [adds them](docs/features.md#when-business-streams-are-active).

## System context

```mermaid
flowchart LR
    user["Operators and administrators"] -->|browser, HTTP and push| dash
    client["REST clients"] -->|"/authenticate, /rest"| dash
    subgraph dash["Ikasan Dashboard (one Spring Boot jar)"]
        ui["Vaadin user interface"]
        rest["REST controllers"]
        sched["Scheduler: context machines"]
    end
    modules["Integration modules"] -->|"harvested events, metadata, flow states"| rest
    dash -->|"flow control, configuration, resubmission, replay"| modules
    agents["Scheduler agents"] -->|"job events"| rest
    sched -->|"jobs, plan instances, job initiation"| agents
    dash --> store[("MongoDB or Solr")]
    dash --> h2[("H2: Ikasan persistence store")]
    sched --> bq[("BigQueue files on local disk")]
    dash <-->|"cluster events"| peers["Other dashboard nodes"]
    dash -.->|"leader election, optional"| zk["ZooKeeper"]
    dash -.-> ldap["LDAP directories"]
    dash -.-> mail["SMTP server"]
```

A scheduler agent is itself an Ikasan module, so it reports to the dashboard in the same way as the others.

## Vocabulary

The code and the screens use different words for the same things.

| In the code | On screen | Meaning |
|---|---|---|
| module | Module | An Ikasan application that runs flows |
| flow, component | Flow | A pipeline in a module, and one step of it |
| wiretap | Wiretap | A copy of a message, taken as it passed a point in a flow |
| exclusion, hospital | Exclusion | A message a flow set aside because it failed. It can be resubmitted or ignored |
| business stream | Business Stream | A drawing of flows from several modules that together serve one purpose |
| context template | Job plan | The definition of a set of jobs, their dependencies and their time window. Plans can hold child plans |
| context instance | Job plan instance | One run of a job plan |
| context machine | (not shown) | The object in memory that drives one job plan instance |
| scheduler job | Job | One thing an agent does or waits for |
| agent | Agent | The Ikasan module that runs jobs on a host |
| job lock | Job lock | A named lock that limits which jobs run at the same time |

## Modules

Everything is under `ikasaneip/`. The arrows show what the main modules use.

```mermaid
flowchart TB
    dashboard["visualisation/dashboard<br/>the application"]
    designer["visualisation/designer<br/>drawing canvas"]
    restdash["rest/rest-dashboard<br/>inbound REST, JWT"]
    restmod["rest/rest-module-client<br/>calls to modules"]
    esb["esb/service<br/>services over the DAOs"]
    subgraph jo["job-orchestration"]
        core["core: context machines, lifecycle"]
        model["model"]
        service["service"]
        provision["provision"]
        notification["notification"]
        broadcast["broadcast"]
        jorest["rest/*: REST in and out"]
        builder["builder"]
    end
    subgraph persistence
        mongo["mongo"]
        solr["solr/solr-client"]
        init["persistence-initialisation"]
    end
    dashboard --> designer
    dashboard --> restdash
    dashboard --> restmod
    dashboard --> esb
    dashboard --> jo
    dashboard --> persistence
```

| Path | What it holds |
|---|---|
| `visualisation/dashboard` | The runnable application: `org.ikasan.dashboard.Application`, the views, security configuration, clustering, caches |
| `visualisation/designer` | The canvas component that the business stream designer and the job plan editor draw on |
| `visualisation/dashboard-dist` | The distribution zip: the dashboard, Solr, H2 and `ikasan.sh` |
| `rest/rest-dashboard` | REST endpoints modules and clients call; the token login |
| `rest/rest-module-client` | The dashboard's calls *to* modules |
| `esb/service` | Services for wiretaps, errors, exclusions, replay, metrics, system events, metadata, written against DAO interfaces |
| `job-orchestration/model` | Job plans, instances, jobs, events, notifications |
| `job-orchestration/builder` | Fluent builders that create job plans in Java |
| `job-orchestration/core` | The context machine, the logic that decides which jobs run, the lifecycle of instances, job locks |
| `job-orchestration/service` | Storing and finding plans, instances and jobs |
| `job-orchestration/provision` | Sending the jobs of a plan to its agents |
| `job-orchestration/notification` | Monitors that watch instances, and what they notify |
| `job-orchestration/broadcast` | Telling open pages, and other nodes, that something changed |
| `job-orchestration/rest/*` | Scheduler REST: `rest-dashboard` inbound, `rest-module-client` to agents, `rest-dashboard-client` to other dashboard nodes |
| `persistence/mongo`, `persistence/solr/solr-client` | The two implementations of the DAOs |
| `persistence/solr/solr-distribution`, `solr-cloud-distribution` | Packaged Solr with the Ikasan configset, standalone and cloud |
| `persistence/persistence-initialisation` | The data a new dashboard starts with |
| `persistence/db-relational` | A Hibernate implementation. **The dashboard does not depend on it** |
| `housekeeping/dashboard`, `quartz` | The housekeeping job, and the base class for services that register Quartz jobs |
| `test-harness` | End-to-end tests (only in the build with the profile `e2e`) |
| `developer` | Maven archetypes and shared images |

Many interfaces (`org.ikasan.spec.*`), and services for security, configuration, topology and system events, come from the core repository as `ikasan-*` jars. The version is `ikasan.core.version` in `ikasaneip/pom.xml`. If a type is not in this repository, look there.

## How the application starts

`Application` is a `@SpringBootApplication`. The other modules join through auto-configuration: each lists its configuration class in `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`. **A new module that supplies beans needs that file.** `spring.factories` no longer registers auto-configurations in current Spring Boot.

In the dashboard module, the beans are mainly in:

| Class | What it sets up |
|---|---|
| `beans/DashboardComponentFactory` | The inbound queue and flow (scheduler on) or a simple module (scheduler off), session handling, the caches, push |
| `beans/IkasanSecurityConfiguration` | Data source, JTA transactions, security and LDAP services |
| `security/SecurityConfiguration` | The HTTP security filter chain |
| `cluster/config/*` | Leader election and the routing to the leader |
| `notification/NotificationConfiguration` | Email |

What happens at start, in order of dependency:

1. H2 is brought up to date by Liquibase (`db-changelog.xml`).
2. `persistence-initialisation` loads the baseline policies, roles, principals and users, once per datastore.
3. Services that extend `AbstractDashboardSchedulerService` register their Quartz jobs.
4. With the scheduler on, and `context.lifecycle.active` true, `ContextInstanceRecoveryManager` rebuilds a context machine for each live instance found in the store.
5. The inbound flow starts, and events from agents are consumed.

## Storage

| Store | Holds | Chosen or placed by |
|---|---|---|
| **MongoDB or Solr** | Everything harvested, metadata, job plans, instances, jobs, users and roles, notification settings | `spring.autoconfigure.exclude`, see below |
| **H2** | The Ikasan persistence store: the tables of the core services that the dashboard uses as an Ikasan module | `datasource.*` |
| **BigQueue** | Files on local disk: the queue of events from agents, and three queues for each instance (inbound, outbound, dead letter) | `scheduled.job.context.queue.directory` |

### Choosing MongoDB or Solr

Both implementations are in the jar and define beans of the same names. **The one you do not want is excluded** with `spring.autoconfigure.exclude`. The shipped `application.properties` excludes `MongoPersistenceAutoConfiguration`, so **Solr is the default**. To use MongoDB, exclude `SolrClientAutoConfiguration` and `SolrInitialisationAutoConfiguration` instead; the file holds that line commented out.

Services depend on the DAO interfaces and never on one store. In MongoDB, all documents are in one collection, told apart by a `type` field. Solr holds them in one core, also with a `type`. Documents expire by retention period; the housekeeping job removes them.

The details are in the [MongoDB](ikasaneip/persistence/mongo/README.md) and [Solr client](ikasaneip/persistence/solr/solr-client/README.md) READMEs.

## Runtime flows

### A module reports an event

```mermaid
sequenceDiagram
    participant M as Module
    participant C as REST controller
    participant S as esb/service
    participant D as MongoDB or Solr
    participant U as Search view
    M->>C: POST /authenticate
    C-->>M: token
    M->>C: PUT /rest/harvest/wiretaps
    C->>S: batch insert
    S->>D: save
    U->>D: search
    D-->>U: results the user may see
```

Modules harvest their own events and send them in batches. The dashboard does not poll for them. See [module integration](docs/module-integration.md).

### A flow changes state

The module calls `PUT /rest/flowStates/cache`. `FlowStateCache` keeps the state, and holds back changes that only repeat (a flow that keeps recovering, for example). `CacheStateBroadcaster` then tells the open pages, which update through server push. See [flow state cache and Atmosphere](ikasaneip/visualisation/dashboard/FLOW_STATE_CACHE_AND_ATMOSPHERE_CONFIGURATION.md).

### An operator acts on a module

The dashboard calls the module's REST API through `rest/rest-module-client`, at the url in the module's metadata, with the credentials `rest.module.username` and `rest.module.password`.

### A job finishes and the next one starts

```mermaid
sequenceDiagram
    participant A as Agent
    participant C as ScheduledProcessEventController
    participant Q as dashboard-inbound-queue
    participant F as Inbound flow
    participant M as Context machine
    participant O as Outbound queue
    A->>C: PUT /rest/event/scheduled
    C->>Q: enqueue
    Q->>F: consume
    F->>M: eventReceived (on commit)
    M->>M: own inbound queue, then job logic
    M->>O: jobs that can now run
    O->>A: initiate the job
```

The queues are on disk, so events that have been accepted survive a restart. See [the scheduler](docs/scheduler.md).

## User interface

The interface is Vaadin Flow: Java on the server, no separate front-end application. Each view is a class with `@Route` in `ui/<area>/view/`, framed by `ui/layout/IkasanAppLayout`, which also builds the side menu. Dialogs, grids and widgets are in `ui/<area>/component/`.

- **Live updates.** Views register with a broadcaster (state changes, cache changes) and update the page through `UI.access`. Push runs over Atmosphere. A view must unregister when it is detached.
- **Texts** come from `ikasanapp_en.properties` and `ikasanapp_ja.properties`. A German file exists, but German is not offered to users.
- **Every view** is described, with its route and class, in the [view documentation](ikasaneip/test-harness/docs/views/README.md). What users can do is summarised in [features](docs/features.md).

## Security

There is one filter chain. Browser users log in on a form; REST clients use a bearer token or HTTP basic. Authorities are named `<area>-read`, `-write` or `-admin`, plus `ALL`. **Being logged in is all the filter chain checks for a view: each view checks authorities itself in `beforeEnter`.** Roles can also limit which modules and job plans a user sees. See [security](docs/security.md).

## Clustering

Several dashboard nodes can share one datastore. One is the **leader**. The design is that the leader runs the context machines and the others, the followers, call it: on a follower, looking up an instance it does not hold gives a `ContextMachineRestImpl`, which passes each call to the leader over REST, so the views work the same on every node.

**Being a follower does not by itself stop a node running instances.** Recovering and starting instances is switched by `context.lifecycle.active` (default `true`), which knows nothing of leadership. Set it to `false` on the nodes that must not run them. Nothing in this repository reacts when leadership moves: no class registers a `LeadershipListener`, so a new leader does not take over the old one's instances until it is started with the lifecycle active. `ContextMachineCache` marks the failover work as still to do.

- **Who leads** is decided by `LeaderElectionService`: `ikasan.dashboard.cluster.provider=zookeeper` elects a leader, `fixed` takes the role from `ikasan.dashboard.cluster.fixed-role`. The code defaults to `zookeeper`; the shipped `application.properties` sets `fixed`, as leader.
- **Keeping pages current on all nodes** is done by the broadcasters in `job-orchestration/broadcast`. Each tells its own node's pages, then the nodes in `ikasan.dashboard.cluster.peer-urls` (`/rest/clusterEvents/*`). A peer that is down does not hold up the others: each has a bounded queue and a circuit breaker.
- **BigQueue files are local to a node.** They are not replicated by the dashboard.

See [context machine clustering](ikasaneip/job-orchestration/CONTEXT_MACHINE_CLUSTER_README.md) (the design; its "Implementation Status" is older than the code, and `ContextMachineRestProxy` there is `ContextMachineRestImpl` in the code) and [ZooKeeper leader election](ikasaneip/visualisation/dashboard/ZOOKEEPER_LEADER_ELECTION.md).

## Background jobs

Quartz runs inside the dashboard, and the Quartz Scheduler view lists its jobs.

| Job | Defined in |
|---|---|
| Housekeeping: removes documents past their retention | `housekeeping/dashboard` |
| Start and end of job plan instances | `ContextInstanceSchedulerServiceImpl` in `job-orchestration/core` |
| LDAP synchronisation, one for each scheduled directory | `LdapDirectorySynchronisationSchedulerService` |
| Business stream notification emails, when [business streams are active](docs/features.md#when-business-streams-are-active) | `BusinessStreamNotificationSchedulerService` |
| Reads what links the flows of business streams, and the names in them, when they are active | `FlowLinkRefreshSchedulerService` |
| Scheduler notification emails | `SchedulerNotificationSchedulerService` |
| Solr index backup (Solr only) | `SolrIndexBackupSchedulerService` |

These schedule the *dashboard's* work. The schedules of jobs in job plans run on the agents.

## Rules that hold the design together

1. **MongoDB and Solr behave the same.** Change both DAOs, and test both.
2. **Views check authorities on entry**, and a deep link needs the same check as the screen that normally shows the data.
3. **State changes go through the context machine.** Changing a stored instance directly leaves the machine in memory out of step.
4. **Do not assume that a context machine is local.** Go through `ContextMachineCache`, which returns the local machine or one that calls the leader.
5. **Agents and modules are separate deployments**, possibly of other versions. The REST payloads are a contract with them.
6. **A change is finished when its tests and their descriptions are.** See [AGENTS.md](AGENTS.md), which applies to people as well.
