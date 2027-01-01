![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Visualisation deep link

| | |
|---|---|
| **Route** | `/visualisationTab/<type>:<name>` |
| **Dashboard class** | `ui/visualisation/view/GraphVisualisationDeepLinkView.java` |
| **How a user gets here** | The "view" links of the home dashboard: of a business stream (`BUSINESS_STREAM:<name>`), of a module (`MODULE:<name>`) and of a flow in the flow status lists (`FLOW:<module>.<flow>`). The scheduler's status widget links to flows in the same way. The links open in a new browser tab. |

The view draws what its link names: a business stream, a module, or a module with one of its flows. It draws with the same component as [`visualisation`](../visualisation/README.md) and has no side menu. A link without a `<type>:<name>` part sends the user to their landing page, and so does a link to a business stream when these [are not active](../../../../../docs/features.md#when-business-streams-are-active).

## Tests

No functional tests cover this view directly.

## Also exercised by

- [`designer`](../designer/README.md): `aStreamShowsItsFlowsInTheColoursOfTheirStates` opens a business stream in this view and checks its heading, description, connection and the colours framing its flows. `theHomeDashboardListsStreamsAndLinksToThem` checks that the home dashboard's link to a stream ends in `visualisationTab/BUSINESS_STREAM:<name>`, without following it.
- [`dashboard`](../dashboard/README.md): `modulesAndAgentsAreListedAndFiltered` checks that a module's "view" link holds the module's name, without following it.

## Not covered

- The view of a module and of a flow (`MODULE:` and `FLOW:` links): only a business stream is opened.
- Access: the view checks no authorities on entry, and it is only opened as an administrator. No test asserts who may open it.
- A link without a name.
