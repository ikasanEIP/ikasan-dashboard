package org.ikasan.testharness.pages;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static com.microsoft.playwright.options.MouseButton.RIGHT;

/**
 * The business stream designer (BusinessStreamDesignerView, route 'designer') and the read-only business stream
 * view ('visualisationTab/BUSINESS_STREAM:&lt;name&gt;'). Both draw with draw2d inside a canvas div; the diagram's
 * figures and connections are read from draw2d in the browser ({@code el.$connector.designer}), which is also what
 * the designer saves ({@code el.$connector.exportJson()}).
 */
public class DesignerPage
{
    /** A figure on the canvas: its draw2d id and type, its text (labels) and colour (boundaries), as hex. */
    public record Figure(String id, String type, String text, String color) {}

    private static final String DESIGNER_CANVAS = "[id^='canvas-viewport-']";
    private static final String VIEWER_CANVAS = "[id^='business-stream-viewport-']";

    private final Page page;
    private String canvas = DESIGNER_CANVAS;

    public DesignerPage(Page page)
    {
        this.page = page;
    }

    public Page page()
    {
        return page;
    }

    /** Open the designer with an empty canvas. */
    public DesignerPage open()
    {
        canvas = DESIGNER_CANVAS;
        Vaadin.gotoRoute(page, "designer");
        awaitCanvas();
        return this;
    }

    /** Refresh the page in the browser, as F5 does. */
    public void refresh()
    {
        page.reload();
        awaitCanvas();
    }

    /** Whether the browser can load the image of a figure from the address the canvas has for it. */
    public boolean imageLoads(String figureId)
    {
        return (Boolean) page.locator(canvas).first().evaluate("(el, id) => new Promise(done => { const image = new Image();"
            + " image.onload = () => done(true); image.onerror = () => done(false);"
            + " image.src = el.$connector.designer.getFigure(id).getPath(); })", figureId);
    }

    /** Open the read-only view of a saved business stream. */
    public DesignerPage openStream(String name)
    {
        canvas = VIEWER_CANVAS;
        Vaadin.gotoRoute(page, "visualisationTab/BUSINESS_STREAM:" + name);
        awaitCanvas();
        return this;
    }

    /**
     * Read the draw2d canvas already on the page, such as a job plan instance's Job Plan Visualisation tab, which
     * draws with the same designer canvas. Waits for the canvas without navigating.
     */
    public DesignerPage onCurrentPage()
    {
        // a view may hold several designer canvases (the instance view splits job plan and job), some hidden: pick the
        // displayed one whose diagram has been drawn, by its id
        Object id;
        try
        {
            id = page.waitForFunction("sel => { const all = Array.from(document.querySelectorAll(sel))"
                + ".filter(el => el.$connector && el.$connector.designer && el.$connector.designer.getFigures().getSize() > 0);"
                + " const shown = all.find(el => el.offsetParent !== null) || all[0]; return shown ? shown.id : null; }",
                DESIGNER_CANVAS).jsonValue();
        }
        catch (com.microsoft.playwright.TimeoutError e)
        {
            Object canvases = page.evaluate("sel => Array.from(document.querySelectorAll(sel)).map(el => ({ id: el.id,"
                + " tag: el.tagName, shown: el.offsetParent !== null, connector: !!el.$connector,"
                + " keys: el.$connector ? Object.keys(el.$connector).join(',') : '',"
                + " figures: el.$connector && el.$connector.designer ? el.$connector.designer.getFigures().getSize() : -1 }))",
                DESIGNER_CANVAS);
            throw new AssertionError("no drawn designer canvas on " + page.url() + "; canvases: " + canvases, e);
        }
        canvas = "[id='" + id + "']";
        return this;
    }

    /** Wait for a figure whose id or text contains {@code part}; on timeout, report the figures there are. */
    public void awaitFigureContaining(String part)
    {
        try
        {
            page.waitForFunction("a => { const el = document.querySelector(a[0]); return el && el.$connector"
                + " && el.$connector.designer.getFigures().asArray().some(f => String(f.getId()).includes(a[1])"
                + " || (f.getText && String(f.getText()).includes(a[1]))); }", List.of(canvas, part));
        }
        catch (com.microsoft.playwright.TimeoutError e)
        {
            throw new AssertionError("no figure containing '" + part + "' on " + canvas + "; figures: " + figures(), e);
        }
    }

