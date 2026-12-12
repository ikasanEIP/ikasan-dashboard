# Module Designer: plan and progress

A no-code Ikasan module creator for the dashboard. This document is the plan, the record of decisions and the progress log. It is the only copy kept current: **update it in the same piece of work as the code.**

Paths are relative to `ikasaneip/` unless they start with `/` or with `ikasaneip/`.

## 1. Status

Read this first. A box is ticked only when the thing was done and, for tests, run and seen to pass.

| Phase | What | Code | Unit tests | Harness MongoDB | Harness Solr | Docs | Audit | Finished |
|---|---|---|---|---|---|---|---|---|
| 0.1 | Plan in the repository, named in `AGENTS.md` | n/a | n/a | n/a | n/a | ☑ | ☑ | 2026-12-10 |
| 0.2 | draw2d spike, results recorded in section 6 | n/a | n/a | n/a | n/a | ☑ | n/a | 2026-12-10 |
| 1 | Authority, guarded empty view, menu, access matrix | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 2 | The `moduleDesign` record in MongoDB and Solr | ☑ | ☑ | n/a | n/a | ☑ | ☑ | 2026-12-10 |
| 3 | Hooks in the designer module | ☑ | n/a | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 4 | Shell, module properties, flows one at a time, save / open / manage | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 5 | Generic palette, component properties, connections, route names | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 6 | Converter, validation, Validate action | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 7 | Export and download. **v1 complete** | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 8 | Import a deployed integration module | ☑ | ☑ | ☑ | ☑ | ☑ | ☑ | 2026-12-11 |
| 9 | Wiretaps: dropped (section 3, "Wiretaps are not designed") | n/a | n/a | n/a | n/a | n/a | n/a | 2026-12-11 |
| 10+ | Later phases (section 5, "Later phases") | | | | | | | |

## 2. How to resume

1. Read the status table above and the last entry in section 7, "Session notes".
2. Read `/AGENTS.md` at the repository root and the skill for the work in hand.
3. Run the audit to see the starting state:
   ```bash
   cd ikasaneip/test-harness && mvn -q exec:java -Dexec.args="audit"
   ```
4. If a phase with harness tests is finished, run its test class once to confirm the starting state (from `ikasaneip/`):
   ```bash
   mvn -Pall,e2e verify -pl test-harness -Dit.test=ModuleDesignerIT
   ```
5. Continue at the first unticked box. Check section 6 for open questions that block it.
6. Before stopping: tick what was finished, add a session note saying what was run and what was not, and record any decision made.

## 3. Purpose and decisions

### Purpose

