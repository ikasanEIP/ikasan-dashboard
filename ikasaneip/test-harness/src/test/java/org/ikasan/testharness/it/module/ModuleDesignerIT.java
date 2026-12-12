package org.ikasan.testharness.it.module;

import com.microsoft.playwright.Download;
import com.microsoft.playwright.Locator;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.LoginAs;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.ModuleDesignerPage;
import org.ikasan.testharness.pages.ModuleDesignerPage.ComponentProperties;
import org.ikasan.testharness.seed.Seeder;
import org.ikasan.testharness.support.DashboardApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/**
 * The module designer: a no-code way to build an Ikasan module, one flow at a time. It is built in phases
 * (ikasaneip/developer/docs/module-designer/plan.md); these tests grow with it.
 * <p>
 * Mutating: logging in as a persona writes its role and user to the store, and the tests save module designs, all
 * named "Harness ...", which are removed before and after.
 */
@HarnessTest
@Tag("moduleDesigner")
@Tag("mutating")
class ModuleDesignerIT
{
    /** A user holding only the module designer's authority (and the dashboard) reaches it from the menu, and it shows its title. */
    @Test
    @Tag("smoke")
    @LoginAs("access-module-designer")
    void theModuleDesignerOpensFromTheAdminMenuForItsAuthority(Page page, ModuleDesignerPage designer)
    {
        Vaadin.gotoRoute(page, "");
        Vaadin.openMenuItem(page, ModuleDesignerPage.MENU_ITEM, ModuleDesignerPage.PARENT_MENU_ITEM);

        designer.awaitShown();
        assertThat(page).hasURL(Pattern.compile(".*/" + ModuleDesignerPage.ROUTE + "$"));
        assertThat(designer.title()).hasText("Module Designer");
        assertThat(designer.description()).hasText("Design an Ikasan module one flow at a time, without writing code.");
    }

    /**
     * The designer's File menu and toolbar sit between the flow bar and the canvas: the shared designer places them
     * for a view that is the designer alone, and here they once covered the title.
     */
    @Test
    void theMenuAndToolbarSitBetweenTheFlowBarAndTheCanvas(ModuleDesignerPage designer)
    {
        open(designer);
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);

        double flowBarBottom = designer.topAndBottom("#moduleDesignerFlowBar").get(1).doubleValue();
        List<Number> menu = designer.topAndBottom("#canvas-menu");
        List<Number> toolbar = designer.topAndBottom("#canvas-actions");
        double canvasTop = designer.topAndBottom("[id^='canvas-viewport-']").get(0).doubleValue();