    /** Wait until the canvas shows at least one figure (diagrams are imported asynchronously). */
    public void awaitAnyFigure()
    {
        page.waitForFunction("sel => { const el = document.querySelector(sel); return el && el.$connector"
            + " && el.$connector.designer && el.$connector.designer.getFigures().getSize() > 0; }", canvas);
    }

    /**
     * Open the visual job plan editor (route 'jobTemplateManagement/&lt;plan&gt;/&lt;child plan&gt;') and wait until the plan's
     * jobs are drawn (the diagram is imported asynchronously).
     */
    public DesignerPage openJobPlan(String plan, String childPlan, String anyJobIdentifier)
    {
        canvas = DESIGNER_CANVAS;
        Vaadin.gotoRoute(page, "jobTemplateManagement/" + plan + "/" + childPlan);
        awaitCanvas();
        awaitFigure(anyJobIdentifier);
        return this;
    }

    /**
     * Open the visual job plan editor on a plan with no jobs of its own, where nothing is drawn: wait for the canvas
     * only.
     */
    public DesignerPage openJobPlanWithoutJobs(String plan, String childPlan)
    {
        canvas = DESIGNER_CANVAS;
        Vaadin.gotoRoute(page, "jobTemplateManagement/" + plan + "/" + childPlan);
        awaitCanvas();
        return this;
    }

    /** Wait until a figure with the id is on the canvas. */
    public void awaitFigure(String id)
    {
        page.waitForFunction("a => { const el = document.querySelector(a[0]); return el && el.$connector.designer.getFigures()"
            + ".asArray().some(f => f.getId() === a[1]); }", List.of(canvas, id));
    }

    /**
     * Connect a job to another, from its right-hand port to the other's left-hand port, as dragging between them does.
     * Ports are found by where they sit: jobs drawn from the stored plan name theirs (rightHybridSource,
     * leftHybridTarget), jobs just added do not.
     */
    public void connectJobs(String fromJobId, String toJobId)
    {
        page.locator(canvas).first().evaluate("(el, a) => { const c = el.$connector.designer;"
            + " const port = (id, side) => { const f = c.getFigure(id); const p = f.getPorts().asArray()"
            + ".find(p => p.getLocator().NAME === 'draw2d.layout.locator.' + side + 'Locator');"
            + " if (!p) throw new Error('no ' + side + ' port on ' + id); return p; };"
            + " c.getCommandStack().execute(new draw2d.command.CommandConnect(port(a[0], 'Right'), port(a[1], 'Left'))); }",
            List.of(fromJobId, toJobId));
    }

    /**
     * Move a figure to x, y, keeping its job group (image and label) together, as dragging it does.
     */
    public void move(String id, int x, int y)
    {
        page.locator(canvas).first().evaluate("(el, a) => { const c = el.$connector.designer; const f = c.getFigure(a[0]);"
            + " const target = f.getComposite ? (f.getComposite() || f) : f;"
            + " const dx = a[1] - f.getX(), dy = a[2] - f.getY();"
            + " const move = new draw2d.command.CommandMove(target); move.setPosition(target.getX() + dx, target.getY() + dy);"
            + " c.getCommandStack().execute(move); }",
            List.of(id, x, y));
    }

    /** Set a figure's bounds (e.g. an AND/OR grouping box). */
    public void setBounds(String id, int x, int y, int width, int height)
    {
        page.locator(canvas).first().evaluate("(el, a) => { const f = el.$connector.designer.getFigure(a[0]);"
            + " f.setPosition(a[1], a[2]); f.setDimension(a[3], a[4]); }", List.of(id, x, y, width, height));
    }

    /** A figure's bounds: x, y, width, height. */
    @SuppressWarnings("unchecked")
    public List<Number> bounds(String id)
    {
        List<Number> bounds = (List<Number>) page.locator(canvas).first().evaluate("(el, id) => { const f = el.$connector.designer"
            + ".getFigure(id); return [f.getX(), f.getY(), f.getWidth(), f.getHeight()]; }", id);
        // the browser gives a whole number as another type than a broken one
        return bounds.stream().map(Number::doubleValue).map(Number.class::cast).toList();
    }