The dashboard has a draw2d designer (route `designer`) used to draw business streams, and it already renders deployed modules read-only from `ModuleMetaData`. There is no way to *create* a module visually. The **Module Designer** is a new view where a user builds a module flow by flow, drawing components and transitions on a canvas, and the dashboard generates an `org.ikasan.spec.metadata.model.ModuleMetaData` from it ([upstream 5.1.x](https://github.com/ikasanEIP/ikasan/blob/5.1.x/ikasaneip/spec/metadata/src/main/java/org/ikasan/spec/metadata/model/ModuleMetaData.java)).

The work is expected to be dropped and resumed several times. It is cut into small phases that each end finished: code, unit tests, harness tests on both datastores, test READMEs, clean audit.

### Decided by Mick (2026-12-10)

| Topic | Decision |
|---|---|
| Access | A new dedicated authority, plus `ALL` |
| Storage | A separate "module design" record in MongoDB and Solr; never shown as a running module |
| Output | An Export action in the view downloads the `ModuleMetaData` JSON. No new REST endpoint in v1 |
| Palette | Generic component types first; concrete catalogue and configuration forms in later phases |
| Canvas | **One flow at a time.** The canvas never shows the whole module; the user picks which flow to work on, because rendering and managing a whole module would get too busy |
| Plan | Documented in the project structure so later sessions can refer to it (this document) |
| Tests | Everything built gets tests in the test harness |
| Module type | **Integration modules only.** Scheduler agents are never designed here (decided 2026-12-10, after Phase 4) |
| Wiretaps are not designed | **Phase 9 is dropped** (decided 2026-12-11). In Ikasan a wiretap is a trigger added to a running module from the dashboard, and a decorator's configuration id is that trigger's id; the builder cannot declare one. A design therefore holds no wiretaps, the export has no decorators, and import lists a deployed module's wiretaps as left out |

### Defaults taken in the plan (2026-12-10; approved with the plan, change by saying so)

1. **One authority**, `module-designer-admin`, not a read/write/admin triplet.
2. **Harness persona** `access-module-designer` holds `dashboard-read` + `module-designer-admin`. Every existing persona holds `dashboard-read`; a user with only the new authority would land on `noaccess` (`DashboardContextNavigator`), which has no menu.
3. **Design name and module name are separate.** Save As names the design; the module name is a module property. Two designs may describe one module.
4. **Strict graph in v1:** a component may have only one incoming connection (the existing renderer duplicates merged targets).
5. **Open and Manage of saved designs are in v1** (Phase 4), because the `Designer` shell requires those functions.
6. **A new design has no flows.** The canvas is read-only until the first flow is added.
7. **Undo does not cross flows.** Switching flow clears the undo history.
8. **Sequencer is out of scope**: no image, and neither the upstream JSON provider nor the dashboard renderer supports it.

### Facts the design rests on (checked 2026-12-10)

- The dashboard builds against ikasan `5.1.1-SNAPSHOT` (`pom.xml:376`, `ikasan.core.version`). The `org.ikasan.spec.metadata.model.*` interfaces come from the `ikasan-spec-metadata` jar and match upstream 5.1.x method for method.
- The generic editor is its own module, `visualisation/designer` (`org.ikasan.designer.Designer`, `DesignerCanvas`, vendored draw2d JS under `src/main/resources/META-INF/resources/frontend/org/ikasan/draw2d/`). `BusinessStreamDesignerView` is the pattern for a view built on it.
- Gaps in the generic editor that this work must fill:
  - `Designer.designerCanvas` is private with no getter; the toolbar takes no extra items.
  - Canvas JSON can only be fetched through the Save path, not on demand (needed to switch flows).
  - No `$connector` function changes an existing figure's `userData` or label.
  - The command-stack listener is registered only inside `importJson` (`designer-connector-flow.js:1259`), again on every import. A canvas that never imported reports no edits.
  - The double-click, click and right-click handlers (`designer-connector-flow.js:588-612`) do not guard a null `event.figure`.
  - The double-click handler in the business stream view is an empty stub; no properties dialog exists anywhere.
  - `addLabelToFigure` wraps figure and label in a group and brings it to the front; child labels are not saved in canvas JSON. `userData` is saved on figures and connections.
- `JsonModuleMetaDataProvider.describeModule` (ikasan-topology jar) needs a live module, so the designer serialises with its own Jackson 3 mapper; `deserialiseModule(String)` is reused in tests.
- `ModuleDraw2DAdapter` (the existing read-only renderer) needs a consumer, an implementing class on every element, an outgoing transition on every non-producer, no cycles, and one of nine component types. Exported metadata must satisfy it.
- Module metadata and business streams use the record name as id in one shared id space (the `ikasan` collection / the Solr core). A design must not use a bare name as its id.
- The audit only sees `@Route` classes under `visualisation/dashboard/src/main/java`, with a literal route equal to the docs folder name. It does not scan this document.
- Existing harness model: `test-harness/src/main/java/org/ikasan/testharness/pages/DesignerPage.java` and `test-harness/src/test/java/org/ikasan/testharness/it/stream/BusinessStreamIT.java`. They add from the palette by a real double-click, connect and move through draw2d commands in `evaluate`, and assert the stored record with `Seeder.dump`.

## 4. Design

### The design model: a module, its flows, one canvas each

The server holds the open design as a small model, `ModuleDesignModel`:

- **Module properties**: `moduleName`, `description`, `version`, `moduleType`. Edited in a dialog opened from a toolbar button. Not drawn.
- **Flows**: an ordered list. Each has an id (uuid), `flowName`, `configurationId`, `flowStartupType`, `flowStartupComment`, and **its own canvas JSON**.
- **Current flow**: the one on the canvas.

A flow bar above the canvas holds the flow selector and the Add, Properties and Delete flow buttons. Nothing about the module or the flow is a figure; the canvas holds only that flow's components and transitions.

**Switching flow** (also Add and Delete): fetch the canvas JSON of the current flow into the model, then `setCanvasJson` + `importJson` the chosen flow's canvas (the import clears the canvas and its undo history), then re-apply captions on `canvasInitialised`. Edit events that arrive between asking for the switch and `canvasInitialised` are ignored: the clear sends them. Every flow starts from an imported (possibly empty) canvas, so edit events fire from the first change.

### The canvas (one flow)

| Thing | Figure | Id | `userData` |
|---|---|---|---|
| Component | `Image` (`DesignerCanvas.addImageFigure`) | `MODULE_COMPONENT:<Type>:<uuid>` | `kind`, `componentType` (interface FQN), `componentName`, `implementingClass`, `description`, `configurationId`, `invokerConfigurationId`, `caption` |
| Transition | connection | draw2d's own | `kind`, `transitionName`, `caption` |

- Names never go into figure ids (`DesignerItemIdentifier` splits on `:`).
- Do not use the `userData` key `itemType`: the shared JS treats it as a scheduler item.
- Ports: consumer has an output port only, producer an input port only, all others both (`ImageBuilder.withLeftPort()` / `withRightPort()`).
- `caption` is the visible text, re-applied after every import because child labels are not saved in canvas JSON.

### Conversion

A pure Java converter, unit-testable without a browser:

- `FlowCanvasToFlowMetaDataAdapter.convert(flow)` turns one flow's properties and canvas JSON into a `FlowMetaData` plus problems.
- `ModuleDesignToModuleMetaDataAdapter.convert(ModuleDesignModel)` runs it for every flow and returns `ModuleDesignConversion(ModuleMetaData, List<ModuleDesignProblem>)`. Each problem names its flow. It never throws for a design error.
- It builds `org.ikasan.topology.metadata.model.{ModuleMetaDataImpl, FlowMetaDataImpl, FlowElementMetaDataImpl, TransitionImpl}` (already a dashboard dependency) and emits elements and transitions depth-first from the consumer, with the consumer also in `flowElements`, as `JsonFlowMetaDataProvider` does.
- The nine `componentType` strings (the spec interface names: Consumer, Producer, Converter, Translator, Broker, Filter, Splitter, SingleRecipientRouter, MultiRecipientRouter) come from `ModuleDraw2DAdapter.manageFlowElement`.

### Validation (blocks Validate and Export, never Save)

- Module: name required; at least one flow.
- Flow: name required and unique in the module.
- Component: name required and unique in its flow; implementing class required.
- Consumer: exactly one per flow, no incoming, exactly one outgoing.
- Producer: no outgoing.
- Converter, Translator, Broker, Filter, Splitter: exactly one outgoing, exported as `default`.
- Routers: at least one outgoing; each route name non-blank and unique per router.
- Graph: no cycles; all components reachable from the consumer; one incoming at most.

Problems are shown in a dialog with a grid (Flow, Where, Problem) so the harness can assert each row. Choosing a row switches to that flow.

### Persistence

- Record `type = "moduleDesign"`, id `<name>-moduleDesign`.
- Fields, the same in both stores, with **no new Solr field**: `id`, `type`, `moduleName` = design name, `flowName` = description, `payload` = envelope, `timestamp`, `modifiedBy`.
- Envelope:
  ```json
  { "formatVersion": 1,
    "module": { "moduleName": "", "description": "", "version": "", "moduleType": "" },
    "flows": [ { "id": "", "flowName": "", "configurationId": "", "flowStartupType": "", "flowStartupComment": "", "canvas": [] } ],
    "currentFlowId": "",
    "moduleMetaData": null,
    "problems": 0 }
  ```
- Interfaces `ModuleDesign`, `ModuleDesignDao`, `ModuleDesignService` (+ `ModuleDesignServiceImpl`) in `esb/service`, package `org.ikasan.esb.service.module.design`, beside the business stream service. `persistence/mongo` already depends on `ikasan-esb-service`; `persistence/solr/solr-client/pom.xml` gains that dependency.
- `MongoModuleDesignDaoImpl` (uses `MongoTemplate`) modelled on `MongoBusinessStreamMetadataDaoImpl`; `SolrModuleDesignDaoImpl extends SolrDaoBase` modelled on `SolrBusinessStreamMetadataDaoImpl`.
- Beans beside the business stream ones in `MongoPersistenceAutoConfiguration` (~466), `SolrClientAutoConfiguration` (~339) and `EsbServiceAutoConfiguration`.

### Names

| Item | Value |
|---|---|
| Route / docs folder | `moduleDesigner` |
| View | `org.ikasan.dashboard.ui.visualisation.view.ModuleDesignerView`, root id `moduleDesignerView` |
| Menu item | `moduleDesignerMenuItem`, after `businessStreamDesignerMenuItem` in `IkasanAppLayout` (253-257, visibility 311-312) |
| Authority | `SecurityConstants.MODULE_DESIGNER_ADMIN = "module-designer-admin"`; same name as the policy in `policies.json` |
| Translation keys | `menu-item.module-designer`, `label.` / `button.` / `tooltip.` / `notification.` / `header.` / `error.module-designer.*`, in `ikasanapp_en.properties` and `ikasanapp_ja.properties` |
| Flow bar ids | `moduleDesignerFlowSelect`, `moduleDesignerAddFlowButton`, `moduleDesignerFlowPropertiesButton`, `moduleDesignerDeleteFlowButton` |
| Other ids | prefix `moduleDesigner`, e.g. `moduleDesignerModulePropertiesButton`, `moduleDesignerValidateButton`, `moduleDesignerExportButton`, `moduleDesignerComponentNameField`, `moduleDesignerProblemsGrid`, `moduleDesignerPaletteConsumer` |
| Harness | page object `pages/ModuleDesignerPage`; tests `it/module/ModuleDesignerIT`, tags `moduleDesigner`, `mutating` |

## 5. Phases

**Every phase ends with**, in this order (`skills/keep-the-test-harness-current/SKILL.md`, then `skills/document-the-tests/SKILL.md`):

1. javac compile loop for the harness (`skills/build-and-run/SKILL.md`).
2. Install the changed modules, then the dashboard jar: `mvn -Pall install -pl visualisation/dashboard -DskipTests` (about ten minutes; the harness runs the installed jar).
3. The phase's single test classes on MongoDB, then again with `-Dharness.env=compose-solr`. Seed once, then `HARNESS_SKIP_BASELINE=true`. No full run without asking.
4. View README, index row and the totals in `test-harness/docs/views/README.md` and `test-harness/README.md`; new ids in "Selectors and dashboard ids".
5. The audit: `cd test-harness && mvn -q exec:java -Dexec.args="audit"`.
6. This document: tick the phase in the status table with the date, and add a session note saying what was and was not run.

### Phase 0: the plan in the repository, then the draw2d spike (no production code)

**0.1 The plan in the project.** This document, and a row naming it in `/AGENTS.md`. The audit checks that every path `AGENTS.md` names exists.

**0.2 Spike** on the existing `designer` route canvas, through the browser console or a throwaway `page.evaluate`:

- Importing a second canvas JSON replaces the first cleanly (or needs `clear` first), and the undo history can be cleared afterwards.
- `draw2d.command.CommandAttr` with `userData` works and can be undone.
- A child `Label` with a `BottomLocator` or `ManhattanMidpointLocator` renders and moves with its parent.
- What `event.figure` is when a child label is double-clicked.
- `addImageFigure` keeps a free-form `userData` object.
- A typed-port connection is always stored output to input.

Record the results in section 6. Fallback if child labels misbehave: separate `Label` figures tracked by id in `userData`.

### Phase 1: authority, guarded empty view, menu, access matrix

- **Create** `ModuleDesignerView`: `@Route(value = "moduleDesigner", layout = IkasanAppLayout.class)`, `beforeEnter` with `ComponentSecurityVisibility.hasAuthorisation(ALL_AUTHORITY, MODULE_DESIGNER_ADMIN)` else `DashboardContextNavigator.navigateToLandingPage(event)` (pattern: `BusinessStreamDesignerView.java:472-488`). Unit test `ModuleDesignerViewTest` beside `BusinessStreamViewTest`.
- **Modify** `SecurityConstants.java`, `IkasanAppLayout.java`, both translation files, `persistence/persistence-initialisation/src/main/resources/baseline-security/policies.json` (104 → 105 policies).
- **Harness data**: `data/personas.yaml` (`access-module-designer`); `expectations/access/views.yaml` (view row with marker `#moduleDesignerView`, new persona scenario); `expectations/admin/grids.yaml` (policy count and row).
- **Tests** in `ModuleDesignerIT`:
  - `theModuleDesignerOpensFromTheAdminMenuForItsAuthority` (`smoke`)
  - `aUserWithoutTheAuthorityIsSentToTheDashboard` (`@LoginAs("access-reader")`)
- **Also run**: `AccessViewsIT`, `AdminGridsIT`, `PoliciesIT`.
- **Docs**: new `docs/views/moduleDesigner/README.md`; views 28 → 29; access README scenario list; `docs/views/policyManagement/README.md` policy count.

### Phase 2: the `moduleDesign` record (no UI)

- Everything under "Persistence" in section 4.
- **Unit tests** `MongoModuleDesignDaoImplTest` and `SolrModuleDesignDaoImplTest` (scaffolds: the business stream DAO tests). Each asserts save, find by id, find all returns only this type, overwrite by name, delete, and no clash with a `moduleMetaData` record of the same name.
- **Check and record**: whether the Search view or any `findAll` can surface the new type.
- Install `esb/service`, `persistence/mongo`, `persistence/solr/solr-client`. No harness test yet (nothing reaches it); the audit still runs.

### Phase 3: hooks in the designer module (no visible change)

- `Designer.java`: `getDesignerCanvas()`, `addCanvasAction(Component...)`, a way to mark the design edited (flow and module property changes are not canvas edits).
- `DesignerCanvas.java`: `exportJson(SerializableConsumer<String>)` (canvas JSON on demand), `setUserData(String identifier, String userDataJson)`, `restoreCaptions()`, following `setBackgroundColor` (line 659). No `clearHistory()`: an import already empties the history (spike).
- `designer-connector-flow.js`: `findFigureOrLine`, `setUserDataOnFigure` (through `CommandAttr`), `applyCaption` (a child `Label` on a `BottomLocator` for images, `ManhattanMidpointLocator` for connections), `restoreCaptions`; in the double-click, click and right-click handlers, a null guard and a label mapped to its parent figure; a register-once guard on the command-stack listener; remove the stray `debugger;` statements (connector 515 and 539, `view.js` 227).
- The business stream view relies on none of the label behaviour; its double-click handler is empty.
- **For Phase 4** (checked 2026-12-10): `importJson` adds to the canvas, it does not replace it. A flow switch is `clear()`, then `setCanvasJson` + `importJson`, then `restoreCaptions()`. The register-once listener survives `clear()` (one move after clear + import sends one edit event). The JSON the server receives from a mouse event names the figure in `identifier`.
- **Regression only**: `BusinessStreamIT` and `JobPlanEditorIT` on both datastores, since they share this JS.

### Phase 4: shell, module properties, flows one at a time, save / open / manage

- **Create** under `ui/visualisation/`:
  - `model/designer/ModuleDesignModel`, `ModuleDesignFlow`; `adapter/service/ModuleDesignEnvelope` (model ⇄ envelope JSON).
  - `component/ModuleDesignerFlowBar` (selector and the three flow buttons), `ModuleDesignerModuleDialog`, `ModuleDesignerFlowDialog`.
  - `actions/ModuleDesign{Open,SaveAs,Manage}Function`; `component/ModuleDesign{SaveAs,Open,Manage}Dialog` (from the `BusinessStream*` equivalents, with ids).
- **View**: `new Designer(open, this, saveAs, manage, imagePath)` with the flow bar above it. Read-only canvas while there is no flow. Flow switch as described under the design model. `SaveFunction.save` receives the current flow's canvas, puts it in the model and writes the envelope through `ModuleDesignService`. File > New resets the model (check `Designer.java:132`). Open restores the flow that was current when saved.
- **Unit test** `ModuleDesignEnvelopeTest`: model → JSON → model.
- **Tests** (stored record asserted with `Seeder.dump(List.of("moduleDesign"))`; "Harness ..." designs cleaned in `@BeforeAll`; flow canvases drawn with a plain shape until Phase 5 adds components):
  - `aNewDesignHasNoFlowUntilOneIsAdded`
  - `anAddedFlowBecomesTheFlowOnTheCanvas`
  - `aFlowNeedsANameNoOtherFlowHas`
  - `switchingFlowKeepsEachFlowsDrawing`
  - `renamingAFlowChangesItsNameInTheSelector`
  - `deletingAFlowRemovesItAndItsDrawing`
  - `saveAsStoresTheDesignUnderItsOwnType`
  - `aSavedDesignReopensWithEveryFlow`
  - `saveOverwritesTheOpenDesign`
  - `deletingADesignRemovesItFromTheStore`
  - `aDesignNeverAppearsAmongTheModules`

### Phase 5: generic palette, component properties, connections, route names

- **Create** `component/ModuleDesignerComponentDialog`, `ModuleDesignerTransitionDialog`; a "Components" palette with the nine types, reusing the `IMAGE` constants in `ui/visualisation/model/flow/*` (`SingleRecipientRouter.IMAGE` is private: make it public). Palette pattern: `createGeneralPalette`, `BusinessStreamDesignerView.java:129-239`.
- Images, in `visualisation/dashboard/src/main/resources/META-INF/resources/frontend/images/`: `event-driven-consumer.png`, `channel-adapter.png` (producer), `message-translator.png` (converter and translator), `broker.png`, `message-filter.png`, `splitter.png`, `message-router.png` (single recipient), `recipient-list-router.png` (multi recipient).
- Adding a component opens the dialog first, then `addImageFigure` with `userData` in the JSON, then `restoreCaptions()`. Double-click opens the dialog for the figure's `kind`. Only connections leaving a router open the route-name dialog.
- **Tests**:
  - `eachPaletteComponentCanBeAddedWithItsProperties` (data-driven, `expectations/module/components.yaml`)
  - `aComponentNeedsANameAndAnImplementingClass`
  - `doubleClickingAComponentEditsItsProperties`
  - `componentsConnectFromOutputToInput` (reuse `DesignerPage.connectJobs`)
  - `aRouterConnectionCanBeNamed`
  - `componentPropertiesSurviveSaveAndReopen`
  - `aComponentAddedToOneFlowIsNotInAnother`

### Phase 6: converter, validation, Validate action

- **Create** in `adapter/service/`: `FlowCanvasToFlowMetaDataAdapter`, `ModuleDesignToModuleMetaDataAdapter`, `ModuleDesignConversion`, `ModuleDesignProblem`, `ModuleMetaDataJson`; `component/ModuleDesignerProblemsDialog`. Save now fills `moduleMetaData` and `problems` in the envelope.
- **Unit tests** (fixtures in `src/test/resources/data/moduleDesigner/`): one per validation rule; a two-flow module; the output round-trips through `JsonModuleMetaDataProvider.deserialiseModule`, through a mapper set up like `MetaDataController` (`rest/rest-dashboard`, lines 70-96), and through `ModuleDraw2DAdapter.adapt`. Assert parsed content, not text (Jackson 3 orders properties differently).
- **Tests**:
  - `validatingACompleteDesignReportsNoProblems`
  - `validationListsEachProblemWithItsFlowAndPlace` (data-driven, `expectations/module/validation.yaml`, designs seeded with `Seeder.load`)
  - `choosingAProblemOpensItsFlow`
  - `savingAnIncompleteDesignKeepsTheDrawingsAndNoMetaData`
  - `savingACompleteDesignStoresItsModuleMetaData`

### Phase 7: export and download

- **Create** `component/ModuleDesignerExportDialog`: read-only preview and a download `Anchor` built as in `BusinessStreamManageDialog`. Export covers the whole module, every flow. It validates first and shows the problems dialog when there are errors.
- **Tests** (download pattern: `AuditIT.java:95`):
  - `exportDownloadsTheModuleMetaDataWithEveryFlow`
  - `exportIsRefusedWhileTheDesignHasProblems`
- Fill the README's "Not covered" section honestly. **v1 is complete here.**
- **End-to-end check for v1:** create a design with two flows; in the first draw consumer → converter → router → two producers; switch to the second and draw consumer → producer; switch back and see the first unchanged; save, reopen, export. The downloaded JSON parses with `JsonModuleMetaDataProvider.deserialiseModule` and holds both flows as drawn; the same test class passes on MongoDB and Solr; the count of `moduleMetaData` records is unchanged; the audit's OUT OF DATE list is empty and each TO LOOK AT item is reported.

### Phase 8: import a deployed integration module

Decided by Mick (2026-12-11): the import offers **every deployed integration module**, as the module view and the business stream designer list them; and it **starts a new, unsaved design**, asking first when the open design has unsaved changes.

- **Create** in `adapter/service/`:
  - `FlowMetaDataToFlowCanvasAdapter`: one flow's metadata to a `ModuleDesignFlow` with its canvas. Not `ModuleDraw2DAdapter`, which adds synthetic nodes.
  - `ModuleMetaDataToModuleDesignAdapter`: a module to `ModuleDesignImport(ModuleDesignModel, List<String> leftOut)`.
- **Create** `component/ModuleDesignerImportDialog`: the grid `moduleDesignerImportGrid` of integration modules (name, description, number of flows), and the buttons `moduleDesignerImportConfirmButton` and `moduleDesignerImportCancelButton`.
- **The flow bar** gets **Import Module** (`moduleDesignerImportButton`).
- **Mapping:**
  - Module name, description and version; each flow's name, configuration id, startup type and comment.
  - Each flow element whose `componentType` is one of the nine types becomes a component with its properties.
  - Each transition between two imported components becomes a connection. A transition leaving a router keeps its name as the route name.
- **Left out, and listed to the user** (`moduleDesignerImportNotes`):
  - Elements of any other type, such as a sequencer or a type of the module's own.
  - Transitions to or from them.
  - Decorators (wiretaps): not designed, see "Wiretaps are not designed" in the decisions.
- **Layout:** layers by distance from the consumer, left to right, one row per component in a layer. Components the consumer does not reach go in a last layer.
- **After the import:**
  - The design is new and unsaved: no design name, and marked edited.
  - Its first flow is shown.
- **Unit tests** `ModuleMetaDataToModuleDesignAdapterTest`:
  - each mapping and each left-out case;
  - a module exported by Phase 6's converter imports back to the same components, connections and route names.
- **Tests** in `ModuleDesignerIT` (modules registered through `PUT /rest/module/metadata`, named "harness-import-...", removed before and after):
  - `importOffersTheDeployedIntegrationModules`
  - `anExportedModuleImportsAsTheDesignItCameFrom`
  - `importListsWhatTheDesignerCannotShow`
  - `importAsksBeforeDiscardingUnsavedChanges`

### Later phases (outlined; detail them here when reached)

8. **Import a deployed integration module**: detailed in "Phase 8" below.
9. ~~**Decorators**~~: dropped 2026-12-11. Wiretaps belong to a running module, not to its design (section 3).
10. **Concrete component catalogue**: a catalogue resource (type, display name, implementing class, configuration class, image, parameters) driving extra palettes and generated configuration forms; export a `ConfigurationMetaData` list in the shape `PUT /rest/configuration/metadata` parses. The builder's component list is `org.ikasan.builder.component.ComponentBuilder` in the `ikasan-builder` jar.
11. **Polish**: read-only preview of the whole module through the existing module visualisation; copy a flow; highlight the figure for a selected problem; captions after undo.

### Risks

- Swapping canvases on flow switch, and the caption and `CommandAttr` JS, are unproven until the spike.
- Fetching canvas JSON is asynchronous: a flow switch or Save must finish reading the current flow before anything else changes the model.
- Phase 3 touches JS shared with the business stream designer and the job plan editor; their test classes are the safety net.
- Undo of a properties change leaves a stale caption until the next import (accepted for v1).
- Large envelopes go into Solr's text-indexed `payload`; module metadata already does, but it is untested at size.

## 6. Decisions log and open questions

### Decisions

| Date | Decision | Why |
|---|---|---|
| 2026-12-10 | The decisions and defaults in section 3 | Agreed when the plan was approved |
| 2026-12-10 | One flow on the canvas at a time; no module or flow figures | Mick: the whole module on one canvas would be too busy to render and manage |
| 2026-12-10 | Canvas JSON is the source of truth for a flow; metadata is derived by a pure converter | One thing to save, undo stays consistent, converter testable without a browser |
| 2026-12-10 | Designs stored in the existing `payload` field as an envelope | No Solr schema change and no configset copy |

### Open questions

- ~~**For Mick: how do existing installations get the new policy?**~~ Done 2026-12-10, option (b): `BaselinePolicyTopUpJob` (an `EveryStartupDataJob`, run by `DataJobManager` on every start after the baseline loader, not recorded, a failure logged without stopping the dashboard) adds each policy in `policies.json` the store lacks, and touches no role. A deleted policy would come back, but the dashboard cannot delete policies. Unit tests: `BaselinePolicyTopUpJobTest` 6/6, `DataJobManagerTest` 14/14. No harness test (it needs a dashboard restart). The original question: (found 2026-12-10, Phase 1). The baseline security job (`BaselineSecurityDataLoader`) runs once per installation; `DataJobManager` marks it complete and never runs it again. So `module-designer-admin` in `policies.json` reaches new installations and the harness, but an installation upgraded to this version does not get it, and only `ALL` users can open the module designer there until an administrator creates a policy named `module-designer-admin` in Policy Management. Options: (a) document that step in the release notes; (b) add a small data job that adds missing baseline policies. Nothing else waits on this; recommended: (b), as its own small change, because the same will be true of any later new policy. **Decided by Mick 2026-12-10: (b).**
- ~~Phase 2: can the Search view or any `findAll` surface a record of the new type?~~ Answered 2026-12-10, from the code: no.
  - Module metadata, business stream and Search queries are all limited to their own types; Search takes the types the user chose. The only untyped query, `search(Set<String> identifiers, ...)` in both general DAOs, matches exact ids, which are event ids.
  - Housekeeping leaves designs alone: MongoDB's `removeExpired` only removes records with a positive `expiry` (designs have none), and Solr's skips `expiry:-1`, which Solr designs carry.
- ~~Phase 4: what File > New does in `Designer`~~ Answered 2026-12-10: it only cleared the canvas. `Designer.addNewListener(Runnable)` now tells the view, which empties the design and makes the canvas read-only.

### Spike results (Phase 0.2, 2026-12-10)

**How it was run.** In headless Chromium (the harness's Playwright 1.63), on a static page that loads the vendored scripts in the order `DesignerCanvas` loads them and calls `designerConnector.initLazy`, with a stand-in `$server` that records the calls the canvas makes. It was not run inside the dashboard: the harness's dashboard container did not answer, and Docker could not restart it (see the session notes). The checks are about draw2d and the connector, which the page loads unchanged. The throwaway script was not kept in the repository.

| Question | Result | What it means for the design |
|---|---|---|
| Does a figure keep a free-form `userData` given at creation? | Yes (`userData` is in draw2d's setter and getter whitelists) | Components carry their properties from the moment they are added |
| Does `CommandAttr(figure, {userData})` work and undo? | Yes: set, undo restores the old value, redo re-applies | Properties changes go through the command stack (Phase 3 `setUserDataOnFigure`) |
| Does `userData` on a connection work and get saved? | Yes, set by `CommandAttr` and written by `draw2d.io.json.Writer` | Route names live in connection `userData` |
| Are child labels saved in canvas JSON? | No (no children in the written JSON; none after import) | Captions are re-applied after every import (`restoreCaptions`) |
| Does a child `Label` on a `BottomLocator` move with its parent? | Yes; `setText` changes it in place | Captions are child labels, not separate figures. The fallback is not needed |
| What is `event.figure` on a double-click? | On a child label: **the label itself**, not its parent. On the image: the image. On empty canvas: `null`, and no call reaches the server | The double-click handling must map a label to `label.getParent()` before reading `userData` (in the connector, Phase 3) |
| A connection dragged backwards, from an input port to an output port? | Stored output → input (source is the figure with the output port) | The converter can trust `source` → `target` as the flow direction |
| Does clearing the canvas leave anything behind? | No figures, lines or SVG images; undo and redo stacks empty | `importJson` (which clears first) is a clean flow switch |
| Does a clear or import put anything on the undo stack? | No; history is empty after an import | Phase 3 needs **no** `clearHistory()`: switching flow already clears it |
| Do a clear and an import send edit events to the server? | Yes: `view.js` `reset` deletes every figure through the command stack and then empties the stack; each sends `canvasEdited` | The view must ignore edit events between asking for a flow switch and `canvasInitialised`, or a switch would mark the design changed |
| Is the command-stack listener added once? | **No: one more per import** (2 → 3 → 4 over two imports) | Each import multiplies the events the server gets. The register-once guard in Phase 3 is required |

Also found: a third stray `debugger;` in `view.js` `reset` (line 227), besides the two in `designer-connector-flow.js` (515, 539).

## 7. Session notes

Newest last. Say what was run and what was not.

### 2026-12-10

- Explored the existing designer, the module metadata model and rendering, and the test harness. Wrote and agreed this plan.
- Phase 0.1: wrote this document and added its row to `/AGENTS.md`.
- Ran the audit: nothing out of date. Four TO LOOK AT items were there before this work and are not caused by it: the views `eventLifeId`, `map`, `visualisation` and `visualisationTab` have no authority check the audit can find. They wait on Mick's decision (add a check, or mark them open on purpose).
- The audit needs Java 25: the shell's default `mvn` ran on Java 11 and failed with "class file version 69.0". Run it with `JAVA_HOME=/Library/Java/JavaVirtualMachines/jdk-25.jdk/Contents/Home`.
- Phase 0.2: ran the draw2d spike (results in section 6). Phase 3 changed accordingly: no `clearHistory()`, label double-clicks mapped to the parent, the third `debugger;` in `view.js`.
- **The Docker harness stack is stuck.** The `ikasan-harness-dashboard-solr-1` container (up 31 hours) answered `/` but `/login` never responded; `docker restart` failed with "tried to kill container, but did not receive an exit event". Docker Desktop needs restarting before any harness test can run. Its log also showed a client calling `/rest/flowStatesAll/cache` every 10 seconds with an expired token (no harness process was running on the host).
- No production code written. No build, unit test or harness test run.

### 2026-12-10, later the same day: Phases 1 to 3

- **Phase 1** code and docs written (see the status table). Ran: `ModuleDesignerViewTest` 3/3, `BaselineSecurityDataLoaderTest` 35/35, the harness javac compile, the audit (nothing out of date; the same four TO LOOK AT items). Installed `persistence-initialisation` and the dashboard jar.
- **Phase 2** written: `ModuleDesign*` in `esb/service`, `MongoModuleDesign` + `MongoModuleDesignDaoImpl`, `SolrModuleDesign` + `SolrModuleDesignDaoImpl` (and `ikasan-esb-service` added to `solr-client/pom.xml`), the three beans. Ran: `ModuleDesignServiceImplTest` 4/4, `MongoModuleDesignDaoImplTest` 7/7 (Testcontainers), `SolrModuleDesignDaoImplTest` 6/6 (embedded Solr). Installed `esb/service`, `persistence/mongo`, `persistence/solr/solr-client`. The Search question is answered in section 6.
  - A Solr DAO test must declare its own `TEST_HOME()` (returning `getFile("solr/ikasan").getParent()`) as the other Solr DAO tests do; without it the embedded server looks for `solr/collection1` and every test errors.
  - Run the DAO tests with `esb/service` installed first, or in the same reactor; otherwise `solr-client` does not compile.
- **Phase 3** written: the hooks listed under Phase 3. Ran: javac of `Designer` and `DesignerCanvas`; a throwaway Playwright check of the connector on a static page (in the session scratchpad, not kept) covering captions, `setUserDataOnFigure` with undo, label double-click, empty-canvas clicks, clear + import twice, and the listener count. Then, on a dashboard jar rebuilt with Phases 2 and 3, on MongoDB: `BusinessStreamIT` 7/7, `JobPlanEditorIT` 13/13, `ModuleDesignerIT` 2/2.
- **Phase 1 harness on MongoDB** (dashboard on port 9191, `-Dharness.dashboard.url=http://localhost:9191`): `ModuleDesignerIT` 2/2, `AccessViewsIT` 9/9, `AdminGridsIT` 7/7, `PoliciesIT` 2/2.
  - The first run stopped at the harness's own unit tests: `SkillsTest` checks that `customer-template/skills/reference/access-views.yaml` lists the same views as `expectations/access/views.yaml`. The module designer row was added to the template; `SkillsTest` 9/9. **A new routed view goes in both files.**
  - `ModuleDesignerIT` first failed because the menu item sits in the collapsed Administration group; it now opens it with `Vaadin.openMenuItem(page, item, "adminMenuItem")`, as `AdminNavigationIT` does.
- **Upgrade policy (Mick chose option (b))**: `BaselinePolicyTopUpJob` and `EveryStartupDataJob` in `persistence-initialisation`; `PersistenceInitialisationAutoConfiguration` now hands the manager its ordered job list itself (a `List<DataJob>` parameter would be filled by Spring with every `DataJob` bean, in no promised order). Ran the module's tests: 55/55. Then rebuilt the dashboard jar with it and ran, on MongoDB, `PoliciesIT` 2/2 and `ModuleDesignerIT` 2/2: the dashboard starts with the new job wiring.
- **Solr harness runs are blocked** until Docker Desktop is restarted (the stuck container above).

### 2026-12-10, Phase 4

- **Written:**
  - `ModuleDesignModel`, `ModuleDesignFlow`, `ModuleDesignEnvelope`.
  - The flow bar, the module and flow dialogs.
  - The Save as, Open and Manage dialogs, with their functions and a shared `ModuleDesignGrid`.
  - The view, and `Designer.addNewListener`.
  - 44 translation keys, in English and Japanese.
- **Decisions taken while building it (say if any should change):**
  - **Save as refuses a name another design has.** The business stream designer overwrites silently. Here, a saved design is replaced only by opening it and saving.
  - **The view keeps its own "unsaved changes" flag.** The canvas's own flag is reset by every clear and import, so a flow switch would lose it. After a switch, and after the Save as dialog closes, the view marks the canvas edited again.
  - **The Open and Save as functions forget their design when another takes over** (`forget()`). Otherwise, after Save as B and a cancelled Open, the designer's Save would save to the design opened earlier.
  - **The view sets the attribute `data-shown-flow`** once a flow's drawing is on the canvas. It is empty while the canvas is replaced, and `-none-` with no flow. Tests wait for it before drawing.
  - **Module type is shown, read-only, as Integration Module.** Mick decided afterwards that scheduler agents are never designed here, so it stays that way.
  - **A design whose payload cannot be read is refused**, with a notification. The open design stays.
- **Ran:**
  - `ModuleDesignEnvelopeTest` 7/7 and `ModuleDesignerViewTest` 3/3.
  - Rebuilt the dashboard jar.
  - Harness on MongoDB: `ModuleDesignerIT` 14/14 (12 new, including `saveAsNeedsANameNoOtherDesignHas`, beyond the plan's list), and `BusinessStreamIT` 7/7 (File > New changed in the shared designer).
  - The audit: nothing out of date, the same four TO LOOK AT.
- **Harness fixes on the way:**
  - A Flow `Select` copies the chosen item into its value button; the page object's `flows()` leaves the copy out.
  - Playwright's `isDisabled` does not read a disabled `vaadin-select`; the test checks its `disabled` attribute.
- **Not run:** the Solr harness, until Docker Desktop is restarted. The save prompt on leaving with unsaved changes is not tested (README "Not covered").

### 2026-12-11, Phase 5

- **Written:**
  - `ModuleComponentType`: the nine types, each with its Ikasan interface, image and ports.
  - `ModuleDesignCanvas`: the figure JSON and user data for a component and a route, and reading them back from a mouse event.
  - `ModuleDesignerComponentDialog` and `ModuleDesignerTransitionDialog`.
  - In the view: the Components palette, and double-click to edit.
  - `SingleRecipientRouter.IMAGE` made public.
  - 21 translation keys, in English and Japanese.
- **Decisions taken while building it (say if any should change):**
  - **The palette adds by double-click only, not by dragging.** A new component appears where the canvas puts every new image (`addImageFigure`), and the user moves it.
  - **The palette is disabled while the design has no flow.**
  - **Double-clicking a connection that does not leave a router does nothing.** Such a transition is exported as `default` (Phase 6).
- **Found and fixed:**
  - The designer's File menu and toolbar covered the view's title and description, from Phase 1 on. The shared CSS places them for a view that is the designer alone.
  - `frontend/styles/module-designer.css` now places them within the designer, for this view only. The test `theMenuAndToolbarSitBetweenTheFlowBarAndTheCanvas` failed before the fix (menu at 65 px, flow bar ending at 174 px).
- **Ran:**
  - `ModuleDesignCanvasTest` 5/5 (javac and JUnitCore).
  - Harness on MongoDB, with the layout fix: `ModuleDesignerIT` 31/31 (23 methods, the data-driven one over 9 scenarios), and `BusinessStreamIT` 7/7 (it shares the designer, though the new CSS applies only to this view).
  - The audit: nothing out of date, the same four TO LOOK AT.
- **Harness notes:**
  - A `vaadin-dialog` element has no box of its own, so Playwright never finds it visible. The page object waits for `vaadin-dialog#id[opened]`, then for its button.
  - The canvas finds a double-clicked figure from the pointer, so the tests double-click with the real mouse, in the middle of the figure or half way along the connection.
  - The harness copies the dashboard jar into `test-harness/target/ikasan-dashboard.jar` when it builds, and the compose stack mounts that file. After rebuilding the dashboard, copy the jar there (or let a harness build copy it) **before** restarting the container. Then run with `-Ddashboard.copy.skip=true`.
  - On a loaded machine, a run can stall at the start, in `MongoSeeder.serverVersion`. Stopping it and running again worked.
- **Not run:** the Solr harness. Dragging from the palette and drawing a connection with the mouse are not tested (README "Not covered").

### 2026-12-11, Phase 6

- **Written:**
  - In `adapter/service/`: `FlowCanvasToFlowMetaDataAdapter`, `ModuleDesignToModuleMetaDataAdapter`, `ModuleDesignConversion`, `ModuleDesignProblem` (a code and a place, no text: the dialog translates them) and `ModuleMetaDataJson`.
  - `component/ModuleDesignerProblemsDialog`, and the **Validate** button on the flow bar.
  - Save now stores the module metadata (or null) and the problem count in the envelope.
  - 32 translation keys, in English and Japanese.
- **Decisions taken while building it (say if any should change):**
  - **A component is `configurable` when it has a configuration id.** The design does not say otherwise.
  - **Anything on the canvas that is not a component is ignored** by the conversion, as is a connection that does not join two components.
  - **The metadata is only produced for a design with no problem**, so a stored design holds metadata only when it is complete.
  - **The module, flow and component name checks ignore case and surrounding spaces**, like the flow name check of Phase 4. Route names ignore spaces only.
  - **The rules a drawing cannot break**, such as a consumer receiving or a producer sending (they lack the port), are still checked, for designs stored by other means.
  - **Choosing a problem shows its flow**; highlighting the figure stays in Phase 11 (Polish).
- **Ran:**
  - `ModuleDesignToModuleMetaDataAdapterTest` 24/24, one test per rule. The output reads back through `JsonModuleMetaDataProvider.deserialiseModule`, through a Jackson 2 mapper set up like `MetaDataController`'s, and through `ModuleDraw2DAdapter.adapt`.
  - `ModuleDesignEnvelopeTest` 7/7.
  - With Maven: those two, `ModuleDesignCanvasTest` 5/5 and `ModuleDesignerViewTest` 3/3.
  - Harness on MongoDB: `ModuleDesignerIT` 45/45 (28 methods; 19 scenarios in its two data-driven methods).
  - The audit: nothing out of date, the same four TO LOOK AT.
  - One test expected one problem for a consumer and producer left unconnected. The dashboard rightly reports two (the producer is also unreachable), so the test was corrected.
- **Not run:** the Solr harness.
- **Harness notes:**
  - Hand-built designs, seeded as records, open with every component, connection and route name: checked before writing the validation scenarios.
  - The audit counts every `- name:` line in an expectations file as a scenario, so the flows in `validation.yaml` use the key `flow`.

### 2026-12-11, Phase 7 (v1 complete)

- **Written:**
  - `component/ModuleDesignerExportDialog`: a read-only preview and a download named `<module name>.json`. Characters a file name cannot safely hold become `-`.
  - The **Export** button on the flow bar.
  - `ModuleMetaDataJson.toPrettyJson`.
  - An optional intro line in the problems dialog.
  - 5 translation keys, in English and Japanese.
- **Decisions taken while building it (say if any should change):**
  - **Export takes the drawing on the canvas, whether saved or not**, as Validate does. It does not save the design.
  - **A design with problems is not exported.** The problems dialog opens with "Only a complete design can be exported. Correct these problems first."
  - **The download is the module metadata alone**: no configuration metadata (Phase 10) and no canvas.
- **Ran:**
  - `ModuleDesignerExportDialogTest` 2/2, and `ModuleDesignToModuleMetaDataAdapterTest` 24/24 again, with Maven.
  - Harness `ModuleDesignerIT` 47/47 on MongoDB, and 47/47 on Solr (`-Dharness.env=compose-solr`). Docker now starts the Solr stack, so the Solr column for Phases 4 to 7 is ticked: this class holds all their harness tests.
  - The audit: nothing out of date, the same four TO LOOK AT.
- **The plan's end-to-end check for v1**: `exportDownloadsTheModuleMetaDataWithEveryFlow`. It draws two flows, the first consumer → converter → router → two producers. It switches back, saves, reopens and exports, then checks the download holds both flows as drawn, and that the count of `moduleMetaData` records is unchanged. The plan asks for the download to be parsed with `JsonModuleMetaDataProvider.deserialiseModule`. The harness has no Ikasan topology dependency, so that check is in the unit test, which reads the same JSON writer's output. The harness parses the download's content with Jackson.
- **Solr for Phases 1 and 3**, on the same jar:
  - `AccessViewsIT` 9/9, `PoliciesIT` 2/2, `BusinessStreamIT` 7/7 and `JobPlanEditorIT` 13/13.
  - `AdminGridsIT` failed 2 of 7 when run with `HARNESS_SKIP_BASELINE=true`: the user and role grids listed the personas' users and roles, left in the store by the classes run before it. With the baseline restored it passed 7/7. Run `AdminGridsIT` without skipping the baseline.
- **Every phase of v1 is now ticked on both datastores.**
- **Phase 8 (2026-12-11)**, import of a deployed integration module:
  - Code: `FlowMetaDataToFlowCanvasAdapter`, `ModuleMetaDataToModuleDesignAdapter`, `ModuleDesignCanvas.savedComponentFigure` / `savedConnection`, `ModuleDesignerImportDialog`, `ModuleDesignerImportNotesDialog`, the flow bar's **Import Module**, 15 translation keys in each language.
  - Found while testing, both fixed:
    - Two beans implement `ModuleMetaDataService`; the view names `moduleMetadataService` with `@Qualifier`, as the other views do by field name. Without it the view could not be created.
    - A modal dialog opened while the canvas imports keeps Vaadin from hearing that the import is done. The view now opens the left-out list only once the drawing is shown (`load(flowId, then)`).
  - Run: unit tests `ModuleMetaDataToModuleDesignAdapterTest` 7, with `ModuleDesignToModuleMetaDataAdapterTest` 24, `ModuleDesignCanvasTest` 5, `ModuleDesignEnvelopeTest` 7, `ModuleDesignerExportDialogTest` 2, `ModuleDesignerViewTest` 3; `ModuleDesignerIT` 51/51 on Solr and 51/51 on MongoDB; the audit.
  - Not run: the other harness classes (Phase 8 changes nothing they use).
- **Phase 9 dropped (2026-12-11)**: Ikasan's `JsonFlowMetaDataProvider` builds each decorator from a runtime `Trigger`: name `<BEFORE|AFTER> <component>`, type `Wiretap` (configurable, with parameters) or `LogWiretap`, configuration id the trigger's id. Neither `ikasan-builder` nor `ikasan-wiretap` declares a wiretap at build time. Mick chose to drop the phase. The import's reason for a left-out wiretap now reads "Wiretaps are added to a running module, not designed." (both languages; `ModuleDesignerIT.importListsWhatTheDesignerCannotShow` and its README follow).
  - Run after the rewording: `ModuleDesignerIT#import*` (3 tests) on MongoDB and on Solr, all passing; the audit, nothing out of date.
- **Faults Mick found (2026-12-11), fixed; Phase 10 parked at his request:**
  - **Components were stretched.** Every component was drawn 60 x 60, but the images are 1161 x 775, and draw2d stretches an image to both its width and height. Components are now 60 wide, with their height taken from the image's own shape (`ModuleDesignCanvas.imageHeight`: 40). A drawing saved before the fix has its components' heights corrected when its flow is loaded (`keepImageProportions`), keeping any width the user gave them.
  - **Components could not be dragged.** `$connector.setReadOnly(true)` installs draw2d's `ReadOnlySelectionPolicy`, which replaces the canvas's selection policy (the one that selects and drags); `setReadOnly(false)` removed it but never put the original back. A new design is read-only until its first flow, so no flow could be dragged in. The script now keeps the canvas's selection policies when it goes read-only and reinstalls them after. The script is shared, so `BusinessStreamIT` and `JobPlanEditorIT` were run again.
  - **Restoring dragging uncovered a third fault**: with selection working again, the first click of a double-click selects a connection, and draw2d puts a `VertexResizeHandle` on each segment's middle, where the second click lands. The double-click then named the handle, so the route dialog never opened (five tests failed). The script's `eventFigure` now takes a selection handle's owner, as it takes a caption's figure.
  - The tests had missed both: they placed components with draw2d's move command and never checked a size. `aComponentIsDrawnInItsImagesProportions` and `aComponentCanBeDraggedToANewPlace` (a real mouse drag) failed on the old jar and pass on the fixed one.
- **Tidy Flow (2026-12-11, asked for by Mick)**: a flow bar button (`moduleDesignerTidyButton`) that lays out the shown flow with the module view's `IkasanFlowLayoutManager`.
  - `ModuleDesignFlowLayout` hands it, through `ModuleDraw2DAdapter`, a tree of the drawing from the consumer. Components are named by figure id, so each laid-out node names its figure, and each is typed by its shape in the tree (end, one next step, router), so an unfinished drawing cannot upset it. Only the places are kept, at the module view's own spacing (300 across, 200 down), from 60, 80, and each component is resized to the module view's 95 x 63 (Mick: "the same proportions and image sizes as the existing layouts"). New components are drawn 95 wide too (`IMAGE_WIDTH`, height from the image: 63), and the import lays flows out at 300 x 200, so all three agree.
  - Components the consumer does not reach go in a row underneath. A flow without a consumer is not tidied, and the user is told.
  - The canvas moves the figures as one `CommandCollection` (`DesignerCanvas.moveFigures`, `$connector.moveFigures`), so one Undo takes it back.
  - Tests: `ModuleDesignFlowLayoutTest` (5); `ModuleDesignerIT` `tidyFlowLaysTheFlowOutFromTheConsumer`, `tidyFlowNeedsAConsumer`, `tidyFlowNeedsAFlow`.
- **Route order (2026-12-11)**: with selection working again, `savingACompleteDesignStoresItsModuleMetaData` exported Asia before Europe. Selecting a connection brings it to the front, so the canvas's own order of connections changes with whatever was clicked last. `FlowCanvasToFlowMetaDataAdapter` now orders connections by where their components are drawn, top to bottom then left to right (a stable sort, so equal places keep the canvas's order), and Tidy Flow follows the same order. `SingleRecipientRouter` and `RecipientListRouter` (the module view's model) kept routes in a `HashMap`, so the module view, and Tidy Flow through it, laid a router's routes out in hash order; they now keep them in a `LinkedHashMap`, in the order the module lists them. Unit test: `a_routers_routes_follow_where_their_components_are_drawn_not_the_canvas_order`.
- **Run (2026-12-11), on the jar with the canvas fixes, Tidy Flow and the route order**: unit tests `ModuleDesignCanvasTest` 8, `ModuleDesignFlowLayoutTest` 5, `ModuleMetaDataToModuleDesignAdapterTest` 7, `ModuleDesignToModuleMetaDataAdapterTest` 25; `ModuleDesignerIT` 56/56, `JobPlanEditorIT` 13/13 and `BusinessStreamIT` 7/7 on MongoDB and on Solr; the audit. Not run: `ModuleDesignerViewTest` (its Spring context takes about 17 minutes here, and the view's access check is unchanged); no harness test covers the module view's router layout, so its route order change is covered by the unit tests only.
- **Collapsible palette (2026-12-11, asked for by Mick)**: the canvas toolbar's first button (`moduleDesignerPaletteToggle`, added with the new `Designer.addCanvasActionAtStart`) toggles the class `module-designer-palette-hidden` on the designer. `module-designer.css` then hides `#canvas-palette`, lets the canvas grow into the space (`flex: 1 1 auto`; it is `width: 100%` but flexbox had shrunk it beside the palette) and moves the menu and toolbar left. The other views built on the designer are unchanged. Test: `thePaletteCanBeHiddenToWidenTheCanvas`.
  - Run: `ModuleDesignerIT` 57/57, `JobPlanEditorIT` 13/13 and `BusinessStreamIT` 7/7 on Solr and on MongoDB; the audit, nothing out of date.
- **Dialog buttons (2026-12-11, asked for by Mick)**: every module designer dialog with buttons (Module, Flow, Component, Route, Save As, Import, Import Notes, Export) lays itself out through `ModuleDesignerDialogButtons.layOut`. Its fields go in a part that scrolls, and its buttons in a row at the bottom centre. `module-designer.css` turns the dialog's inner area (`::part(content)`) into a column, so the content takes the space under the header. The cause: `AbstractCloseableResizableDialog` gives the content 95% of the whole dialog's height, header included, so every dialog overflowed by a few pixels and scrolled, and on a short window the buttons went out of sight. Only the module designer's dialogs carry the class (`module-designer-dialog`); the base class is unchanged. Test: `everyDialogKeepsItsButtonsInViewAtTheBottomCentre`. Not covered by a test: the Export and Import Notes dialogs, which use the same layout.

  - Run: `ModuleDesignerIT` 58/58 on MongoDB and on Solr; the audit, nothing out of date. Not run: `BusinessStreamIT` and `JobPlanEditorIT` (the shared designer code was not touched).
- **Export dialog (2026-12-11, asked for by Mick)**: the export now shows the module metadata in a read-only Ace editor set up as `JsonViewerDialog` sets its own (dracula, JSON, font 11, tab 4, no wrap), and the dialog is 90vw by 90vh. The unused key `label.module-designer.export-preview` was removed. `exportDownloadsTheModuleMetaDataWithEveryFlow` checks the editor's theme, mode and read-only state, and the dialog's share of the window. Its buttons have a 10px top margin (Mick); `layOut` now returns the button row so a dialog can style it.

  - Run: `ModuleDesignerIT` 58/58 on MongoDB and on Solr; the audit, nothing out of date.
