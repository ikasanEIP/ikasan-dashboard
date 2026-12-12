![IKASAN](../../../../developer/docs/quickstart-images/Ikasan-title-transparent.png)

# Module designer

| | |
|---|---|
| **Route** | `/moduleDesigner` |
| **Dashboard class** | `ui/visualisation/view/ModuleDesignerView.java` |
| **How a user gets here** | The **Module Designer** item of the side menu, under Administration. The menu offers it, and the view opens, only for users who hold `module-designer-admin` or `ALL`. |

The module designer is a no-code way to build an Ikasan module, one flow at a time; its result is the module's `ModuleMetaData`. It is built in phases, described in the [plan](../../../../developer/docs/module-designer/plan.md). Phase 7 completed the first version; Phase 8 adds importing a deployed module. A design has module properties and flows. The bar above the canvas holds the **Module** button, the flow selector, and **Add Flow**, **Flow Properties** and **Delete Flow**. The canvas shows one flow's drawing at a time. The **Components** palette offers the nine generic component types; double-clicking one asks for the component's properties, then draws it. Components are connected from an output port to an input port, and a connection leaving a router is a route, named by double-clicking it. **Validate** checks the whole design against the rules a module must meet and lists each problem with its flow and where in it; choosing one shows its flow. **File** saves, opens and manages whole designs, stored as `moduleDesign` records; a complete design is stored with the module metadata it makes. **Export** shows the module metadata of a complete design, every flow, and downloads it as `<module name>.json`; a design with problems is not exported, and its problems are listed instead. **Import Module** starts a new, unsaved design from a deployed integration module: its properties and flows, each flow's components laid out in layers from the consumer, and their connections and route names. What the designer cannot show (other component types, the transitions joining them, wiretaps) is left out and listed. **Tidy Flow** puts the shown flow's components where, and at the size, the module view would draw them, using its layout (`IkasanFlowLayoutManager`): 300 apart across, 200 down, 95 x 63 each; one **Undo** puts them back. The canvas toolbar's first button hides the palette on the left, giving its width to the canvas, and shows it again. A router's routes are in the order their components are drawn, top to bottom, in the export as on the canvas. The Phase 4 tests draw a plain box on the canvas through draw2d's command stack, as drawing does; the Phase 5 tests add components through the palette and connect them through draw2d's connect command, as dragging between ports does.

## Tests

41 test methods, 19 scenarios.

### `module/ModuleDesignerIT`

The module designer, phase by phase. Logging in as a persona writes its role and user to the store, and the tests save module designs, so the class is tagged `mutating`. Every design the tests save is named "Harness ..." and is removed before and after the class; every module the import tests register (`PUT /rest/module/metadata`, as a deployed module does) is named `harness-import-...` and is removed before and after the class too. The tests without a persona log in as the harness's configured user. A test waits for the view's `data-shown-flow` attribute to name a flow before drawing on it: the view sets it once that flow's drawing is on the canvas.

#### `theModuleDesignerOpensFromTheAdminMenuForItsAuthority`

Logs in as `access-module-designer`, which holds only `dashboard-read` and `module-designer-admin`, opens the dashboard and chooses **Module Designer** from the Administration menu. The address must end in `moduleDesigner`, and the view must show the title "Module Designer" and the text "Design an Ikasan module one flow at a time, without writing code."

- **Tags:** `moduleDesigner`, `mutating`, `smoke`
- **Persona:** `access-module-designer`

#### `theMenuAndToolbarSitBetweenTheFlowBarAndTheCanvas`

Opens the module designer. The designer's **File** menu and its toolbar must start below the flow bar, and the toolbar must end above the canvas. The shared designer places them for a view that is the designer alone; here they once covered the view's title.

- **Tags:** `moduleDesigner`, `mutating`

#### `aUserWithoutTheAuthorityIsSentToTheDashboard`