    private void awaitCanvas()
    {
        page.locator(canvas + " svg").first().waitFor();
        page.waitForFunction("sel => { const el = document.querySelector(sel); return el && el.$connector && el.$connector.designer; }",
            canvas);
        Vaadin.waitForVaadin(page);
    }

    // ------------------------------------------------------------------------------------------------- palette

    public void openPalette(String name)
    {
        Locator heading = page.locator("#canvas-palette vaadin-accordion-heading").filter(new Locator.FilterOptions().setHasText(name)).first();
        Locator panel = heading.locator("xpath=ancestor::vaadin-accordion-panel[1]");
        if (panel.getAttribute("opened") == null)
        {
            heading.click();
            Vaadin.waitForVaadin(page);
        }
    }

    /** Add an Ikasan flow: the General palette's flow item opens a list of the integration modules' flows. */
    public void addFlow(String module, String flow)
    {
        openPalette("General");
        page.locator("#canvas-palette img[src$='flow.png']").first().dblclick();
        Locator dialog = Vaadin.dialog(page, "Please select a flow");
        Grid flows = new Grid(dialog.locator("vaadin-grid").first());
        // with many modules, the grid renders the first of them only
        flows.filterBy(dialog.locator("vaadin-text-field").first(), module);
        flows.waitForText(module);
        // several modules can have a flow of this name: choose the module's
        flows.doubleClickRowWhere(module, flow);
        awaitText(module + "." + flow);
    }

    /** Add a message channel with the name (the General palette's channel item asks for it). */
    public void addMessageChannel(String name)
    {
        openPalette("General");
        page.locator("#canvas-palette img[src$='message-channel.png']").first().dblclick();
        Locator dialog = Vaadin.dialog(page, "Provide message channel name");
        Vaadin.fillField(Vaadin.field(dialog, "Message channel name"), name);
        Vaadin.button(dialog, "OK").click();
        Vaadin.waitForVaadin(page);
        awaitText(name);
    }

    /** Wait until a label with the text is on the canvas. */
    public void awaitText(String text)
    {
        page.waitForFunction("a => { const el = document.querySelector(a[0]); return el && el.$connector.designer.getFigures().asArray()"
            + ".some(f => f.getText && f.getText() === a[1]); }", List.of(canvas, text));
    }

    /**
     * Connect two figures, output port to input port, as dragging between their ports does (draw2d's connect
     * command, so it can be undone and is saved like a drawn connection).
     */
    public void connect(String fromFigureId, String toFigureId)
    {
        page.locator(canvas).first().evaluate("(el, a) => { const c = el.$connector.designer;"
            + " c.getCommandStack().execute(new draw2d.command.CommandConnect("
            + "c.getFigure(a[0]).getPorts().get(3), c.getFigure(a[1]).getPorts().get(0))); }", List.of(fromFigureId, toFigureId));
    }

    /** Double-click a flow on the canvas and choose "Add connected flows". */
    public void addConnectedFlows(String module, String flow)
    {
        doubleClick(flowFigureId(module, flow));
        page.locator("#addConnectedFlowsButton").click();
        Vaadin.waitForVaadin(page);
    }

    /** Double-click a flow on the canvas and choose "Connection details". */
    public ConnectionDetails openConnectionDetails(String module, String flow)
    {
        doubleClick(flowFigureId(module, flow));
        page.locator("#connectionDetailsButton").click();
        Vaadin.waitForVaadin(page);
        return new ConnectionDetails(Vaadin.dialog(page, "Connections of " + module + "." + flow));
    }

    /**
     * The rows of the connections that "Connection details" of a flow shows. None when no dialog opens, which is so when the
     * dashboard has not read the configuration of the flow's module yet.
     */
    public List<java.util.Map<String, String>> connectionsOf(String module, String flow)
    {
        doubleClick(flowFigureId(module, flow));
        page.locator("#connectionDetailsButton").click();
        Vaadin.waitForVaadin(page);
        if (page.locator("vaadin-dialog[opened] #connectionsGrid").count() == 0)
        {
            return List.of();
        }
        ConnectionDetails details = new ConnectionDetails(Vaadin.dialog(page, "Connections of " + module + "." + flow));
        List<java.util.Map<String, String>> rows = details.connections().rows();
        details.close();
        return rows;
    }

