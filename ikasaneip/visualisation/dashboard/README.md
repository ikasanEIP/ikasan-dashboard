![IKASAN](../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Ikasan Visualisation Dashboard

The application itself: the module that builds the runnable jar. The main class is `org.ikasan.dashboard.Application`.

| Package (under `org.ikasan.dashboard`) | Holds |
|---|---|
| `ui` | Views, dialogs and grids, by area, and `ui/layout`, the frame around them |
| `security` | The security filter chain, and what users may see |
| `beans` | The Spring beans that put the application together |
| `cluster` | Leader election, and routing to the leader |
| `cache`, `broadcast` | Module metadata, flow states, and pushing changes to open pages |
| `notification` | Emails |
| `schedule`, `backup` | The Quartz scheduler, and the Solr index backup |
| `internationalisation` | Texts, from `ikasanapp_*.properties` |

Read next:
- [Architectural overview](../../../ARCHITECTURE.md) and [getting started](../../../docs/getting-started.md)
- [All documentation](../../../docs/README.md)
- [Leader election](ZOOKEEPER_LEADER_ELECTION.md), and [flow state cache and Atmosphere](FLOW_STATE_CACHE_AND_ATMOSPHERE_CONFIGURATION.md)

Unit tests are written with [Karibu](https://github.com/mvysny/karibu-testing), which tests Vaadin views without a browser.

Ikasan itself is documented in the core repository, https://github.com/ikasanEIP/ikasan. For Vaadin Flow, see https://vaadin.com/docs.