Logs in as `access-reader`, which does not hold `module-designer-admin`, and opens `moduleDesigner` by its address. The user must land on the home dashboard ("Flow Status" shown), the module designer must not be on the page, and the menu must not offer its item.

- **Tags:** `moduleDesigner`, `mutating`
- **Persona:** `access-reader`

#### `aNewDesignHasNoFlowUntilOneIsAdded`

Opens the module designer. The view must say "This design has no flow yet. Add one to start drawing.", the flow selector, **Flow Properties** and **Delete Flow** must be disabled and **Add Flow** enabled, the design must be "Design: not saved yet", and the canvas must be empty.

- **Tags:** `moduleDesigner`, `mutating`

#### `anAddedFlowBecomesTheFlowOnTheCanvas`

Adds the flow "Order Intake" and draws a box. The selector must offer that flow only and show it chosen, the no-flow text must be hidden, **Flow Properties** and **Delete Flow** must be enabled, and the canvas must hold the box.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `aFlowNeedsANameNoOtherFlowHas`

**Add Flow** with no name must show "A flow needs a name.". After "Order Intake" is added, adding " order intake " must show "Another flow of this module already has this name.". The selector must still offer "Order Intake" only.

- **Tags:** `moduleDesigner`, `mutating`

#### `switchingFlowKeepsEachFlowsDrawing`

Adds "Order Intake" and draws a box, then adds "Order Dispatch": the canvas must be empty, and two boxes are drawn on it. Choosing "Order Intake" must show its one box only; choosing "Order Dispatch" again must show its two boxes. The selector must offer both flows, in the order they were added.

- **Tags:** `moduleDesigner`, `mutating`

#### `renamingAFlowChangesItsNameInTheSelector`

Adds "Order Intake", draws a box, and with **Flow Properties** renames it "Order Returns", with configuration id `orderReturns`, startup type Manual and a startup comment. The selector must show and offer "Order Returns" only, the box must still be on the canvas, and **Flow Properties** must show the four values entered.

- **Tags:** `moduleDesigner`, `mutating`

#### `deletingAFlowRemovesItAndItsDrawing`

Adds "Order Intake" and "Order Dispatch", each with a box, and deletes "Order Dispatch" (the flow shown), confirming. "Order Intake" must be shown with its box, and be the only flow offered. Deleting it too must leave no flow: an empty canvas, the no-flow text shown, and **Delete Flow** disabled.

- **Tags:** `moduleDesigner`, `mutating`

#### `saveAsStoresTheDesignUnderItsOwnType`

Sets the module's name (`orders-module`), version and description, adds "Order Intake" with a box, and saves with **File > Save as** under "Harness Orders Design" and a description. The notification "Module design saved" must be shown and the view must show "Design: Harness Orders Design". The store must hold a record with the id `Harness Orders Design-moduleDesign`, the type `moduleDesign`, the description, and the harness's user as modifier. Its payload must be format 1, with the module's name and version, and one flow, "Order Intake", whose drawing holds the box.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `aSavedDesignReopensWithEveryFlow`

Draws a box in each of "Order Intake" and "Order Dispatch", shows "Order Intake" again, and saves the design. **File > New** must leave no flow and an unsaved design. **File > Open** of the saved design must show it by name, offer both flows in order, and show "Order Intake" (the flow shown when it was saved) with its box. "Order Dispatch" must have its box, and **Module** must show the module's name and version.

- **Tags:** `moduleDesigner`, `mutating`

#### `saveOverwritesTheOpenDesign`

Saves a design with one flow and a box, then draws a second box, adds "Order Dispatch" and chooses **File > Save**. The store must hold one record of that name. It must have both flows, the first with both boxes, and the second flow as the current one.

- **Tags:** `moduleDesigner`, `mutating`

#### `saveAsNeedsANameNoOtherDesignHas`

Saves a design as "Harness Taken Design". **Save as** with no name must show "A design needs a name.". **Save as** under the same name again must show "A module design with this name already exists. Open it to change it, or choose another name.". The stored design must keep its first description.