    /** Double-click a flow on the canvas and give the texts of the buttons its menu shows. */
    public List<String> flowMenu(String module, String flow)
    {
        doubleClick(flowFigureId(module, flow));
        page.locator("#addConnectedFlowsButton").waitFor();
        return page.locator("vaadin-dialog[opened] vaadin-button:visible").allInnerTexts().stream().map(String::trim).toList();
    }

    /** Close the menu that is open. */
    public void closeMenu()
    {
        page.keyboard().press("Escape");
        assertThat(page.locator("vaadin-dialog[opened]")).hasCount(0);
    }

    /** The id of the label grouped with a figure. */
    public String labelFigureId(String figureId)
    {
        return (String) page.locator(canvas).first().evaluate("(el, id) => el.$connector.designer.getFigure(id).getComposite()"
            + ".getAssignedFigures().asArray().find(f => f.getText).getId()", figureId);
    }

    /** The dialog that says why flows are connected, and which consumers and producers are not recognised. */
    public record ConnectionDetails(Locator dialog)
    {
        public Grid connections()
        {
            return new Grid(dialog.locator("#connectionsGrid"));
        }

        public Grid unrecognised()
        {
            return new Grid(dialog.locator("#unrecognisedComponentsGrid"));
        }

        public void close()
        {
            dialog.page().keyboard().press("Escape");
            com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat(dialog).hasCount(0);
        }
    }

    /** Right-click a suggested link (a dashed connection) and accept it. */
    public void acceptLink(String fromFigureId, String toFigureId)
    {
        rightClick(CONNECTION, List.of(fromFigureId, toFigureId));
        page.locator("#acceptSuggestedLinkButton").click();
        Vaadin.waitForVaadin(page);
    }

    /** Right-click a suggested link (a dashed connection) and remove it. */
    public void removeLink(String fromFigureId, String toFigureId)
    {
        rightClick(CONNECTION, List.of(fromFigureId, toFigureId));
        page.locator("#removeSuggestedLinkButton").click();
        Vaadin.waitForVaadin(page);
    }

    private static final String CONNECTION = "c.getLines().asArray().find(l => l.getSource().getParent().getId() === id[0]"
        + " && l.getTarget().getParent().getId() === id[1])";

    /** Select an item as a user does, with a click, then right-click it: the menu is for what is selected. */
    private void rightClick(String figure, Object id)
    {
        Point at = middleOf(figure, id);
        page.mouse().click(at.x(), at.y());
        page.mouse().click(at.x(), at.y(), new com.microsoft.playwright.Mouse.ClickOptions().setButton(RIGHT));
    }

    /** Double-click an item, such as a flow. */
    public void doubleClick(String figureId)
    {
        Point at = middleOf("c.getFigure(id)", figureId);
        page.mouse().dblclick(at.x(), at.y());
        Vaadin.waitForVaadin(page);
    }

    /** Right-click an item that is a figure, not a connection. */
    public void rightClick(String figureId)
    {
        rightClick("c.getFigure(id)", figureId);
        Vaadin.waitForVaadin(page);
    }

    /**
     * Right-click an item in the order of Windows: the menu of the item opens while the button is down, and the browser is
     * asked for its own menu when it is released, wherever the mouse is by then. True when the browser would show it.
     */
    public boolean browserMenuOpensOverTheMenuOf(String figureId)
    {
        Point at = middleOf("c.getFigure(id)", figureId);
        page.mouse().click(at.x(), at.y());
        // other systems ask for the browser's menu when the button is pressed, which does not happen on Windows
        page.evaluate("() => window.addEventListener('contextmenu', e => { e.preventDefault(); e.stopImmediatePropagation(); },"
            + " { capture: true, once: true })");
        page.mouse().down(new com.microsoft.playwright.Mouse.DownOptions().setButton(RIGHT));
        assertThat(page.locator("vaadin-dialog[opened]")).hasCount(1);
        Vaadin.waitForVaadin(page);
        page.mouse().up(new com.microsoft.playwright.Mouse.UpOptions().setButton(RIGHT));
        return (Boolean) page.evaluate("([x, y]) => { const under = document.elementFromPoint(x, y);"
            + " if (under.closest('[id^=canvas-viewport-]')) throw new Error('the menu is not under the mouse');"
            + " return under.dispatchEvent(new MouseEvent('contextmenu',"
            + " { bubbles: true, cancelable: true, composed: true, button: 2, clientX: x, clientY: y })); }", List.of(at.x(), at.y()));
    }

