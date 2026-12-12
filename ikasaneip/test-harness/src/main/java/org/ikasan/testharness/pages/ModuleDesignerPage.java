package org.ikasan.testharness.pages;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * The module designer (ModuleDesignerView, route 'moduleDesigner'): a no-code way to build an Ikasan module, one flow
 * at a time. The plan the view is built to is ikasaneip/developer/docs/module-designer/plan.md; this page object grows
 * with it.
 */
public class ModuleDesignerPage
{
    public static final String ROUTE = "moduleDesigner";
    public static final String MENU_ITEM = "moduleDesignerMenuItem";

    /** The Administration group the menu item sits in; it is collapsed until opened. */
    public static final String PARENT_MENU_ITEM = "adminMenuItem";

    private final Page page;

    public ModuleDesignerPage(Page page)
    {
        this.page = page;
    }

    public Page page()
    {
        return page;
    }

    /** Open the module designer by its address, and wait for it to be shown. */
    public ModuleDesignerPage open()
    {
        Vaadin.gotoRoute(page, ROUTE);
        return awaitShown();
    }

    /** Wait for the module designer to be shown, after arriving by its menu item or address. */
    public ModuleDesignerPage awaitShown()
    {
        assertThat(title()).isVisible();
        return this;
    }

    /** The whole view; absent when the user was turned away. */
    public Locator view()
    {
        return page.locator("#moduleDesignerView");
    }

    public Locator title()
    {
        return page.locator("#moduleDesignerTitle");
    }

    public Locator description()
    {
        return page.locator("#moduleDesignerDescription");
    }

    /** The side menu's item for the view, under Administration. */
    public Locator menuItem()
    {
        return page.locator("#" + MENU_ITEM);
    }

    // ------------------------------------------------------------------------------------------------- the flow bar

    /** What the view's data-shown-flow says when the design has no flow. */
    public static final String NO_FLOW = "-none-";

    public Locator flowSelect()
    {
        return page.locator("#moduleDesignerFlowSelect");
    }

    public Locator addFlowButton()
    {
        return page.locator("#moduleDesignerAddFlowButton");
    }

    public Locator flowPropertiesButton()
    {
        return page.locator("#moduleDesignerFlowPropertiesButton");
    }

    public Locator deleteFlowButton()
    {
        return page.locator("#moduleDesignerDeleteFlowButton");
    }

    public Locator modulePropertiesButton()
    {
        return page.locator("#moduleDesignerModulePropertiesButton");
    }

    /** Says the design has no flow yet; shown only then. */
    public Locator noFlowHint()
    {
        return page.locator("#moduleDesignerNoFlowHint");
    }

    /** "Design: &lt;name&gt;", or that it is not saved yet. */
    public Locator designName()
    {
        return page.locator("#moduleDesignerDesignName");
    }

    /**
     * Wait until the canvas shows this flow's drawing ({@link #NO_FLOW}: none). The view says so once the drawing is
     * imported; drawing before then would be lost.
     */
    public void awaitShownFlow(String flowName)
    {
        assertThat(view()).hasAttribute("data-shown-flow", flowName);
    }

    /** The flow chosen in the selector (its shown text). */
    public String selectedFlow()
    {
        return (String) flowSelect().evaluate("el => { const b = el.querySelector('vaadin-select-value-button');"
            + " return b ? b.textContent.trim() : ''; }");
    }

    /** The flows the selector offers, in order. */
    @SuppressWarnings("unchecked")
    public List<String> flows()
    {
        // the chosen item is also copied into the value button: leave the copy out
        return (List<String>) flowSelect().evaluate("el => Array.from(el.querySelectorAll('vaadin-select-item'))"
            + ".filter(i => !i.closest('vaadin-select-value-button')).map(i => i.textContent.trim())");
    }

