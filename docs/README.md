![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Documentation

Start with the [architectural overview](../ARCHITECTURE.md), then [getting started](getting-started.md).

## Guides

| Read | For |
|---|---|
| [Architectural overview](../ARCHITECTURE.md) | How the application hangs together |
| [Getting started](getting-started.md) | Building, running and testing it on your machine |
| [Features](features.md) | What the dashboard does for its users, and where the code is |
| [The scheduler](scheduler.md) | Job plans, instances and context machines at run time |
| [Module integration](module-integration.md) | What modules and agents send, and what the dashboard calls on them |
| [Endpoint rules](endpoint-rules.md) | Linking flows by components of your own in business streams |
| [Security](security.md) | Login, authorities, and limiting what a user sees |
| [Configuration](configuration.md) | The settings that matter, and their defaults |

## Working on the code

| Read | For |
|---|---|
| [AGENTS.md](../AGENTS.md) | The rules of this repository, for people and AI agents |
| [Project map](../skills/reference/project-map.md) | Where things are, and what to run after changing them |
| [Build and run](../skills/build-and-run/SKILL.md) | Build rules, and what to do when a build fails |
| [Change the user interface](../skills/change-the-dashboard-ui/SKILL.md) | Views, dialogs, texts |
| [Change persistence or REST](../skills/change-persistence-or-rest/SKILL.md) | DAOs and endpoints |
| [Change the scheduler](../skills/change-the-scheduler/SKILL.md) | Job plans and context machines |
| [Test harness](../ikasaneip/test-harness/README.md) | The end-to-end tests |
| [View documentation](../ikasaneip/test-harness/docs/views/README.md) | Each view, and what is tested |

## Reference by area

**Scheduler**
- [Context machine](../ikasaneip/job-orchestration/docs/ContextMachine.md)
- [Context machine clustering](../ikasaneip/job-orchestration/CONTEXT_MACHINE_CLUSTER_README.md) (design document)
- [Job lock cache](../ikasaneip/job-orchestration/core/README.md)
- [Error retries and the dead letter queue](../ikasaneip/job-orchestration/core/ErrorRetriesAndDeadLetterQueue.md)
- [Job plan builders](../ikasaneip/job-orchestration/builder/readme.md)
- [Provisioning a job plan](../ikasaneip/job-orchestration/provision/provision-context.md)
- [Maven archetypes](../ikasaneip/developer/mvn-archetype/Readme.md) for job plans and deployments

**Persistence**
- [MongoDB](../ikasaneip/persistence/mongo/README.md)
- [Solr](../ikasaneip/persistence/solr/readme.md), the [Solr client](../ikasaneip/persistence/solr/solr-client/README.md), its [configuration](../ikasaneip/persistence/solr/solr-client/SOLR_CONFIGURATION_GUIDE.md) and [moving to SolrCloud](../ikasaneip/persistence/solr/solr-client/SOLR_CLOUD_MIGRATION_GUIDE.md)
- SolrCloud distribution: [deployment](../ikasaneip/persistence/solr/solr-cloud-distribution/src/main/resources/DEPLOYMENT.md) and [configuration](../ikasaneip/persistence/solr/solr-cloud-distribution/src/main/resources/CONFIGURATION.md)
- [Hibernate implementation](../ikasaneip/persistence/db-relational/HIBERNATE_IMPLEMENTATION_GUIDE.md) (not used by the dashboard)

**REST**
- [Dashboard REST API](../ikasaneip/rest/rest-dashboard/readme.md)
- [Module REST client](../ikasaneip/rest/rest-module-client/Readme.md)
- [Data sharing](../ikasaneip/solution-design/IKASAN_ESB_DATA_SHARING.md)

**Running it**
- [Distribution](../ikasaneip/visualisation/dashboard-dist/README.md)
- [ZooKeeper leader election](../ikasaneip/visualisation/dashboard/ZOOKEEPER_LEADER_ELECTION.md)
- [Flow state cache and Atmosphere](../ikasaneip/visualisation/dashboard/FLOW_STATE_CACHE_AND_ATMOSPHERE_CONFIGURATION.md)

Ikasan itself (modules, flows, components) is documented in the core repository, [ikasanEIP/ikasan](https://github.com/ikasanEIP/ikasan).