    private record Point(double x, double y)
    {
    }

    /** The middle of an item in the window, once it is scrolled there; for a connection that of a piece no other one covers. */
    private Point middleOf(String figure, Object id)
    {
        page.locator(canvas).first().evaluate("(el, id) => { const c = el.$connector.designer; const f = " + figure + ";"
            + " f.shape.node.scrollIntoView({ block: 'center', inline: 'center' }); }", id);
        @SuppressWarnings("unchecked")
        List<Number> at = (List<Number>) page.locator(canvas).first().evaluate("(el, id) => { const c = el.$connector.designer;"
            + " const f = " + figure + "; let x = f.getX() + f.getWidth() / 2, y = f.getY() + f.getHeight() / 2;"
            + " if (f.getSource) { const v = f.getVertices().asArray();"
            + " const middles = v.slice(1).map((to, i) => ({ x: (v[i].x + to.x) / 2, y: (v[i].y + to.y) / 2 }));"
            + " const free = middles.find(m => c.getBestLine(m.x, m.y) === f);"
            + " if (!free) throw new Error('other connections cover ' + JSON.stringify(id)); x = free.x; y = free.y; }"
            + " const p = c.fromCanvasToDocumentCoordinate(x, y); return [p.x - window.scrollX, p.y - window.scrollY]; }", id);
        return new Point(at.get(0).doubleValue(), at.get(1).doubleValue());
    }

    /** Click an item, which selects it. */
    public void click(String figureId)
    {
        Point at = middleOf("c.getFigure(id)", figureId);
        page.mouse().click(at.x(), at.y());
    }

    /** Click an item with the shift key, which adds it to what is selected. */
    public void clickToo(String figureId)
    {
        page.keyboard().down("Shift");
        click(figureId);
        page.keyboard().up("Shift");
    }

    /** Move the mouse over the canvas, to a place this far from its top left corner in the window. */
    public void hover(int x, int y)
    {
        com.microsoft.playwright.options.BoundingBox at = page.locator(canvas).first().boundingBox();
        page.mouse().move(at.x + x - 10, at.y + y - 10);
        page.mouse().move(at.x + x, at.y + y);
    }

    /** Select an item and move it with the mouse, pixel by pixel as a hand does. */
    public void dragWithMouse(String figureId, int dx, int dy)
    {
        click(figureId);
        Point at = middleOf("c.getFigure(id)", figureId);
        drag(at, new Point(at.x() + dx, at.y() + dy));
    }

    /** Draw a connection with the mouse, from the right-hand port of an icon to the left-hand port of another. */
    public void connectWithMouse(String fromFigureId, String toFigureId)
    {
        middleOf("c.getFigure(id)", fromFigureId);
        @SuppressWarnings("unchecked")
        List<Number> ends = (List<Number>) page.locator(canvas).first().evaluate("(el, a) => { const c = el.$connector.designer;"
            + " const port = (id, side) => { const p = c.getFigure(id).getPorts().asArray().sort((p, q) => side"
            + " * (q.getAbsoluteX() - p.getAbsoluteX()))[0];"
            + " const at = c.fromCanvasToDocumentCoordinate(p.getAbsoluteX(), p.getAbsoluteY());"
            + " return [at.x - window.scrollX, at.y - window.scrollY]; };"
            + " return [...port(a[0], 1), ...port(a[1], -1)]; }", List.of(fromFigureId, toFigureId));
        drag(new Point(ends.get(0).doubleValue(), ends.get(1).doubleValue()),
            new Point(ends.get(2).doubleValue(), ends.get(3).doubleValue()));
    }