    /** Add Flow: fill in the dialog and save. The dialog is left open when the name is refused. */
    public Locator fillFlowDialog(String name, String configurationId, String startupType, String comment)
    {
        Locator dialog = Vaadin.dialog(page, "Flow Name");
        Vaadin.fillField(page.locator("#moduleDesignerFlowNameField"), name);
        if (configurationId != null)
        {
            Vaadin.fillField(page.locator("#moduleDesignerFlowConfigurationIdField"), configurationId);
        }
        if (startupType != null)
        {
            Vaadin.selectOption(page.locator("#moduleDesignerFlowStartupTypeSelect"), startupType);
        }
        if (comment != null)
        {
            Vaadin.fillField(page.locator("#moduleDesignerFlowStartupCommentField"), comment);
        }
        page.locator("#moduleDesignerFlowSaveButton").click();
        Vaadin.waitForVaadin(page);
        return dialog;
    }

    /** Add a flow with this name, and wait until it is the flow on the canvas. */
    public void addFlow(String name)
    {
        addFlowButton().click();
        fillFlowDialog(name, null, null, null);
        awaitShownFlow(name);
    }

    /** Put another flow on the canvas, with the selector, and wait until it is shown. */
    public void selectFlow(String name)
    {
        Vaadin.selectOption(flowSelect(), name);
        awaitShownFlow(name);
    }

    /** Flow Properties: change the current flow's properties (null: leave as it is). */
    public void editFlow(String name, String configurationId, String startupType, String comment)
    {
        flowPropertiesButton().click();
        fillFlowDialog(name, configurationId, startupType, comment);
    }

    /** Delete Flow, confirmed. */
    public void deleteFlow()
    {
        deleteFlowButton().click();
        Vaadin.confirm(page);
        Vaadin.waitForVaadin(page);
    }

    /** Module: set the module's name, version and description. */
    public void editModule(String name, String version, String description)
    {
        modulePropertiesButton().click();
        Vaadin.dialog(page, "Module Properties");
        Vaadin.fillField(page.locator("#moduleDesignerModuleNameField"), name);
        Vaadin.fillField(page.locator("#moduleDesignerModuleVersionField"), version);
        Vaadin.fillField(page.locator("#moduleDesignerModuleDescriptionField"), description);
        page.locator("#moduleDesignerModuleSaveButton").click();
        Vaadin.waitForVaadin(page);
    }

    // ------------------------------------------------------------------------------------------------- the canvas

    private Locator canvas()
    {
        return page.locator("#moduleDesignerView [id^='canvas-viewport-']").first();
    }

    /** Wait until the canvas is ready to draw on. */
    public void awaitCanvas()
    {
        page.waitForFunction("() => { const el = document.querySelector(\"#moduleDesignerView [id^='canvas-viewport-']\");"
            + " return el && el.$connector && el.$connector.designer; }");
    }

    /**
     * Draw a box with this id on the canvas, through draw2d's command stack as drawing does, so the view hears of
     * the change. (Until the palette's components arrive in Phase 5, a box stands for anything drawn.)
     */
    public void drawBox(String id, int x, int y)
    {
        canvas().evaluate("(el, a) => { const c = el.$connector.designer;"
            + " const box = new draw2d.shape.basic.Rectangle({id: a[0], width: 60, height: 40});"
            + " c.getCommandStack().execute(new draw2d.command.CommandAdd(c, box, a[1], a[2])); }", List.of(id, x, y));
        Vaadin.waitForVaadin(page);
    }

    /** The ids of the figures on the canvas, in drawing order. */
    @SuppressWarnings("unchecked")
    public List<String> figureIds()
    {
        return (List<String>) canvas().evaluate("el => el.$connector.designer.getFigures().asArray().map(f => f.getId())");
    }

    // ------------------------------------------------------------------------------------------------- components

    /** A component's properties, as its dialog shows them (null for an empty field). */
    public record ComponentProperties(String name, String implementingClass, String description, String configurationId,
                                      String invokerConfigurationId) {}

    /** A connection: its id, the figures it joins, and its user data. */
    public record Line(String id, String source, String target, Map<String, Object> userData) {}

    /** The palette image of a component type (CONSUMER, CONVERTER, ... PRODUCER). */
    public Locator paletteItem(String type)
    {
        return page.locator("#moduleDesignerPalette-" + type);
    }