- **Tags:** `moduleDesigner`, `mutating`

#### `deletingADesignRemovesItFromTheStore`

Saves a design, then in **File > Manage** deletes it and confirms. The design must leave the list and the store.

- **Tags:** `moduleDesigner`, `mutating`

#### `aDesignNeverAppearsAmongTheModules`

Saves a design whose module and design are both named "Harness Not A Module". No module metadata or business stream record may have that name, or the design's id. The design must be stored.

- **Tags:** `moduleDesigner`, `mutating`

#### `eachPaletteComponentCanBeAddedWithItsProperties` (data-driven)

Adds the flow "Order Intake", double-clicks the scenario's type in the **Components** palette, fills in every property and saves. The figure's id must start `MODULE_COMPONENT:<type>:`. Its user data must hold the kind `COMPONENT`, the scenario's Ikasan component interface, every property entered, and the name as its caption, and no `itemType`. The canvas must show the name as the only caption. The figure must show the scenario's image and have the scenario's ports: a consumer an output only, a producer an input only, every other type both.

- **Tags:** `moduleDesigner`, `mutating`
- **Expectations:** `expectations/module/components.yaml`
- **Scenarios:**
  - `Consumer` (`smoke`): `org.ikasan.spec.component.endpoint.Consumer`, `event-driven-consumer.png`, output
  - `Converter`: `org.ikasan.spec.component.transformation.Converter`, `message-translator.png`, input and output
  - `Translator`: `org.ikasan.spec.component.transformation.Translator`, `message-translator.png`, input and output
  - `Broker`: `org.ikasan.spec.component.endpoint.Broker`, `broker.png`, input and output
  - `Filter`: `org.ikasan.spec.component.filter.Filter`, `message-filter.png`, input and output
  - `Splitter`: `org.ikasan.spec.component.splitting.Splitter`, `splitter.png`, input and output
  - `Single Recipient Router`: `org.ikasan.spec.component.routing.SingleRecipientRouter`, `message-router.png`, input and output
  - `Multi Recipient Router`: `org.ikasan.spec.component.routing.MultiRecipientRouter`, `recipient-list-router.png`, input and output
  - `Producer`: `org.ikasan.spec.component.endpoint.Producer`, `channel-adapter.png`, input

#### `aComponentNeedsANameAndAnImplementingClass`

Adds a flow and double-clicks the Converter in the palette. Saving with a blank name and no class must show "A component needs a name." and "A component needs the class that implements it.". Saving with a name only must still show the second. After **Cancel** the canvas must be empty.

- **Tags:** `moduleDesigner`, `mutating`

#### `doubleClickingAComponentEditsItsProperties`

Adds a consumer, then double-clicks it with the mouse. The dialog must show the properties it was added with. Changing its name, class and invoker configuration id and saving must change them in its user data, keep the description, show the new name as its caption, and leave the one figure on the canvas.

- **Tags:** `moduleDesigner`, `mutating`

#### `componentsConnectFromOutputToInput`

Adds a consumer, a converter and a producer and connects them in that order. The canvas must hold the two connections, each from the first component to the next. The consumer must have an output port only and the producer an input port only, so a connection from the producer cannot be made. Double-clicking the consumer's connection, which does not leave a router, must open no route dialog, and the connection must have no name.

- **Tags:** `moduleDesigner`, `mutating`

#### `aRouterConnectionCanBeNamed`

Adds a single recipient router and two producers, and connects the router to each. Double-clicking a connection and saving with no name must show "A route needs a name.". Naming the routes "europe" and "asia" must store each name, and the kind `TRANSITION`, in the connection's user data, and show both names on the canvas. Double-clicking the first route again must show "europe".

- **Tags:** `moduleDesigner`, `mutating`

#### `componentPropertiesSurviveSaveAndReopen`

