![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Endpoint rules

The business stream designer [links flows](features.md#how-the-designer-finds-connected-flows) by the queues, topics and files their consumers and producers use. It reads these from the configuration the modules sent. An endpoint rule says which properties of a configuration to read. The rules are read only when [business streams are active](features.md#when-business-streams-are-active).

The rules are settings in the dashboard's `application.properties`. Those for the components of Ikasan are in the file inside the jar. **For components of your own, add rules to the `application.properties` of your installation.** No change to the dashboard or to your modules is needed.

## Write a rule

1. In the designer, double-click a flow with your component and choose **Connection details**. Under **Consumers and producers that are not recognised** are the names a rule needs: the class of the configuration and its properties.
2. Add the rule to `config/application.properties`. Give it a name of your own, here `acme-sftp-producer`:

   ```properties
   business.stream.endpoint.rules.acme-sftp-producer.used-by=producer
   business.stream.endpoint.rules.acme-sftp-producer.configuration-class=com.acme.*SftpDropConfiguration
   business.stream.endpoint.rules.acme-sftp-producer.type=file
   business.stream.endpoint.rules.acme-sftp-producer.server=sftpServer, sftpPort
   business.stream.endpoint.rules.acme-sftp-producer.user=sftpLogin
   business.stream.endpoint.rules.acme-sftp-producer.directory=dropFolder
   business.stream.endpoint.rules.acme-sftp-producer.file-name=targetFile
   ```
3. Restart the dashboard. The log names the rules it uses, and says what is wrong with the others.
4. Open **Connection details** again. The component has moved to **Connections**, with the place the rule found.

A mistake does not keep the dashboard from starting. The rule with the mistake is left out, the log says what is wrong, and **Connection details** says that there are mistakes.

On a cluster, give every node the same rules.

Every key below follows `business.stream.endpoint.rules.` and the name of the rule. The name has letters, digits and dashes. Where a key takes several values, separate them with commas.

## Which components a rule is for

Give at least one of these. When there are several, all must be true.

| Key | The rule is for a component when |
|---|---|
| `configuration-class` | The class of its configuration is this, or one of these. `*` stands for any text |
| `component-class` | The class of the component is this, or one of these. `*` stands for any text |
| `properties` | Its configuration has all of these properties. `name=value` asks for that value, `name!=value` for any other or none |
| `used-by` | It is a `consumer`, or a `producer`. Leave it out for both. Not enough on its own |

Modules send the name of a class, and not its interfaces or parent classes. To cover the classes that extend one of yours, use `*` or the `properties` they all have.

Many consumers of Ikasan are of the class `ScheduledConsumer`, so the class of the configuration tells more than the class of the component.

Your rules are tried before the dashboard's, in the order of the settings. The first that finds a place is used.

**To change a rule of the dashboard**, set the key that is to differ under that rule's name. The rest of the rule stays as it is.

## Where the component reads or writes

The value of each key is the **name of a property** in the configuration, not the value itself. For an entry of a map write `property[key]`, for example `jndi[java.naming.provider.url]`.

| Key | The property that has |
|---|---|
| `server` | The host, and in second place the port: `host, port` |
| `server-url` | The address of the server, or a list of them. Of several properties, the first with a value is used |

**For files**, with `type=file` or no type:

| Key | The property that has |
|---|---|
| `directory` | The directory |
| `user` | The name of the user who logs in |
| `file-name` | The name of the one file it writes or takes. It may have the directory in it |
| `file-pattern` | For a consumer, the regular expression for the names of the files it takes, or a list of them |
| `subdirectories` | For a consumer, whether it reads the directories below too: `true`, or a depth above 1 |

Without `server` and `server-url`, the files are on the module's own host.

**For anything else**:

| Key | Meaning |
|---|---|
| `type` | The kind of place: `queue`, `topic`, `kafka-topic`, `pulsar-topic`, or a name of your own such as `bucket` or `FIX session`. Only places of the same kind are linked. This is the one key whose value is not the name of a property |
| `destination` | The property that has its name, or a list of names |
| `destination-pattern` | For a consumer, the property that has a regular expression for the names |

For a kind of your own, leave out `server` and `server-url` only when the name is enough to know the place, as for a bucket. Flows are then linked by the name alone.

Properties with a credential cannot be used: those the module marks as masked, and those with a name such as `password` or `secret`.

More examples are the [dashboard's own rules](../ikasaneip/visualisation/dashboard/src/main/resources/application.properties), which are written the same way.

## Names of one server

The dashboard compares the names of servers as text. When modules use different names for one server, list them:

```properties
business.stream.endpoint.same-server.files=files1, files1.acme.com, 10.1.2.3
business.stream.endpoint.same-server.pulsar=pulsar1:6650, pulsar1:6651
```

The last part of the key is a name of your own for the server. In the list, a name without a port is for every port. The first name of a list is the one the diagram shows.

## Modules that do not name their broker

When the configuration of a JMS component has no provider URL, its links are only suggested. If you know the broker, say so:

```properties
business.stream.endpoint.default-brokers.samples.modules=sample-*
business.stream.endpoint.default-brokers.samples.broker=tcp://broker1:61616
```

Here `samples` is a name of your own for the entry. The first entry for a module is used. A provider URL in the configuration comes before it.

## When files are linked

A producer and a consumer of files are compared like this:

| | Solid link | Dashed link | No link |
|---|---|---|---|
| Server and port | The same | | Different |
| Directory | The same | The producer's is inside the consumer's, and the consumer reads directories below | Different |
| User | The same | Different, or not known | Different, with a directory relative to the user's home |
| File names | The consumer takes every file (`.*`), or the name of the producer's file matches | The name of the producer's file is not known, or the consumer's pattern is not given or not valid | The name of the producer's file does not match |

The SFTP and FTP producers of Ikasan get the name of the file with each message, so the dashboard never knows it. Their links to a consumer with a narrower pattern than `.*` are always dashed.

Patterns are regular expressions for the whole name, as in Ikasan: `.*\.csv`, not `*.csv`.

## What cannot be recognised

- **Pulsar consumers that list their topics.** Ikasan modules leave this property out of what they send. Consumers with a `topicsPattern` are recognised.
- **Kafka producers.** Ikasan has none, so yours needs a rule. The consumer is recognised.
- **Local files on a shared drive.** A path is compared together with the host of the module, so modules on different hosts are not linked.
- **Places that are not in the configuration**, for example in code or in a file of the module. Draw those links by hand.
