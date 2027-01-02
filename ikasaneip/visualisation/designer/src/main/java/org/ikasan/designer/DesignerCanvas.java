package org.ikasan.designer;

import com.fasterxml.jackson.annotation.JsonAutoDetect.Visibility;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.vaadin.flow.component.*;
import com.vaadin.flow.component.contextmenu.ContextMenu;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.designer.event.*;
import org.ikasan.designer.function.SaveFunction;
import org.ikasan.designer.json.DesignerDynamicImageManager;
import org.ikasan.designer.model.CanvasAdditions;
import org.ikasan.designer.model.Container;
import org.ikasan.designer.model.Figure;
import org.ikasan.designer.model.KeptDrawing;
import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.designer.pallet.DesignerPalletImageItem;
import org.ikasan.designer.util.DynamicImageHelper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static tools.jackson.core.json.JsonWriteFeature.ESCAPE_NON_ASCII;


@Tag("div")
@StyleSheet("/frontend/org/ikasan/draw2d/designer.css")
@StyleSheet("/frontend/org/ikasan/draw2d/spinner.css")
public class DesignerCanvas extends VerticalLayout implements HasSize {

    Logger logger = LoggerFactory.getLogger(DesignerCanvas.class);

    /** The diagram as it was last opened or saved, or null for a new one. */
    private String canvasJson;
    private final JsonMapper mapper;
    private Map<String, DesignerPalletImageItem> designerPalletItemMap = new HashMap<>();
    private List<CanvasItemRightClickEventListener> canvasItemRightClickEventListeners = new ArrayList<>();
    private List<CanvasItemDoubleClickEventListener> canvasItemDoubleClickEventListeners = new ArrayList<>();
    private List<CanvasItemSingleClickEventListener> canvasItemSingleClickEventListeners = new ArrayList<>();
    private List<ConnectorEventListener> connectorEventListeners = new ArrayList<>();
    private List<CanvasInitialisedListener> canvasInitialisedListeners = new ArrayList<>();
    private List<CanvasUpdatedListener> canvasUpdatedListeners = new ArrayList<>();
    private List<org.ikasan.designer.event.CanvasEditedListener> canvasEditedListeners = new ArrayList<>();
    private List<FigureUndoDeleteEventListener> figureUndoDeleteEventListeners = new ArrayList<>();
    private List<FigureDeleteEventListener> figureDeleteEventListeners = new ArrayList<>();
    private List<FigureMovedEventListener> figureMovedEventListeners = new ArrayList<>();
    private List<JobMouseOverListener> jobMouseOverListeners = new ArrayList<>();
    private SaveFunction saveFunction;

    private boolean saved = true;

    /** The stored diagram that is on the canvas, or null for a new one. */
    private StoredDiagram storedDiagram;

    /** The name of the user who draws, or null on a canvas whose drawing is not kept for them. */
    private String user;

    private String name;
    private String dynamicImagePath;

    /** The names of the image files the canvas knows. */
    private final Set<String> dynamicImageFiles = new HashSet<>();

    private DesignerDynamicImageManager designerDynamicImageManager;

    private boolean readonly;

    private boolean connectorInitialised = false;

    private UI ui;

    private boolean toBack;



    /**
     * Constructs a DesignerCanvas object with the specified parameters.
     *
     * @param name              the name of the DesignerCanvas object
     * @param dynamicImagePath  the path to the dynamic images
     * @param readonly          whether the DesignerCanvas is read-only or not
     * @param ui                the UI object to associate with the DesignerCanvas
     * @param toBack            whether to send the DesignerCanvas to the back or not
     */
    public DesignerCanvas(String name, String dynamicImagePath, boolean readonly, UI ui, boolean toBack) {
        super();
        this.name = name;
        this.dynamicImagePath = dynamicImagePath;
        this.readonly = readonly;
        this.toBack = toBack;

        this.getElement().getThemeList().remove("padding");
        this.getElement().getThemeList().remove("spacing");
        this.getElement().getStyle().set("border", "1px solid #E0E0E0");
        this.getElement().getStyle().set("padding", "0px");
        this.getElement().getStyle().set("margin", "0px");
        this.getElement().getStyle().set("position", "relative");
        this.getElement().getStyle().set("top", "0px");
        this.getElement().getStyle().set("right", "0px");
        this.getElement().getStyle().set("left", "0px");
        this.getElement().getStyle().set("bottom", "0px");
        this.getElement().getStyle().set("overflow", "scroll");
        this.getElement().getStyle().set("height", "100%");
        this.getElement().getStyle().set("width", "100%");
        this.getElement().getStyle().set("background-color", "#FFFFFF");

        loadScripts(ui);

         this.mapper = JsonMapper.builder()
             .configure(ESCAPE_NON_ASCII, true)
             .changeDefaultPropertyInclusion(incl -> incl.withContentInclusion(JsonInclude.Include.NON_EMPTY)
                 .withValueInclusion(JsonInclude.Include.NON_EMPTY))
             .changeDefaultVisibility(vis -> vis.withGetterVisibility(Visibility.NONE)
                 .withSetterVisibility(Visibility.NONE)
                 .withIsGetterVisibility(Visibility.NONE).withFieldVisibility(Visibility.ANY))
             .build();

        this.setId(name);

        ContextMenu contextMenu = new ContextMenu();
        contextMenu.setTarget(this);

        getElement().addEventListener("vaadin-context-menu-before-open", e -> {
            contextMenu.setVisible(false);
            populateContextMenu();
        });

        this.designerDynamicImageManager = new DesignerDynamicImageManager(this::loadNewDynamicImages);
    }

