package org.ikasan.dashboard.ui.visualisation.view;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.PreserveOnRefresh;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.annotation.UIScope;
import javax.annotation.security.PermitAll;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.ikasan.dashboard.ui.layout.IkasanAppLayout;
import org.ikasan.dashboard.ui.util.ComponentSecurityVisibility;
import org.ikasan.dashboard.ui.util.DashboardContextNavigator;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.dashboard.ui.visualisation.actions.ModuleDesignManageFunction;
import org.ikasan.dashboard.ui.visualisation.actions.ModuleDesignOpenFunction;
import org.ikasan.dashboard.ui.visualisation.actions.ModuleDesignSaveAsFunction;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignEnvelope;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerFlowBar;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerFlowDialog;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerModuleDialog;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.FlexLayout;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.button.Button;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerComponentDialog;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerProblemsDialog;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerExportDialog;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerImportDialog;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerImportNotesDialog;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleMetaDataToModuleDesignAdapter;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignFlowLayout;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;
import java.util.Map;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleMetaDataJson;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignConversion;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignToModuleMetaDataAdapter;
import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignerTransitionDialog;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.designer.Designer;
import org.ikasan.designer.DesignerCanvas;
import org.ikasan.designer.ItemPallet;
import org.ikasan.designer.model.Figure;
import tools.jackson.databind.JsonNode;
import java.util.Optional;
import org.ikasan.designer.function.SaveFunction;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignImpl;
import org.ikasan.esb.service.module.design.ModuleDesignService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * The module designer: a no-code way to build an Ikasan module, one flow at a time, whose result is the module's
 * {@code ModuleMetaData}. Open to users holding {@link SecurityConstants#MODULE_DESIGNER_ADMIN} or ALL; the menu
 * offers it to the same users.
 * <p>
 * The view holds the open design ({@link ModuleDesignModel}): the module's properties and its flows, each with its own
 * drawing. The canvas shows the current flow's drawing only; choosing another flow keeps the drawing on the canvas in
 * the design and puts the other's on the canvas. Saving stores the whole design ({@link ModuleDesignEnvelope}).
 * <p>
 * The plan for this view, and how far it has got, is in {@code ikasaneip/developer/docs/module-designer/plan.md}.
 */
@Route(value = "moduleDesigner", layout = IkasanAppLayout.class)
@CssImport("./styles/module-designer.css")
@UIScope
@PageTitle("Ikasan - Module Designer")
@PermitAll
@PreserveOnRefresh
@Component
public class ModuleDesignerView extends VerticalLayout implements BeforeEnterObserver, SaveFunction
{
    private static final Logger logger = LoggerFactory.getLogger(ModuleDesignerView.class);

    /** The view's attribute naming the flow the canvas shows: empty while it is being replaced. */
    static final String SHOWN_FLOW = "data-shown-flow";

    /** What to do once the drawing being loaded is shown, if anything. */
    private Runnable afterShown;
    static final String NO_FLOW = "-none-";
    private static final String CONNECTION = "draw2d.Connection";

    @Autowired
    private ModuleDesignService moduleDesignService;

    // two beans implement it; this is the one every other view uses
    @Autowired
    @Qualifier("moduleMetadataService")
    private ModuleMetaDataService moduleMetadataService;

    @Value(value = "${integrated.systems.image.path}")
    private String imagePath;

    private boolean initialised = false;

    private ModuleDesignModel model = new ModuleDesignModel();
    /** The name the open design is saved under; null until it is saved or opened. */
    private String designName;
    /** Changes not yet saved; kept here because clearing or importing the canvas marks it saved. */
    private boolean edited = false;
    /** The canvas is being replaced: the edits it reports meanwhile are the replacement's, not the user's. */
    private boolean switching = false;

    private Designer designer;
    private DesignerCanvas canvas;
    private ModuleDesignerFlowBar flowBar;
    private FlexLayout palette;
    private final ModuleDesignToModuleMetaDataAdapter converter = new ModuleDesignToModuleMetaDataAdapter();
    private final ModuleMetaDataToModuleDesignAdapter importer = new ModuleMetaDataToModuleDesignAdapter();
    private final ModuleDesignFlowLayout flowLayout = new ModuleDesignFlowLayout();
    private ModuleDesignOpenFunction openFunction;
    private ModuleDesignSaveAsFunction saveAsFunction;

    public ModuleDesignerView()
    {
        this.setId("moduleDesignerView");
        this.setSizeFull();
        this.setSpacing(false);
    }

    private void init()
    {
        H4 title = new H4(translate("header.module-designer.title"));
        title.setId("moduleDesignerTitle");

        Span description = new Span(translate("label.module-designer.description"));
        description.setId("moduleDesignerDescription");

        this.openFunction = new ModuleDesignOpenFunction(moduleDesignService, this::openDesign);
        this.saveAsFunction = new ModuleDesignSaveAsFunction(moduleDesignService, this::keepCurrentDrawing,
            this::saveAs, this::afterSaveAsDialog);

        this.designer = new Designer(openFunction, this, saveAsFunction, new ModuleDesignManageFunction(moduleDesignService),
            imagePath);
        this.designer.setSizeFull();
        // module-designer.css places the designer's menu and toolbar within it, below the title and flow bar
        this.designer.addClassName("module-designer-designer");
        this.designer.addNewListener(this::newDesign);
        this.canvas = designer.getDesignerCanvas();
        this.canvas.addCanvasEditedListener(command -> {
            if (!switching)
            {
                markEdited();
            }
        });
        this.canvas.addCanvasInitialisedListener(this::drawingShown);
        this.palette = this.createComponentPalette();
        this.designer.addItemPallet(new ItemPallet(translate("label.module-designer.components"), palette));
        this.designer.addCanvasActionAtStart(this.createPaletteToggle());
        this.designer.addCanvasItemDoubleClickEventListener(event -> this.edit(event.getFigure()));

        this.flowBar = new ModuleDesignerFlowBar(this::editModule, this::showFlow, this::addFlow, this::editFlow,
            this::deleteFlow, this::validate, this::export, this::importModule,
            this::tidyFlow);

        this.add(title, description, flowBar, designer);
        this.refreshBar();
        this.canvas.setReadonly(true);
        this.getElement().setAttribute(SHOWN_FLOW, NO_FLOW);
    }

    // ------------------------------------------------------------------------------------------------- components

    /**
     * The first button of the canvas toolbar: hides the palette on the left, so that the canvas takes its width, and
     * shows it again. The toolbar stays in view either way (module-designer.css).
     */
    private Button createPaletteToggle()
    {
        Button toggle = new Button();
        toggle.setId("moduleDesignerPaletteToggle");
        Runnable show = () -> {
            boolean hidden = designer.hasClassName(PALETTE_HIDDEN);
            toggle.setIcon(hidden ? VaadinIcon.ANGLE_DOUBLE_RIGHT.create() : VaadinIcon.ANGLE_DOUBLE_LEFT.create());
            String label = translate(hidden ? "tooltip.module-designer.show-palette" : "tooltip.module-designer.hide-palette");
            toggle.getElement().setAttribute("title", label);
            toggle.getElement().setAttribute("aria-label", label);
            toggle.getElement().setAttribute("aria-pressed", String.valueOf(hidden));
        };
        toggle.addClickListener(event -> {
            designer.setClassName(PALETTE_HIDDEN, !designer.hasClassName(PALETTE_HIDDEN));
            show.run();
        });
        show.run();
        return toggle;
    }

    /** The class on the designer while its palette is hidden (module-designer.css). */
    static final String PALETTE_HIDDEN = "module-designer-palette-hidden";

    /** The Components palette: one image per component type; double-clicking one adds a component of that type. */
    private FlexLayout createComponentPalette()
    {
        FlexLayout layout = new FlexLayout();
        layout.setId("moduleDesignerComponentPalette");
        layout.setFlexWrap(FlexLayout.FlexWrap.WRAP);
        for (ModuleComponentType type : ModuleComponentType.values())
        {
            String name = translate(type.labelKey());
            Image image = new Image(type.getImage(), name);
            image.setId("moduleDesignerPalette-" + type.name());
            image.setWidth("36px");
            image.getElement().setAttribute("title", name);
            image.getStyle().set("cursor", "pointer").set("margin", "4px");
            image.addClickListener(click -> {
                if (click.getClickCount() == 2)
                {
                    addComponent(type);
                }
            });
            layout.add(image);
        }
        return layout;
    }

    /** Describe a new component of this type, then put it on the canvas, captioned with its name. */
    private void addComponent(ModuleComponentType type)
    {
        if (model.currentFlow() == null || switching)
        {
            return;
        }
        new ModuleDesignerComponentDialog(type, null, properties -> {
            canvas.addImageFigure(ModuleDesignCanvas.newComponentFigure(type, properties));
            canvas.restoreCaptions();
        }).open();
    }

    /** Double-click: a component's properties, or the name of a route leaving a router. Anything else is left alone. */
    private void edit(Figure figure)
    {
        if (figure == null || switching)
        {
            return;
        }
        JsonNode attributes = ModuleDesignCanvas.attributes(figure.getAttributes());
        String id = figure.getIdentifier();
        Optional<ModuleComponentType> componentType = ModuleComponentType.ofFigureId(id);
        if (componentType.isPresent())
        {
            ModuleComponentType type = componentType.get();
            new ModuleDesignerComponentDialog(type, ModuleDesignCanvas.componentProperties(attributes).orElse(null),
                properties -> canvas.setUserData(id,
                    ModuleDesignCanvas.toJson(ModuleDesignCanvas.componentUserData(type, properties)))).open();
            return;
        }
        boolean leavesRouter = ModuleComponentType.ofFigureId(ModuleDesignCanvas.sourceFigureId(attributes))
            .map(ModuleComponentType::isRouter).orElse(false);
        if (CONNECTION.equals(figure.getType()) && leavesRouter)
        {
            new ModuleDesignerTransitionDialog(ModuleDesignCanvas.transitionName(attributes),
                name -> canvas.setUserData(id, ModuleDesignCanvas.toJson(ModuleDesignCanvas.transitionUserData(name)))).open();
        }
    }

    // ------------------------------------------------------------------------------------------------- flows

    private void editModule()
    {
        new ModuleDesignerModuleDialog(model, () -> {
            markEdited();
            refreshBar();
        }).open();
    }

    private void addFlow()
    {
        new ModuleDesignerFlowDialog(model, null, flow -> {
            model.addFlow(flow);
            markEdited();
            showFlow(flow.getId());
        }).open();
    }

    private void editFlow()
    {
        ModuleDesignFlow current = model.currentFlow();
        if (current == null)
        {
            return;
        }
        new ModuleDesignerFlowDialog(model, current, flow -> {
            markEdited();
            refreshBar();
            if (!switching)
            {
                showShownFlow();
            }
        }).open();
    }

    private void deleteFlow()
    {
        ModuleDesignFlow current = model.currentFlow();
        if (current == null)
        {
            return;
        }
        ConfirmDialog confirm = new ConfirmDialog();
        confirm.setId("moduleDesignerDeleteFlowConfirm");
        confirm.setHeader(translate("header.module-designer.delete-flow"));
        confirm.setText(String.format(translate("label.module-designer.delete-flow"), current.getFlowName()));
        confirm.setConfirmText(translate("button.delete"));
        confirm.setCancelText(translate("button.cancel"));
        confirm.setCancelable(true);
        confirm.addConfirmListener(event -> {
            int index = model.getFlows().indexOf(current);
            model.removeFlow(current.getId());
            markEdited();
            // the drawing on the canvas goes with the flow: show the flow before it, or the first, or none
            List<ModuleDesignFlow> left = model.getFlows();
            load(left.isEmpty() ? null : left.get(Math.max(0, Math.min(index, left.size()) - 1)).getId());
        });
        confirm.open();
    }

    /** Put another flow on the canvas, keeping the drawing that is there in its own flow. */
    private void showFlow(String flowId)
    {
        ModuleDesignFlow current = model.currentFlow();
        if (current == null)
        {
            load(flowId);
            return;
        }
        if (current.getId().equals(flowId))
        {
            refreshBar();
            return;
        }
        switching = true;
        canvas.exportJson(drawing -> {
            current.setCanvasJson(drawing);
            load(flowId);
        });
    }

    /** Put this flow's drawing on the canvas (null: none, and a read-only canvas), discarding what is there. */
    private void load(String flowId)
    {
        load(flowId, null);
    }

    /**
     * Load the flow, then run the action once its drawing is shown. A modal dialog must wait for this: while one is
     * open, Vaadin ignores the canvas telling the server that the import is done.
     */
    private void load(String flowId, Runnable then)
    {
        afterShown = then;
        model.setCurrentFlowId(flowId);
        refreshBar();
        ModuleDesignFlow flow = model.currentFlow();
        switching = true;
        this.getElement().setAttribute(SHOWN_FLOW, "");
        if (flow == null)
        {
            canvas.clear();
            canvas.setReadonly(true);
            // edits the clear reports reach the server before this answer
            canvas.exportJson(drawing -> drawingShown());
            return;
        }
        canvas.setReadonly(false);
        if (!setDrawing(flow.getCanvasJson()))
        {
            logger.error("Could not read the drawing of flow [{}]; showing it empty", flow.getFlowName());
            setDrawing(ModuleDesignFlow.EMPTY_CANVAS);
        }
        // clears the canvas, then imports; the browser says when it is done (drawingShown)
        canvas.importJson(false);
    }

    private boolean setDrawing(String drawing)
    {
        try
        {
            canvas.setCanvasJson(ModuleDesignCanvas.keepImageProportions(drawing));
            return true;
        }
        catch (IOException | RuntimeException e)
        {
            logger.debug("unreadable drawing", e);
            return false;
        }
    }

    /** The canvas shows the current flow: edits are the user's again. */
    private void drawingShown()
    {
        switching = false;
        canvas.restoreCaptions();
        if (edited)
        {
            // clearing and importing marked the canvas saved
            canvas.markEdited();
        }
        showShownFlow();
        Runnable then = afterShown;
        afterShown = null;
        if (then != null)
        {
            then.run();
        }
    }

    /** Say on the page which flow's drawing the canvas shows, once it shows it, so a test knows when it may draw. */
    private void showShownFlow()
    {
        ModuleDesignFlow current = model.currentFlow();
        this.getElement().setAttribute(SHOWN_FLOW, current == null ? NO_FLOW : current.getFlowName());
    }

    private void markEdited()
    {
        edited = true;
        canvas.markEdited();
    }

    private void refreshBar()
    {
        flowBar.refresh(model, designName);
        // components go into a flow: without one, there is nowhere to put them
        palette.setEnabled(model.currentFlow() != null);
        palette.getStyle().set("opacity", model.currentFlow() != null ? "1" : "0.4");
    }

    // ------------------------------------------------------------------------------------------------- validation

    /**
     * Validate: take the drawing on the canvas into its flow, then convert the whole design. A complete design says
     * so; otherwise the problems are listed, and choosing one shows its flow.
     */
    private void validate()
    {
        withCurrentDrawing(() -> {
            ModuleDesignConversion conversion = converter.convert(model);
            if (conversion.isComplete())
            {
                NotificationHelper.showUserNotification(translate("notification.module-designer.complete"));
                return;
            }
            showProblems(null, conversion);
        });
    }

    /**
     * Export: the module a complete design makes, every flow, to look at and download. A design with problems is
     * not exported: its problems are listed instead.
     */
    private void export()
    {
        withCurrentDrawing(() -> {
            ModuleDesignConversion conversion = converter.convert(model);
            if (!conversion.isComplete())
            {
                showProblems("label.module-designer.export-refused", conversion);
                return;
            }
            new ModuleDesignerExportDialog(conversion.moduleMetaData().getName(),
                ModuleMetaDataJson.toPrettyJson(conversion.moduleMetaData())).open();
        });
    }

    /** Take the drawing on the canvas into its flow, then go on: the design is then as the user sees it. */
    /**
     * Tidy Flow: put the shown flow's components where, and at the size, the module view would draw them
     * (ModuleDesignFlowLayout), as
     * one change that one Undo takes back. A flow without a consumer is left as it is, and the user told why.
     */
    private void tidyFlow()
    {
        if (model.currentFlow() == null)
        {
            return;
        }
        withCurrentDrawing(() -> {
            Optional<Map<String, ModuleDesignFlowLayout.Place>> places = flowLayout.layout(model.currentFlow().getCanvasJson());
            if (places.isEmpty())
            {
                NotificationHelper.showErrorNotification(translate("error.module-designer.tidy-needs-consumer"));
                return;
            }
            ObjectNode json = JsonNodeFactory.instance.objectNode();
            places.get().forEach((id, place) -> json.putObject(id).put("x", place.x()).put("y", place.y())
                .put("width", place.width()).put("height", place.height()));
            canvas.moveFigures(json.toString());
        });
    }

    private void withCurrentDrawing(Runnable then)
    {
        ModuleDesignFlow current = model.currentFlow();
        if (current == null || switching)
        {
            then.run();
            return;
        }
        canvas.exportJson(drawing -> {
            current.setCanvasJson(drawing);
            then.run();
        });
    }

    private void showProblems(String introKey, ModuleDesignConversion conversion)
    {
        new ModuleDesignerProblemsDialog(introKey, conversion.problems(), problem -> {
            if (problem.flowId() != null && model.flow(problem.flowId()) != null)
            {
                showFlow(problem.flowId());
            }
        }).open();
    }

    // ------------------------------------------------------------------------------------------------- import

    /**
     * Import Module: start a new design from a deployed integration module. Unsaved changes to the open design are
     * lost, so the user is asked first.
     */
    private void importModule()
    {
        if (!edited)
        {
            chooseModule();
            return;
        }
        ConfirmDialog confirm = new ConfirmDialog();
        confirm.setId("moduleDesignerImportDiscardConfirm");
        confirm.setHeader(translate("header.module-designer.import-discard"));
        confirm.setText(translate("label.module-designer.import-discard"));
        confirm.setConfirmText(translate("button.module-designer.import"));
        confirm.setCancelText(translate("button.cancel"));
        confirm.setCancelable(true);
        confirm.addConfirmListener(event -> chooseModule());
        confirm.open();
    }

    private void chooseModule()
    {
        new ModuleDesignerImportDialog(moduleMetadataService, this::startFrom).open();
    }

    /** A new, unsaved design made from the module; what it cannot hold is listed to the user. */
    private void startFrom(ModuleMetaData module)
    {
        ModuleMetaDataToModuleDesignAdapter.ModuleDesignImport imported = importer.convert(module);
        model = imported.design();
        designName = null;
        openFunction.forget();
        saveAsFunction.forget();
        // a design not saved yet: leaving or opening another asks to save it
        edited = true;
        NotificationHelper.showUserNotification(String.format(translate("notification.module-designer.imported"), module.getName()));
        load(model.getCurrentFlowId(), imported.leftOut().isEmpty() ? null
            : () -> new ModuleDesignerImportNotesDialog(module.getName(), imported.leftOut()).open());
    }

    // ------------------------------------------------------------------------------------------------- designs

    /** File &gt; New: an empty design, with no flow. */
    private void newDesign()
    {
        model = new ModuleDesignModel();
        designName = null;
        edited = false;
        openFunction.forget();
        saveAsFunction.forget();
        load(null);
    }

    /** File &gt; Open chose a saved design. */
    private void openDesign(ModuleDesign design)
    {
        ModuleDesignModel opened;
        try
        {
            opened = ModuleDesignEnvelope.fromJson(design.getJson());
        }
        catch (RuntimeException e)
        {
            logger.error("Could not read module design [{}]", design.getName(), e);
            openFunction.forget();
            NotificationHelper.showErrorNotification(translate("notification.module-designer.open-error"));
            return;
        }
        model = opened;
        designName = design.getName();
        edited = false;
        saveAsFunction.forget();
        String current = model.getCurrentFlowId() != null ? model.getCurrentFlowId()
            : model.getFlows().isEmpty() ? null : model.getFlows().get(0).getId();
        load(current);
    }

    /** Save as is about to name the design: keep the drawing on the canvas in its flow. */
    private void keepCurrentDrawing(String drawing)
    {
        ModuleDesignFlow current = model.currentFlow();
        if (current != null)
        {
            current.setCanvasJson(drawing);
        }
    }

    private boolean saveAs(String name, String description)
    {
        if (!store(name, description))
        {
            return false;
        }
        designName = name;
        openFunction.forget();
        refreshBar();
        return true;
    }

    private void afterSaveAsDialog()
    {
        if (edited)
        {
            // Save as marks the canvas saved as soon as the dialog opens, even if the design is not saved
            canvas.markEdited();
        }
    }

    /** File &gt; Save (and the toolbar's save) on a design already saved or opened: its current drawing is the payload. */
    @Override
    public void save(String id, String name, String description, String payload)
    {
        keepCurrentDrawing(payload);
        store(name, description);
    }

    /** Store the whole design under the name; tell the user how it went. */
    private boolean store(String name, String description)
    {
        try
        {
            ModuleDesign design = new ModuleDesignImpl();
            design.setName(name);
            design.setDescription(description);
            // the module metadata goes with the design when it is complete; an incomplete design is still saved
            design.setJson(ModuleDesignEnvelope.toJson(model, converter.convert(model)));
            design.setTimestamp(System.currentTimeMillis());
            design.setModifiedBy(SecurityContextHolder.getContext().getAuthentication().getName());
            moduleDesignService.save(design);
        }
        catch (RuntimeException e)
        {
            logger.error("Could not save module design [{}]", name, e);
            NotificationHelper.showErrorNotification(translate("notification.module-designer.save-error"));
            return false;
        }
        edited = false;
        NotificationHelper.showUserNotification(translate("notification.module-designer.saved"));
        return true;
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }

    @Override
    public void beforeEnter(BeforeEnterEvent beforeEnterEvent)
    {
        // the module designer is for the users the menu offers it to
        if(!ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.MODULE_DESIGNER_ADMIN)) {
            DashboardContextNavigator.navigateToLandingPage(beforeEnterEvent);
            return;
        }

        if(!this.initialised)
        {
            this.init();
            this.initialised = true;
        }
    }
}