    private void drag(Point from, Point to)
    {
        page.mouse().move(from.x(), from.y());
        page.mouse().down();
        page.mouse().move(to.x(), to.y(), new com.microsoft.playwright.Mouse.MoveOptions().setSteps(15));
        page.mouse().up();
        Vaadin.waitForVaadin(page);
    }

    /** Add a text, which the palette puts on the canvas with the words "double click to edit"; returns its figure id. */
    public String addText()
    {
        openPalette("General");
        return addedBy(() -> page.locator("#canvas-palette img[src$='text.png']").first().dblclick()).getFirst();
    }

    /** Add a shape of the palette: rectangle, triangle, oval or circle; returns its figure id. */
    public String addShape(String shape)
    {
        openPalette("Shapes");
        return addedBy(() -> page.locator("#canvas-palette img[src$='" + shape + ".png']").first().dblclick()).getFirst();
    }

    /** Select an item, copy it and paste it, with the buttons above the canvas; returns the ids of the figures that are new. */
    public List<String> copyAndPaste(String figureId)
    {
        click(figureId);
        press("Copy");
        return paste();
    }

    /** Paste what was copied before; returns the ids of the figures that are new. */
    public List<String> paste()
    {
        return addedBy(() -> press("Paste"));
    }

    /** Do something that adds figures, and give their ids once they are there. */
    public List<String> addedBy(Runnable action)
    {
        Set<String> before = figures().stream().map(Figure::id).collect(java.util.stream.Collectors.toSet());
        action.run();
        page.waitForFunction("a => document.querySelector(a[0]).$connector.designer.getFigures().getSize() > a[1]",
            List.of(canvas, before.size()));
        Vaadin.waitForVaadin(page);
        return figures().stream().map(Figure::id).filter(id -> !before.contains(id)).toList();
    }

    /** Double-click a text on the canvas and type another. */
    public void editText(String figureId, String text)
    {
        doubleClick(figureId);
        Locator editor = page.locator("#inplaceeditor");
        editor.fill(text);
        editor.press("Enter");
        awaitText(text);
        // it fades away
        assertThat(editor).hasCount(0);
        Vaadin.waitForVaadin(page);
    }

    /** Upload an image for integrated systems, from the palette's plus button. */
    public void uploadSystemImage(Path image)
    {
        ImageUpload upload = openImageUpload();
        upload.choose(image);
        assertThat(upload.dialog().locator("vaadin-upload-file[complete]").first()).isAttached();
        upload.save();
        assertThat(systemImage(image.getFileName().toString())).isVisible();
    }

    /** Open the dialog that adds an image for integrated systems. */
    public ImageUpload openImageUpload()
    {
        openPalette("Integrated Systems");
        page.locator("#canvas-palette vaadin-icon[icon='vaadin:plus']").last().click();
        return new ImageUpload(Vaadin.dialog(page, "Add Integrated System"));
    }

    /** The dialog that adds an image for integrated systems. */
    public record ImageUpload(Locator dialog)
    {
        public void choose(Path file)
        {
            dialog.locator("#integratedSystemUpload input[type=file]").setInputFiles(file);
        }

        public void save()
        {
            dialog.locator("#integratedSystemUploadSaveButton").click();
            Vaadin.waitForVaadin(dialog.page());
        }
    }

    /** Add an integrated system with the image to the canvas; returns its figure id. */
    public String addSystem(String imageFile)
    {
        openPalette("Integrated Systems");
        systemImage(imageFile).dblclick();
        awaitFigureContaining("INTEGRATED_SYSTEM:");
        Vaadin.waitForVaadin(page);
        return figures().stream().map(Figure::id).filter(id -> id.startsWith("INTEGRATED_SYSTEM:")).reduce((first, last) -> last)
            .orElseThrow();
    }

    private Locator systemImage(String imageFile)
    {
        return page.locator("#canvas-palette img[src$='" + imageFile + "']").first();
    }

    // ------------------------------------------------------------------------------------------------- questions