        assertThat(menu.get(0).doubleValue()).isGreaterThanOrEqualTo(flowBarBottom);
        assertThat(toolbar.get(0).doubleValue()).isGreaterThanOrEqualTo(flowBarBottom);
        assertThat(toolbar.get(1).doubleValue()).isLessThanOrEqualTo(canvasTop);
    }

    /** A user without the authority is neither offered the module designer nor let in by its address. */
    @Test
    @LoginAs("access-reader")
    void aUserWithoutTheAuthorityIsSentToTheDashboard(Page page, ModuleDesignerPage designer)
    {
        Vaadin.gotoRoute(page, ModuleDesignerPage.ROUTE);

        assertThat(page.getByText("Flow Status", new Page.GetByTextOptions().setExact(true)).first()).isVisible();
        assertThat(designer.view()).hasCount(0);
        assertThat(designer.menuItem()).isHidden();
    }

    // ------------------------------------------------------------------------------------------------- flows (Phase 4)

    @BeforeAll
    static void removeDesignsBefore(HarnessSession session)
    {
        removeHarnessDesigns(session);
    }

    @AfterAll
    static void removeDesignsAfter(HarnessSession session)
    {
        removeHarnessDesigns(session);
    }

    /** A new design has no flow: nothing to describe or delete, and the canvas waits for one. */
    @Test
    void aNewDesignHasNoFlowUntilOneIsAdded(ModuleDesignerPage designer)
    {
        open(designer);

        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        assertThat(designer.noFlowHint()).isVisible();
        assertThat(designer.noFlowHint()).hasText("This design has no flow yet. Add one to start drawing.");
        // a disabled vaadin-select says so with its disabled attribute, which Playwright's isDisabled does not read
        assertThat(designer.flowSelect()).hasAttribute("disabled", "");
        assertThat(designer.flowPropertiesButton()).isDisabled();
        assertThat(designer.deleteFlowButton()).isDisabled();
        assertThat(designer.addFlowButton()).isEnabled();
        assertThat(designer.designName()).hasText("Design: not saved yet");
        assertThat(designer.figureIds()).isEmpty();
    }

    /** An added flow is chosen in the selector, its drawing is on the canvas, and it can be described or deleted. */
    @Test
    @Tag("smoke")
    void anAddedFlowBecomesTheFlowOnTheCanvas(ModuleDesignerPage designer)
    {
        open(designer);

        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);

        assertThat(designer.selectedFlow()).isEqualTo("Order Intake");
        assertThat(designer.flows()).containsExactly("Order Intake");
        assertThat(designer.noFlowHint()).isHidden();
        assertThat(designer.flowPropertiesButton()).isEnabled();
        assertThat(designer.deleteFlowButton()).isEnabled();
        assertThat(designer.figureIds()).containsExactly("intake-box");
    }

    /** A flow needs a name, and no other flow of the module may have it, whatever its case. */
    @Test
    void aFlowNeedsANameNoOtherFlowHas(Page page, ModuleDesignerPage designer)
    {
        open(designer);

        designer.addFlowButton().click();
        Locator dialog = designer.fillFlowDialog("", null, null, null);
        assertThat(dialog.getByText("A flow needs a name.")).isVisible();
        page.locator("#moduleDesignerFlowCancelButton").click();

        designer.addFlow("Order Intake");
        designer.addFlowButton().click();
        dialog = designer.fillFlowDialog(" order intake ", null, null, null);
        assertThat(dialog.getByText("Another flow of this module already has this name.")).isVisible();
        page.locator("#moduleDesignerFlowCancelButton").click();
        Vaadin.waitForVaadin(page);

        assertThat(designer.flows()).containsExactly("Order Intake");
    }

    /** Each flow keeps its own drawing: choosing another flow puts its drawing on the canvas, and back again. */
    @Test
    void switchingFlowKeepsEachFlowsDrawing(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);

        designer.addFlow("Order Dispatch");
        assertThat(designer.figureIds()).isEmpty();
        designer.drawBox("dispatch-box", 200, 150);
        designer.drawBox("dispatch-box-2", 300, 150);

        designer.selectFlow("Order Intake");
        assertThat(designer.figureIds()).containsExactly("intake-box");

        designer.selectFlow("Order Dispatch");
        assertThat(designer.figureIds()).containsExactly("dispatch-box", "dispatch-box-2");
        assertThat(designer.flows()).containsExactly("Order Intake", "Order Dispatch");
    }

    /** Flow Properties renames the flow in the selector, and keeps what was entered. */
    @Test
    void renamingAFlowChangesItsNameInTheSelector(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);

        designer.editFlow("Order Returns", "orderReturns", "Manual", "started by hand");
        designer.awaitShownFlow("Order Returns");

        assertThat(designer.selectedFlow()).isEqualTo("Order Returns");
        assertThat(designer.flows()).containsExactly("Order Returns");
        assertThat(designer.figureIds()).containsExactly("intake-box");
        designer.flowPropertiesButton().click();
        Vaadin.dialog(page, "Flow Properties");
        assertThat(page.locator("#moduleDesignerFlowNameField input")).hasValue("Order Returns");
        assertThat(page.locator("#moduleDesignerFlowConfigurationIdField input")).hasValue("orderReturns");
        assertThat(page.locator("#moduleDesignerFlowStartupTypeSelect")).containsText("Manual");
        assertThat(page.locator("#moduleDesignerFlowStartupCommentField textarea")).hasValue("started by hand");
        page.locator("#moduleDesignerFlowCancelButton").click();
    }

    /** Deleting a flow removes it and its drawing; the flow before it is shown; with none left, the canvas waits again. */
    @Test
    void deletingAFlowRemovesItAndItsDrawing(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);
        designer.addFlow("Order Dispatch");
        designer.drawBox("dispatch-box", 200, 150);

        designer.deleteFlow();
        designer.awaitShownFlow("Order Intake");
        assertThat(designer.flows()).containsExactly("Order Intake");
        assertThat(designer.figureIds()).containsExactly("intake-box");

        designer.deleteFlow();
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        assertThat(designer.figureIds()).isEmpty();
        assertThat(designer.noFlowHint()).isVisible();
        assertThat(designer.deleteFlowButton()).isDisabled();
    }

    /** Save as stores the whole design as a moduleDesign record, under its own name, and nothing of another type. */
    @Test
    @Tag("smoke")
    void saveAsStoresTheDesignUnderItsOwnType(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Orders Design";
        open(designer);
        designer.editModule("orders-module", "1.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);

        designer.saveAs(name, "The orders module, drawn by the harness");

        Vaadin.expectNotification(page, "Module design saved");
        assertThat(designer.designName()).hasText("Design: " + name);
        Map<String, Object> stored = storedDesign(session, name);
        assertThat(stored.get("id")).isEqualTo(name + "-moduleDesign");
        assertThat(first(stored.get("type"))).isEqualTo("moduleDesign");
        assertThat(first(stored.get("flowName"))).isEqualTo("The orders module, drawn by the harness");
        assertThat(first(stored.get("modifiedBy"))).isEqualTo(session.config().dashboard().username());
        JsonNode payload = payload(stored);
        assertThat(payload.get("formatVersion").asInt()).isEqualTo(1);
        assertThat(payload.get("module").get("moduleName").asString()).isEqualTo("orders-module");
        assertThat(payload.get("module").get("version").asString()).isEqualTo("1.0.0");
        assertThat(payload.get("flows")).hasSize(1);
        assertThat(payload.get("flows").get(0).get("flowName").asString()).isEqualTo("Order Intake");
        assertThat(canvasIds(payload.get("flows").get(0))).containsExactly("intake-box");
    }

    /** A saved design opens again with every flow and its drawing, on the flow that was shown when it was saved. */
    @Test
    void aSavedDesignReopensWithEveryFlow(Page page, ModuleDesignerPage designer)
    {
        String name = "Harness Reopened Design";
        open(designer);
        designer.editModule("orders-module", "2.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);
        designer.addFlow("Order Dispatch");
        designer.drawBox("dispatch-box", 200, 150);
        designer.selectFlow("Order Intake");
        designer.saveAs(name, "Two flows");
        Vaadin.expectNotification(page, "Module design saved");

        designer.file("New");
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        assertThat(designer.designName()).hasText("Design: not saved yet");

        designer.openSaved(name);
        designer.awaitShownFlow("Order Intake");
        assertThat(designer.designName()).hasText("Design: " + name);
        assertThat(designer.flows()).containsExactly("Order Intake", "Order Dispatch");
        assertThat(designer.figureIds()).containsExactly("intake-box");
        designer.selectFlow("Order Dispatch");
        assertThat(designer.figureIds()).containsExactly("dispatch-box");
        designer.modulePropertiesButton().click();
        Vaadin.dialog(page, "Module Properties");
        assertThat(page.locator("#moduleDesignerModuleNameField input")).hasValue("orders-module");
        assertThat(page.locator("#moduleDesignerModuleVersionField input")).hasValue("2.0.0");
        page.locator("#moduleDesignerModuleCancelButton").click();
    }

    /** Save on a saved design replaces its record: one record, holding the drawing as it now is. */
    @Test
    void saveOverwritesTheOpenDesign(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Overwritten Design";
        open(designer);
        designer.addFlow("Order Intake");
        designer.drawBox("intake-box", 100, 100);
        designer.saveAs(name, "Saved twice");
        Vaadin.expectNotification(page, "Module design saved");

        designer.drawBox("intake-box-2", 250, 100);
        designer.addFlow("Order Dispatch");
        designer.file("Save");
        Vaadin.expectNotification(page, "Module design saved");

        List<Map<String, Object>> records = harnessDesigns(session).stream()
            .filter(d -> name.equals(first(d.get("moduleName")))).toList();
        assertThat(records).hasSize(1);
        JsonNode payload = payload(records.get(0));
        assertThat(payload.get("flows")).hasSize(2);
        assertThat(canvasIds(payload.get("flows").get(0))).containsExactly("intake-box", "intake-box-2");
        assertThat(payload.get("currentFlowId").asString()).isEqualTo(payload.get("flows").get(1).get("id").asString());
    }

    /** Save as needs a name, and a new one: a saved design is replaced only by opening it and saving. */
    @Test
    void saveAsNeedsANameNoOtherDesignHas(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Taken Design";
        open(designer);
        designer.addFlow("Order Intake");
        designer.saveAs(name, "The first");
        Vaadin.expectNotification(page, "Module design saved");

        designer.saveAs("", "No name");
        Locator dialog = Vaadin.dialog(page, "Save Module Design");
        assertThat(dialog.getByText("A design needs a name.")).isVisible();
        page.locator("#moduleDesignSaveAsCancelButton").click();

        designer.saveAs(name, "The second");
        dialog = Vaadin.dialog(page, "Save Module Design");
        assertThat(dialog.getByText("A module design with this name already exists. Open it to change it, or choose another name.")).isVisible();
        page.locator("#moduleDesignSaveAsCancelButton").click();

        assertThat(first(storedDesign(session, name).get("flowName"))).isEqualTo("The first");
    }

    /** File &gt; Manage deletes a design, once confirmed: it leaves the list and the store. */
    @Test
    void deletingADesignRemovesItFromTheStore(ModuleDesignerPage designer, HarnessSession session, Page page)
    {
        String name = "Harness Deleted Design";
        open(designer);
        designer.addFlow("Order Intake");
        designer.saveAs(name, "To be deleted");
        Vaadin.expectNotification(page, "Module design saved");
        assertThat(storedDesign(session, name)).isNotNull();

        Locator dialog = designer.deleteSaved(name);

        new Grid(dialog.locator("vaadin-grid").first()).waitForNoText(name);
        assertThat(harnessDesigns(session).stream().map(d -> first(d.get("moduleName")))).doesNotContain(name);
    }

    /** A design is not a module: it is stored apart from the modules' metadata and the business streams. */
    @Test
    void aDesignNeverAppearsAmongTheModules(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Not A Module";
        open(designer);
        designer.editModule(name, "1.0.0", "A module that is only designed");
        designer.addFlow("Order Intake");
        designer.saveAs(name, "Never deployed");
        Vaadin.expectNotification(page, "Module design saved");

        try (Seeder seeder = Seeder.create(session.config()))
        {
            List<Map<String, Object>> others = seeder.dump(List.of("moduleMetaData", "businessStreamMetaData"));
            assertThat(others.stream().map(d -> String.valueOf(first(d.get("id"))))).doesNotContain(name, name + "-moduleDesign");
            assertThat(others.stream().map(d -> String.valueOf(first(d.get("moduleName"))))).doesNotContain(name);
        }
        assertThat(storedDesign(session, name)).isNotNull();
    }

    // ------------------------------------------------------------------------------------------------- components (Phase 5)

    record ComponentInput(String type, String name, String implementingClass, String description, String configurationId,
                          String invokerConfigurationId) {}

    record ComponentExpect(String componentType, String image, List<String> ports) {}

    static Stream<Scenario> components()
    {
        return Scenarios.load("module/components", "moduleDesigner", "mutating");
    }

    private static final ComponentProperties ORDERS_IN = new ComponentProperties("Orders In", "com.acme.OrdersConsumer",
        "Reads orders", "ordersIn", null);
    private static final ComponentProperties BY_REGION = new ComponentProperties("By Region", "com.acme.ByRegion",
        null, null, null);
    private static final ComponentProperties EUROPE_OUT = new ComponentProperties("Europe Out", "com.acme.EuropeProducer",
        null, null, null);
    private static final ComponentProperties ASIA_OUT = new ComponentProperties("Asia Out", "com.acme.AsiaProducer",
        null, null, null);

    /** Each palette type is added with the properties typed in: its user data, caption, image and ports. */
    @ParameterizedTest(name = "{0}")
    @MethodSource("components")
    void eachPaletteComponentCanBeAddedWithItsProperties(Scenario scenario, ModuleDesignerPage designer)
    {
        Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        ComponentInput in = scenario.input(ComponentInput.class);
        ComponentExpect expect = scenario.expect(ComponentExpect.class);
        open(designer);
        designer.addFlow("Order Intake");

        String id = designer.addComponent(in.type(), new ComponentProperties(in.name(), in.implementingClass(),
            in.description(), in.configurationId(), in.invokerConfigurationId()), 150, 150);

        assertThat(id).startsWith("MODULE_COMPONENT:" + in.type() + ":");
        Map<String, Object> userData = designer.userData(id);
        assertThat(userData).containsEntry("kind", "COMPONENT")
            .containsEntry("componentType", expect.componentType())
            .containsEntry("componentName", in.name())
            .containsEntry("implementingClass", in.implementingClass())
            .containsEntry("description", in.description())
            .containsEntry("configurationId", in.configurationId())
            .containsEntry("invokerConfigurationId", in.invokerConfigurationId())
            .containsEntry("caption", in.name())
            .doesNotContainKey("itemType");
        assertThat(designer.captions()).containsExactly(in.name());
        assertThat(designer.imagePath(id)).endsWith("/" + expect.image());
        assertThat(designer.ports(id)).isEqualTo(expect.ports());
    }

    /** A component needs a name and the class that implements it; until it has both, nothing is drawn. */
    @Test
    void aComponentNeedsANameAndAnImplementingClass(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        designer.openComponents();

        designer.paletteItem("CONVERTER").dblclick();
        Locator dialog = designer.fillComponentDialog(new ComponentProperties(" ", null, "no name", null, null));
        assertThat(dialog.getByText("A component needs a name.")).isVisible();
        assertThat(dialog.getByText("A component needs the class that implements it.")).isVisible();

        designer.fillComponentDialog(new ComponentProperties("To Order", null, null, null, null));
        assertThat(dialog.getByText("A component needs the class that implements it.")).isVisible();
        page.locator("#moduleDesignerComponentCancelButton").click();
        Vaadin.waitForVaadin(page);

        assertThat(designer.figureIds()).isEmpty();
    }

    /** Double-clicking a component opens its properties as entered; saving changes them and its caption. */
    @Test
    void doubleClickingAComponentEditsItsProperties(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String consumer = designer.addComponent("CONSUMER", ORDERS_IN, 150, 150);

        designer.doubleClick(consumer);
        assertThat(designer.componentDialogValues()).isEqualTo(ORDERS_IN);
        designer.fillComponentDialog(new ComponentProperties("Web Orders In", "com.acme.WebOrdersConsumer", null, null,
            "webInvoker"));

        assertThat(designer.userData(consumer)).containsEntry("componentName", "Web Orders In")
            .containsEntry("implementingClass", "com.acme.WebOrdersConsumer")
            .containsEntry("description", "Reads orders")
            .containsEntry("invokerConfigurationId", "webInvoker")
            .containsEntry("caption", "Web Orders In");
        assertThat(designer.captions()).containsExactly("Web Orders In");
        assertThat(designer.figureIds()).containsExactly(consumer);
    }

    /**
     * Components connect from an output port to an input port: a consumer only sends, a producer only receives. A
     * connection that does not leave a router has no name, and double-clicking it asks for none.
     */
    @Test
    void componentsConnectFromOutputToInput(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String consumer = designer.addComponent("CONSUMER", ORDERS_IN, 100, 150);
        String converter = designer.addComponent("CONVERTER",
            new ComponentProperties("To Order", "com.acme.ToOrder", null, null, null), 300, 150);
        String producer = designer.addComponent("PRODUCER", EUROPE_OUT, 500, 150);

        String first = designer.connect(consumer, converter);
        designer.connect(converter, producer);

        assertThat(designer.lines()).extracting(ModuleDesignerPage.Line::source, ModuleDesignerPage.Line::target)
            .containsExactly(tuple(consumer, converter), tuple(converter, producer));
        assertThat(designer.ports(consumer)).containsExactly("output");
        assertThat(designer.ports(producer)).containsExactly("input");
        assertThatThrownBy(() -> designer.connect(producer, consumer))
            .hasMessageContaining("no output on " + producer);

        designer.doubleClick(first);
        assertThat(page.locator("#moduleDesignerTransitionDialog")).hasCount(0);
        assertThat(designer.userData(first)).doesNotContainKey("transitionName");
    }

    /** A connection leaving a router is a route: double-clicking it names it, and the name is shown on it. */
    @Test
    void aRouterConnectionCanBeNamed(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String router = designer.addComponent("SINGLE_RECIPIENT_ROUTER", BY_REGION, 100, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 400, 100);
        String asia = designer.addComponent("PRODUCER", ASIA_OUT, 400, 300);
        String toEurope = designer.connect(router, europe);
        String toAsia = designer.connect(router, asia);

        designer.doubleClick(toEurope);
        page.locator("#moduleDesignerRouteSaveButton").click();
        assertThat(page.locator("#moduleDesignerTransitionDialog").getByText("A route needs a name.")).isVisible();
        page.locator("#moduleDesignerRouteCancelButton").click();
        Vaadin.waitForVaadin(page);

        designer.nameRoute(toEurope, "europe");
        designer.nameRoute(toAsia, "asia");

        assertThat(designer.userData(toEurope)).containsEntry("kind", "TRANSITION")
            .containsEntry("transitionName", "europe").containsEntry("caption", "europe");
        assertThat(designer.userData(toAsia)).containsEntry("transitionName", "asia");
        assertThat(designer.captions()).contains("europe", "asia");

        designer.doubleClick(toEurope);
        assertThat(page.locator("#moduleDesignerRouteNameField input")).hasValue("europe");
        page.locator("#moduleDesignerRouteCancelButton").click();
    }

    /** Components, connections and route names are saved with the design and come back, captioned, when it is opened. */
    @Test
    void componentPropertiesSurviveSaveAndReopen(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Components Design";
        open(designer);
        designer.addFlow("Order Intake");
        String consumer = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);
        String router = designer.addComponent("MULTI_RECIPIENT_ROUTER", BY_REGION, 300, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 500, 100);
        designer.connect(consumer, router);
        String toEurope = designer.connect(router, europe);
        designer.nameRoute(toEurope, "europe");
        designer.saveAs(name, "Components and a route");
        Vaadin.expectNotification(page, "Module design saved");

        designer.file("New");
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        designer.openSaved(name);
        designer.awaitShownFlow("Order Intake");

        assertThat(designer.figureIds()).containsExactly(consumer, router, europe);
        assertThat(designer.userData(consumer)).containsEntry("componentName", "Orders In")
            .containsEntry("implementingClass", "com.acme.OrdersConsumer").containsEntry("configurationId", "ordersIn");
        assertThat(designer.userData(toEurope)).containsEntry("transitionName", "europe");
        assertThat(designer.lines()).hasSize(2);
        assertThat(designer.captions()).containsExactlyInAnyOrder("Orders In", "By Region", "Europe Out", "europe");

        JsonNode canvas = payload(storedDesign(session, name)).get("flows").get(0).get("canvas");
        assertThat(canvasIds(payload(storedDesign(session, name)).get("flows").get(0))).contains(consumer, router, europe, toEurope);
        canvas.forEach(figure -> {
            if (figure.get("id").asString().equals(consumer))
            {
                assertThat(figure.get("userData").get("componentType").asString()).isEqualTo("org.ikasan.spec.component.endpoint.Consumer");
            }
        });
    }

    /** A component belongs to the flow it was added to: another flow's canvas does not have it. */
    @Test
    void aComponentAddedToOneFlowIsNotInAnother(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String consumer = designer.addComponent("CONSUMER", ORDERS_IN, 150, 150);

        designer.addFlow("Order Dispatch");
        assertThat(designer.figureIds()).isEmpty();
        assertThat(designer.captions()).isEmpty();
        String producer = designer.addComponent("PRODUCER", EUROPE_OUT, 150, 150);

        designer.selectFlow("Order Intake");
        assertThat(designer.figureIds()).containsExactly(consumer);
        assertThat(designer.captions()).containsExactly("Orders In");
        designer.selectFlow("Order Dispatch");
        assertThat(designer.figureIds()).containsExactly(producer);
        assertThat(designer.captions()).containsExactly("Europe Out");
    }

    /** With no flow there is nowhere to put a component: the palette does nothing. */
    @Test
    void thePaletteAddsNothingWithoutAFlow(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        designer.openComponents();

        designer.paletteItem("CONSUMER").dblclick(new Locator.DblclickOptions().setForce(true));
        Vaadin.waitForVaadin(page);

        assertThat(page.locator("#moduleDesignerComponentDialog")).hasCount(0);
        assertThat(designer.figureIds()).isEmpty();
    }

    // ------------------------------------------------------------------------------------------------- validation (Phase 6)

    record DesignComponent(String id, String type, String name, @JsonProperty("class") String implementingClass) {}

    record DesignConnection(String from, String to, String route) {}

    record DesignFlow(String flow, List<DesignComponent> components, List<DesignConnection> connections) {}

    record ValidationInput(String module, List<DesignFlow> flows) {}

    record ProblemRow(String flow, String where, String problem) {}

    record ValidationExpect(List<ProblemRow> problems) {}

    static Stream<Scenario> validations()
    {
        return Scenarios.load("module/validation", "moduleDesigner", "mutating");
    }

    private static final ComponentProperties ORDERS_OUT = new ComponentProperties("Orders Out", "com.acme.OrdersProducer",
        null, null, null);

    /**
     * Each design is stored, opened and validated: the problems dialog lists the scenario's rows, in order, each with
     * its flow and where in it.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("validations")
    void validationListsEachProblemWithItsFlowAndPlace(Scenario scenario, ModuleDesignerPage designer, HarnessSession session)
    {
        Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        ValidationInput in = scenario.input(ValidationInput.class);
        ValidationExpect expect = scenario.expect(ValidationExpect.class);
        String name = "Harness Validation " + scenario.name();
        seedDesign(session, name, in);
        open(designer);

        designer.openSaved(name);
        designer.awaitShownFlow(in.flows().isEmpty() ? ModuleDesignerPage.NO_FLOW : in.flows().get(0).flow());
        designer.validateWithProblems();

        assertThat(designer.problems().stream().map(r -> new ProblemRow(r.get("Flow"), r.get("Where"), r.get("Problem"))).toList())
            .containsExactlyElementsOf(expect.problems().stream()
                .map(p -> new ProblemRow(p.flow() == null ? "" : p.flow(), p.where(), p.problem())).toList());
    }

    /** A design that is a module says so, and lists no problem; the drawing on the canvas is the one validated. */
    @Test
    @Tag("smoke")
    void validatingACompleteDesignReportsNoProblems(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.editModule("orders-module", "1.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 150);
        String out = designer.addComponent("PRODUCER", ORDERS_OUT, 400, 150);

        designer.validateWithProblems();
        assertThat(designer.problems()).extracting(r -> r.get("Where") + ": " + r.get("Problem")).containsExactly(
            "Orders In: The component must send to another component.",
            "Orders Out: The component cannot be reached from the consumer.");
        Vaadin.closeDialog(page, page.locator("vaadin-dialog#moduleDesignerProblemsDialog"));

        designer.connect(in, out);
        designer.validateButton().click();

        Vaadin.expectNotification(page, "The design is complete: it has no problems.");
        assertThat(page.locator("vaadin-dialog#moduleDesignerProblemsDialog[opened]")).hasCount(0);
    }

    /** Choosing a problem closes the list and shows the flow it is in. */
    @Test
    void choosingAProblemOpensItsFlow(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.editModule("orders-module", "1.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        designer.connect(designer.addComponent("CONSUMER", ORDERS_IN, 100, 150),
            designer.addComponent("PRODUCER", ORDERS_OUT, 400, 150));
        designer.addFlow("Order Dispatch");
        designer.addComponent("PRODUCER", EUROPE_OUT, 400, 150);
        designer.selectFlow("Order Intake");

        designer.validateWithProblems();
        assertThat(designer.problems()).containsExactly(
            Map.of("Flow", "Order Dispatch", "Where", "Flow", "Problem", "The flow needs a consumer."));
        designer.chooseProblem("The flow needs a consumer.");

        designer.awaitShownFlow("Order Dispatch");
        assertThat(designer.selectedFlow()).isEqualTo("Order Dispatch");
        assertThat(page.locator("vaadin-dialog#moduleDesignerProblemsDialog[opened]")).hasCount(0);
        assertThat(designer.captions()).containsExactly("Europe Out");
    }

    /** An incomplete design is still saved, with its drawings, its problem count and no module metadata. */
    @Test
    void savingAnIncompleteDesignKeepsTheDrawingsAndNoMetaData(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Incomplete Design";
        open(designer);
        designer.editModule("orders-module", "1.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 150);

        designer.saveAs(name, "A consumer going nowhere");
        Vaadin.expectNotification(page, "Module design saved");

        JsonNode payload = payload(storedDesign(session, name));
        assertThat(payload.get("moduleMetaData").isNull()).isTrue();
        assertThat(payload.get("problems").asInt()).isEqualTo(1);
        assertThat(canvasIds(payload.get("flows").get(0))).containsExactly(in);
    }

    /** A complete design is saved with the module metadata it makes: every flow, its components and transitions. */
    @Test
    @Tag("smoke")
    void savingACompleteDesignStoresItsModuleMetaData(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String name = "Harness Complete Design";
        open(designer);
        designer.editModule("orders-module", "2.1.0", "Takes orders in");
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);
        String router = designer.addComponent("SINGLE_RECIPIENT_ROUTER", BY_REGION, 300, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 500, 100);
        String asia = designer.addComponent("PRODUCER", ASIA_OUT, 500, 300);
        designer.connect(in, router);
        designer.nameRoute(designer.connect(router, europe), "europe");
        designer.nameRoute(designer.connect(router, asia), "asia");

        designer.saveAs(name, "Orders by region");
        Vaadin.expectNotification(page, "Module design saved");

        JsonNode payload = payload(storedDesign(session, name));
        assertThat(payload.get("problems").asInt()).isZero();
        JsonNode module = payload.get("moduleMetaData");
        assertThat(module.get("name").asString()).isEqualTo("orders-module");
        assertThat(module.get("version").asString()).isEqualTo("2.1.0");
        assertThat(module.get("type").asString()).isEqualTo("INTEGRATION_MODULE");
        JsonNode flow = module.get("flows").get(0);
        assertThat(flow.get("name").asString()).isEqualTo("Order Intake");
        assertThat(flow.get("consumer").get("componentName").asString()).isEqualTo("Orders In");
        List<String> elements = new java.util.ArrayList<>();
        flow.get("flowElements").forEach(e -> elements.add(e.get("componentName").asString() + " "
            + e.get("componentType").asString() + " " + e.get("implementingClass").asString()));
        assertThat(elements).containsExactly(
            "Orders In org.ikasan.spec.component.endpoint.Consumer com.acme.OrdersConsumer",
            "By Region org.ikasan.spec.component.routing.SingleRecipientRouter com.acme.ByRegion",
            "Europe Out org.ikasan.spec.component.endpoint.Producer com.acme.EuropeProducer",
            "Asia Out org.ikasan.spec.component.endpoint.Producer com.acme.AsiaProducer");
        List<String> transitions = new java.util.ArrayList<>();
        flow.get("transitions").forEach(t -> transitions.add(t.get("from").asString() + " -" + t.get("name").asString()
            + "-> " + t.get("to").asString()));
        assertThat(transitions).containsExactly("Orders In -default-> By Region", "By Region -europe-> Europe Out",
            "By Region -asia-> Asia Out");
    }

    // ------------------------------------------------------------------------------------------------- export (Phase 7)

    /**
     * The whole of v1, end to end: two flows drawn one at a time, saved, reopened and exported. The download is the
     * module metadata of both flows as drawn, and no module is recorded by the export.
     */
    @Test
    @Tag("smoke")
    void exportDownloadsTheModuleMetaDataWithEveryFlow(Page page, ModuleDesignerPage designer, HarnessSession session)
        throws Exception
    {
        String name = "Harness Exported Design";
        int modulesBefore = count(session, "moduleMetaData");
        open(designer);
        designer.editModule("orders-module", "3.0.0", "Takes orders in");

        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 50, 200);
        String converter = designer.addComponent("CONVERTER",
            new ComponentProperties("To Order", "com.acme.ToOrder", null, null, null), 200, 200);
        String router = designer.addComponent("SINGLE_RECIPIENT_ROUTER", BY_REGION, 350, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 550, 100);
        String asia = designer.addComponent("PRODUCER", ASIA_OUT, 550, 300);
        designer.connect(in, converter);
        designer.connect(converter, router);
        designer.nameRoute(designer.connect(router, europe), "europe");
        designer.nameRoute(designer.connect(router, asia), "asia");

        designer.addFlow("Order Returns");
        designer.connect(designer.addComponent("CONSUMER",
                new ComponentProperties("Returns In", "com.acme.ReturnsConsumer", null, null, null), 100, 200),
            designer.addComponent("PRODUCER",
                new ComponentProperties("Returns Out", "com.acme.ReturnsProducer", null, null, null), 400, 200));

        designer.selectFlow("Order Intake");
        assertThat(designer.figureIds()).containsExactly(in, converter, router, europe, asia);
        assertThat(designer.lines()).hasSize(4);

        designer.saveAs(name, "Exported by the harness");
        Vaadin.expectNotification(page, "Module design saved");
        designer.file("New");
        designer.awaitShownFlow(ModuleDesignerPage.NO_FLOW);
        designer.openSaved(name);
        designer.awaitShownFlow("Order Intake");

        designer.export();
        // shown as the dashboard's other JSON viewers show JSON, in 90% of the window each way
        assertThat(designer.exportEditor()).hasAttribute("theme", "dracula");
        assertThat(designer.exportEditor()).hasAttribute("mode", "json");
        assertThat((Boolean) designer.exportEditor().evaluate("el => el.readonly")).isTrue();
        Map<String, Number> share = designer.dialogShare("moduleDesignerExportDialog");
        assertThat(share.get("width").doubleValue()).isCloseTo(0.9, org.assertj.core.data.Offset.offset(0.01));
        assertThat(share.get("height").doubleValue()).isCloseTo(0.9, org.assertj.core.data.Offset.offset(0.01));
        assertThat(designer.exportButtonsGap()).isCloseTo(10.0, org.assertj.core.data.Offset.offset(1.0));
        Download download = designer.downloadExport();

        assertThat(download.suggestedFilename()).isEqualTo("orders-module.json");
        String downloaded = Files.readString(download.path());
        assertThat(JSON.readTree(downloaded)).isEqualTo(JSON.readTree(designer.exportPreview()));
        JsonNode module = JSON.readTree(downloaded);
        assertThat(module.get("name").asString()).isEqualTo("orders-module");
        assertThat(module.get("version").asString()).isEqualTo("3.0.0");
        assertThat(module.get("type").asString()).isEqualTo("INTEGRATION_MODULE");
        assertThat(module.get("flows")).hasSize(2);
        assertThat(flowSummary(module.get("flows").get(0))).containsExactly("Order Intake",
            "Orders In, To Order, By Region, Europe Out, Asia Out",
            "Orders In -default-> To Order", "To Order -default-> By Region",
            "By Region -europe-> Europe Out", "By Region -asia-> Asia Out");
        assertThat(flowSummary(module.get("flows").get(1))).containsExactly("Order Returns",
            "Returns In, Returns Out", "Returns In -default-> Returns Out");
        assertThat(count(session, "moduleMetaData")).isEqualTo(modulesBefore);
    }

    /** A design with problems is not exported: its problems are listed, with why, and nothing is downloaded. */
    @Test
    void exportIsRefusedWhileTheDesignHasProblems(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.editModule("orders-module", "1.0.0", "Takes orders in");
        designer.addFlow("Order Intake");
        designer.addComponent("CONSUMER", ORDERS_IN, 100, 150);
        List<Download> downloads = new java.util.ArrayList<>();
        page.onDownload(downloads::add);

        designer.exportButton().click();
        Vaadin.waitForVaadin(page);

        assertThat(page.locator("#moduleDesignerProblemsIntro"))
            .hasText("Only a complete design can be exported. Correct these problems first.");
        assertThat(designer.problems()).extracting(r -> r.get("Where") + ": " + r.get("Problem"))
            .containsExactly("Orders In: The component must send to another component.");
        assertThat(page.locator("vaadin-dialog#moduleDesignerExportDialog")).hasCount(0);
        assertThat(downloads).isEmpty();
    }

    // ------------------------------------------------------------------------------------------------- on the canvas

    /**
     * A component is drawn in its image's proportions, not stretched, at the module view's size: 95 wide and as high
     * as its image's shape makes it (the images are 1161 x 775, so 63).
     */
    @Test
    void aComponentIsDrawnInItsImagesProportions(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");

        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);

        assertThat(designer.bounds(in).width()).isEqualTo(95);
        assertThat(designer.bounds(in).height()).isEqualTo(63);
        List<Double> drawn = designer.drawnSize(in);
        assertThat(drawn.get(0) / drawn.get(1)).isCloseTo(1161.0 / 775.0, org.assertj.core.data.Offset.offset(0.05));
    }

    /**
     * A component dragged with the mouse moves with it: in a new design, whose canvas was read-only until its first
     * flow was added, as after switching flow.
     */
    @Test
    @Tag("smoke")
    void aComponentCanBeDraggedToANewPlace(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);
        ModuleDesignerPage.Bounds before = designer.bounds(in);

        designer.drag(in, 200, 100);

        ModuleDesignerPage.Bounds after = designer.bounds(in);
        // the canvas may snap the figure to a guide line: allow a little
        assertThat(after.x() - before.x()).isCloseTo(200.0, org.assertj.core.data.Offset.offset(20.0));
        assertThat(after.y() - before.y()).isCloseTo(100.0, org.assertj.core.data.Offset.offset(20.0));

        designer.addFlow("Order Returns");
        String back = designer.addComponent("CONSUMER",
            new ComponentProperties("Returns In", "com.acme.ReturnsConsumer", null, null, null), 100, 200);
        designer.drag(back, 150, 50);
        assertThat(designer.bounds(back).x()).isCloseTo(250.0, org.assertj.core.data.Offset.offset(20.0));
    }

    /**
     * Tidy Flow puts a jumbled flow's components where, and at the size, the module view would draw them: left to
     * right from the consumer, 300 apart, a router's routes 200 apart in the order they were drawn, top to bottom, and
     * a component nothing reaches in a row underneath. One Undo puts every component back.
     */
    @Test
    @Tag("smoke")
    void tidyFlowLaysTheFlowOutFromTheConsumer(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 40, 420);
        String router = designer.addComponent("SINGLE_RECIPIENT_ROUTER", BY_REGION, 600, 60);
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 380, 300);
        String asia = designer.addComponent("PRODUCER", ASIA_OUT, 220, 160);
        String loose = designer.addComponent("FILTER",
            new ComponentProperties("Loose Filter", "com.acme.LooseFilter", null, null, null), 700, 400);
        designer.connect(in, router);
        designer.nameRoute(designer.connect(router, europe), "europe");
        designer.nameRoute(designer.connect(router, asia), "asia");
        Map<String, ModuleDesignerPage.Bounds> before = new java.util.HashMap<>();
        for (String id : List.of(europe, router, in, asia, loose))
        {
            before.put(id, designer.bounds(id));
        }

        designer.tidy();

        assertThat(designer.bounds(in)).isEqualTo(new ModuleDesignerPage.Bounds(60, 80, 95, 63));
        assertThat(designer.bounds(router)).isEqualTo(new ModuleDesignerPage.Bounds(360, 80, 95, 63));
        // Asia was drawn above Europe
        assertThat(designer.bounds(asia)).isEqualTo(new ModuleDesignerPage.Bounds(660, 80, 95, 63));
        assertThat(designer.bounds(europe)).isEqualTo(new ModuleDesignerPage.Bounds(660, 280, 95, 63));
        assertThat(designer.bounds(loose)).isEqualTo(new ModuleDesignerPage.Bounds(60, 480, 95, 63));
        assertThat(designer.lines()).hasSize(3);

        designer.undo();

        for (String id : List.of(europe, router, in, asia, loose))
        {
            assertThat(designer.bounds(id)).as(id).isEqualTo(before.get(id));
        }
    }

    /** A flow is tidied from its consumer: without one, Tidy Flow says so and moves nothing. */
    @Test
    void tidyFlowNeedsAConsumer(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        String out = designer.addComponent("PRODUCER", EUROPE_OUT, 400, 300);
        ModuleDesignerPage.Bounds before = designer.bounds(out);

        designer.tidy();

        Vaadin.expectNotification(page, "A flow is tidied from its consumer: add a consumer first.");
        assertThat(designer.bounds(out)).isEqualTo(before);
    }

    /**
     * The palette on the left can be hidden, giving its width to the canvas, and shown again; the toolbar's first
     * button does both and says which it will do. Components still add once it is back.
     */
    @Test
    void thePaletteCanBeHiddenToWidenTheCanvas(ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Order Intake");
        assertThat(designer.palettePanel()).isVisible();
        assertThat(designer.paletteToggle()).hasAttribute("title", "Hide the components");
        com.microsoft.playwright.options.BoundingBox shown = designer.canvasBox();

        designer.paletteToggle().click();

        assertThat(designer.palettePanel()).isHidden();
        assertThat(designer.paletteToggle()).hasAttribute("title", "Show the components");
        com.microsoft.playwright.options.BoundingBox hidden = designer.canvasBox();
        assertThat(hidden.x).isLessThan(shown.x - 200);
        assertThat(hidden.width).isGreaterThan(shown.width + 200);
        // the toolbar moved with the canvas, so its first button is still where it can be pressed
        assertThat(designer.paletteToggle()).isVisible();

        designer.paletteToggle().click();

        assertThat(designer.palettePanel()).isVisible();
        assertThat(designer.paletteToggle()).hasAttribute("title", "Hide the components");
        assertThat(designer.canvasBox().x).isEqualTo(shown.x);
        assertThat(designer.canvasBox().width).isEqualTo(shown.width);
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);
        assertThat(designer.userData(in).get("componentName")).isEqualTo("Orders In");
    }

    /**
     * Every dialog of the designer keeps its buttons at its bottom centre and in view, even in a window too short
     * for the dialog: the fields scroll in their own part, the dialog itself never needs scrolling to its buttons.
     */
    @Test
    void everyDialogKeepsItsButtonsInViewAtTheBottomCentre(ModuleDesignerPage designer)
    {
        open(designer);
        // first, while nothing is drawn: with unsaved changes Import asks before discarding them
        buttonsInViewAtTheBottomCentre(designer, () -> designer.importButton().click(),
            "moduleDesignerImportDialog", "#moduleDesignerImportCancelButton");
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 100, 200);
        String router = designer.addComponent("SINGLE_RECIPIENT_ROUTER", BY_REGION, 300, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 500, 200);
        designer.connect(in, router);
        String route = designer.connect(router, europe);
        buttonsInViewAtTheBottomCentre(designer, () -> designer.modulePropertiesButton().click(),
            "moduleDesignerModuleDialog", "#moduleDesignerModuleCancelButton");
        buttonsInViewAtTheBottomCentre(designer, () -> designer.addFlowButton().click(),
            "moduleDesignerFlowDialog", "#moduleDesignerFlowCancelButton");
        buttonsInViewAtTheBottomCentre(designer, () -> designer.doubleClick(in),
            "moduleDesignerComponentDialog", "#moduleDesignerComponentCancelButton");
        buttonsInViewAtTheBottomCentre(designer, () -> designer.doubleClick(route),
            "moduleDesignerTransitionDialog", "#moduleDesignerRouteCancelButton");
        buttonsInViewAtTheBottomCentre(designer, () -> designer.file("Save as"),
            "moduleDesignSaveAsDialog", "#moduleDesignSaveAsCancelButton");
    }

    /**
     * Open a dialog, shrink the window below the dialog's height, and check its buttons are centred, at its foot and
     * wholly in view; then put the window back and Cancel closes the dialog.
     */
    private static void buttonsInViewAtTheBottomCentre(ModuleDesignerPage designer, Runnable open, String dialogId,
        String cancel)
    {
        Page page = designer.page();
        open.run();
        Vaadin.waitForVaadin(page);
        page.setViewportSize(1600, 480);
        try
        {
            Map<String, Number> place = designer.dialogButtons(dialogId);
            assertThat(place.get("offCentre").doubleValue()).as(dialogId + " buttons off centre").isLessThanOrEqualTo(2.0);
            assertThat(place.get("hiddenBelow").doubleValue()).as(dialogId + " buttons below the edge").isZero();
            assertThat(place.get("dialogScroll").doubleValue()).as(dialogId + " dialog scrolls").isLessThanOrEqualTo(0.0);
            assertThat(place.get("belowButtons").doubleValue()).as(dialogId + " space under the buttons").isLessThan(40.0);
        }
        finally
        {
            page.setViewportSize(1600, 1000);
        }
        page.locator("vaadin-dialog#" + dialogId + "[opened] " + cancel).click();
        Vaadin.waitForVaadin(page);
        assertThat(page.locator("vaadin-dialog#" + dialogId + "[opened]")).hasCount(0);
    }

    /** Without a flow there is nothing to tidy. */
    @Test
    void tidyFlowNeedsAFlow(ModuleDesignerPage designer)
    {
        open(designer);

        assertThat(designer.tidyButton()).isDisabled();
        designer.addFlow("Order Intake");
        assertThat(designer.tidyButton()).isEnabled();
    }

    // ------------------------------------------------------------------------------------------------- import (Phase 8)

    private static final String IMPORTED = "harness-import-";

    @BeforeAll
    static void removeImportModulesBefore(HarnessSession session)
    {
        removeImportModules(session);
    }

    @AfterAll
    static void removeImportModulesAfter(HarnessSession session)
    {
        removeImportModules(session);
    }

    /** Every deployed integration module is offered, with its description and number of flows; scheduler agents are not. */
    @Test
    void importOffersTheDeployedIntegrationModules(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        Map<String, Object> offered = moduleMetaData(IMPORTED + "offered", "Offered for import",
            List.of(minimalFlow("Order Intake"), minimalFlow("Order Returns")));
        Map<String, Object> agent = moduleMetaData(IMPORTED + "agent", "A scheduler agent", List.of());
        agent.put("type", "SCHEDULER_AGENT");
        register(session, offered);
        register(session, agent);
        open(designer);

        designer.openImport();

        List<Map<String, String>> modules = designer.importableModules();
        assertThat(modules).contains(Map.of("Module", IMPORTED + "offered", "Description", "Offered for import", "Flows", "2"));
        assertThat(modules).extracting(m -> m.get("Module")).doesNotContain(IMPORTED + "agent");
        assertThat(page.locator("#moduleDesignerImportConfirmButton")).isDisabled();
        page.locator("#moduleDesignerImportCancelButton").click();
    }

    /**
     * A module the designer exported, once deployed (registered with the dashboard), imports as a new, unsaved design
     * holding what was drawn: every flow, component, connection and route name. Exported again, it is the same module.
     */
    @Test
    @Tag("smoke")
    void anExportedModuleImportsAsTheDesignItCameFrom(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String moduleName = IMPORTED + "round-trip";
        open(designer);
        designer.editModule(moduleName, "1.2.0", "Exported, deployed and imported");
        designer.addFlow("Order Intake");
        String in = designer.addComponent("CONSUMER", ORDERS_IN, 50, 200);
        String router = designer.addComponent("MULTI_RECIPIENT_ROUTER", BY_REGION, 250, 200);
        String europe = designer.addComponent("PRODUCER", EUROPE_OUT, 450, 100);
        String asia = designer.addComponent("PRODUCER", ASIA_OUT, 450, 300);
        designer.connect(in, router);
        designer.nameRoute(designer.connect(router, europe), "europe");
        designer.nameRoute(designer.connect(router, asia), "asia");
        designer.addFlow("Order Returns");
        designer.connect(designer.addComponent("CONSUMER",
                new ComponentProperties("Returns In", "com.acme.ReturnsConsumer", null, null, null), 100, 200),
            designer.addComponent("PRODUCER",
                new ComponentProperties("Returns Out", "com.acme.ReturnsProducer", null, null, null), 400, 200));
        designer.export();
        String exported = designer.exportPreview();
        page.locator("#moduleDesignerExportCloseButton").click();
        register(session, JSON.readValue(exported, Map.class));
        designer.saveAs("Harness Round Trip Design", "Saved so that the import asks nothing");
        Vaadin.expectNotification(page, "Module design saved");

        designer.openImport();
        designer.importModule(moduleName, "Order Intake");

        Vaadin.expectNotification(page, "Module " + moduleName + " imported as a new design. Save it to keep it.");
        assertThat(designer.designName()).hasText("Design: not saved yet");
        assertThat(designer.flows()).containsExactly("Order Intake", "Order Returns");
        assertThat(designer.captions()).containsExactlyInAnyOrder("Orders In", "By Region", "Europe Out", "Asia Out",
            "europe", "asia");
        assertThat(designer.lines()).hasSize(3);
        assertThat(page.locator("vaadin-dialog#moduleDesignerImportNotesDialog[opened]")).hasCount(0);
        designer.selectFlow("Order Returns");
        assertThat(designer.captions()).containsExactlyInAnyOrder("Returns In", "Returns Out");
        assertThat(designer.lines()).hasSize(1);
        designer.modulePropertiesButton().click();
        Vaadin.dialog(page, "Module Properties");
        assertThat(page.locator("#moduleDesignerModuleNameField input")).hasValue(moduleName);
        assertThat(page.locator("#moduleDesignerModuleVersionField input")).hasValue("1.2.0");
        page.locator("#moduleDesignerModuleCancelButton").click();

        designer.export();
        assertThat(JSON.readTree(designer.exportPreview())).isEqualTo(JSON.readTree(exported));
    }

    /** What the designer cannot show is left out of the design and listed: other component types, their transitions, wiretaps. */
    @Test
    void importListsWhatTheDesignerCannotShow(Page page, ModuleDesignerPage designer, HarnessSession session)
    {
        String moduleName = IMPORTED + "left-out";
        Map<String, Object> in = element("Orders In", "org.ikasan.spec.component.endpoint.Consumer");
        Map<String, Object> batches = element("Batches", "org.ikasan.spec.component.sequencing.Sequencer");
        Map<String, Object> out = element("Orders Out", "org.ikasan.spec.component.endpoint.Producer");
        out.put("decorators", List.of(Map.of("name", "BEFORE Orders Out", "type", "Wiretap", "configurable", false)));
        Map<String, Object> flow = new java.util.LinkedHashMap<>();
        flow.put("name", "Order Intake");
        flow.put("consumer", in);
        flow.put("flowElements", List.of(in, batches, out));
        flow.put("transitions", List.of(transition("Orders In", "Batches", "default"), transition("Batches", "Orders Out", "default")));
        register(session, moduleMetaData(moduleName, "Has parts the designer cannot show", List.of(flow)));
        open(designer);

        designer.openImport();
        designer.importModule(moduleName, "Order Intake");

        assertThat(page.locator("#moduleDesignerImportNotesIntro"))
            .hasText("The design made from " + moduleName + " does not hold these parts of the module.");
        assertThat(designer.importNotes()).containsExactly(
            Map.of("Flow", "Order Intake", "Left out", "Batches (org.ikasan.spec.component.sequencing.Sequencer)",
                "Why", "The designer has no component of this type."),
            Map.of("Flow", "Order Intake", "Left out", "Orders Out",
                "Why", "Wiretaps are added to a running module, not designed."),
            Map.of("Flow", "Order Intake", "Left out", "Orders In → Batches", "Why", "It joins a component that was left out."),
            Map.of("Flow", "Order Intake", "Left out", "Batches → Orders Out", "Why", "It joins a component that was left out."));
        page.locator("#moduleDesignerImportNotesCloseButton").click();
        assertThat(designer.captions()).containsExactlyInAnyOrder("Orders In", "Orders Out");
        assertThat(designer.lines()).isEmpty();
    }

    /** Importing starts a new design: with unsaved changes, the user is asked first, and Cancel keeps the design. */
    @Test
    void importAsksBeforeDiscardingUnsavedChanges(Page page, ModuleDesignerPage designer)
    {
        open(designer);
        designer.addFlow("Unsaved Flow");

        designer.importButton().click();
        Locator confirm = page.locator("vaadin-confirm-dialog#moduleDesignerImportDiscardConfirm[opened]");
        assertThat(confirm).hasCount(1);
        assertThat(page.getByText("Discard Unsaved Changes?", new Page.GetByTextOptions().setExact(true))).isVisible();
        assertThat(page.getByText(
            "Importing a module starts a new design. The open design has unsaved changes, which will be lost.")).isVisible();
        confirm.locator("vaadin-button[slot='cancel-button']").click();
        Vaadin.waitForVaadin(page);
        assertThat(page.locator("vaadin-dialog#moduleDesignerImportDialog[opened]")).hasCount(0);
        assertThat(designer.flows()).containsExactly("Unsaved Flow");

        designer.importButton().click();
        Vaadin.confirm(page);
        designer.importDialog();
    }

    private static Map<String, Object> element(String name, String componentType)
    {
        Map<String, Object> element = new java.util.LinkedHashMap<>();
        element.put("componentName", name);
        element.put("componentType", componentType);
        element.put("implementingClass", "com.acme." + name.replace(" ", ""));
        element.put("decorators", List.of());
        return element;
    }

    private static Map<String, Object> transition(String from, String to, String name)
    {
        return Map.of("from", from, "to", to, "name", name);
    }

    private static Map<String, Object> minimalFlow(String name)
    {
        Map<String, Object> in = element(name + " In", "org.ikasan.spec.component.endpoint.Consumer");
        Map<String, Object> out = element(name + " Out", "org.ikasan.spec.component.endpoint.Producer");
        Map<String, Object> flow = new java.util.LinkedHashMap<>();
        flow.put("name", name);
        flow.put("consumer", in);
        flow.put("flowElements", List.of(in, out));
        flow.put("transitions", List.of(transition(name + " In", name + " Out", "default")));
        return flow;
    }

    private static Map<String, Object> moduleMetaData(String name, String description, List<Map<String, Object>> flows)
    {
        Map<String, Object> module = new java.util.LinkedHashMap<>();
        module.put("name", name);
        module.put("type", "INTEGRATION_MODULE");
        module.put("description", description);
        module.put("version", "1.0.0");
        module.put("flows", flows);
        return module;
    }

    /** Register a module with the dashboard, as a deployed module does (PUT /rest/module/metadata). */
    private static void register(HarnessSession session, Map<?, ?> moduleMetaData)
    {
        java.net.http.HttpResponse<String> response = new DashboardApi(session.config())
            .request("PUT", "/rest/module/metadata", JSON.writeValueAsString(moduleMetaData));
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    private static void removeImportModules(HarnessSession session)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            List<String> ids = seeder.dump(List.of("moduleMetaData")).stream()
                .map(d -> String.valueOf(first(d.get("id")))).filter(id -> id.startsWith(IMPORTED)).toList();
            if (!ids.isEmpty())
            {
                seeder.delete(ids);
            }
        }
    }

    /** A flow as its name, its components in order, and each transition "from -name-> to". */
    private static List<String> flowSummary(JsonNode flow)
    {
        List<String> summary = new java.util.ArrayList<>();
        summary.add(flow.get("name").asString());
        List<String> elements = new java.util.ArrayList<>();
        flow.get("flowElements").forEach(e -> elements.add(e.get("componentName").asString()));
        summary.add(String.join(", ", elements));
        flow.get("transitions").forEach(t -> summary.add(t.get("from").asString() + " -" + t.get("name").asString()
            + "-> " + t.get("to").asString()));
        return summary;
    }

    private static int count(HarnessSession session, String type)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            return seeder.dump(List.of(type)).size();
        }
    }

    /** Store a design built from a scenario, as the designer would save it: components and connections on each canvas. */
    private static void seedDesign(HarnessSession session, String name, ValidationInput in)
    {
        List<Map<String, Object>> flows = new java.util.ArrayList<>();
        int number = 0;
        for (DesignFlow flow : in.flows())
        {
            List<Map<String, Object>> canvas = new java.util.ArrayList<>();
            List<DesignComponent> components = flow.components() == null ? List.of() : flow.components();
            Map<String, String> figureIds = new java.util.HashMap<>();
            int x = 50;
            for (DesignComponent component : components)
            {
                String figureId = "MODULE_COMPONENT:" + component.type() + ":" + component.id();
                figureIds.put(component.id(), figureId);
                List<Map<String, Object>> ports = new java.util.ArrayList<>();
                if (!component.type().equals("CONSUMER"))
                {
                    ports.add(Map.of("type", "draw2d.InputPort", "name", "input0", "port", "draw2d.InputPort",
                        "locator", "draw2d.layout.locator.LeftLocator"));
                }
                if (!component.type().equals("PRODUCER"))
                {
                    ports.add(Map.of("type", "draw2d.OutputPort", "name", "output0", "port", "draw2d.OutputPort",
                        "locator", "draw2d.layout.locator.RightLocator"));
                }
                Map<String, Object> userData = new java.util.LinkedHashMap<>();
                userData.put("kind", "COMPONENT");
                userData.put("componentType", COMPONENT_TYPES.get(component.type()));
                userData.put("componentName", component.name());
                userData.put("implementingClass", component.implementingClass());
                userData.put("caption", component.name());
                Map<String, Object> figure = new java.util.LinkedHashMap<>();
                figure.put("type", "draw2d.shape.basic.Image");
                figure.put("id", figureId);
                figure.put("x", x);
                figure.put("y", 150);
                figure.put("width", 60);
                figure.put("height", 60);
                figure.put("path", "frontend/images/broker.png");
                figure.put("ports", ports);
                figure.put("userData", userData);
                canvas.add(figure);
                x += 150;
            }
            int connection = 0;
            for (DesignConnection c : flow.connections() == null ? List.<DesignConnection>of() : flow.connections())
            {
                Map<String, Object> line = new java.util.LinkedHashMap<>();
                line.put("type", "draw2d.Connection");
                line.put("id", flow.flow() + "-connection-" + (++connection));
                line.put("source", Map.of("node", figureIds.get(c.from()), "port", "output0"));
                line.put("target", Map.of("node", figureIds.get(c.to()), "port", "input0"));
                if (c.route() != null)
                {
                    line.put("userData", Map.of("kind", "TRANSITION", "transitionName", c.route(), "caption", c.route()));
                }
                canvas.add(line);
            }
            Map<String, Object> node = new java.util.LinkedHashMap<>();
            node.put("id", "flow-" + (++number));
            node.put("flowName", flow.flow());
            node.put("flowStartupType", "AUTOMATIC");
            node.put("canvas", canvas);
            flows.add(node);
        }
        Map<String, Object> envelope = new java.util.LinkedHashMap<>();
        envelope.put("formatVersion", 1);
        envelope.put("module", Map.of("moduleName", in.module() == null ? "" : in.module(), "moduleType", "INTEGRATION_MODULE"));
        envelope.put("flows", flows);
        envelope.put("currentFlowId", flows.isEmpty() ? null : "flow-1");
        envelope.put("problems", 0);

        Map<String, Object> record = new java.util.LinkedHashMap<>();
        record.put("id", name + "-moduleDesign");
        record.put("type", "moduleDesign");
        record.put("moduleName", name);
        record.put("flowName", "seeded by the harness");
        record.put("payload", JSON.writeValueAsString(envelope));
        record.put("timestamp", System.currentTimeMillis());
        record.put("modifiedBy", session.config().dashboard().username());
        try (Seeder seeder = Seeder.create(session.config()))
        {
            seeder.load(List.of(record));
        }
    }

    private static final Map<String, String> COMPONENT_TYPES = Map.of(
        "CONSUMER", "org.ikasan.spec.component.endpoint.Consumer",
        "CONVERTER", "org.ikasan.spec.component.transformation.Converter",
        "TRANSLATOR", "org.ikasan.spec.component.transformation.Translator",
        "BROKER", "org.ikasan.spec.component.endpoint.Broker",
        "FILTER", "org.ikasan.spec.component.filter.Filter",
        "SPLITTER", "org.ikasan.spec.component.splitting.Splitter",
        "SINGLE_RECIPIENT_ROUTER", "org.ikasan.spec.component.routing.SingleRecipientRouter",
        "MULTI_RECIPIENT_ROUTER", "org.ikasan.spec.component.routing.MultiRecipientRouter",
        "PRODUCER", "org.ikasan.spec.component.endpoint.Producer");

    // ------------------------------------------------------------------------------------------------- helpers

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static void open(ModuleDesignerPage designer)
    {
        designer.open();
        designer.awaitCanvas();
    }

    /** The stored moduleDesign records whose name starts "Harness ". */
    private static List<Map<String, Object>> harnessDesigns(HarnessSession session)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            return seeder.dump(List.of("moduleDesign")).stream()
                .filter(d -> String.valueOf(first(d.get("moduleName"))).startsWith("Harness ")).toList();
        }
    }

    private static Map<String, Object> storedDesign(HarnessSession session, String name)
    {
        return harnessDesigns(session).stream().filter(d -> name.equals(first(d.get("moduleName")))).findFirst()
            .orElseThrow(() -> new AssertionError("no stored module design named " + name));
    }

    private static void removeHarnessDesigns(HarnessSession session)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            List<String> ids = seeder.dump(List.of("moduleDesign")).stream()
                .filter(d -> String.valueOf(first(d.get("moduleName"))).startsWith("Harness "))
                .map(d -> String.valueOf(first(d.get("id")))).toList();
            if (!ids.isEmpty())
            {
                seeder.delete(ids);
            }
        }
    }

    /** A stored field's value: Solr keeps most fields as lists of one. */
    private static Object first(Object value)
    {
        return value instanceof List<?> list ? (list.isEmpty() ? null : list.get(0)) : value;
    }

    private static JsonNode payload(Map<String, Object> stored)
    {
        return JSON.readTree(String.valueOf(first(stored.get("payload"))));
    }

    private static List<String> canvasIds(JsonNode flow)
    {
        List<String> ids = new java.util.ArrayList<>();
        flow.get("canvas").forEach(figure -> ids.add(figure.get("id").asString()));
        return ids;
    }
}
