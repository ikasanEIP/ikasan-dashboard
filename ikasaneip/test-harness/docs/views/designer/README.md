![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Business stream designer

| | |
|---|---|
| **Route** | `/designer` |
| **Dashboard class** | `ui/visualisation/view/BusinessStreamDesignerView.java` |
| **How a user gets here** | The **Designer** item of the side menu. The menu offers it, and the view opens, only for users who hold business stream administration or `ALL`. |

The designer is a canvas for drawing a business stream: the flows of modules, message channels, integrated systems, shapes and text, joined by connections. From a flow on the canvas it can add the flows connected to it, which it finds from the configuration the modules sent ([how](../../../../../docs/features.md#how-the-designer-finds-connected-flows)). Its File menu starts a new stream, opens, saves and manages the stored ones.

## Tests

13 test methods.

### `stream/BusinessStreamIT`

Business streams from end to end: drawing and saving one in the designer, opening and deleting stored ones, the read-only view of a stream, and the list of streams on the home dashboard. A fake Ikasan module, `bs-orders`, supplies the flows `Order Intake` (running) and `Order Dispatch` (stopped in error). Every stream the tests create is named "Harness ..." and is removed before and after the class.

The tests of connected flows register four more modules, with the configuration of their consumers and producers. `bs-intake` feeds `bs-pricing` by the queue `orders.new`, and `bs-pricing` feeds `bs-billing` by the topic `orders.priced` and by the queue `orders.audit`, for which its configuration does not name the broker. Each writes the address of the same broker in its own way. `bs-elsewhere` consumes from a queue `orders.new` on another broker and from a queue, not a topic, named `orders.priced`.

#### `aStreamDrawnFromFlowsIsSavedAndOpensAgain`

Adds the two flows of `bs-orders` and a message channel to the canvas, connects the first flow to the second, and saves the stream with **Save as** under a name and description. The notification "Business stream saved" must be shown, and the store must hold the stream with its name, description and a diagram of both flows, the channel and the one connection. After a second channel is added, **Save** must store it without asking for a name again. **New** must give an empty canvas, and **Open** of the saved stream must draw both flows, both channels and the connection.

- **Tags:** `stream`, `mutating`, `smoke`

#### `aStreamShowsItsFlowsInTheColoursOfTheirStates`

This test is about the read-only view of a stream ([`visualisationTab`](../visualisationTab/README.md)), not the designer. It writes a stream of the two flows to the store and opens `visualisationTab/BUSINESS_STREAM:<name>`. The view must show the stream's name as a heading, its description and the connection, and frame one flow in the colour of running and the other in the colour of stopped in error. When the module reports `Order Dispatch` running, both frames must take the colour of running. The test puts the state back.

- **Tags:** `stream`, `mutating`

#### `saveAsNeedsANameAndADescription`

Puts a message channel on the canvas and chooses **Save as**. Saving with nothing typed must show "A business stream name must be provided!". Saving with a name only must show "A business stream description must be provided!".

- **Tags:** `stream`, `mutating`

#### `aStreamIsDeletedFromManage`

Writes a stream to the store and chooses **Manage**, which must list it. Pressing its delete icon must ask for confirmation, and the stream must still be stored at that point. Once confirmed, the stream must leave the list and the store.

- **Tags:** `stream`, `mutating`

#### `theHomeDashboardListsStreamsAndLinksToThem`

This test is about the home dashboard ([`dashboard`](../dashboard/README.md)), not the designer. It writes a stream to the store and opens the dashboard. The **Business Streams** widget must list the stream, a filter text must leave it as the only row, and its "view" link must end in `visualisationTab/BUSINESS_STREAM:<name>`. The link is not followed.

- **Tags:** `stream`, `mutating`

#### `theFlowsConnectedToAFlowAreAddedToTheDiagram`

Puts `Price Orders` of `bs-pricing` on the canvas and chooses **Add connected flows** from its right-click menu. The three connected flows, the two queues and the topic must be added with six connections, and nothing of `bs-elsewhere`. The connection to `orders.audit`, whose broker is not named, must be dashed, and the notification must say how much was added and that dashed links are suggestions. One **Undo** must leave only `Price Orders`, and **Redo** must bring all of it back. Saved and opened again, the stream must have the same labels and connections, with the same one dashed, and choosing **Add connected flows** again must add nothing. Accepting the dashed link from its right-click menu must make it solid, also after the stream is saved and opened once more.

- **Tags:** `stream`, `mutating`, `smoke`

#### `aSuggestedLinkIsRemoved`

Adds the connected flows of `Price Orders` and removes the dashed link to `orders.audit` from its right-click menu. The five other connections and every figure must stay.

- **Tags:** `stream`, `mutating`

#### `whatTheUserDrewIsKeptAndConnected`

Draws a message channel `orders.new` connected to `Price Orders`, both near the left edge of the canvas, and adds the connected flows. The channel must be used for the queue of its name, with the connection the user drew kept as the only one between the two. As there is no room for `Receive Orders` on the left, the diagram must move to the right, with the channel and the flow moved by as much.

- **Tags:** `stream`, `mutating`

#### `connectedFlowsAreAddedToAStreamStoredEarlier`

Writes a stream to the store that holds the icon of `Price Orders` only, without a label or a group and with a port on one side, as streams stored earlier may. Opened in the designer, the flow must take **Add connected flows** like any other: the six connections must be there, and the flow must stay where it was.

- **Tags:** `stream`, `mutating`

#### `aFlowWithoutConnectedFlowsSaysSo`

Chooses **Add connected flows** on `Order Intake` of `bs-orders`, which has no configuration. The notification "No connected flows were found." must be shown, and the canvas must hold that flow only.

- **Tags:** `stream`, `mutating`

#### `onlyFlowsOfTheUsersModulesAreAdded`

As a user whose role has the modules `bs-pricing` and `bs-billing`, adds the connected flows of `Price Orders`. The flows of `bs-billing` must be added, and neither `Receive Orders` of `bs-intake` nor the queue that leads to it.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-streams-pricing`

#### `theDesignerTurnsAwayUsersWithoutBusinessStreamAccess`

Opens `designer` as a user without business stream administration. The user must land on the home dashboard, and no designer canvas may be on the page.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-reader`

#### `anIntegratedSystemIsAddedByDoubleClickingItsImage`

Opens the **Integrated Systems** palette and double-clicks the computer image. A figure for an integrated system must appear on the canvas.

- **Tags:** `stream`, `mutating`

## Also exercised by

Nothing else.

## Not covered

- The **Shapes** palette (rectangle, triangle, oval, circle) and text labels.
- Adding a flow of a scheduler agent from the **General** palette.
- Uploading an image for a new integrated system.
- The right-click menus of labels and shapes, and the arrows a connection's menu offers.
- Connected flows by file location: `ConnectedFlowsCanvasAdapterTest` and the tests of `business/stream/link` cover them without a browser.
- The Designer menu item: the tests open the route directly, and `expectations/access/views.yaml` does not list this view.