Draws a consumer, a multi recipient router and a producer, connects them, names the route to the producer "europe", and saves the design as "Harness Components Design". After **File > New** and **File > Open** of the design, the canvas must hold the same three components and two connections, with the consumer's properties and the route's name, and show the captions "Orders In", "By Region", "Europe Out" and "europe". The stored design's drawing must hold the components and the route, and the consumer's Ikasan component interface.

- **Tags:** `moduleDesigner`, `mutating`

#### `aComponentAddedToOneFlowIsNotInAnother`

Adds a consumer to "Order Intake", then adds "Order Dispatch": its canvas must have no figure and no caption. A producer is added to it. Choosing "Order Intake" must show the consumer and its caption only; choosing "Order Dispatch" again, the producer and its caption only.

- **Tags:** `moduleDesigner`, `mutating`

#### `thePaletteAddsNothingWithoutAFlow`

Opens a new design, which has no flow, opens the **Components** palette and double-clicks the Consumer. No component dialog may open, and the canvas must stay empty.

- **Tags:** `moduleDesigner`, `mutating`

#### `validationListsEachProblemWithItsFlowAndPlace` (data-driven)

Stores the scenario's design as a `moduleDesign` record named "Harness Validation <scenario>", opens it with **File > Open**, and chooses **Validate**. The problems dialog must list exactly the scenario's rows, in order, each with its Flow, Where and Problem.

- **Tags:** `moduleDesigner`, `mutating`
- **Expectations:** `expectations/module/validation.yaml`
- **Scenarios:**
  - `Module without a name or a flow` (`smoke`): "The module needs a name." and "The module needs at least one flow.", both for the module
  - `Two flows with one name`: "Another flow of this module has the same name." for the second flow
  - `Flow without a consumer`: "The flow needs a consumer."
  - `Flow with two consumers`: "The flow has 2 consumers; it needs exactly one."
  - `Component without a name or a class`: "The component needs a name." and "The component needs the class that implements it.", where "Converter without a name"
  - `Converter sending to two components`: "The component sends to 2 components; it can send to one only. Use a router to send to more."
  - `Router routes without a name or with one name`: "The route needs a name." (By Region → B) and "Another route of this router has the same name." (By Region → C)
  - `Component receiving from two components`: "The component receives from 2 components; it can receive from one only."
  - `Components not reached from the consumer`: "The component cannot be reached from the consumer.", for each of the two
  - `Components in a loop`: the router receives from two components and "is part of a loop"

#### `validatingACompleteDesignReportsNoProblems`

Names the module and draws a consumer and a producer, not connected. **Validate** must list two problems: the consumer "must send to another component", and the producer "cannot be reached from the consumer". After the dialog is closed and the two are connected, **Validate** must show "The design is complete: it has no problems." and open no dialog. The drawing validated is the one on the canvas, not yet saved in its flow.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `choosingAProblemOpensItsFlow`

Draws a complete "Order Intake" and an "Order Dispatch" holding only a producer, then shows "Order Intake". **Validate** must list one row: flow "Order Dispatch", where "Flow", "The flow needs a consumer.". Choosing it must close the dialog and show "Order Dispatch", with its producer.

- **Tags:** `moduleDesigner`, `mutating`

#### `savingAnIncompleteDesignKeepsTheDrawingsAndNoMetaData`

Saves a design whose one flow holds only a consumer. It must be saved ("Module design saved"), and the stored payload must hold the drawing, one problem, and no module metadata.

- **Tags:** `moduleDesigner`, `mutating`

#### `savingACompleteDesignStoresItsModuleMetaData`

Draws a consumer, a single recipient router and two producers, connects them, names the routes "europe" and "asia", and saves. The stored payload must have no problem, and module metadata with the module's name, version and type `INTEGRATION_MODULE`; its flow "Order Intake" must have the consumer, the four components in depth-first order with their Ikasan interfaces and classes, and the transitions "default", "europe" and "asia" between them.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `exportDownloadsTheModuleMetaDataWithEveryFlow`