    /**
     * Load the images the canvas does not know yet, and add them to the page, which gives them the addresses a diagram has
     * to use.
     */
    private List<Image> loadNewDynamicImages() {
        try {
            List<Image> images = DynamicImageHelper.loadDynamicImages(this.dynamicImagePath, this.dynamicImageFiles::add);
            images.forEach(image -> {
                this.add(image);
                image.setVisible(false);
            });
            return images;
        }
        catch (IOException e) {
            logger.warn("Could not load dynamic images", e);
            return List.of();
        }
    }


    /**
     * Constructs a new DesignerCanvas object.
     *
     * @param saveFunction the function to be called when the canvas is saved
     * @param name the name of the canvas
     * @param dynamicImagePath the path to the dynamic image file
     * @param readonly whether the canvas is read-only or not
     * @param ui the user interface object associated with the canvas
     * @param toBack whether the canvas should be sent to the back or not
     */
    public DesignerCanvas(SaveFunction saveFunction, String name
        , String dynamicImagePath, boolean readonly, UI ui, boolean toBack) {
        this(name, dynamicImagePath, readonly, ui, toBack);
        this.saveFunction = saveFunction;
    }

    /**
     * Load the scripts the canvas needs. A page loads each of them once, however often this is called.
     */
    private static void loadScripts(UI ui) {
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/jquery.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/jquery-ui.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/draw2d.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/spinner.umd.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/designer-connector-flow.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/mousetrap.min.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/view.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/RotateRectangleFeedbackSelectionPolicy.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/RotateHandle.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/Triangle.js");
        ui.getPage().addJavaScript("/frontend/org/ikasan/draw2d/NoDecorator.js");
    }

    /**
     * This method works in combination with designer-connector-flow.js to set up the
     * interaction between the Vaadin framework and draw2d javascript.
     */
    private void initConnector() {
        getUI()
            .orElseThrow(() -> new IllegalStateException(
                "Connector can only be initialized for an attached Designer"))
            .getPage()
            .executeJs("window.Vaadin.Flow.designerConnector.initLazy($0, $1, $2)",
                getElement(), this.name, this.readonly);

        this.setReadonly(this.readonly);
    }