    /** The question whether to go on without saving. */
    public Locator unsavedChangesQuestion()
    {
        return page.locator("vaadin-confirm-dialog[opened]").filter(new Locator.FilterOptions().setHasText("unsaved changes"));
    }

    /** The question with the id, such as the one that is asked before a stream is replaced. */
    public Locator question(String id)
    {
        return page.locator("vaadin-confirm-dialog#" + id + "[opened]");
    }

    /** Answer a question that must be open: go on, or cancel. */
    public void answer(Locator question, boolean goOn)
    {
        assertThat(question).hasCount(1);
        question.locator("vaadin-button[slot='" + (goOn ? "confirm" : "cancel") + "-button']").click();
        assertThat(question).hasCount(0);
        Vaadin.waitForVaadin(page);
    }

    /** Press a button above the canvas, by its title: Undo, Redo, Copy, Paste. */
    public void press(String title)
    {
        page.locator("#canvas-actions vaadin-button[title='" + title + "']").first().click();
        Vaadin.waitForVaadin(page);
    }

    // ------------------------------------------------------------------------------------------------- reading the diagram

    /**
     * The connections by the labels of what they join, {@code "<from> -> <to>"}, a dashed one (a suggested link) as
     * {@code "<from> - -> <to>"}.
     */
    @SuppressWarnings("unchecked")
    public List<String> labelledConnections()
    {
        return (List<String>) page.locator(canvas).first().evaluate("el => { const c = el.$connector.designer;"
            + " const label = icon => { const group = icon.getComposite(); const text = group === null ? null"
            + " : group.getAssignedFigures().asArray().find(f => f.getText); return text ? text.getText() : icon.getId(); };"
            + " return c.getLines().asArray().map(l => label(l.getSource().getParent())"
            + " + (l.getDashArray() ? ' - -> ' : ' -> ') + label(l.getTarget().getParent())); }");
    }

    /** The texts on the canvas. */
    public List<String> texts()
    {
        return figures().stream().map(Figure::text).filter(java.util.Objects::nonNull).toList();
    }

    /** The id of the message channel or file location with the label. */
    public String channelFigureId(String label)
    {
        return String.valueOf(page.locator(canvas).first().evaluate("(el, label) => { const text = el.$connector.designer.getFigures()"
            + ".asArray().find(f => f.getText && f.getText() === label);"
            + " if (!text) throw new Error('no label ' + label); return text.getComposite().getAssignedFigures().asArray()"
            + ".map(f => f.getId()).find(id => id.startsWith('MESSAGE_CHANNEL:')); }", label));
    }

    @SuppressWarnings("unchecked")
    public List<Figure> figures()
    {
        List<Map<String, Object>> raw = (List<Map<String, Object>>) page.locator(canvas).first().evaluate(
            "el => el.$connector.designer.getFigures().asArray().map(f => ({ id: f.getId(), type: f.NAME,"
                + " text: f.getText ? f.getText() : null, color: f.getColor ? f.getColor().hash() : null }))");
        return raw.stream().map(f -> new Figure(String.valueOf(f.get("id")), String.valueOf(f.get("type")),
            (String) f.get("text"), (String) f.get("color"))).toList();
    }

    /** What is stored of a figure, such as its {@code bgColor}, {@code stroke} and {@code dasharray}. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> attributes(String figureId)
    {
        return (Map<String, Object>) page.locator(canvas).first().evaluate(
            "(el, id) => JSON.parse(JSON.stringify(el.$connector.designer.getFigure(id).getPersistentAttributes()))", figureId);
    }

    /** The connections: source and target figure ids. */
    @SuppressWarnings("unchecked")
    public List<List<String>> connections()
    {
        return (List<List<String>>) page.locator(canvas).first().evaluate(
            "el => el.$connector.designer.getLines().asArray().map(l => [l.getSource().getParent().getId(), l.getTarget().getParent().getId()])");
    }

    /** The id of the flow figure (an image whose id is FLOW:&lt;module&gt;.&lt;flow&gt;:&lt;uuid&gt;). */
    public String flowFigureId(String module, String flow)
    {
        return figures().stream().map(Figure::id).filter(id -> id.startsWith("FLOW:" + module + "." + flow + ":")).findFirst()
            .orElseThrow(() -> new AssertionError("no figure for flow " + module + "." + flow + " in " + figures()));
    }