The first version end to end. Names the module (`orders-module`, version 3.0.0). In "Order Intake" draws a consumer, a converter, a single recipient router and two producers, connects them in that order, and names the routes "europe" and "asia". In "Order Returns" draws a consumer sending to a producer. Back on "Order Intake", its five components and four connections must be unchanged. The design is saved, **File > New** is chosen, and the design is opened again. **Export** must show the export in a read-only Ace editor set up as the dashboard's other JSON viewers are (theme `dracula`, mode `json`), in a dialog 90% of the window wide and high (within 1%), with its buttons 10 pixels (within 1) below the editor. Its download must be named `orders-module.json` and hold the JSON the export shows: the module's name, version and type `INTEGRATION_MODULE`, and both flows, each with its components in depth-first order and its transitions ("default", "europe", "asia"). The number of `moduleMetaData` records in the store must be unchanged: exporting records no module.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `exportIsRefusedWhileTheDesignHasProblems`

Draws a consumer alone and chooses **Export**. The problems dialog must open, saying "Only a complete design can be exported. Correct these problems first.", and list the consumer's problem. No export dialog may open and nothing may be downloaded.

- **Tags:** `moduleDesigner`, `mutating`

#### `aComponentIsDrawnInItsImagesProportions`

Adds a consumer. It must be 95 wide and 63 high, the module view's size and the shape of its 1161 x 775 image, and the browser must draw its image in that shape, not stretched square.

- **Tags:** `moduleDesigner`, `mutating`

#### `aComponentCanBeDraggedToANewPlace`

In a new design, adds a flow and a consumer, then drags the consumer with the mouse by 200 right and 100 down: it must move by that much, give or take the canvas snapping it to a guide line. A new design's canvas is read-only until its first flow is added, and it once stayed unable to drag after that; the second flow's consumer must drag too.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `tidyFlowLaysTheFlowOutFromTheConsumer`

Draws a consumer, a single recipient router and two producers in a jumble (Asia's producer above Europe's), connects them with routes "europe" and "asia", and adds a filter nothing reaches. After **Tidy Flow** every component must be 95 x 63, the consumer at 60, 80 and the router at 360, 80; Asia's producer at 660, 80 and Europe's at 660, 280, keeping their order; and the filter in a row underneath, at 60, 480. The three connections must remain. One **Undo** must put every component back where it was, at its old size.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `tidyFlowNeedsAConsumer`

Draws a producer alone and chooses **Tidy Flow**: the designer must say "A flow is tidied from its consumer: add a consumer first." and leave the producer where it is.

- **Tags:** `moduleDesigner`, `mutating`

#### `thePaletteCanBeHiddenToWidenTheCanvas`

With a flow, the palette must show and the toolbar's first button must say "Hide the components". Pressing it must hide the palette, move the canvas left and widen it by more than 200 pixels, keep the button in view, and change its tooltip to "Show the components". Pressing it again must show the palette, put the canvas back exactly as it was, and a component must still add from the palette.

- **Tags:** `moduleDesigner`, `mutating`

#### `everyDialogKeepsItsButtonsInViewAtTheBottomCentre`

Opens each dialog in turn: Import (first, while nothing is drawn, so it does not ask about unsaved changes), Module, Add Flow, a component's properties, a route's name and Save As. Each opens in a full-size window, and the window is then shrunk to 480 pixels high, below most of the dialogs' heights. The test checks four things:
- the middle of the buttons is within 2 pixels of the middle of the dialog;
- they sit less than 40 pixels above its foot;
- none of them is below the dialog's visible edge or the window's;
- the dialog itself does not scroll (only its fields may).

Cancel must then close the dialog.

- **Tags:** `moduleDesigner`, `mutating`

#### `tidyFlowNeedsAFlow`

**Tidy Flow** must be disabled in a design with no flow, and enabled once a flow is added.

- **Tags:** `moduleDesigner`, `mutating`

#### `importOffersTheDeployedIntegrationModules`