    /** Open the Components palette, if closed. */
    public void openComponents()
    {
        Locator heading = page.locator("#moduleDesignerView vaadin-accordion-heading")
            .filter(new Locator.FilterOptions().setHasText("Components")).first();
        Locator panel = heading.locator("xpath=ancestor::vaadin-accordion-panel[1]");
        if (panel.getAttribute("opened") == null)
        {
            heading.click();
            Vaadin.waitForVaadin(page);
        }
    }

    /** Fill the open component dialog (null leaves a field as it is) and press Save. */
    public Locator fillComponentDialog(ComponentProperties properties)
    {
        Locator dialog = componentDialog();
        fill(dialog, "#moduleDesignerComponentNameField", properties.name());
        fill(dialog, "#moduleDesignerComponentImplementingClassField", properties.implementingClass());
        fill(dialog, "#moduleDesignerComponentDescriptionField", properties.description());
        fill(dialog, "#moduleDesignerComponentConfigurationIdField", properties.configurationId());
        fill(dialog, "#moduleDesignerComponentInvokerConfigurationIdField", properties.invokerConfigurationId());
        dialog.locator("#moduleDesignerComponentSaveButton").click();
        Vaadin.waitForVaadin(page);
        return dialog;
    }

    /** The open component dialog. */
    public Locator componentDialog()
    {
        return openedDialog("moduleDesignerComponentDialog", "#moduleDesignerComponentSaveButton");
    }

