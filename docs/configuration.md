![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Configuration

The settings that matter when you develop or deploy the dashboard. It is not a full list: every setting is read with `@Value` or `@ConfigurationProperties`, so search for its name in the source to see its effect.

## Where settings come from

| File | Used |
|---|---|
| `ikasaneip/visualisation/dashboard/src/main/resources/application.properties` | Packed in the jar. Written as an example of an installed node |
| `ikasaneip/visualisation/dashboard-dist/src/main/resources/application.properties` | Goes into the `config` folder of the distribution, where Spring Boot reads it over the packed one |
| `ikasaneip/test-harness/docker/dashboard/*.properties` | What the end-to-end tests change |

The usual Spring Boot rules apply: command line arguments win over environment variables, which win over files. A Spring Cloud Config server can be used too (`spring.config.import=optional:configserver:`).

**Two defaults can differ.** A setting may have one default in the code, used when nothing sets it, and another value in the shipped file. The tables show both where they differ.

## What kind of node it is

| Setting | Code default | Shipped | Effect |
|---|---|---|---|
| `is.ikasan.enterprise.scheduler.instance` | `true` | `true` | `false`: console only, no scheduler |
| `business.stream.enabled` | the opposite of the setting above | not set | Whether [business streams](features.md#when-business-streams-are-active) are active: their screens, their emails, and the job that reads the configuration of the modules for them. **A node that runs the scheduler has none unless this is `true`** |
| `context.lifecycle.active` | `true` | not set | `false`: this node does not recover or start instances by schedule. See [clustering](../ARCHITECTURE.md#clustering) |
| `module.name` | none | `ikasan-dashboard` | The dashboard's own name as an Ikasan module |
| `server.port` | `9090` | `9090` | Change `ikasan.dashboard.extract.base.url` with it |

## Storage

| Setting | Code default | Shipped | Effect |
|---|---|---|---|
| `spring.autoconfigure.exclude` | none | excludes MongoDB | Chooses the store: see [choosing MongoDB or Solr](../ARCHITECTURE.md#choosing-mongodb-or-solr). **Setting it replaces the whole list**, so copy the other entries |
| `mongodb.uri`, `mongodb.database` | database `test` | local, `ikasan` | |
| `mongodb.atlas.search.enabled` | `true` | `false` | `false`: searches use regular expressions, which works on any MongoDB |
| `entity.retention.days` | `30` | not set | MongoDB: days harvested data is kept |
| `scheduler.instance.entity.retention.days` | `90` | not set | MongoDB: days instances are kept |
| `solr.mode` | `standalone` | `standalone` | `cloud` uses `solr.cloud.zk.hosts` instead of `solr.url` |
| `solr.url`, `solr.username`, `solr.password` | empty | local | |
| `solr.retention.days` | `30` | `30` | Solr: days harvested data is kept |
| `solr.scheduler.instance.retention.days` | `90` | not set | Solr: days instances are kept |
| `datasource.*` | none | H2 server on `h2.db.port` | The Ikasan persistence store |
| `scheduled.job.context.queue.directory` | `.` in places | `/opt/data/bigqueue` | The queue files. **Two dashboards on one machine need different folders** |

All MongoDB settings are in its [README](../ikasaneip/persistence/mongo/README.md), and Solr's in the [configuration guide](../ikasaneip/persistence/solr/solr-client/SOLR_CONFIGURATION_GUIDE.md).

## Scheduler

| Setting | Code default | Shipped | Effect |
|---|---|---|---|
| `scheduler.provision.jobs.on.upload` | `true` | not set | Send a plan's jobs to its agents when it is uploaded |
| `context.machine.blacklisted.message.max.retries` | `5` | not set | Retries before an event goes to the dead letter queue |
| `context.machine.error.retry.sleep.interval` | `500` | not set | Milliseconds between them |
| `notifications.enabled` | `true` | `false` | The scheduler's notification monitors |
| `job.context.mapping.configuration.*` | none | commented out | Values for job plan parameters, by plan |
| `context.export.*.token.replace.string` | none | `[[env.name]]` and others | Placeholders put into an exported plan |

## Cluster

| Setting | Code default | Shipped | Effect |
|---|---|---|---|
| `ikasan.dashboard.cluster.enabled` | | `true` | Starts leader election |
| `ikasan.dashboard.cluster.provider` | `zookeeper` | `fixed` | How the leader is chosen |
| `ikasan.dashboard.cluster.fixed-role` | `leader` | `leader` | `fixed` only: `leader` or `follower` |
| `ikasan.dashboard.cluster.fixed.leader-url` | `http://127.0.0.1:9090` | not set | `fixed` only: where a follower finds the leader |
| `ikasan.dashboard.cluster.zookeeper.node-url` | none | not set | This node's own address. Without it followers cannot find the leader directly |
| `ikasan.dashboard.cluster.peer-urls` | empty | an example address | The other nodes. **Empty it for a single node** |

## Modules, email, sessions

| Setting | Code default | Shipped | Effect |
|---|---|---|---|
| `rest.module.username`, `rest.module.password` | none | example | The user for calls to modules and agents |
| `module.rest.connection.*` | | 5 minutes | Time limits of those calls |
| `ikasan.dashboard.extract.*` | | on, to itself | The dashboard's reports about itself |
| `module.metadata.cache.expiry.seconds` | `60` | not set | How long a changed module takes to show |
| `mail.*`, `mail.link.url` | none | placeholders | Mail server, sender, and the start of links in emails |
| `business.stream.flow.links.refresh.cron.expression` | `0 0/5 * * * ?` | not set | When the configuration of the modules is read for the links between flows, and the business streams for [searching them](features.md#finding-a-business-stream), besides at start-up. This is how long a changed module takes to show in **Add connected flows** and **Connection details**, and a stream that another node saved to be found |
| `business.stream.endpoint.*` | none | for the components of Ikasan | How business streams recognise what a component reads or writes. Add [rules](endpoint-rules.md) for components of your own. An installation without the jar's `application.properties` has no rules, and finds no links |
| `server.servlet.session.timeout` | | `7200s` | |
| `banner.text.message` | empty | an example | The environment's name, shown on every page |

Settings that must be changed for security are in [security](security.md#settings-to-change-in-every-deployment).