    // ------------------------------------------------------------------------------------------------- menus

    /** The names of the menus. */
    public List<String> menus()
    {
        return page.locator("#canvas-menu vaadin-menu-bar-button:visible").allInnerTexts().stream().map(String::trim).toList();
    }

    /** Choose File > item (New, Open, Save, Save as, Manage). */
    public void file(String item)
    {
        page.locator("#canvas-menu vaadin-menu-bar-button").filter(new Locator.FilterOptions().setHasText("File")).first().click();
        page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM,
            new Page.GetByRoleOptions().setName(item).setExact(true)).first().click();
        Vaadin.waitForVaadin(page);
    }

    /** File > New, confirming that what is on the canvas need not be saved. */
    public void newCanvasWithoutSaving()
    {
        file("New");
        page.locator("vaadin-confirm-dialog[opened]").filter(new Locator.FilterOptions().setHasText("unsaved changes"))
            .locator("vaadin-button[slot='confirm-button']").click();
        Vaadin.waitForVaadin(page);
        page.waitForFunction("sel => { const el = document.querySelector(sel); return el && el.$connector && el.$connector.designer"
            + " && el.$connector.designer.getFigures().getSize() === 0; }", canvas);
    }

    /** File > Save as: name and describe the stream and save it. */
    public void saveAs(String name, String description)
    {
        file("Save as");
        Locator dialog = Vaadin.dialog(page, "Business Stream Management");
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Name"), name);
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Description"), description);
        Vaadin.button(dialog, "Save").click();
        Vaadin.waitForVaadin(page);
    }

    /** File > Open: double-click the stream in the list. */
    public void openSaved(String name)
    {
        file("Open");
        Locator dialog = Vaadin.dialog(page, "Business Streams");
        Grid streams = new Grid(dialog.locator("vaadin-grid").first());
        streams.waitForText(name);
        streams.root().locator("vaadin-grid-cell-content").filter(new Locator.FilterOptions().setHasText(name)).first().dblclick();
        Vaadin.waitForVaadin(page);
        assertThat(page.locator(canvas + " svg").first()).isVisible();
    }

    /** File > Manage: delete a saved stream, and close the dialog. */
    public void deleteSaved(String name)
    {
        file("Manage");
        Locator dialog = Vaadin.dialog(page, "Business Streams");
        Grid streams = new Grid(dialog.locator("vaadin-grid").first());
        streams.waitForText(name);
        streams.inRow(name, "vaadin-icon[icon='vaadin:trash']").click();
        Vaadin.confirm(page);
        streams.waitForNoText(name);
        Vaadin.closeDialog(page, dialog);
    }

    /** File > Manage: download the JSON of a saved stream, and close the dialog. */
    public Path downloadStream(String name)
    {
        file("Manage");
        Locator dialog = Vaadin.dialog(page, "Business Streams");
        Grid streams = new Grid(dialog.locator("vaadin-grid").first());
        streams.waitForText(name);
        Download download = page.waitForDownload(() -> streams.inRow(name, "vaadin-icon[icon='vaadin:download']").click());
        Path file = download.path();
        Vaadin.closeDialog(page, dialog);
        assertThat(dialog).hasCount(0);
        return file;
    }

    /** Upload the JSON of a stream as a new one, in the tools of the visualisation view. */
    public void uploadStream(String name, String description, Path json)
    {
        Vaadin.gotoRoute(page, "visualisation");
        page.getByText("Tools and Visualisations").click();
        page.locator("#uploadBusinessStreamButton").click();
        Locator dialog = Vaadin.dialog(page, "Business Stream Management");
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Name"), name);
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Description"), description);
        dialog.locator("#businessStreamUpload input[type=file]").setInputFiles(json);
        // the upload completes when the file entry is marked complete
        assertThat(dialog.locator("vaadin-upload-file[complete]").first()).isAttached();
        page.locator("#businessStreamUploadSaveButton").click();
        assertThat(dialog).hasCount(0);
        Vaadin.waitForVaadin(page);
    }
}