    /**
     * The open dialog with this id. A vaadin-dialog element has no box of its own (its overlay draws it), so it is
     * never "visible" to Playwright: wait until it is open and its button shows instead.
     */
    private Locator openedDialog(String id, String button)
    {
        Locator dialog = page.locator("vaadin-dialog#" + id + "[opened]");
        dialog.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.ATTACHED));
        assertThat(dialog.locator(button)).isVisible();
        return dialog;
    }

    private void fill(Locator dialog, String selector, String value)
    {
        if (value != null)
        {
            Vaadin.fillField(dialog.locator(selector), value);
        }
    }

    /**
     * Add a component from the palette: double-click its type, fill the dialog, save. It is placed at x, y so the
     * components do not overlap. Returns the new figure's id.
     */
    public String addComponent(String type, ComponentProperties properties, int x, int y)
    {
        openComponents();
        List<String> before = figureIds();
        paletteItem(type).dblclick();
        fillComponentDialog(properties);
        page.waitForFunction("a => { const el = document.querySelector(\"#moduleDesignerView [id^='canvas-viewport-']\");"
            + " return el.$connector.designer.getFigures().asArray().length > a; }", before.size());
        String id = figureIds().stream().filter(f -> !before.contains(f)).findFirst().orElseThrow();
        place(id, x, y);
        return id;
    }

    /** Move a figure to x, y, as dragging it does. */
    public void place(String id, int x, int y)
    {
        canvas().evaluate("(el, a) => { const c = el.$connector.designer; const f = c.getFigure(a[0]);"
            + " const cmd = new draw2d.command.CommandMove(f); cmd.setPosition(a[1], a[2]);"
            + " c.getCommandStack().execute(cmd); }", List.of(id, x, y));
        Vaadin.waitForVaadin(page);
    }

    /** A figure's or connection's user data. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> userData(String id)
    {
        return (Map<String, Object>) canvas().evaluate("(el, id) => { const c = el.$connector.designer;"
            + " const f = c.getFigure(id) || c.getLine(id); return f ? JSON.parse(JSON.stringify(f.getUserData() || {})) : null; }", id);
    }

    /** The captions shown on the canvas: the text of each label that captions a figure or connection. */
    @SuppressWarnings("unchecked")
    public List<String> captions()
    {
        return (List<String>) canvas().evaluate("el => { const c = el.$connector.designer; const out = [];"
            + " const scan = f => f.getChildren().each((i, ch) => { if (ch.getUserData() && ch.getUserData().captionOf) out.push(ch.getText()); });"
            + " c.getFigures().each((i, f) => scan(f)); c.getLines().each((i, l) => scan(l)); return out; }");
    }

    /** The image a figure shows. */
    public String imagePath(String id)
    {
        return (String) canvas().evaluate("(el, id) => el.$connector.designer.getFigure(id).getPersistentAttributes().path", id);
    }

    /** A figure's ports: "input" or "output", left to right as the figure has them. */
    @SuppressWarnings("unchecked")
    public List<String> ports(String id)
    {
        return (List<String>) canvas().evaluate("(el, id) => el.$connector.designer.getFigure(id).getPorts().asArray()"
            + ".map(p => p instanceof draw2d.InputPort ? 'input' : p instanceof draw2d.OutputPort ? 'output' : 'hybrid')", id);
    }

    /**
     * Connect a component to another, from its output port to the other's input port, as dragging between them does.
     * Returns the connection's id.
     */
    public String connect(String fromId, String toId)
    {
        String id = (String) canvas().evaluate("(el, a) => { const c = el.$connector.designer;"
            + " const out = c.getFigure(a[0]).getOutputPorts().first(); const inp = c.getFigure(a[1]).getInputPorts().first();"
            + " if (!out || !inp) throw new Error('no output on ' + a[0] + ' or no input on ' + a[1]);"
            + " c.getCommandStack().execute(new draw2d.command.CommandConnect(out, inp));"
            + " return c.getLines().last().getId(); }", List.of(fromId, toId));
        Vaadin.waitForVaadin(page);
        return id;
    }

    /** The connections on the canvas. */
    @SuppressWarnings("unchecked")
    public List<Line> lines()
    {
        List<Map<String, Object>> raw = (List<Map<String, Object>>) canvas().evaluate(
            "el => el.$connector.designer.getLines().asArray().map(l => ({ id: l.getId(),"
                + " source: l.getSource().getParent().getId(), target: l.getTarget().getParent().getId(),"
                + " userData: JSON.parse(JSON.stringify(l.getUserData() || {})) }))");
        return raw.stream().map(l -> new Line((String) l.get("id"), (String) l.get("source"), (String) l.get("target"),
            (Map<String, Object>) l.get("userData"))).toList();
    }

    /**
     * Double-click a figure or connection with the mouse, as a user does: the canvas finds what is under the pointer.
     * A figure is clicked in its middle, a connection half way along it.
     */
    @SuppressWarnings("unchecked")
    public void doubleClick(String id)
    {
        Map<String, Number> point = (Map<String, Number>) canvas().evaluate("(el, id) => { const c = el.$connector.designer;"
            + " const f = c.getFigure(id); if (f) { const r = f.shape.node.getBoundingClientRect();"
            + " return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; }"
            + " const l = c.getLine(id); const n = l.shape.node; const p = n.getPointAtLength(n.getTotalLength() / 2);"
            + " const s = new DOMPoint(p.x, p.y).matrixTransform(n.getScreenCTM()); return { x: s.x, y: s.y }; }", id);
        page.mouse().dblclick(point.get("x").doubleValue(), point.get("y").doubleValue());
        Vaadin.waitForVaadin(page);
    }

    /** The canvas toolbar's first button: hides and shows the palette on the left. */
    public Locator paletteToggle()
    {
        return page.locator("#moduleDesignerPaletteToggle");
    }

    /** The palette on the left (the Components accordion). */
    public Locator palettePanel()
    {
        return page.locator("#moduleDesignerView #canvas-palette");
    }

    /** The canvas's box on the page: left edge and width, in pixels. */
    public com.microsoft.playwright.options.BoundingBox canvasBox()
    {
        return canvas().boundingBox();
    }

    /**
     * Where an open dialog's buttons are, in pixels: {@code offCentre}, how far the middle of the buttons is from
     * the middle of the dialog; {@code belowButtons}, the space between the buttons and the dialog's foot;
     * {@code hiddenBelow}, how much of the buttons is below the dialog's visible edge or the window's; {@code dialogScroll}, how far
     * the dialog would scroll (the fields may scroll in their own part, the dialog should not).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Number> dialogButtons(String dialogId)
    {
        Locator row = page.locator("vaadin-dialog#" + dialogId + "[opened] .module-designer-dialog-buttons");
        row.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.ATTACHED));
        return (Map<String, Number>) row.evaluate("row => {"
            + " const overlay = row.closest('vaadin-dialog').shadowRoot.querySelector('vaadin-dialog-overlay');"
            + " const inner = overlay.shadowRoot.querySelector('[part~=content]');"
            + " const box = inner.getBoundingClientRect();"
            + " const buttons = [...row.children].map(b => b.getBoundingClientRect());"
            + " const left = Math.min(...buttons.map(b => b.left)), right = Math.max(...buttons.map(b => b.right));"
            + " const bottom = Math.max(...buttons.map(b => b.bottom));"
            + " return { offCentre: Math.abs((left + right) / 2 - (box.left + box.right) / 2),"
            + "   belowButtons: box.bottom - bottom, hiddenBelow: Math.max(0, bottom - Math.min(box.bottom, window.innerHeight)),"
            + "   dialogScroll: inner.scrollHeight - inner.clientHeight }; }");
    }

    public Locator tidyButton()
    {
        return page.locator("#moduleDesignerTidyButton");
    }

    /** Tidy Flow, then wait until the shown flow's components have moved (or the server has answered). */
    public void tidy()
    {
        tidyButton().click();
        Vaadin.waitForVaadin(page);
    }

    /** The canvas toolbar's Undo (it has no id: found by its tooltip). */
    public void undo()
    {
        page.locator("#moduleDesignerView vaadin-button[title='Undo']").click();
        Vaadin.waitForVaadin(page);
    }

    /** Where a figure is on the canvas and its size: x, y, width and height, in the canvas's own units. */
    public record Bounds(double x, double y, double width, double height)
    {
    }

    @SuppressWarnings("unchecked")
    public Bounds bounds(String id)
    {
        Map<String, Number> b = (Map<String, Number>) canvas().evaluate("(el, id) => { const f = el.$connector.designer.getFigure(id);"
            + " return { x: f.getX(), y: f.getY(), w: f.getWidth(), h: f.getHeight() }; }", id);
        return new Bounds(b.get("x").doubleValue(), b.get("y").doubleValue(), b.get("w").doubleValue(), b.get("h").doubleValue());
    }

    /** The size the browser draws a figure's image at, in pixels: width and height. */
    @SuppressWarnings("unchecked")
    public List<Double> drawnSize(String id)
    {
        Map<String, Number> r = (Map<String, Number>) canvas().evaluate("(el, id) => { const r ="
            + " el.$connector.designer.getFigure(id).shape.node.getBoundingClientRect(); return { w: r.width, h: r.height }; }", id);
        return List.of(r.get("w").doubleValue(), r.get("h").doubleValue());
    }

    /** Drag a figure with the mouse, from its centre, by dx and dy pixels, in small steps as a hand does. */
    @SuppressWarnings("unchecked")
    public void drag(String id, int dx, int dy)
    {
        Map<String, Number> centre = (Map<String, Number>) canvas().evaluate("(el, id) => { const r ="
            + " el.$connector.designer.getFigure(id).shape.node.getBoundingClientRect();"
            + " return { x: r.left + r.width / 2, y: r.top + r.height / 2 }; }", id);
        double x = centre.get("x").doubleValue();
        double y = centre.get("y").doubleValue();
        page.mouse().move(x, y);
        page.mouse().down();
        page.mouse().move(x + dx, y + dy, new com.microsoft.playwright.Mouse.MoveOptions().setSteps(10));
        page.mouse().up();
        Vaadin.waitForVaadin(page);
    }

    /** The open component dialog's fields, in the order it shows them. */
    public ComponentProperties componentDialogValues()
    {
        Locator dialog = componentDialog();
        return new ComponentProperties(value(dialog, "#moduleDesignerComponentNameField"),
            value(dialog, "#moduleDesignerComponentImplementingClassField"),
            value(dialog, "#moduleDesignerComponentDescriptionField"),
            value(dialog, "#moduleDesignerComponentConfigurationIdField"),
            value(dialog, "#moduleDesignerComponentInvokerConfigurationIdField"));
    }

    private static String value(Locator dialog, String selector)
    {
        String value = (String) dialog.locator(selector).evaluate("el => el.value");
        return value == null || value.isEmpty() ? null : value;
    }

    /** Name the route a connection leaving a router stands for: double-click it, fill the name, save. */
    public void nameRoute(String lineId, String name)
    {
        doubleClick(lineId);
        Locator dialog = openedDialog("moduleDesignerTransitionDialog", "#moduleDesignerRouteSaveButton");
        Vaadin.fillField(dialog.locator("#moduleDesignerRouteNameField"), name);
        dialog.locator("#moduleDesignerRouteSaveButton").click();
        Vaadin.waitForVaadin(page);
    }

    /** The top and bottom, on the page, of the first element the selector finds in the view. */
    @SuppressWarnings("unchecked")
    public List<Number> topAndBottom(String selector)
    {
        return (List<Number>) page.locator("#moduleDesignerView " + selector).first()
            .evaluate("el => { const b = el.getBoundingClientRect(); return [b.top, b.bottom]; }");
    }

    // ------------------------------------------------------------------------------------------------- validation

    public Locator validateButton()
    {
        return page.locator("#moduleDesignerValidateButton");
    }

    /** Validate, and return the problems dialog. */
    public Locator validateWithProblems()
    {
        validateButton().click();
        Vaadin.waitForVaadin(page);
        return openedDialog("moduleDesignerProblemsDialog", "#moduleDesignerProblemsGrid");
    }

    /** The problems dialog's rows: Flow, Where and Problem, in the order shown. */
    public List<Map<String, String>> problems()
    {
        Grid grid = new Grid(page.locator("#moduleDesignerProblemsGrid"));
        return grid.rows();
    }

    /** Choose the problems dialog's row whose Problem is this text (the first, if several). */
    public void chooseProblem(String problem)
    {
        page.locator("#moduleDesignerProblemsGrid vaadin-grid-cell-content")
            .filter(new Locator.FilterOptions().setHasText(problem)).first().click();
        Vaadin.waitForVaadin(page);
    }

    // ------------------------------------------------------------------------------------------------- export

    public Locator exportButton()
    {
        return page.locator("#moduleDesignerExportButton");
    }

    /** Export a complete design: the export dialog, with its preview and download. */
    public Locator export()
    {
        exportButton().click();
        Vaadin.waitForVaadin(page);
        return openedDialog("moduleDesignerExportDialog", "#moduleDesignerExportDownload");
    }

    /** The export dialog's preview: the module metadata JSON it downloads. */
    public String exportPreview()
    {
        return (String) exportEditor().evaluate("el => el.editor ? el.editor.getValue() : el.value");
    }

    /** The export's Ace editor (lit-ace), which shows the module metadata. */
    public Locator exportEditor()
    {
        return page.locator("vaadin-dialog#moduleDesignerExportDialog[opened] lit-ace#moduleDesignerExportPreview");
    }

    /** The space, in pixels, between the bottom of the export's editor and the top of its buttons. */
    public double exportButtonsGap()
    {
        return ((Number) page.locator("vaadin-dialog#moduleDesignerExportDialog[opened] .module-designer-dialog-buttons")
            .evaluate("row => row.getBoundingClientRect().top"
                + " - row.closest('vaadin-dialog').querySelector('lit-ace').getBoundingClientRect().bottom")).doubleValue();
    }

    /** How much of the window the open dialog takes: its width and height over the window's, from 0 to 1. */
    @SuppressWarnings("unchecked")
    public Map<String, Number> dialogShare(String dialogId)
    {
        return (Map<String, Number>) page.locator("vaadin-dialog#" + dialogId + "[opened]").evaluate("d => {"
            + " const box = d.shadowRoot.querySelector('vaadin-dialog-overlay').shadowRoot"
            + "   .querySelector('[part~=overlay]').getBoundingClientRect();"
            + " return { width: box.width / window.innerWidth, height: box.height / window.innerHeight }; }");
    }

    /** Download the export; the dialog must be open. */
    public com.microsoft.playwright.Download downloadExport()
    {
        return page.waitForDownload(() -> page.locator("#moduleDesignerExportDownload vaadin-button").click());
    }

    // ------------------------------------------------------------------------------------------------- import

    public Locator importButton()
    {
        return page.locator("#moduleDesignerImportButton");
    }

    /** The import dialog, opened with Import Module (with no unsaved changes, so nothing is asked first). */
    public Locator openImport()
    {
        importButton().click();
        Vaadin.waitForVaadin(page);
        return importDialog();
    }

    public Locator importDialog()
    {
        return openedDialog("moduleDesignerImportDialog", "#moduleDesignerImportCancelButton");
    }

    /** The import dialog's modules: Module, Description and Flows of each row. */
    public List<Map<String, String>> importableModules()
    {
        return new Grid(page.locator("#moduleDesignerImportGrid")).rows();
    }

    /** In the open import dialog, choose the module and import it; wait until its first flow (or none) is shown. */
    public void importModule(String moduleName, String firstFlow)
    {
        Grid modules = new Grid(page.locator("#moduleDesignerImportGrid"));
        modules.waitForText(moduleName);
        modules.root().locator("vaadin-grid-cell-content").filter(new Locator.FilterOptions().setHasText(moduleName))
            .first().click();
        page.locator("#moduleDesignerImportConfirmButton").click();
        Vaadin.waitForVaadin(page);
        awaitShownFlow(firstFlow == null ? NO_FLOW : firstFlow);
    }

    /** The import notes' rows: Flow, Left out and Why. */
    public List<Map<String, String>> importNotes()
    {
        openedDialog("moduleDesignerImportNotesDialog", "#moduleDesignerImportNotesCloseButton");
        return new Grid(page.locator("#moduleDesignerImportNotes")).rows();
    }

    // ------------------------------------------------------------------------------------------------- File menu

    /** Choose File &gt; item (New, Open, Save, Save as, Manage). */
    public void file(String item)
    {
        page.locator("#moduleDesignerView #canvas-menu vaadin-menu-bar-button")
            .filter(new Locator.FilterOptions().setHasText("File")).first().click();
        page.getByRole(com.microsoft.playwright.options.AriaRole.MENUITEM,
            new Page.GetByRoleOptions().setName(item).setExact(true)).first().click();
        Vaadin.waitForVaadin(page);
    }

    /** File &gt; Save as: name and describe the design and save it. The dialog stays open when the name is refused. */
    public void saveAs(String name, String description)
    {
        file("Save as");
        Vaadin.dialog(page, "Save Module Design");
        Vaadin.fillField(page.locator("#moduleDesignNameField"), name);
        Vaadin.fillField(page.locator("#moduleDesignDescriptionField"), description);
        page.locator("#moduleDesignSaveAsButton").click();
        Vaadin.waitForVaadin(page);
    }

    /** File &gt; Open: double-click the design in the list, and wait until a flow (or none) is shown. */
    public void openSaved(String name)
    {
        file("Open");
        Locator dialog = Vaadin.dialog(page, "Open Module Design");
        Grid designs = new Grid(dialog.locator("vaadin-grid").first());
        designs.waitForText(name);
        designs.root().locator("vaadin-grid-cell-content").filter(new Locator.FilterOptions().setHasText(name)).first().dblclick();
        Vaadin.waitForVaadin(page);
    }

    /** File &gt; Manage: delete the design, confirmed. The dialog is left open. */
    public Locator deleteSaved(String name)
    {
        file("Manage");
        Locator dialog = Vaadin.dialog(page, "Manage Module Designs");
        Grid designs = new Grid(dialog.locator("vaadin-grid").first());
        designs.waitForText(name);
        page.locator("[id='moduleDesignDelete-" + name + "']").click();
        Vaadin.confirm(page);
        Vaadin.waitForVaadin(page);
        return dialog;
    }
}