    @Override
    protected void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);

        // a refresh moves the canvas to a new page, which has none of the scripts
        loadScripts(attachEvent.getUI());
        initConnector();

        if(this.canvasJson != null && !connectorInitialised) {
            this.importJson(this.toBack);
        }

        if(!connectorInitialised) {
            connectorInitialised = true;
        }
    }

    @Override
    protected void onDetach(DetachEvent detachEvent) {
        super.onDetach(detachEvent);
    }

    /**
     * Add an image icon to the draw2d canvas.
     *
     * @param identifier - the identifier assigned to the icon.
     * @param image the image to render.
     * @param h the height of the image to render
     * @param w the width of the image to render
     * @param isClickable show hand icon when hovered over
     */
    public void addIcon(String identifier, String image, double h, double w, boolean isClickable) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addIconNoCoordinates"
                , identifier, image, h, w, isClickable));
        this.markSaved(false);
    }

    /**
     * Add an image icon to the draw2d canvas.
     *
     * @param identifier - the identifier assigned to the icon.
     * @param image the image to render.
     * @param x the x location to render the icon on the canvas
     * @param y the y location to render the icon on the canvas
     * @param h the height of the image to render
     * @param w the width of the image to render
     * @param showPorts show the connection ports on the icon
     * @param isClickable show hand icon when hovered over
     */
    public void addIcon(String identifier, String image, double x, double y, double h, double w, boolean showPorts, boolean isClickable) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addIcon", identifier, image, x, y, h, w, showPorts, isClickable));
        this.markSaved(false);
    }

    /**
     * Add things like tooltips and pointer to icons.
     */
    public void manageClickableItems() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.manageClickableItems"));
        this.markSaved(false);
    }


    /**
     * Add a boundary to the most recent x and y location.
     *
     * @param h the height of the boundary
     * @param w the width of the boundary
     */
    public void addBoundary(double h, double w) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addBoundarySimple", h, w));
        this.markSaved(false);
    }

    /**
     * Add a boundary at a x and y location.
     *
     * @param identifier the identifier to assign to the boundary.
     * @param shapeIdentifier the shape identifier to bring to the front
     * @param x the x location to render the boundary
     * @param y the y location to render the boundary
     * @param h the height of the boundary
     * @param w the width of the boundary
     * @param colour the colour to render the boundary
     */
    public void addBoundary(String identifier, String shapeIdentifier, double x, double y, double h, double w, String colour) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addBoundaryToShape", identifier, shapeIdentifier, x, y, h, w, colour));
        this.markSaved(false);
    }

    /**
     * Add a styled boundary at the most recent x and y location.
     *
     * @param identifier the identifier to assign to the boundary.
     * @param w the width of the boundary
     * @param h the height of the boundary
     * @param dashArray the format of the line of the boundary
     * @param colour the colour of the boundary to render
     * @param stroke the line stroke of the boundary
     */
    public void addBoundaryStyled(String identifier, double w, double h, String dashArray, String colour, int stroke) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addBoundaryStyled"
                , identifier, w, h, dashArray, colour, stroke));
        this.markSaved(false);
    }

    /**
     * Adds a boundary with specified style and position based on the provided parameters.
     *
     * @param identifier A unique identifier for the boundary.
     * @param w The width of the boundary.
     * @param h The height of the boundary.
     * @param x The x-coordinate of the boundary's position.
     * @param y The y-coordinate of the boundary's position.
     * @param dashArray The dash style for the boundary stroke (e.g., "5,5").
     * @param colour The color of the boundary stroke.
     * @param stroke The thickness of the boundary stroke.
     * @param radius The border radius of the boundary.
     */
    public void addBoundaryStyledXY(String identifier, double x, double y, double w, double h, String dashArray, String colour, int stroke, int radius) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addBoundaryStyledXY"
                , identifier, x, y, h, w, dashArray, colour, stroke, radius));
        this.markSaved(false);
    }

    /**
     * Remove a figure from the canvas based on its identifier.
     *
     * @param identifier the identifier of the figure to remove.
     */
    public void removeFigure(String identifier) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.removeFigure", identifier));
        this.markSaved(false);
    }

    /**
     * Add a triangle boundary to the canvas at the most recent x and y location.
     *
     * @param h the height of the triangle
     * @param w the width of the triangle
     */
    public void addTriangleBoundary(double h, double w) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addTriangle", h, w));
        this.markSaved(false);
    }

    /**
     * Add an oval to the canvas at the most recent x and y location.
     *
     * @param h the height of the oval
     * @param w the width of the oval
     */
    public void addOval(double h, double w) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addOval", h, w));
        this.markSaved(false);
    }

    /**
     * Add a circle to the canvas at the most recent x and y location.
     *
     * @param diameter the diameter of the circle
     */
    public void addCircle(double diameter) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addCircle", diameter));
        this.markSaved(false);
    }

    /**
     * Add a label to the canvas at the most recent x and y location.
     *
     * @param label the string in the label
     */
    public void addLabel(String label) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addLabel", label));
        this.markSaved(false);
    }

    /**
     * Add an image to the canvas at the most recent x and y location.
     *
     * @param image the path to the image.
     */
    public void addImageFigure(String image) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addImageFigure", image));
        this.markSaved(false);
    }

    /**
     * Adds an image figure to the UI using the coordinates provided with the image.
     * The `saved` state is set to false after adding the image.
     *
     * @param image the path or identifier of the image to be added
     */
    public void addImageFigureWithXYOfImageProvided(String image) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addImageFigureWithXY", image));
        this.markSaved(false);
    }


    /**
     * Adds a connection to the UI.
     *
     * @param connection the connection string to be added
     */
    public void addConnection(String connection) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addConnection", connection));
        this.markSaved(false);
    }

    /**
     * Add an image to a figure.
     *
     * @param figureIdentifier the identifier of the figure to add the image to.
     * @param iconIdentifier the identifier of the added image
     * @param image the path to the image
     * @param h the height of the image
     * @param w the width of the image
     */
    /**
     * Add icons and the connections between them, as one step the user can undo.
     *
     * @param additions what to add.
     */
    public void addConnectedItems(CanvasAdditions additions) {
        String json = this.mapper.writeValueAsString(additions);
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addConnectedItems", json));
        this.markSaved(false);
    }

    /**
     * Make the selected suggested connections ordinary ones.
     */
    public void acceptSuggestedConnections() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.acceptSuggestedConnections"));
        this.markSaved(false);
    }

    public void addImageToFigure(String figureIdentifier, String iconIdentifier, String image, double h, double w) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addImageToFigure"
                , figureIdentifier, iconIdentifier, image, h, w));
        this.markSaved(false);
    }

    /**
     * Add a triangle to a figure.
     *
     * @param figureIdentifier the identifier of the figure to add the image to
     * @param h the height of the triangle
     * @param w the width of the triangle
     * @param backgroundColour the background colour of the image
     */
    public void addTriangleToFigure(String figureIdentifier, double h, double w, String backgroundColour) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addTriangleToFigure"
                , figureIdentifier, h, w, backgroundColour));
        this.markSaved(false);
    }

    /**
     * Add a boundary to a figure.
     *
     * @param figureIdentifier the identifier of the figure to add the boundary to
     * @param itemIdentifier the identifier of the added boundary
     * @param h the height of the boundary
     * @param w the width of the boundary
     * @param lineFormat the format of the boundary line
     * @param backgroundColor the background colour of the boundary fill
     * @param scrollToFigure the location of the boundary to scroll to
     */
    public void addBoundaryToFigure(String figureIdentifier, String itemIdentifier, double h, double w
        , String lineFormat, String backgroundColor, boolean scrollToFigure) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addBoundaryToFigure"
                , figureIdentifier, itemIdentifier, h, w, lineFormat, backgroundColor, scrollToFigure));
        this.markSaved(false);
    }

    /**
     * Add a label to a given figure.
     *
     * @param figureIdentifier the figure identifier to add the label to
     * @param label the string that appears in the label
     */
    public void addLabelToFigure(String figureIdentifier, String label) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addLabelToFigure", figureIdentifier, label));
        this.markSaved(false);
    }

    /**
     * Add a label to a given figure.
     *
     * @param figureIdentifier the figure identifier to add the label to
     * @param label the string that appears in the label
     */
    public void addLabelToFigure(String figureIdentifier, String label, String fontSize) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addLabelToFigureWithFontSize"
                , figureIdentifier, label, fontSize));
        this.markSaved(false);
    }

    /**
     * Add a label to a give x y location
     * @param label the string that appears in the label
     * @param x the x coordinate of the label
     * @param y the y coordinate of the label
     */
    public void addLabel(String label, double x, double y) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.addLabelWithCoordinates", label, x, y));
        this.markSaved(false);
    }

    /**
     * Populates the context menu based on the selected element in the canvas.
     *
     * If a single connection is selected, triggers a {@link CanvasItemRightClickEvent} for the corresponding designer pallet item.
     *
     * If multiple figures are selected, triggers a {@link CanvasItemRightClickEvent} for each figure that contains the click coordinates.
     *
     * @see CanvasItemRightClickEvent
     */
    public void populateContextMenu() {

        getElement().callJsFunction("$connector.getSelected").then(String.class, result -> {

            try {
                Container container = mapper.readValue(result, Container.class);

                if(container.getFigures().size() == 1 && container.getFigures().get(0).getType().equals("draw2d.Connection")) {
                    CanvasItemRightClickEvent event = new CanvasItemRightClickEvent(this.designerPalletItemMap.get(container.getFigures().get(0).getIdentifier()),
                        container.getWindowx(), container.getWindowy(), container.getFigures().get(0));

                    this.canvasItemRightClickEventListeners.forEach(listener -> listener.rightClickEvent(event));
                    return;
                }

                for (Figure figure : container.getFigures()) {
                    if (container.getX() > figure.getX() && container.getX() < figure.getX() + figure.getWidth()
                        && container.getY() > figure.getY() && container.getY() < figure.getY() + figure.getHeight()) {

                        CanvasItemRightClickEvent event = new CanvasItemRightClickEvent(this.designerPalletItemMap.get(figure.getIdentifier()),
                            container.getWindowx(), container.getWindowy(), figure);

                        this.canvasItemRightClickEventListeners.forEach(listener -> listener.rightClickEvent(event));
                    }
                }
            }
            catch (Exception e) {
                logger.error("An error has occurred populating context menu", e);
            }
        });
    }

    /**
     * Set the font on the canvas.
     *
     * @param font
     */
    public void setFont(String font) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setFont", font));
        this.markSaved(false);
    }

    /**
     * Start the spinner on the canvas.
     */
    public void startSpinner() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.startSpinner"));
    }

    /**
     * Stop the spinner on the canvas.
     */
    public void stopSpinner() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.stopSpinner"));
    }

    /**
     * Deselect all selected figures on the canvas.
     */
    public void deselectAllFigures() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.deselectAllFigures"));
    }

    /**
     * Set the target decorator on a line.
     *
     * @param decorator
     */
    public void setLineTargetDecorator(String decorator) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setTargetDecorator", decorator));
        this.markSaved(false);
    }

    /**
     * Set the source decorator on a line.
     *
     * @param decorator
     */
    public void setLineSourceDecorator(String decorator) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setSourceDecorator", decorator));
        this.markSaved(false);
    }

    /**
     * Set the font size on the canvas.
     *
     * @param fontSize
     */
    public void setFontSize(String fontSize) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setFontSize", fontSize));
        this.markSaved(false);
    }

    /**
     * Bring selected items to front.
     */
    public void bringToFront() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.bringToFront"));
        this.markSaved(false);
    }

    /**
     * Send selected items to the back.
     */
    public void sendToBack() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.sendToBack"));
        this.markSaved(false);
    }

    /**
     * Group selected items.
     */
    public void group() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.group"));
        this.markSaved(false);
    }

    /**
     * Ungroup selected items.
     */
    public void ungroup() {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.ungroup"));
        this.markSaved(false);
    }

    /**
     * Set background colour of selected item.
     *
     * @param color
     */
    public void setBackgroundColor(String color) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setBackgroundColor", color));
        this.markSaved(false);
    }

    /**
     * Set background colour of figure.
     *
     * @param identifier the identifier of the figure
     * @param color the colour to set
     */
    public void setBackgroundColor(String identifier, String color) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setBackgroundColorOnFigure", identifier, color));
        this.markSaved(false);
    }

    /**
     * Set the line type of the selected items.
     * @param pattern
     */
    public void setLineType(String pattern) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setLineType", pattern));
        this.markSaved(false);
    }

    /**
     * Set the radius of the selected items.
     *
     * @param radius
     */
    public void setRadius(double radius) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setRadius", radius));
        this.markSaved(false);
    }

    /**
     * Set the line stroke of the selected items.
     *
     * @param width
     */
    public void setStroke(int width) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setStroke", width));
        this.markSaved(false);
    }

    /**
     * Set the canvas to read only.
     * @param readonly
     */
    public void setReadonly(boolean readonly) {
        this.readonly = readonly;
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.setReadOnly", readonly));
    }

    /**
     * Rotate the selected items.
     *
     * @param angle
     */
    public void rotateSelected(int angle) {
        runBeforeClientResponse(
            ui -> getElement().callJsFunction("$connector.rotate", angle));
        this.markSaved(false);
    }

    /**
     * Runs the given command before the client receives a response from the server.
     *
     * @param command the command to run before the client response.
     *                Accepts a {@link SerializableConsumer} with a {@link UI} parameter.
     *                Use this parameter to access the current UI and perform any necessary operations.
     * @throws NullPointerException if the command is null
     */
    public void runBeforeClientResponse(SerializableConsumer<UI> command) {
        getElement().getNode()
            .runWhenAttached(ui -> ui.beforeClientResponse(this, context -> command.accept(ui)));
    }

    /**
     * Adds a pallet item to the pallet.
     *
     * @param designerPalletImageItem the pallet item to add
     */
    public void addPalletItem(DesignerPalletImageItem designerPalletImageItem) {
        this.designerPalletItemMap.put(designerPalletImageItem.getIdentifier().toString(), designerPalletImageItem);
    }

    /**
     * Adds a CanvasItemRightClickEventListener to the list of listeners.
     * The listener will be notified when a right-click event occurs on a canvas item.
     *
     * @param listener the CanvasItemRightClickEventListener to be added
     */
    public void addCanvasItemRightClickEventListener(CanvasItemRightClickEventListener listener) {
        if(!this.canvasItemRightClickEventListeners.contains(listener)) {
            this.canvasItemRightClickEventListeners.add(listener);
        }
    }

    /**
     * Adds a CanvasItemDoubleClickEventListener to the list of event listeners.
     *
     * @param listener the CanvasItemDoubleClickEventListener to be added
     */
    public void addCanvasItemDoubleClickEventListener(CanvasItemDoubleClickEventListener listener) {
        if(!this.canvasItemDoubleClickEventListeners.contains(listener)) {
            this.canvasItemDoubleClickEventListeners.add(listener);
        }
    }

    /**
     * Adds a {@link CanvasItemSingleClickEventListener} to the list of listeners.
     *
     * @param listener the listener to be added
     */
    public void addCanvasItemSingleClickEventListener(CanvasItemSingleClickEventListener listener) {
        if(!this.canvasItemSingleClickEventListeners.contains(listener)) {
            this.canvasItemSingleClickEventListeners.add(listener);
        }
    }

    /**
     * Adds a ConnectorEventListener to the list of listeners.
     *
     * @param listener the ConnectorEventListener to be added
     */
    public void addConnectorEventListener(ConnectorEventListener listener) {
        if(!this.connectorEventListeners.contains(listener)) {
            this.connectorEventListeners.add(listener);
        }
    }

    /**
     * Adds a FigureDeleteEventListener to the list of listeners.
     *
     * @param listener the FigureDeleteEventListener to be added
     */
    public void addFigureDeleteEventListeners(FigureDeleteEventListener listener) {
        if(!this.figureDeleteEventListeners.contains(listener)) {
            this.figureDeleteEventListeners.add(listener);
        }
    }


    /**
     * Adds a FigureMovedEventListener to the list of event listeners.
     *
     * @param listener the FigureMovedEventListener to be added
     */
    public void addFigureMovedEventListeners(FigureMovedEventListener listener) {
        if(!this.figureMovedEventListeners.contains(listener)) {
            this.figureMovedEventListeners.add(listener);
        }
    }

    /**
     * Adds a JobMouseOverListener to the list of listeners for mouse-over events in the job interface.
     *
     * @param jobMouseOverListener the listener to be added
     */
    public void addJobMouseOverEventListener(JobMouseOverListener jobMouseOverListener) {
        if(!this.jobMouseOverListeners.contains(jobMouseOverListener)) {
            this.jobMouseOverListeners.add(jobMouseOverListener);
        }
    }

    /**
     * Adds an instance of FigureUndoDeleteEventListener to the list of event listeners.
     *
     * @param listener the FigureUndoDeleteEventListener to add
     */
    public void addFigureUndoDeleteEventListeners(FigureUndoDeleteEventListener listener) {
        if(!this.figureUndoDeleteEventListeners.contains(listener)) {
            this.figureUndoDeleteEventListeners.add(listener);
        }
    }

    /**
     * Adds a CanvasUpdatedListener to the list of listeners.
     *
     * @param listener The listener to be added.
     */
    public void addCanvasUpdatedListener(CanvasUpdatedListener listener) {
        if(!this.canvasUpdatedListeners.contains(listener)) {
            this.canvasUpdatedListeners.add(listener);
        }
    }

    @ClientCallable
    private void showJobDetails(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);
            this.jobMouseOverListeners.forEach(jobMouseOverListener
                -> jobMouseOverListener.onJobMouseOverEvent(new JobMouseOverEvent(figureObj)));
        }
        catch (JacksonException e) {
            logger.error("An error has occurred processing figure json associated with a job mouse over event - [%s]!".formatted(e.getMessage()), e);
        }
    }

    /**
     * Adds a listener told whenever the user changes the canvas.
     *
     * @param listener The listener to be added.
     */
    public void addCanvasEditedListener(org.ikasan.designer.event.CanvasEditedListener listener) {
        if(!this.canvasEditedListeners.contains(listener)) {
            this.canvasEditedListeners.add(listener);
        }
    }

    /** Sent by the browser whenever the user changes the drawing on a canvas that keeps it for them. */
    @ClientCallable
    private void drawingChanged(){
        this.saved = false;
    }

    /** Sent by the browser after each command the user executes, undoes or redoes on the canvas. */
    @ClientCallable
    private void canvasEdited(String command){
        this.canvasEditedListeners.forEach(listener -> listener.canvasEdited(command));
    }

    @ClientCallable
    private void connectorEvent(String event){
        try {
            ConnectorEvent connectorEvent = mapper.readValue(event, ConnectorEvent.class);
            logger.debug("Event received: {}", connectorEvent.getCanvasJson());

            this.connectorEventListeners.forEach(listener
                -> listener.connectorEvent(connectorEvent));
        }
        catch (Exception e) {
           logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void canvasUpdatedEvent(String event){
        try {
            logger.debug("Event received: {}", event);
            CanvasUpdatedEvent canvasUpdatedEvent = mapper.readValue(event, CanvasUpdatedEvent.class);

            this.canvasUpdatedListeners.forEach(listener
                -> listener.canvasUpdated(canvasUpdatedEvent));
        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void doubleClickEvent(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            this.canvasItemDoubleClickEventListeners.forEach(listener
                -> listener.doubleClickEvent(new CanvasItemDoubleClickEvent(this.designerPalletItemMap.get(figureObj.getIdentifier())
                    , figureObj.getX(), figureObj.getY(), figureObj)));
        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void clickEvent(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            this.canvasItemSingleClickEventListeners.forEach(listener
                -> listener.singleClickEvent(new CanvasItemSingleClickEvent(this.designerPalletItemMap.get(figureObj.getIdentifier())
                , figureObj.getX(), figureObj.getY(), figureObj)));
        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void rightClickEvent(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            CanvasItemRightClickEvent event = new CanvasItemRightClickEvent(this.designerPalletItemMap.get(figureObj.getIdentifier()),
                figureObj.getX(), figureObj.getY(), figureObj);

            this.canvasItemRightClickEventListeners.forEach(listener -> listener.rightClickEvent(event));

        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void figureDeleted(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            FigureDeleteEvent figureDeleteEvent = new FigureDeleteEvent(figureObj);
            this.figureDeleteEventListeners.forEach(listener -> listener.figureDeleted(figureDeleteEvent));
        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void figureMoved(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            FigureMovedEvent figureDeleteEvent = new FigureMovedEvent(figureObj);
            this.figureMovedEventListeners.forEach(listener -> listener.figureMoved(figureDeleteEvent));
        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void undoFigureDeleted(String figure){
        try {
            Figure figureObj = mapper.readValue(figure, Figure.class);

            FigureUndoDeleteEvent figureUndoDeleteEvent = new FigureUndoDeleteEvent(figureObj);
            this.figureUndoDeleteEventListeners.forEach(listener -> listener.undoFigureDeleted(figureUndoDeleteEvent));

        }
        catch (Exception e) {
            logger.error(e.getMessage(), e);
        }
    }

    @ClientCallable
    private void canvasInitialised(){
        this.canvasInitialisedListeners.forEach(listener -> listener.canvasInitialised());
    }

    public void addCanvasInitialisedListener(CanvasInitialisedListener listener) {
        this.canvasInitialisedListeners.add(listener);
    }

    /**
     * Read the diagram as it is now, with the changes that are not saved.
     *
     * @param reader called with the diagram's JSON.
     */
    public void readJson(SerializableConsumer<String> reader) {
        getElement().callJsFunction("$connector.exportJson").then(String.class, reader);
    }

    public void exportJson(){
        getElement().callJsFunction("$connector.exportJson").then(String.class, canvasJson -> {
            this.canvasJson = canvasJson;
            logger.debug(canvasJson);
        });
    }

    public void save(String id, String name, String description){
        getElement().callJsFunction("$connector.exportJson").then(String.class, canvasJson -> {
            this.canvasJson = canvasJson;
            logger.debug(canvasJson);

            if(this.saveFunction != null) {
                this.saveFunction.save(id, name, description, canvasJson);
            }

            this.saved = true;
        });
    }

    public void importJson() {
        this.clear();
        this.importJson(this.toBack);
    }

    public void importJson(boolean toBack){
        if(this.canvasJson != null) {
            this.clear();
            getElement().callJsFunction("$connector.importJson", this.canvasJson, toBack);
            this.connectorInitialised = true;
        }
    }

    /**
     * Put a stored diagram on the canvas in place of what is there.
     *
     * @param diagram what Save saves to from now on.
     * @param json the diagram.
     */
    public void open(StoredDiagram diagram, String json) {
        try {
            this.setCanvasJson(json);
        }
        catch (Exception e) {
            logger.error("Could not open the diagram [{}]", diagram.name(), e);
            return;
        }
        this.storedDiagram = diagram;
        this.importJson(false);
    }

    /**
     * Empty the canvas for a new diagram.
     */
    public void startNew() {
        this.canvasJson = null;
        this.storedDiagram = null;
        this.clear();
        getElement().callJsFunction("$connector.drawingIsThere");
    }

    /**
     * The drawing is stored now.
     *
     * @param diagram what Save saves to from now on.
     * @param json the drawing that was stored.
     */
    public void markStored(StoredDiagram diagram, String json) {
        this.canvasJson = json;
        this.storedDiagram = diagram;
        this.markSaved(true);
    }

    /**
     * Get the stored diagram that is on the canvas.
     *
     * @return the diagram, or null when it is a new one.
     */
    public StoredDiagram getStoredDiagram() {
        return this.storedDiagram;
    }

    /**
     * Draw the diagram again when the user comes back to the canvas. After a refresh of the page it is the drawing as it
     * was before, with the changes that are not saved, and otherwise the diagram that was last opened or saved. From then
     * on, the browser reports the changes the user makes, and keeps them when the page goes away.
     *
     * @param user the name of the user.
     * @param leftBehind called with a drawing this user did not save when they left another canvas in this browser tab.
     *                   The browser goes on keeping it until {@link #goOnWith} or {@link #startNew} is called.
     */
    public void restore(String user, SerializableConsumer<KeptDrawing> leftBehind) {
        this.user = user;
        getElement().callJsFunction("$connector.startEditing", user).then(String.class, kept -> {
            KeptDrawing drawing = this.readKeptDrawing(kept);
            if(drawing != null && this.name.equals(drawing.canvas())) {
                this.drawAgain(drawing);
            }
            else if(drawing != null && user.equals(drawing.user()) && !drawing.isEmpty()) {
                leftBehind.accept(drawing);
            }
            else {
                this.drawLastOpenedOrSaved();
            }
        });
    }

    /**
     * Put a drawing that was left behind on the canvas. It is still not saved.
     */
    public void goOnWith(KeptDrawing drawing) {
        this.canvasJson = null;
        this.storedDiagram = drawing.stored();
        this.drawAgain(drawing);
    }

    private KeptDrawing readKeptDrawing(String kept) {
        try {
            return kept == null ? null : this.mapper.readValue(kept, KeptDrawing.class);
        }
        catch (JacksonException e) {
            logger.error("Could not read the drawing the browser kept", e);
            return null;
        }
    }

    private void drawAgain(KeptDrawing drawing) {
        String lastOpenedOrSaved = this.canvasJson;
        try {
            if(drawing.isEmpty()) {
                getElement().callJsFunction("$connector.drawingIsThere");
            }
            else {
                // the images have other addresses on the new page
                this.setCanvasJson(drawing.diagram());
                this.importJson(false);
            }
            this.markSaved(false);
        }
        catch (Exception e) {
            logger.error("Could not draw the diagram again", e);
        }
        finally {
            this.canvasJson = lastOpenedOrSaved;
        }
    }

    private void drawLastOpenedOrSaved() {
        if(this.canvasJson == null) {
            this.startNew();
            return;
        }
        try {
            // the images have other addresses when the page was refreshed
            this.setCanvasJson(this.canvasJson);
        }
        catch (Exception e) {
            logger.error("Could not give the images of the diagram their addresses", e);
        }
        this.importJson(false);
    }

    public void exportPng(){
        getElement().callJsFunction("$connector.exportPng");
    }

    public void undo(){
        getElement().callJsFunction("$connector.undo");
    }

    public void redo(){
        getElement().callJsFunction("$connector.redo");
    }

    public void copy(){
        getElement().callJsFunction("$connector.copy");
    }

    public void paste(){
        getElement().callJsFunction("$connector.paste");
    }

    public void delete(){
        getElement().callJsFunction("$connector.delete");
    }

    public void clear(){
        getElement().callJsFunction("$connector.clear");
        this.markSaved(true);
    }

    public void zoomIn(){
        getElement().callJsFunction("$connector.zoomIn");
    }

    public void zoomOut(){
        getElement().callJsFunction("$connector.zoomOut");
    }

    public void setCanvasJson(String canvasJson) throws IOException {
        if(this.designerDynamicImageManager != null) {
            this.canvasJson = this.designerDynamicImageManager.parse(canvasJson);
        }
        else {
            this.canvasJson = canvasJson;
        }
    }

    public boolean isSaved() {
        return saved;
    }

    /** Note whether the drawing is saved, and tell the browser, which keeps what is not when the page goes away. */
    private void markSaved(boolean saved) {
        this.saved = saved;
        if(this.user != null) {
            getElement().callJsFunction("$connector.describeDrawing",
                this.storedDiagram == null ? null : this.mapper.writeValueAsString(this.storedDiagram), !saved);
        }
    }
}
