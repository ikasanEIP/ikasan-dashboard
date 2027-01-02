![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Business stream designer

| | |
|---|---|
| **Route** | `/designer` |
| **Dashboard class** | `ui/visualisation/view/BusinessStreamDesignerView.java` |
| **How a user gets here** | The **Designer** item of the side menu. The menu offers it, and the view opens, only for users who hold business stream administration or `ALL`, and only when business streams [are active](../../../../../docs/features.md#when-business-streams-are-active). |

The designer is a canvas for drawing a business stream: the flows of modules, message channels, integrated systems, shapes and text, joined by connections. From a flow on the canvas it can add the flows connected to it, which it finds from the configuration the modules sent ([how](../../../../../docs/features.md#how-the-designer-finds-connected-flows)), and say why they are connected. Its File menu starts a new stream, opens, saves and manages the stored ones.

## Tests

50 test methods.

### `stream/BusinessStreamIT`

Business streams from end to end: drawing and saving one in the designer, opening and deleting stored ones, the read-only view of a stream, and the list and search of streams on the home dashboard. A fake Ikasan module, `bs-orders`, supplies the flows `Order Intake` (running) and `Order Dispatch` (stopped in error). Every stream the tests create is named "Harness ..." and is removed before and after the class.

Seven more modules are registered before the tests, with the configuration of their consumers and producers. The dashboard reads the configuration by a scheduled job, which runs every two seconds in the harness, and the tests start once **Connection details** shows a link of the last module. Four modules are for the tests of connected flows. `bs-intake` feeds `bs-pricing` by the queue `orders.new`, and `bs-pricing` feeds `bs-billing` by the topic `orders.priced` and by the queue `orders.audit`, for which its configuration does not name the broker. Each writes the address of the same broker in its own way. `bs-elsewhere` consumes from a queue `orders.new` on another broker and from a queue, not a topic, named `orders.priced`.

For the tests of files there is `bs-export`, with a flow that delivers to a directory of an SFTP server and one that writes a local file, and `bs-import`, whose six flows fetch from these and other directories. For the tests of an organisation's own components there is `bs-acme`, whose flow has two producers Ikasan does not have, and `bs-prices`, with two flows that consume from a Kafka topic `prices.published` on different servers. The settings of the harness's dashboard, `docker/dashboard/application-harness.properties`, have a rule for one of the two producers, and say that `files-a` and `files-a.example.com` are the same server.

#### `aStreamDrawnFromFlowsIsSavedAndOpensAgain`

Adds the two flows of `bs-orders` and a message channel to the canvas, connects the first flow to the second, and saves the stream with **Save as** under a name and description. The notification "Business stream saved" must be shown, and the store must hold the stream with its name, description and a diagram of both flows, the channel and the one connection. After a second channel is added, **Save** must store it without asking for a name again. **New** must give an empty canvas, and **Open** of the saved stream must draw both flows, both channels and the connection.

- **Tags:** `stream`, `mutating`, `smoke`

#### `aStreamShowsItsFlowsInTheColoursOfTheirStates`

This test is about the read-only view of a stream ([`visualisationTab`](../visualisationTab/README.md)), not the designer. It writes a stream of the two flows to the store and opens `visualisationTab/BUSINESS_STREAM:<name>`. The view must show the stream's name as a heading, its description and the connection, and frame one flow in the colour of running and the other in the colour of stopped in error. When the module reports `Order Dispatch` running, both frames must take the colour of running. The test puts the state back.

- **Tags:** `stream`, `mutating`

#### `aCopiedFlowIsAFlowLikeAnyOther`

Copies `Price Orders` with the **Copy** and **Paste** buttons and moves the copy away with the mouse. **Add connected flows** of the copy must add three flows and six connections, all of them to the copy and none to the original. On a new canvas, it copies `Order Intake`, saves the stream and opens its read-only view ([`visualisationTab`](../visualisationTab/README.md)), which must frame both icons in the colour of running.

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

#### `aStreamIsFoundByWhatIsInIt`

This test is about the home dashboard ([`dashboard`](../dashboard/README.md)), not the designer. It writes two streams to the store: one with the flow `Price Orders`, and one with the flow `Load Invoices`, a message channel, an external system with an image of its own, and two texts. The grid must have no **Found in** column while nothing is typed. Once the scheduled job has read the streams, each text typed in the search must find the right stream only, and **Found in** must say what the text is in: the name of the stream, its module or its flow, the queue, topic, directory and file name in the configuration of its flow, and the channel, system and text on the diagram. A file name must find the flow whose pattern takes it, and a text of two letters must be searched like a longer one. Technical words of the stored JSON, the name of a server and a password must find nothing.

- **Tags:** `stream`, `mutating`

#### `eachTypeInWhichATextIsFoundHasALine`

This test is about the home dashboard too. It writes a stream to the store with four flows that have "Orders" in their names, and with two texts. The search for "orders" must show five lines in **Found in**: a flow, a directory, a queue, a topic and a text, with how many more flows, queues and texts there are. The text that begins with "Orders" must be the one named, though the other is before it in the alphabet. The search for the name of a queue must show that queue only.

- **Tags:** `stream`, `mutating`

#### `aStreamIsFoundOnceItIsSavedAndNotOnceItIsDeleted`

Draws a flow and a message channel in the designer and saves the stream with **Save as**. The search of the home dashboard must find the stream by the name of the channel. Once the stream is deleted from **Manage**, the same search must not find it.

- **Tags:** `stream`, `mutating`

#### `aUserFindsOnlyTheStreamsOfTheirModules`

This test is about the home dashboard too. It writes two streams to the store, one with a flow of `bs-pricing` and one of `bs-billing`, and one with the flow of `bs-pricing` only. A user whose role has the module `bs-billing` must be listed the first and not the second. They must find it by the name of either flow, which are on the diagram, and by the topic their own module consumes from. They must not find it by the queue that only the configuration of `bs-pricing` names.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-streams-billing`

#### `theFlowsConnectedToAFlowAreAddedToTheDiagram`

Puts `Price Orders` of `bs-pricing` on the canvas and double-clicks it to choose **Add connected flows**. The three connected flows, the two queues and the topic must be added with six connections, and nothing of `bs-elsewhere`. The connection to `orders.audit`, whose broker is not named, must be dashed, and the notification must say how much was added and that dashed links are suggestions. One **Undo** must leave only `Price Orders`, and **Redo** must bring all of it back. Saved and opened again, the stream must have the same labels and connections, with the same one dashed, and choosing **Add connected flows** again must add nothing. Accepting the dashed link from its right-click menu must make it solid, also after the stream is saved and opened once more.

- **Tags:** `stream`, `mutating`, `smoke`

#### `theMenuOfAFlowOpensWithADoubleClick`

Draws a message channel and `Price Orders`. A double-click on the channel must open nothing. One on the flow's icon must open a menu of **Add connected flows** and **Connection details**, and one on its name must open it too. A right-click on the flow must open the menu for the look of the item, without these two.

- **Tags:** `stream`, `mutating`

#### `theBrowserMenuDoesNotOpenOverTheMenuOfTheDesigner`

Right-clicks the name of a flow in the order Windows has: the designer's menu opens under the mouse while the button is down, and the browser is asked for its own menu when the button is released. The test sends that request itself, as other systems make it when the button is pressed. The browser's menu must be refused.

- **Tags:** `stream`, `mutating`

#### `aSuggestedLinkIsRemoved`

Adds the connected flows of `Price Orders` and removes the dashed link to `orders.audit` from its right-click menu. The five other connections and every figure must stay.

- **Tags:** `stream`, `mutating`

#### `whatTheUserDrewIsKeptAndConnected`

Draws a message channel `orders.new` connected to `Price Orders`, both near the left edge of the canvas, and adds the connected flows. The channel must be used for the queue of its name, with the connection the user drew kept as the only one between the two. As there is no room for `Receive Orders` on the left, the diagram must move to the right, with the channel and the flow moved by as much.

- **Tags:** `stream`, `mutating`

#### `connectedFlowsAreAddedToAStreamStoredEarlier`

Writes a stream to the store that holds the icon of `Price Orders` only, without a label or a group and with a port on one side, as streams stored earlier may. Opened in the designer, the flow must take **Add connected flows** like any other: the six connections must be there, and the flow must stay where it was.

- **Tags:** `stream`, `mutating`

#### `filesAreLinkedByServerDirectoryUserAndName`

Adds the connected flows of `Export Orders`, which delivers files to a directory of an SFTP server. The link to the consumer that takes every file as the same user must be solid, although it names the server and directory in another way. The links to the consumer that takes only invoices and to the one that logs in as another user must be dashed, and the consumer of another directory must not be there. On a new canvas, it adds the connected flows of `Write Report`, which writes a `.csv` file. The consumer of `.csv` files must have a solid link, and the consumer of `.xml` files in the same directory must not be there.

- **Tags:** `stream`, `mutating`

#### `componentsOfTheOrganisationAreLinkedByItsRules`

Adds the connected flows of `Publish Prices`, whose producer is recognised only by the rule in the harness's settings. It must have a solid link, through the topic, to the flow that consumes from the topic on the same Kafka servers, and none to the flow that does so on another.

- **Tags:** `stream`, `mutating`

#### `theLinksFollowTheConfigurationOfTheModules`

Registers `bs-moves`, whose flow `Receive` consumes from the queue that `Send Before` produces to, and waits until **Connection details** of `Receive` shows that link. It then registers the module with `Receive` consuming from the queue of `Send After`. The details must come to show the link to `Send After` only, once the scheduled job has run, and **Add connected flows** must add that flow and queue.

- **Tags:** `stream`, `mutating`

#### `aStreamMovedToAnotherEnvironmentIsRecognised`

Registers three modules that sort parcels, with the brokers and the SFTP server of a test environment. `Sort Parcels` writes to a queue `parcels.sorted` on each of two brokers. The test makes a stream with **Add connected flows**, which must have two icons `parcels.sorted`, saves it, and downloads it from **Manage**. The JSON must not name a broker or the file server. The test then registers the same modules with the servers of a live environment and uploads the JSON as a new stream in the tools of the [visualisation](../visualisation/README.md) view. Once **Connection details** shows the live servers, **Add connected flows** on the uploaded stream must say that the diagram has all the connected flows, and must change nothing. When a further flow consumes from the second broker's queue, only that flow and one connection must be added, to the icon that `Load Van` consumes from.

- **Tags:** `stream`, `mutating`

#### `theConnectionDetailsSayWhyFlowsAreLinked`

Chooses **Connection details** on `Export Orders`. The dialog must list its three connections with the place, whether each is certain, and the reason: the user, the names of the files, and what is not known. It must also list the queue the flow consumes from, as not linked. It must have no list of components that are not recognised. The details of `Publish Prices` must list the connection by the rule, the consumer as one without a configuration, and the producer without a rule with the class of its configuration and the names of its properties. No value of these may be in the dialog, in particular no password.

- **Tags:** `stream`, `mutating`

#### `theConnectionDetailsAreForUsersWhoMaySeeConfiguration`

As a user who may draw business streams and may not see the configuration of components, double-clicks `Price Orders`. The menu must have **Add connected flows** only.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-streams-pricing`

#### `aFlowWithoutConnectedFlowsSaysSo`

Chooses **Add connected flows** on `Order Intake` of `bs-orders`, which has no configuration. The notification "No connected flows were found." must be shown, and the canvas must hold that flow only.

- **Tags:** `stream`, `mutating`

#### `onlyFlowsOfTheUsersModulesAreAdded`

As a user whose role has the modules `bs-pricing` and `bs-billing`, adds the connected flows of `Price Orders`. The flows of `bs-billing` must be added, and neither `Receive Orders` of `bs-intake` nor the queue that leads to it.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-streams-pricing`

#### `theDiagramIsStillThereWhenThePageIsRefreshed`

Refreshes the page in the browser, first with an empty canvas, which must be there and empty. It then draws the two flows of `bs-orders`, a connection and an integrated system with an uploaded image, and refreshes without saving. The same figures and connection must be there, the moved flow where it was, and the image must load. After **Save as**, a further change and a refresh, the change must still be there, and **Save** must store it in the same stream without asking for a name. After one more change and a refresh, **New** must ask whether to go on without saving. The emptied canvas must stay empty when the page is refreshed, and take a new message channel.

- **Tags:** `stream`, `mutating`

#### `theDesignerTurnsAwayUsersWithoutBusinessStreamAccess`

Opens `designer` as a user without business stream administration. The user must land on the home dashboard, and no designer canvas may be on the page.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-reader`

#### `anIntegratedSystemIsAddedByDoubleClickingItsImage`

Opens the **Integrated Systems** palette and double-clicks the computer image. A figure for an integrated system must appear on the canvas.

- **Tags:** `stream`, `mutating`

### `stream/DesignerUnsavedWorkIT`

What the designer does so that a drawing is not lost and no other stream is replaced by it ([how](../../../../../docs/features.md#how-the-designer-keeps-a-users-drawing)). Every stream the tests create is named "Kept Work ..." and is removed before each test and after the class. The drawings are made of message channels, by which the tests recognise a stored stream.

#### `aNewDrawingIsNotSavedToTheStreamThatWasOpenBefore`

Saves a stream, chooses **New** and draws a message channel. **Open** must ask about unsaved changes. Once that is cancelled, **Save** must ask for a name, and store the drawing under it. The first stream must be as it was.

- **Tags:** `stream`, `mutating`, `smoke`

#### `afterSaveAsSaveGoesToTheNewStream`

Opens a stream, changes it and stores it under another name with **Save as**. It then closes the list of **Open** without a choice, adds a channel and chooses **Save**. The new stream must have the channel, and the first stream must be as it was.

- **Tags:** `stream`, `mutating`

#### `afterACancelledNewSaveGoesToTheOpenStream`

Changes a saved stream, chooses **New** and cancels at the question. **Save** must store the change in that stream without asking for a name.

- **Tags:** `stream`, `mutating`

#### `everyKindOfChangeIsAskedAboutBeforeItIsDropped`

Opens a stream five times and changes it in another way each time: an icon moved with the mouse, one moved with an arrow key, a connection drawn with the mouse, an icon deleted with the keyboard, and a text edited on the canvas. **New**, **Open** and the **Dashboard** menu item must each ask about unsaved changes, and when that is cancelled the designer must still show the changed drawing. Before the change, **New** must ask nothing.

- **Tags:** `stream`, `mutating`

#### `theMenuAsksEachTimeAndLeavesOnceTheUserGoesOn`

Draws a channel, chooses the **Dashboard** menu item and cancels at the question, twice. The designer must stay with the drawing each time. The third time it goes on, which must leave the designer. Opened again, the designer must be empty and ask nothing.

- **Tags:** `stream`, `mutating`

#### `aCancelledSaveAsIsNotASave`

Draws a channel, chooses **Save as** and cancels. **New** must ask about unsaved changes, and the channel must still be there when that is cancelled. Nothing may be stored.

- **Tags:** `stream`, `mutating`

#### `saveAsAsksBeforeItReplacesAnotherStream`

Gives **Save as** the name of a stored stream. The question must name the stream. When it is cancelled, the stored stream must be as it was and the dialog must still be open. When **Save** is pressed again and the question confirmed, the stream must be replaced.

- **Tags:** `stream`, `mutating`

#### `aStreamThatSomeoneElseChangedIsNotReplacedWithoutAQuestion`

Has the same stream open in two browsers, and saves a change in the other one first. **Save** must say that the stream was changed. When that is cancelled, the other user's change must be stored and **New** must still ask about unsaved changes. When it is confirmed, the stream must be replaced, and a further save must ask nothing.

- **Tags:** `stream`, `mutating`

#### `aStreamThatWasDeletedIsSavedAgainOnlyAfterAQuestion`

Deletes the open stream from **Manage**. **Save** must say that it was deleted. When that is cancelled nothing may be stored, and when it is confirmed the stream must be stored again.

- **Tags:** `stream`, `mutating`

#### `anUploadedImageIsShownAfterARefreshAndToOthers`

Uploads an image from the **Integrated Systems** palette and adds a system with it to the canvas. The browser must be able to load the image after the upload, and after a refresh without a save. Once the stream is saved, the image must also load in a second browser whose designer was open before the upload, and there after a refresh too. The test removes the image.

- **Tags:** `stream`, `mutating`

#### `aDrawingSurvivesTwoQuickRefreshes`

Draws a channel and refreshes the page twice, the second time while the first is still loading. It does so four times, with 0 to 400 milliseconds between the two. The channel must be there each time, and **New** must still ask about unsaved changes.

- **Tags:** `stream`, `mutating`

#### `aDrawingIsOfferedAgainOnceTheUserHasLoggedInAgain`

Changes a saved stream, removes the browser's session and refreshes, which leads to the login page. Once the user has logged in again and opens the designer, a question must name the stream. When the user goes on, the drawing must be there with its change, **New** must ask about unsaved changes, and **Save** must store it in that stream.

- **Tags:** `stream`, `mutating`

#### `aDrawingThatIsDiscardedIsNotOfferedAgain`

Does the same with a new drawing and discards it. The canvas must be empty. It draws another channel and drops it with **New**. When the designer is opened again, nothing may be asked.

- **Tags:** `stream`, `mutating`

#### `aDrawingIsNotOfferedToAnotherUser`

Draws a channel and loses the session. Another user then opens the designer in the same tab. Nothing may be asked, the canvas must be empty, and the drawing must be gone from the browser's storage.

- **Tags:** `stream`, `mutating`
- **Persona:** `access-streams-pricing`, for the second user

### `stream/DesignerItemsIT`

What a user can put on the canvas and change there ([what](../../../../../docs/features.md#what-can-be-put-on-a-diagram)): message channels, copies, shapes, and images for integrated systems. Every stream the tests create is named "Drawn Items ..." and is removed before each test and after the class. Where a test saves and opens a stream, as many figures must be on the canvas as before.

#### `aMessageChannelCanHaveColonsInItsName`

Adds a message channel named `queue:orders.new`. It must be on the canvas with this name, and still there after the stream is saved and opened.

- **Tags:** `stream`, `mutating`

#### `theMenuBarHasTheFileMenuOnly`

Opens the designer. The menu bar must have the **File** menu and no other.

- **Tags:** `stream`, `mutating`

#### `aCopiedChannelIsAChannelLikeAnyOther`

Copies a message channel with the **Copy** and **Paste** buttons. The copy must be a channel of the same name with an id of its own, 20 pixels to the right and below, as big as the original, with its label in the same place and look, and with six ports. A second **Paste** must be 40 pixels away. Two times **Undo** must leave only the original, and **Redo** must bring a whole copy back. Dragged with the mouse, the copy must move with its label while the original stays. A connection drawn with the mouse must join the two, and the copy must be where it was, still connected, after the stream is saved and opened.

- **Tags:** `stream`, `mutating`, `smoke`

#### `connectedItemsAreCopiedWithTheirConnection`

Selects two connected channels, the second with the shift key, and copies them with the keyboard. It moves one of the originals before it pastes with the keyboard: the copy must be beside the place where the original was when it was copied. The two copies must have a connection of their own. **Undo** must take the copies and their connection away, **Redo** must bring them back, and both connections must be there after the stream is saved and opened.

- **Tags:** `stream`, `mutating`

#### `textsAndShapesAreCopiedAsTheyLook`

Copies a rectangle, a triangle, an oval and a circle. Each must give one new shape of the same size, colours and line, 20 pixels away. It also copies a text and edits the copy: the original must keep its words.

- **Tags:** `stream`, `mutating`

#### `theDeleteButtonRemovesAnIconWithItsLabel`

Selects one of two connected channels and presses the **Delete** button above the canvas. Its icon, label and connection must be gone and the other channel must stay. One **Undo** must bring all of it back.

- **Tags:** `stream`, `mutating`

#### `aTriangleIsAddedLikeARectangle`

Adds a rectangle and a triangle from the **Shapes** palette, each after the mouse was at another place on the canvas. The triangle must have the size of the rectangle and no fill either, and be as far from it as the two places of the mouse are. It must be the same after the stream is saved and opened.

- **Tags:** `stream`, `mutating`

#### `theMenuOfACircleChangesItsLine`

Adds a circle and right-clicks it. The menu must have no corner radius, and the line width and line type chosen in it must be those of the circle, also after the stream is saved and opened.

- **Tags:** `stream`, `mutating`

#### `onlyAnImageTheDesignerCanShowIsTaken`

Opens the upload of the **Integrated Systems** palette and presses **Save**, which must ask for an image. It then chooses an SVG, a text file, and an SVG whose name ends in `.png`. Each must be refused with a message that names the types that can be used, and **Save** must ask for an image again. The directory of the images must be as it was. A PNG chosen in the same dialog must be saved, and the browser must be able to load it on the canvas. The test removes the image.

- **Tags:** `stream`, `mutating`

## Also exercised by

Nothing else.

## Not covered

- Dragging an item from a palette to the canvas: the tests add items with a double-click.
- An image that cannot be written to the directory: `BusinessStreamIntegratedSystemUploadDialogTest` of the dashboard covers it without a browser, and each type of image that can be used.
- Adding a flow of a scheduler agent from the **General** palette.
- A save that fails because the store does not answer: `BusinessStreamSaveTest` of the dashboard covers it without a browser.
- Two users who save the same stream at the same moment: the designer does not prevent that one replaces the other.
- What the right-click menus of labels change, the corner radius of a shape, and the arrows a connection's menu offers.
- Searching the streams as a business stream administrator who may not see every module, and a stream saved by another node of a cluster: `BusinessStreamAccessTest` and `BusinessStreamSearchServiceTest` cover them without a browser.
- Connected flows by Pulsar topics, default brokers, files of subdirectories, and mistakes in the settings of the endpoint rules: the tests of `business/stream/link` and `ConnectionDetailsAdapterTest` cover them without a browser.
- A dashboard in which business streams are not active: `BusinessStreamsNotActiveTest` and `BusinessStreamActivationTest` of the dashboard cover it without a browser.
- The Designer menu item: the tests open the route directly, and `expectations/access/views.yaml` does not list this view.
