![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Business stream designer

| | |
|---|---|
| **Route** | `/designer` |
| **Dashboard class** | `ui/visualisation/view/BusinessStreamDesignerView.java` |
| **How a user gets here** | The **Designer** item of the side menu. The menu offers it, and the view opens, only for users who hold business stream administration or `ALL`. |

The designer is a canvas for drawing a business stream: the flows of modules, message channels, integrated systems, shapes and text, joined by connections. Its File menu starts a new stream, opens, saves and manages the stored ones.

## Tests

7 test methods.

### `stream/BusinessStreamIT`

Business streams from end to end: drawing and saving one in the designer, opening and deleting stored ones, the read-only view of a stream, and the list of streams on the home dashboard. A fake Ikasan module, `bs-orders`, supplies the flows `Order Intake` (running) and `Order Dispatch` (stopped in error). Every stream the tests create is named "Harness ..." and is removed before and after the class.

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
- The right-click menus of connections, labels and shapes.
- The Designer menu item: the tests open the route directly, and `expectations/access/views.yaml` does not list this view.
