![IKASAN](../ikasaneip/developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Features

What the dashboard does for its users, and where each part lives. Each screen has a description in the [view documentation](../ikasaneip/test-harness/docs/views/README.md); this page says how they fit together. Paths are under `ikasaneip/visualisation/dashboard/src/main/java/org/ikasan/dashboard/`.

## Watching integration modules

| Feature | Screen | Code |
|---|---|---|
| Overview: business streams, modules and agents, flows by state, exclusions per day, errors per minute | [Dashboard](../ikasaneip/test-harness/docs/views/dashboard/README.md) | `ui/dashboard` |
| A module and its flows as a diagram | [Visualisation](../ikasaneip/test-harness/docs/views/visualisation/README.md), [by link](../ikasaneip/test-harness/docs/views/visualisationTab/README.md) | `ui/visualisation` |
| Several modules' flows drawn as one business stream | [Designer](../ikasaneip/test-harness/docs/views/designer/README.md) | `ui/visualisation`, `visualisation/designer` |
| Find wiretaps, errors, exclusions and replay events | [Search](../ikasaneip/test-harness/docs/views/Search/README.md) | `ui/search` |
| Everything recorded about one event | [Event life id](../ikasaneip/test-harness/docs/views/eventLifeId/README.md) | `ui/general/component` |

### When business streams are active

A dashboard that runs the scheduler does without business streams. They are active when `is.ikasan.enterprise.scheduler.instance` is `false`. `business.stream.enabled` overrides this either way: set it to `true` in a dashboard that runs the scheduler and is the console of integration modules too. The log says at start-up whether they are active, and by which setting. The code asks `business/stream/BusinessStreamActivation`.

When they are not active:

- The home dashboard does not list them, the menu has no **Designer**, and the visualisation lists the modules only. The address of the designer and a link to a stream lead to the user's landing page.
- The configuration of the modules is not read for them, nothing is kept in memory, and the job `businessStreamFlowLinksRefreshJob` is not there.
- Their [emails](#notifications) are not sent. The log warns of it at start-up when `dashboard.notification` is configured.
- The stored streams stay as they are, and are there again when business streams are switched on.
- The diagrams of modules and flows are not affected.

**When you upgrade from 5.0.0 or earlier**, where business streams were always there: `is.ikasan.enterprise.scheduler.instance` is `true` in the shipped file, so an installation that uses business streams, or sends emails about them, has to add `business.stream.enabled=true`.

### Finding a business stream

The search box of **Business Streams** on the home dashboard finds the streams that have the typed text in them: any part of a name, in upper or lower case. The text needs at least two characters, so that names such as `FX` or `MQ` are found. All the streams the user may see are listed when the box is empty, and also with one character, when a message says that it takes two.

The column **Found in** says what the text is in. It has a line for each type in the table below, so that many flows do not hide a queue. The line names one, and `(+2)` after it says that there are two more. The one named is the name that is the text itself, or else one that begins with the text, or else the first in the alphabet. A pattern that takes the text as the name of a file, queue or topic counts like a name that begins with it.

| Found in | What is searched | Who finds a stream by it |
|---|---|---|
| Stream, Module, Flow | The name of the stream, and of the modules and flows on the diagram | Every user who is listed the stream |
| Queue, Topic, Directory and the like | The places the flows on the diagram use by their [configuration](#how-the-designer-finds-connected-flows). They need not be on the diagram | Users who may see the flow's module |
| File | The file a flow writes, and the pattern of those it takes. The full name of a file finds a flow whose pattern takes it | Users who may see the flow's module |
| Channel | A place that is on the diagram, and that no flow of the stream which the user may see is configured to use | Every user who is listed the stream |
| System | The file name of the image of an external system. The images that come with the dashboard are not searched, and a system has no other name | Every user who is listed the stream |
| Text | What else is written on the diagram | Every user who is listed the stream |

- **Who is listed a stream**: users with access to all modules and business stream administrators are listed every stream. Others are listed those with a flow of a module they may see. This is decided at each search, before the streams are counted.
- Servers, user names and passwords are not searched.
- **The names are in memory**, for all users: `BusinessStreamSearchService` keeps those on the diagrams, without the rest of their JSON, and takes the places and files from the same flows the designer links. Both are read when the dashboard has started and then by the job `businessStreamFlowLinksRefreshJob`, every 5 minutes. A search for a text does not read the streams or the configuration again.
- A stream that is saved, uploaded or deleted in the dashboard is found as it is now. A change made by another node of a cluster, or in the database, is found after the next run of the job.
- The dialogs of the designer and the visualisation search by the name of the stream only.

### How the designer keeps a user's drawing

- **Save stores the stream that is on the canvas.** That is the one that was opened or saved last. A drawing begun with **New** has no name yet, so **Save** asks for one.
- **New, Open and leaving by the menu ask first** when there are changes that are not saved, of whatever kind. A save that was cancelled or failed does not count as saved.
- **A stream is not replaced without a question.** The designer asks when **Save as** is given the name of another stream, when someone else saved the stream after it was opened, and when it was deleted in the meantime. To find out, it compares the stored stream with the one that was opened when the user presses **Save**. Two users who press it at the same moment can still replace each other's stream.
- **A refresh of the page keeps the drawing.** It is still not saved.
- **After the login has expired, the drawing is offered again** once the same user has logged in and opens the designer in the same tab. The same goes for a user who left the designer by typing another address. The user can go on with it or discard it. Another user is not offered it.

The browser keeps the drawing in its session storage, only while there are changes that are not saved, so it is gone when the tab is closed and is not on other computers. The code is in `DesignerCanvas` and `designer-connector-flow.js` of `visualisation/designer`, and the questions are in `ui/visualisation/actions`.

### What can be put on a diagram

- **Images for integrated systems are PNG, JPG, GIF or BMP.** The plus button of the **Integrated Systems** palette stores an image for all users, in the directory `integrated.systems.image.path`. The designer reads the size of an image in Java, which has no support for SVG, so an SVG is refused with a message, like any file that is not an image. The check is of what is in the file, not only of its name.
- **A message channel can have any name**, with colons too, such as `queue:orders.new`.
- **Copy and Paste take an icon with its label and ports**, and a group with what is in it. The connections between the copied icons are copied with them. Each paste is a little further from the original, and one **Undo** takes it back. A copied flow is the same flow a second time: it has the same menu, and the view of the stream shows its state on both icons.
- **A job plan is drawn with the same canvas**, but a job is in its plan once, so its icon is not copied.

An icon has the id `<type>:<name>:<uuid>`, such as `FLOW:orders.Order Intake:fd6c41cf-...`. The type is what is before the first colon and the uuid what is after the last, which `DesignerItemIdentifier` reads. A copy has the type and name of the original and a uuid of its own. The code of the canvas is in `view.js` of `visualisation/designer`.

### How the designer finds connected flows

Double-click a flow in the designer, on its icon or its name, and choose **Add connected flows**. It works from that one flow: the designer adds the flows upstream and downstream of it, and the queues, topics, file locations and other places between them, and what is connected to those flows in turn. **Connection details**, in the same menu, says why each link is there. The code is in `business/stream/link` (what is connected) and `ui/visualisation/adapter/service/ConnectedFlowsCanvasAdapter` (where it goes on the diagram).

It works from the [metadata and configuration the modules sent](module-integration.md#what-modules-send). Two flows are connected when a producer of one and the consumer of the other use the same place:

| Place | The same when these are equal | Read from the component's configuration |
|---|---|---|
| Queue or topic | Broker, name, and whether it is a queue or a topic | `java.naming.provider.url` in `connectionFactoryJndiProperties`, or in `destinationJndiProperties` when the first has none; `destinationJndiName`; `pubSubDomain` |
| Files on an SFTP or FTP server | Server, port and directory, and the consumer can take the producer's files | `remoteHost`, `remotePort`, `username`; `sourceDirectory`, `filenamePattern` and `isRecursive` of a consumer; `outputDirectory` of a producer |
| Local files | The module's host and the directory, and the consumer can take the producer's file | `filePath`, `filenames` and `directoryDepth` of a consumer; `filename` of a producer |
| Kafka topic | Servers and name | `bootstrapServers`, `topicName` |
| Pulsar topic | Servers and name | `serviceUrl`; `topic` of a producer, `topicsPattern` of a consumer |
| Anything else | As your rule says | [Endpoint rules](endpoint-rules.md) for components of your own |

These are [rules](endpoint-rules.md) in `application.properties` (`business.stream.endpoint.*`). An organisation adds its own there, without a change to the dashboard. How files are compared is [described there](endpoint-rules.md#when-files-are-linked) too.

- **A broker is its hosts and ports.** The order of failover hosts, URL options, client ids and credentials make no difference. `localhost` means the module's own host, and `vm://` the module itself.
- **A solid link is certain**: the configuration of both flows says that they use the same place.
- **A dashed link is a suggestion**: the configuration leaves room for doubt. One side does not name its broker, for example, or two flows log in to a file server as different users. Select it and right-click it to accept or remove it.
- **What is not found**: components that take their endpoint from somewhere else, such as code or a file the dashboard does not see. Draw those links by hand.
- **Connection details** also lists the consumers and producers that are not recognised. It shows values of the components' configuration, so it is only for users who may see that: those with `platform_configuration-read`, `-write` or `-admin`.
- A user is offered only flows of modules they may see, and links are not followed through the others.
- **The links are as the modules were configured up to 5 minutes ago.** The dashboard reads the configuration of all modules when it has started, and again every 5 minutes with the job `businessStreamFlowLinksRefreshJob` ([setting](configuration.md#modules-email-sessions)). It keeps only what the rules take from it, once for all users and in memory, so the designer does not read it for each request. On a cluster, each node does this for itself.
- The diagram is drawn once. It does not follow later changes to the modules; choose **Add connected flows** again to add what is new.
- **What is on the diagram is not added again.** A flow is recognised by its module and name. A queue, topic or directory is recognised by its name and the flows it is connected to on the diagram, whether the designer added it or a user drew it. When it could be either of two places with that name, the designer adds a new icon.
- **The diagram never says which server a place is on.** Two queues of one name on different brokers are two icons with the same label; **Connection details** says which is which. When a queue and a topic have the same name, the label says which it is.
- **Refreshing the page keeps the diagram**, with the changes that are not saved. The browser holds these for the same tab only, so save before closing it.

### Moving a business stream to another environment

A stream can be made in one environment and used in others, where the same modules run on other servers and use other brokers.

1. In the designer, choose **File** > **Manage** and press the download icon of the stream. This gives its JSON.
2. In the other environment, open `/visualisation`, which has no menu item. Open **Tools and Visualisations** and press **+** under **Business Streams**. Give the stream a name and a description, which the JSON does not have, and upload the file. A stream that already has this name is replaced.

| On the diagram | In the JSON | Needed in the other environment |
|---|---|---|
| Flow | The names of its module and the flow | A module and flow with the same names. State, errors and configuration are those of the other environment |
| Queue, topic, directory | Its name | Nothing. **Add connected flows** recognises it there, whatever server it is on |
| Connection | What it joins, and whether it is solid or dashed | Nothing. It stays as it was drawn, also when the other configuration makes it more or less certain |
| Integrated system | The name of its image's file | The file, in the directory of `integrated.systems.image.path` |

- The JSON has no broker, server or credential in it, unless a user wrote one in a text or a name.
- A queue or directory with another *name* in the other environment is another place. **Add connected flows** adds it, and leaves the old one for the user to remove.
- Streams saved by a development build of 5.0.1 can have a broker in a label, such as `orders (queue, broker1:61616)`. They are recognised too, but the label stays until a user changes it.

**Configuration ids must be unique across modules.** The dashboard keeps one configuration for each id, so when two modules use the same id the last one to report replaces the other. The links are then wrong for one of them, and the log has a warning that names both.

## Acting on integration modules

- **Control flows**: start, stop, pause and resume a flow, and set how it starts. Module activation is there too.
- **Change configuration** of a module, flow, component or invoker, and manage wiretap triggers.
- **Resubmit or ignore an exclusion**, alone or in bulk. See [Exclusion](../ikasaneip/test-harness/docs/views/exclusion/README.md).
- **Replay** recorded events into a flow.

These are calls to the module's REST API, made when the user acts. See [module integration](module-integration.md#what-the-dashboard-calls).

## Running job plans

Only when `is.ikasan.enterprise.scheduler.instance` is `true`. The code is in `ui/scheduler`, over `ikasaneip/job-orchestration`.

| Feature | Screen |
|---|---|
| Agents, job states and instances at a glance; upload, create, enable, disable, export and delete plans | [Scheduler](../ikasaneip/test-harness/docs/views/scheduler/README.md) |
| One plan: diagram, JSON, instances, jobs, parameters, notifications | [Job plan management](../ikasaneip/test-harness/docs/views/contextTemplateManagement/README.md) |
| Draw a plan's jobs and their dependencies | [Job plan editor](../ikasaneip/test-harness/docs/views/jobTemplateManagement/README.md) |
| One instance: follow it, and hold, release, skip, disable, submit or reset its jobs; its audit and dead letter queue | [Job plan instance](../ikasaneip/test-harness/docs/views/contextInstance/README.md) |
| Active, prepared and completed instances | [Monitoring](../ikasaneip/test-harness/docs/views/contextInstanceMonitoring/README.md) |
| Who holds and who waits for a job lock | [Job locks](../ikasaneip/test-harness/docs/views/jobLockView/README.md) |
| A job's log, by link from an email | [Job log](../ikasaneip/test-harness/docs/views/schedulerJobLogFile/README.md) |

How this works at run time is in [the scheduler](scheduler.md).

## Notifications

- **Scheduler**: emails when a job starts, completes, fails, is overdue, or runs for too long or too short a time (`MonitorType`). Set for each job plan.
- **Business streams**: emails about excluded messages in the flows of a stream, set up with `dashboard.notification`. Only when [business streams are active](#when-business-streams-are-active).

Emails are Thymeleaf templates, sent through `mail.*`. Links in them start with `mail.link.url`. **`notifications.enabled` is `false` in the shipped `application.properties`**, though the code defaults to `true`; it switches the scheduler's monitors.

## Administration

| Feature | Screen |
|---|---|
| Users, groups, roles, policies | [Users](../ikasaneip/test-harness/docs/views/userManagement/README.md), [groups](../ikasaneip/test-harness/docs/views/groupManagement/README.md), [roles](../ikasaneip/test-harness/docs/views/roleManagement/README.md), [policies](../ikasaneip/test-harness/docs/views/policyManagement/README.md) |
| LDAP directories | [LDAP configuration](../ikasaneip/test-harness/docs/views/userDirectories/README.md) |
| Audit: system events | [Audit](../ikasaneip/test-harness/docs/views/adminSearchView/README.md) |
| Downloads of logs and system events | [Support](../ikasaneip/test-harness/docs/views/adminSupportView/README.md) |
| Sessions, and ending them | [Sessions](../ikasaneip/test-harness/docs/views/sessionsView/README.md) |
| The dashboard's own scheduled jobs | [Quartz scheduler](../ikasaneip/test-harness/docs/views/quartzSchedulerView/README.md) |

## For other systems

The same data and operations are open over REST: metrics, metadata, job plan status, provisioning, data sharing. The [REST API reference](../ikasaneip/rest/rest-dashboard/readme.md) describes them, and a running dashboard serves Swagger at `/swagger-ui.html`.

## Languages

English and Japanese. The user chooses at login.