Registers an integration module with two flows and a scheduler agent, then chooses **Import Module**. The import dialog must list the integration module with its description and "2" flows, must not list the scheduler agent, and **Import** must stay disabled until a module is chosen.

- **Tags:** `moduleDesigner`, `mutating`

#### `anExportedModuleImportsAsTheDesignItCameFrom`

Draws "Order Intake" (a consumer, a multi recipient router with routes "europe" and "asia", two producers) and "Order Returns" (a consumer and a producer), exports the module and registers the exported JSON with the dashboard, as deploying it would. The design is saved so that importing asks nothing. Importing the module must say "Module ... imported as a new design. Save it to keep it.", show "Design: not saved yet", both flows with "Order Intake" shown, its four components, three connections and both route names, and no list of left-out parts. "Order Returns" must hold its two components and one connection, and the module properties the exported name and version. Exported again, the design must give the same JSON as the first export.

- **Tags:** `moduleDesigner`, `mutating`, `smoke`

#### `importListsWhatTheDesignerCannotShow`

Registers a module whose one flow runs a consumer, a sequencer and a producer with a wiretap, and imports it. A dialog must list, for "Order Intake": the sequencer (no component of its type), the producer (wiretaps are added to a running module, not designed) and the two transitions joining the sequencer. The canvas must hold the consumer and the producer, unconnected.

- **Tags:** `moduleDesigner`, `mutating`

#### `importAsksBeforeDiscardingUnsavedChanges`

Adds a flow without saving and chooses **Import Module**. The designer must ask "Discard Unsaved Changes?"; **Cancel** must keep the design and open no import dialog. Asked again, confirming must open the import dialog.

- **Tags:** `moduleDesigner`, `mutating`

## Also exercised by

- [`access`](../access/README.md): `AccessViewsIT` checks that the menu offers the module designer, and its address opens it, to `access-module-designer` only among the personas.
- [`policyManagement`](../policyManagement/README.md): `AdminGridsIT` checks that `module-designer-admin` is one of the baseline policies.

## Not covered

- The rules a drawing cannot break through the canvas, such as a consumer receiving from a component (a consumer has no input port). The converter's unit test, `ModuleDesignToModuleMetaDataAdapterTest`, covers each rule; the harness covers those a user can meet.
- That the stored and exported module metadata is read by the dashboard's module metadata endpoint, by a running module's reader (`JsonModuleMetaDataProvider`) and by the module view. The same unit test checks all three; the harness checks the exported JSON's content, not those readers.
- Sending an exported module to a dashboard (`PUT /rest/module/metadata`) or deploying it. The designer only downloads the file; the import tests register the module themselves.
- The layout of an imported module, beyond its components and connections being drawn: the converter's unit test, `ModuleMetaDataToModuleDesignAdapterTest`, checks where each component goes.
- The Japanese text of the module designer: the tests run in English. The translation files are checked for missing keys by the audit, not for meaning.
- Dragging a component from the palette onto the canvas: the palette adds by double-click only, and a new component is drawn where the canvas puts every new image. Most tests then put it in place with draw2d's move command; `aComponentCanBeDraggedToANewPlace` drags one with the mouse.
- Drawing a connection by dragging the mouse between ports: the tests connect through draw2d's connect command, which the drag ends in.
- Undoing a change of properties. The properties go back, but the caption keeps the new name until the flow is shown again (the plan accepts this for v1).
- The prompt to save before leaving, or before **New** or **Open**, when the design has unsaved changes. The prompt is the designer's own, shared with the business stream designer.
- A design whose stored payload cannot be read. The view shows "The module design could not be opened." and keeps the design that was open.
- An existing installation upgraded to this version. On every start, `BaselinePolicyTopUpJob` adds any baseline policy the store lacks, so such an installation gets `module-designer-admin`. That is unit-tested (`BaselinePolicyTopUpJobTest`, `DataJobManagerTest`), not tested here: it would need a test that removes the policy and restarts the dashboard.
