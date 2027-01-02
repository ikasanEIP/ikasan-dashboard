package org.ikasan.testharness.it.stream;

import org.ikasan.testharness.support.Timeouts;
import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.config.HarnessConfig;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.module.FakeIkasanModule;
import org.ikasan.testharness.module.FakeIkasanModule.Configuration;
import org.ikasan.testharness.module.FakeIkasanModule.ConfiguredFlow;
import org.ikasan.testharness.pages.DesignerPage;
import org.ikasan.testharness.pages.DesignerPage.ConnectionDetails;
import org.ikasan.testharness.pages.DesignerPage.Figure;
import org.ikasan.testharness.pages.HomePage;
import org.ikasan.testharness.seed.Seeder;
import org.ikasan.testharness.support.DashboardApi;
import org.ikasan.testharness.support.Grid;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Business streams: drawing one in the designer from a module's flows (and a message channel), saving it, opening it
 * again; viewing it with each flow framed in its state's colour, following a module's state reports; deleting one;
 * and the home dashboard's list of streams.
 * <p>
 * The flows belong to a {@link FakeIkasanModule}, {@code bs-orders}. Mutating: every stream the tests create is named
 * "Harness ..." and removed before and after.
 */
@HarnessTest
@Tag("stream")
@Tag("mutating")
class BusinessStreamIT
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration WAIT = Timeouts.seconds(30);
    private static final String MODULE = "bs-orders";
    private static final String INTAKE = "Order Intake";
    private static final String DISPATCH = "Order Dispatch";
    private static final String PRICING = "bs-pricing";
    private static final String FOUND = "Harness Found ";
    private static final String RUNNING = "#05E36C";
    private static final String STOPPED_IN_ERROR = "#FF0000";

    private static FakeIkasanModule module;

    @BeforeAll
    static void registerModule(HarnessSession session)
    {
        removeHarnessStreams(session);
        HarnessConfig config = session.config();
        module = new FakeIkasanModule(config.scheduler().fakeAgentHost(), FakeIkasanModule.configuredPort(),
            config.dashboard().restUsername(), config.dashboard().restPassword()).start();
        module.flowState(MODULE, INTAKE, "running");
        module.flowState(MODULE, DISPATCH, "stoppedInError");
        DashboardApi dashboard = new DashboardApi(config);
        module.register(dashboard, MODULE, "Orders for the business stream tests", List.of(INTAKE, DISPATCH));
        reportState(dashboard, INTAKE, "running");
        reportState(dashboard, DISPATCH, "stoppedInError");
        registerConnectedModules(session);
        registerFileModules(session);
        registerModulesOfTheOrganisation(session);

        // the dashboard reads the configuration of the modules by a scheduled job: go on once it has that of the last module
        try (BrowserContext context = session.newContext(session.authenticatedState()))
        {
            DesignerPage designer = new DesignerPage(context.newPage());
            designer.open();
            designer.addFlow("bs-prices", "Load Prices");
            awaitConnectionFrom(designer, "bs-prices", "Load Prices", "bs-acme.Publish Prices");
        }
    }

    @AfterAll
    static void stopModule(HarnessSession session)
    {
        if (module != null)
        {
            module.close();
        }
        removeHarnessStreams(session);
    }

    @Test
    @Tag("smoke")
    void aStreamDrawnFromFlowsIsSavedAndOpensAgain(DesignerPage designer, HarnessSession session)
    {
        String name = "Harness Order Stream";
        designer.open();
        designer.addFlow(MODULE, INTAKE);
        designer.addFlow(MODULE, DISPATCH);
        designer.addMessageChannel("orders.queue");
        String intake = designer.flowFigureId(MODULE, INTAKE);
        String dispatch = designer.flowFigureId(MODULE, DISPATCH);
        designer.connect(intake, dispatch);

        designer.saveAs(name, "Orders from intake to dispatch");
        Vaadin.expectNotification(designer.page(), "Business stream saved");

        // what is stored: the stream's name and description, and the diagram as draw2d JSON
        Map<String, Object> stored = stream(session, name).orElseThrow(() -> new AssertionError("no stored stream " + name));
        assertThat(stored).containsEntry("moduleName", name).containsEntry("flowName", "Orders from intake to dispatch");
        JsonNode diagram = JSON.readTree(String.valueOf(stored.get("payload")));
        List<String> ids = diagram.valueStream().map(n -> n.path("id").asString()).toList();
        assertThat(ids).contains(intake, dispatch).anyMatch(id -> id.startsWith("MESSAGE_CHANNEL:orders.queue:"));
        assertThat(diagram.valueStream().filter(n -> n.path("type").asString().equals("draw2d.Connection")))
            .as("connections saved").singleElement()
            .satisfies(c -> assertThat(List.of(c.path("source").path("node").asString(), c.path("target").path("node").asString()))
                .containsExactly(intake, dispatch));

        // Save now saves to the stream just saved as, without asking for a name again
        designer.addMessageChannel("orders.dlq");
        designer.file("Save");
        assertThat(designer.page().locator("vaadin-dialog[opened]").filter(new Locator.FilterOptions()
            .setHasText("Business Stream Management"))).hasCount(0);
        awaitStoredDiagram(session, name, ids2 -> ids2.stream().anyMatch(id -> id.startsWith("MESSAGE_CHANNEL:orders.dlq:")),
            "the stream saved again with the orders.dlq channel");

        // a new canvas, then the saved stream opened again
        designer.file("New");
        assertThat(designer.figures()).as("a new canvas").isEmpty();
        designer.openSaved(name);
        designer.awaitText(MODULE + "." + INTAKE);
        assertThat(designer.figures()).extracting(Figure::text).contains(MODULE + "." + INTAKE, MODULE + "." + DISPATCH, "orders.queue",
            "orders.dlq");
        assertThat(designer.connections()).containsExactly(List.of(intake, dispatch));
    }

    @Test
    void aStreamShowsItsFlowsInTheColoursOfTheirStates(DesignerPage viewer, HarnessSession session)
    {
        String name = "Harness Viewed Stream";
        String intake = "FLOW:" + MODULE + "." + INTAKE + ":11111111-1111-1111-1111-111111111111";
        String dispatch = "FLOW:" + MODULE + "." + DISPATCH + ":22222222-2222-2222-2222-222222222222";
        seedStream(session, name, "Seen in the stream view", List.of(
            flowImage(intake, 200, "hybrid3", "draw2d.layout.locator.OutputPortLocator"),
            flowImage(dispatch, 500, "hybrid0", "draw2d.layout.locator.InputPortLocator"),
            Map.of("type", "draw2d.Connection", "id", "harness-connection",
                "router", "draw2d.layout.connection.InteractiveManhattanConnectionRouter",
                "source", Map.of("node", intake, "port", "hybrid3"), "target", Map.of("node", dispatch, "port", "hybrid0"))));

        viewer.openStream(name);
        Page page = viewer.page();
        assertThat(page.locator("h2").filter(new Locator.FilterOptions().setHasText(name)).first()).isVisible();
        assertThat(page.getByText("Seen in the stream view").first()).isVisible();
        assertThat(viewer.connections()).containsExactly(List.of(intake, dispatch));
        awaitFrames(viewer, List.of(RUNNING, STOPPED_IN_ERROR));

        DashboardApi dashboard = new DashboardApi(session.config());
        try
        {
            // the module reports the failed flow running again: its frame follows
            module.flowState(MODULE, DISPATCH, "running");
            reportState(dashboard, DISPATCH, "running");
            awaitFrames(viewer, List.of(RUNNING, RUNNING));
        }
        finally
        {
            module.flowState(MODULE, DISPATCH, "stoppedInError");
            reportState(dashboard, DISPATCH, "stoppedInError");
        }
    }

    /** A copy of a flow is a flow: its menu opens, its connected flows are found, and the stream shows its state too. */
    @Test
    void aCopiedFlowIsAFlowLikeAnyOther(DesignerPage designer, HarnessSession session)
    {
        String name = "Harness Copied Flow";
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        String original = designer.flowFigureId(PRICING, "Price Orders");
        designer.move(original, 200, 200);
        String copy = designer.copyAndPaste(original).stream().filter(id -> id.startsWith("FLOW:" + PRICING + ".Price Orders:"))
            .findFirst().orElseThrow();
        designer.dragWithMouse(copy, 500, 300);

        designer.doubleClick(copy);
        designer.page().locator("#addConnectedFlowsButton").click();
        Vaadin.expectNotification(designer.page(), "Flows added: 3. Links added: 6. Dashed links are suggestions.");
        assertThat(designer.connections()).as("the connections of the copy").hasSize(6)
            .allMatch(connection -> connection.contains(copy) || !connection.contains(original));

        designer.newCanvasWithoutSaving();
        designer.addFlow(MODULE, INTAKE);
        String intake = designer.flowFigureId(MODULE, INTAKE);
        designer.move(intake, 200, 200);
        designer.copyAndPaste(intake);
        designer.saveAs(name, "A flow that is there twice");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        designer.openStream(name);
        awaitFrames(designer, List.of(RUNNING, RUNNING));
    }

    @Test
    void saveAsNeedsANameAndADescription(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("orders.queue");
        designer.file("Save as");
        Locator dialog = Vaadin.dialog(designer.page(), "Business Stream Management");
        Vaadin.button(dialog, "Save").click();
        assertThat(dialog.getByText("A business stream name must be provided!")).isVisible();
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Name"), "Harness Unsaved Stream");
        Vaadin.button(dialog, "Save").click();
        assertThat(dialog.getByText("A business stream description must be provided!")).isVisible();
    }

    @Test
    void aStreamIsDeletedFromManage(DesignerPage designer, HarnessSession session)
    {
        String name = "Harness Stream To Delete";
        seedStream(session, name, "To be deleted", List.of(flowImage("FLOW:" + MODULE + "." + INTAKE
            + ":33333333-3333-3333-3333-333333333333", 200, "hybrid3", "draw2d.layout.locator.OutputPortLocator")));

        designer.open();
        designer.file("Manage");
        Locator dialog = Vaadin.dialog(designer.page(), "Business Streams");
        Grid streams = new Grid(dialog.locator("vaadin-grid").first());
        streams.waitForText(name);
        streams.inRow(name, "vaadin-icon[icon='vaadin:trash']").click();
        // deleting asks first
        assertThat(designer.page().locator("vaadin-confirm-dialog[opened]").getByText(
            "You are about to delete a business stream. Are you sure you would like to proceed?")).isVisible();
        assertThat(stream(session, name)).as("the stream before the delete is confirmed").isPresent();
        Vaadin.confirm(designer.page());
        streams.waitForNoText(name);
        assertThat(stream(session, name)).as("the deleted stream in the store").isEmpty();
    }

    @Test
    void theHomeDashboardListsStreamsAndLinksToThem(HomePage home, HarnessSession session)
    {
        String name = "Harness Listed Stream";
        seedStream(session, name, "Listed on the home dashboard", List.of(flowImage("FLOW:" + MODULE + "." + INTAKE
            + ":44444444-4444-4444-4444-444444444444", 200, "hybrid3", "draw2d.layout.locator.OutputPortLocator")));

        home.open();
        Grid grid = home.businessStreams();
        grid.waitForText(name);
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!home.searchBusinessStreams("Listed").containsKey(name) && System.nanoTime() < deadline)
        {
            sleep();
        }
        assertThat(grid.rows()).extracting(r -> r.get("Name")).containsExactly(name);
        String href = home.widget(HomePage.BUSINESS_STREAMS).locator("a").filter(new Locator.FilterOptions().setHasText("view"))
            .first().getAttribute("href");
        assertThat(java.net.URLDecoder.decode(href, java.nio.charset.StandardCharsets.UTF_8))
            .as("the stream's view link").endsWith("visualisationTab/BUSINESS_STREAM:" + name);
    }

    /**
     * One search box on the home dashboard finds a stream by what is drawn, and by what the configuration of its flows says,
     * which need not be drawn. The grid says in what the text was found.
     */
    @Test
    void aStreamIsFoundByWhatIsInIt(HomePage home, HarnessSession session)
    {
        removeStreams(session, FOUND);
        seedStream(session, "Harness Found Orders", "Prices orders", List.of(flowIcon(PRICING, "Price Orders")));
        seedStream(session, "Harness Found Files", "Loads invoices", List.of(flowIcon("bs-import", "Load Invoices"),
            icon("MESSAGE_CHANNEL:Night Ledger:" + UUID.randomUUID(), "frontend/images/message-channel.png"),
            icon("INTEGRATED_SYSTEM:NOT_APPLICABLE:" + UUID.randomUUID(), "VAADIN/dynamic/resource/0/1/Big%20Vault.png"),
            Map.of("type", "draw2d.shape.basic.Label", "id", UUID.randomUUID().toString(), "text", "Month end closing"),
            Map.of("type", "draw2d.shape.basic.Label", "id", UUID.randomUUID().toString(), "text", "FX rates")));
        home.open();
        assertThat(home.businessStreams().headerTexts()).doesNotContain("Found in");

        // written to the store behind the dashboard's back, so they are found once it has read the streams again
        awaitFound(home, "harness found", Map.of("Harness Found Orders", "Stream Harness Found Orders", "Harness Found Files",
            "Stream Harness Found Files"));
        assertFound(home, "price orders", Map.of("Harness Found Orders", "Flow bs-pricing.Price Orders"));
        assertFound(home, "BS-IMPORT", Map.of("Harness Found Files", "Module bs-import"));
        assertFound(home, "orders.new", Map.of("Harness Found Orders", "Queue orders.new"));
        assertFound(home, "orders.priced", Map.of("Harness Found Orders", "Topic orders.priced"));
        assertFound(home, "/outbound/", Map.of("Harness Found Files", "Directory /outbound/orders"));
        assertFound(home, "invoice_2026.csv", Map.of("Harness Found Files", "File invoice.*\\.csv"));
        assertFound(home, "ledger", Map.of("Harness Found Files", "Channel Night Ledger"));
        assertFound(home, "big vault", Map.of("Harness Found Files", "System Big Vault"));
        assertFound(home, "month end", Map.of("Harness Found Files", "Text Month end closing"));
        assertFound(home, "fx", Map.of("Harness Found Files", "Text FX rates"));

        // what is in the stored JSON or the configuration, and is no name
        for (String text : List.of("draw2d", "NOT_APPLICABLE", "message-channel", "broker-a", "a-secret"))
        {
            assertFound(home, text, Map.of());
        }
    }

    /** Four flows have the text in their names. The queue, topic and directory must be named all the same. */
    @Test
    void eachTypeInWhichATextIsFoundHasALine(HomePage home, HarnessSession session)
    {
        removeStreams(session, FOUND);
        seedStream(session, "Harness Found Lines", "Of four modules", List.of(flowIcon(PRICING, "Price Orders"),
            flowIcon("bs-billing", "Bill Orders"), flowIcon("bs-billing", "Audit Orders"), flowIcon("bs-export", "Export Orders"),
            Map.of("type", "draw2d.shape.basic.Label", "id", UUID.randomUUID().toString(), "text", "Late orders"),
            Map.of("type", "draw2d.shape.basic.Label", "id", UUID.randomUUID().toString(), "text", "Orders of today")));
        home.open();

        awaitFound(home, "orders", Map.of("Harness Found Lines", String.join("\n", "Flow bs-billing.Audit Orders (+3)",
            "Directory /outbound/orders", "Queue orders.audit (+2)", "Topic orders.priced", "Text Orders of today (+1)")));
        assertFound(home, "orders.new", Map.of("Harness Found Lines", "Queue orders.new"));
    }

    /** A stream saved in the designer is found by what was drawn, and not any more once it is deleted there. */
    @Test
    void aStreamIsFoundOnceItIsSavedAndNotOnceItIsDeleted(DesignerPage designer, HomePage home)
    {
        String name = "Harness Found Saved";
        designer.open();
        designer.addFlow(MODULE, INTAKE);
        designer.addMessageChannel("Evening Post");
        designer.saveAs(name, "Saved in the designer");
        Vaadin.expectNotification(designer.page(), "Business stream saved");

        home.open();
        assertFound(home, "evening post", Map.of(name, "Channel Evening Post"));

        designer.open();
        designer.deleteSaved(name);
        home.open();
        assertFound(home, "evening post", Map.of());
    }

    /**
     * The user's role has the module bs-billing. They are listed the streams with a flow of it, and find those by all that is
     * drawn, but by the configuration of the flows of bs-billing only.
     */
    @Test
    @org.ikasan.testharness.junit.LoginAs("access-streams-billing")
    void aUserFindsOnlyTheStreamsOfTheirModules(HomePage home, HarnessSession session)
    {
        removeStreams(session, FOUND);
        seedStream(session, "Harness Found Shared", "Of two modules", List.of(flowIcon(PRICING, "Price Orders"), flowIcon("bs-billing", "Bill Orders")));
        seedStream(session, "Harness Found Other", "Of another module", List.of(flowIcon(PRICING, "Price Orders")));
        home.open();

        awaitFound(home, "harness found", Map.of("Harness Found Shared", "Stream Harness Found Shared"));
        assertFound(home, "price orders", Map.of("Harness Found Shared", "Flow bs-pricing.Price Orders"));
        assertFound(home, "orders.priced", Map.of("Harness Found Shared", "Topic orders.priced"));
        assertFound(home, "orders.new", Map.of());
        assertThat(home.searchBusinessStreams("")).containsKey("Harness Found Shared").doesNotContainKey("Harness Found Other");
    }

    /**
     * One action on a flow draws what its modules' configuration says is upstream and downstream of it. A link that is not
     * certain is dashed until the user accepts it. What was drawn is saved and opens again like a stream drawn by hand.
     */
    @Test
    @Tag("smoke")
    void theFlowsConnectedToAFlowAreAddedToTheDiagram(DesignerPage designer)
    {
        String name = "Harness Connected Stream";
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        designer.addConnectedFlows(PRICING, "Price Orders");
        Vaadin.expectNotification(designer.page(), "Flows added: 3. Links added: 6. Dashed links are suggestions.");

        // the same queue on another broker and a queue with the topic's name are not connected
        List<String> connected = List.of("bs-intake.Receive Orders -> orders.new", "orders.new -> bs-pricing.Price Orders",
            "bs-pricing.Price Orders -> orders.priced", "orders.priced -> bs-billing.Bill Orders",
            "bs-pricing.Price Orders - -> orders.audit", "orders.audit -> bs-billing.Audit Orders");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrderElementsOf(connected);
        List<String> labels = List.of("bs-intake.Receive Orders", "orders.new", "bs-pricing.Price Orders", "orders.priced",
            "bs-billing.Bill Orders", "orders.audit", "bs-billing.Audit Orders");
        assertThat(designer.texts()).containsExactlyInAnyOrderElementsOf(labels);

        // one undo takes all of it back
        designer.press("Undo");
        assertThat(designer.texts()).containsExactly("bs-pricing.Price Orders");
        assertThat(designer.connections()).isEmpty();
        designer.press("Redo");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrderElementsOf(connected);

        designer.saveAs(name, "The flows connected to Price Orders");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        designer.file("New");
        designer.openSaved(name);
        designer.awaitText("bs-pricing.Price Orders");
        assertThat(designer.texts()).containsExactlyInAnyOrderElementsOf(labels);
        assertThat(designer.labelledConnections()).as("the suggested link still is one")
            .containsExactlyInAnyOrderElementsOf(connected);

        // there is nothing to add to the stream opened again
        designer.addConnectedFlows(PRICING, "Price Orders");
        Vaadin.expectNotification(designer.page(), "The diagram already has all the connected flows.");
        assertThat(designer.texts()).containsExactlyInAnyOrderElementsOf(labels);

        String price = designer.flowFigureId(PRICING, "Price Orders");
        String audit = designer.channelFigureId("orders.audit");
        designer.acceptLink(price, audit);
        assertThat(designer.labelledConnections()).hasSize(6).contains("bs-pricing.Price Orders -> orders.audit");
        designer.file("Save");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        designer.file("New");
        designer.openSaved(name);
        designer.awaitText("bs-pricing.Price Orders");
        assertThat(designer.labelledConnections()).hasSize(6).contains("bs-pricing.Price Orders -> orders.audit");
    }

    /** The menu of a flow opens with a double-click on its icon or its name. A right-click has the look of the item only. */
    @Test
    void theMenuOfAFlowOpensWithADoubleClick(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("orders.new");
        designer.addFlow(PRICING, "Price Orders");
        String price = designer.flowFigureId(PRICING, "Price Orders");
        designer.move(price, 500, 300);
        Locator dialogs = designer.page().locator("vaadin-dialog[opened]");

        designer.doubleClick(designer.channelFigureId("orders.new"));
        assertThat(dialogs).hasCount(0);

        assertThat(designer.flowMenu(PRICING, "Price Orders")).containsExactly("Add connected flows", "Connection details");
        designer.closeMenu();
        designer.doubleClick(designer.labelFigureId(price));
        assertThat(designer.page().locator("#addConnectedFlowsButton")).isVisible();
        designer.closeMenu();

        designer.rightClick(price);
        assertThat(dialogs).hasCount(1);
        assertThat(dialogs).containsText("Line width");
        assertThat(designer.page().locator("#addConnectedFlowsButton")).hasCount(0);
    }

    /**
     * The menu of a right-click opens under the mouse while the button is down. Windows asks for the browser's menu when it is
     * released, and that must not open over the menu.
     */
    @Test
    void theBrowserMenuDoesNotOpenOverTheMenuOfTheDesigner(DesignerPage designer)
    {
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        String label = designer.labelFigureId(designer.flowFigureId(PRICING, "Price Orders"));

        assertThat(designer.browserMenuOpensOverTheMenuOf(label)).as("the browser shows its own menu").isFalse();
    }

    /** A suggested link the user does not want goes, and nothing else does. */
    @Test
    void aSuggestedLinkIsRemoved(DesignerPage designer)
    {
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        designer.addConnectedFlows(PRICING, "Price Orders");
        designer.awaitText("orders.audit");
        int figures = designer.figures().size();

        designer.removeLink(designer.flowFigureId(PRICING, "Price Orders"), designer.channelFigureId("orders.audit"));

        assertThat(designer.labelledConnections()).hasSize(5).noneMatch(connection -> connection.contains("- ->"));
        assertThat(designer.figures()).hasSize(figures);
    }

    /** The connected flows are added around what the user drew, and joined to it. */
    @Test
    void whatTheUserDrewIsKeptAndConnected(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("orders.new");
        designer.addFlow(PRICING, "Price Orders");
        String channel = designer.channelFigureId("orders.new");
        String price = designer.flowFigureId(PRICING, "Price Orders");
        // near the left edge, so there is no room for what is upstream
        designer.move(price, 40, 300);
        designer.move(channel, 40, 600);
        designer.connect(channel, price);
        List<Number> channelBefore = designer.bounds(channel);
        List<Number> priceBefore = designer.bounds(price);

        designer.addConnectedFlows(PRICING, "Price Orders");
        designer.awaitText("bs-intake.Receive Orders");

        assertThat(designer.connections()).as("the connection the user drew").containsOnlyOnce(List.of(channel, price));
        assertThat(designer.labelledConnections()).hasSize(6).contains("bs-intake.Receive Orders -> orders.new");
        assertThat(designer.texts()).containsOnlyOnce("orders.new");
        // the diagram made room by moving to the right, all of it by as much
        double moved = designer.bounds(price).get(0).doubleValue() - priceBefore.get(0).doubleValue();
        assertThat(moved).isPositive();
        assertThat(designer.bounds(channel).get(0).doubleValue()).isEqualTo(channelBefore.get(0).doubleValue() + moved);
        assertThat(designer.bounds(price).get(1)).isEqualTo(priceBefore.get(1));
        assertThat(designer.bounds(channel).get(1)).isEqualTo(channelBefore.get(1));
        assertThat(designer.bounds(designer.flowFigureId("bs-intake", "Receive Orders")).get(0).doubleValue()).isNotNegative();
    }

    /** A stream stored before there were connected flows: a flow without a label or a group, with a port on one side only. */
    @Test
    void connectedFlowsAreAddedToAStreamStoredEarlier(DesignerPage designer, HarnessSession session)
    {
        String name = "Harness Earlier Stream";
        String price = "FLOW:" + PRICING + ".Price Orders:55555555-5555-5555-5555-555555555555";
        seedStream(session, name, "Stored earlier", List.of(flowImage(price, 700, "hybrid3", "draw2d.layout.locator.OutputPortLocator")));
        designer.open();
        designer.openSaved(name);
        designer.awaitFigure(price);
        assertThat(designer.figures()).hasSize(1);

        designer.addConnectedFlows(PRICING, "Price Orders");
        designer.awaitText("bs-intake.Receive Orders");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrder("bs-intake.Receive Orders -> orders.new",
            "orders.new -> " + price, price + " -> orders.priced", "orders.priced -> bs-billing.Bill Orders",
            price + " - -> orders.audit", "orders.audit -> bs-billing.Audit Orders");
        assertThat(designer.bounds(price).get(0).doubleValue()).as("where the flow was").isEqualTo(700);
    }

    /**
     * Flows that exchange files are linked by the server, the directory, the user and the names of the files. The link is
     * certain when the consumer takes what the producer writes, and dashed when the configuration leaves that open.
     */
    @Test
    void filesAreLinkedByServerDirectoryUserAndName(DesignerPage designer)
    {
        designer.open();
        designer.addFlow("bs-export", "Export Orders");
        designer.addConnectedFlows("bs-export", "Export Orders");
        designer.awaitText("bs-import.Load Orders");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrder("bs-export.Export Orders -> /outbound/orders",
            "/outbound/orders -> bs-import.Load Orders", "/outbound/orders - -> bs-import.Load Invoices",
            "/outbound/orders - -> bs-import.Archive Orders");

        // the name of the file is known, so the consumer of other files is not linked at all
        designer.newCanvasWithoutSaving();
        designer.addFlow("bs-export", "Write Report");
        designer.addConnectedFlows("bs-export", "Write Report");
        designer.awaitText("bs-import.Read Csv");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrder("bs-export.Write Report -> /reports",
            "/reports -> bs-import.Read Csv");
    }

    /** A producer the dashboard does not know is linked once a rule in a file says which of its properties name the topic. */
    @Test
    void componentsOfTheOrganisationAreLinkedByItsRules(DesignerPage designer)
    {
        designer.open();
        designer.addFlow("bs-acme", "Publish Prices");
        designer.addConnectedFlows("bs-acme", "Publish Prices");
        designer.awaitText("bs-prices.Load Prices");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrder("bs-acme.Publish Prices -> prices.published",
            "prices.published -> bs-prices.Load Prices");
    }

    /** The dashboard reads the configuration of the modules again by a scheduled job, and links a flow as it is configured now. */
    @Test
    void theLinksFollowTheConfigurationOfTheModules(DesignerPage designer, HarnessSession session)
    {
        registerModuleThatMoves(session, "moves.before");
        designer.open();
        designer.addFlow("bs-moves", "Receive");
        awaitConnectionFrom(designer, "bs-moves", "Receive", "bs-moves.Send Before");

        registerModuleThatMoves(session, "moves.after");
        awaitConnectionFrom(designer, "bs-moves", "Receive", "bs-moves.Send After");
        designer.addConnectedFlows("bs-moves", "Receive");
        designer.awaitText("bs-moves.Send After");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrder("bs-moves.Send After -> moves.after", "moves.after -> bs-moves.Receive");
    }

    /**
     * A stream made in one environment is downloaded and uploaded in another, where the same modules use other servers. What
     * is on the diagram is recognised there: only what the other environment has more is added, to the queue it belongs to.
     */
    @Test
    void aStreamMovedToAnotherEnvironmentIsRecognised(DesignerPage designer, HarnessSession session) throws IOException
    {
        registerParcelModules(session, "test", false);
        designer.open();
        designer.addFlow("bs-parcels", "Sort Parcels");
        awaitParcelConnections(designer, "test", false);
        designer.addConnectedFlows("bs-parcels", "Sort Parcels");
        designer.awaitText("bs-parcels-depot.File Parcels");
        // two queues of one name, on two brokers
        List<String> connections = List.of("bs-parcels-desk.Take Parcels -> parcels.new", "parcels.new -> bs-parcels.Sort Parcels",
            "bs-parcels.Sort Parcels -> parcels.sorted", "bs-parcels.Sort Parcels -> parcels.sorted",
            "parcels.sorted -> bs-parcels-desk.Tell Sender", "parcels.sorted -> bs-parcels-depot.Load Van",
            "bs-parcels-depot.Load Van -> /parcels", "/parcels -> bs-parcels-depot.File Parcels");
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrderElementsOf(connections);
        designer.saveAs("Harness Parcels in Test", "Made in the test environment");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        Path json = designer.downloadStream("Harness Parcels in Test");
        assertThat(Files.readString(json)).contains("parcels.sorted").doesNotContain("broker-test", "files-test");

        registerParcelModules(session, "live", false);
        designer.uploadStream("Harness Parcels in Live", "Moved to the live environment", json);
        designer.open();
        designer.openSaved("Harness Parcels in Live");
        designer.awaitText("bs-parcels.Sort Parcels");
        awaitParcelConnections(designer, "live", false);
        List<Figure> figures = designer.figures();
        designer.addConnectedFlows("bs-parcels", "Sort Parcels");
        Vaadin.expectNotification(designer.page(), "The diagram already has all the connected flows.");
        assertThat(designer.figures()).extracting(Figure::id).containsExactlyInAnyOrderElementsOf(figures.stream().map(Figure::id).toList());
        assertThat(designer.labelledConnections()).containsExactlyInAnyOrderElementsOf(connections);

        // one more flow takes from the second broker's queue, the one the van is loaded from
        String queueOfTheVan = designer.connections().stream()
            .filter(connection -> connection.get(1).equals(designer.flowFigureId("bs-parcels-depot", "Load Van"))).findFirst().orElseThrow().get(0);
        registerParcelModules(session, "live", true);
        awaitParcelConnections(designer, "live", true);
        designer.addConnectedFlows("bs-parcels", "Sort Parcels");
        designer.awaitText("bs-parcels-depot.Weigh Parcels");
        assertThat(designer.connections()).hasSize(connections.size() + 1)
            .contains(List.of(queueOfTheVan, designer.flowFigureId("bs-parcels-depot", "Weigh Parcels")));
        assertThat(designer.figures()).as("an icon, its label and their group").hasSize(figures.size() + 3);
    }

    /** The details of a flow say why each link is there, and what a rule for a producer that is not recognised needs. */
    @Test
    void theConnectionDetailsSayWhyFlowsAreLinked(DesignerPage designer)
    {
        designer.open();
        designer.addFlow("bs-export", "Export Orders");
        ConnectionDetails files = designer.openConnectionDetails("bs-export", "Export Orders");
        files.connections().waitForText("bs-import.Archive Orders");
        String through = "directory /outbound/orders on files-a:22";
        assertThat(files.connections().rows()).containsExactlyInAnyOrder(
            connection("bs-export.Export Orders", through, "bs-import.Load Orders", "Certain",
                "Both flows use this directory. User: esb. Files taken: .*."),
            connection("bs-export.Export Orders", through, "bs-import.Load Invoices", "Suggested",
                "Both flows use this directory. User: esb. Files taken: invoice.*\\.csv. It is not known whether the producer writes files with such names."),
            connection("bs-export.Export Orders", through, "bs-import.Archive Orders", "Suggested",
                "Both flows use this directory. The flows log in as different users, who may not see the same files: esb and archive. Files taken: .*."),
            connection("", "queue orders.to.export on broker-a:61616", "bs-export.Export Orders", "Not linked", "No flow was found on the other side."));
        assertThat(files.dialog().locator("#unrecognisedComponentsGrid")).hasCount(0);
        files.close();

        designer.newCanvasWithoutSaving();
        designer.addFlow("bs-acme", "Publish Prices");
        ConnectionDetails prices = designer.openConnectionDetails("bs-acme", "Publish Prices");
        prices.unrecognised().waitForText("AuditTrailConfiguration");
        assertThat(prices.connections().rows()).containsExactly(connection("bs-acme.Publish Prices",
            "kafka topic prices.published on kafka-a:9092,kafka-b:9092", "bs-prices.Load Prices", "Certain", "The configuration of both flows names it."));
        assertThat(prices.unrecognised().rows()).containsExactly(
            Map.of("Flow", "bs-acme.Publish Prices", "Component", "Consumer 0", "Component class", "", "Configuration class", "",
                "Configuration properties", "", "Reason", "The dashboard has no configuration for it."),
            Map.of("Flow", "bs-acme.Publish Prices", "Component", "Producer 2", "Component class", "",
                "Configuration class", "com.acme.esb.AuditTrailConfiguration", "Configuration properties", "auditPassword, auditTable",
                "Reason", "There is no rule for this configuration."));
        assertThat(prices.dialog()).not().containsText("a-secret");
        assertThat(prices.dialog()).not().containsText("price_audit");
    }

    private static Map<String, String> connection(String from, String through, String to, String certainty, String reason)
    {
        return Map.of("From", from, "Through", through, "To", to, "Certainty", certainty, "Reason", reason);
    }

    /** The details have values of the components' configuration, so a user who may not see configuration is not offered them. */
    @Test
    @org.ikasan.testharness.junit.LoginAs("access-streams-pricing")
    void theConnectionDetailsAreForUsersWhoMaySeeConfiguration(DesignerPage designer)
    {
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        assertThat(designer.flowMenu(PRICING, "Price Orders")).containsExactly("Add connected flows");
    }

    /** A flow whose endpoints are not known can be drawn, and says it has no connected flows. */
    @Test
    void aFlowWithoutConnectedFlowsSaysSo(DesignerPage designer)
    {
        designer.open();
        designer.addFlow(MODULE, INTAKE);
        designer.addConnectedFlows(MODULE, INTAKE);
        Vaadin.expectNotification(designer.page(), "No connected flows were found.");
        assertThat(designer.texts()).containsExactly(MODULE + "." + INTAKE);
    }

    /** The upstream flow belongs to a module the user's role does not have. */
    @Test
    @org.ikasan.testharness.junit.LoginAs("access-streams-pricing")
    void onlyFlowsOfTheUsersModulesAreAdded(DesignerPage designer)
    {
        designer.open();
        designer.addFlow(PRICING, "Price Orders");
        designer.addConnectedFlows(PRICING, "Price Orders");
        designer.awaitText("bs-billing.Bill Orders");
        assertThat(designer.texts()).containsExactlyInAnyOrder("bs-pricing.Price Orders", "orders.priced", "bs-billing.Bill Orders",
            "orders.audit", "bs-billing.Audit Orders");
    }

    /** Refreshing the page loses nothing the user drew, saved or not, and the designer goes on working. */
    @Test
    void theDiagramIsStillThereWhenThePageIsRefreshed(DesignerPage designer, HarnessSession session)
    {
        String name = "Harness Refreshed Stream";
        designer.open();
        designer.refresh();
        assertThat(designer.figures()).as("an empty canvas, refreshed").isEmpty();

        // not saved yet, with an image an administrator uploaded, whose address is another on each page
        designer.addFlow(MODULE, INTAKE);
        designer.addFlow(MODULE, DISPATCH);
        String intake = designer.flowFigureId(MODULE, INTAKE);
        String dispatch = designer.flowFigureId(MODULE, DISPATCH);
        designer.connect(intake, dispatch);
        designer.move(dispatch, 500, 300);
        designer.openPalette("Integrated Systems");
        designer.page().locator("#canvas-palette img[src$='harness-warehouse.png']").first().dblclick();
        designer.awaitFigureContaining("INTEGRATED_SYSTEM:");
        String warehouse = designer.figures().stream().map(Figure::id).filter(id -> id.startsWith("INTEGRATED_SYSTEM:")).findFirst().orElseThrow();
        List<Figure> drawn = designer.figures();
        List<Number> bounds = designer.bounds(dispatch);
        designer.refresh();
        designer.awaitFigure(warehouse);
        // the colour is left out: that of a label's group, whose frame is not visible, is another once a diagram is read
        assertThat(designer.figures()).usingRecursiveFieldByFieldElementComparatorIgnoringFields("color").containsExactlyInAnyOrderElementsOf(drawn);
        assertThat(designer.connections()).containsExactly(List.of(intake, dispatch));
        assertThat(designer.bounds(dispatch)).isEqualTo(bounds);
        assertThat(designer.imageLoads(warehouse)).as("the uploaded image, after the refresh").isTrue();

        // saved, then changed: the change is there after a refresh, and Save still knows the stream
        designer.saveAs(name, "Refreshed in the designer");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        designer.addMessageChannel("orders.queue");
        designer.refresh();
        designer.awaitText("orders.queue");
        designer.file("Save");
        awaitStoredDiagram(session, name, ids -> ids.stream().anyMatch(id -> id.startsWith("MESSAGE_CHANNEL:orders.queue:")),
            "the stream saved with the change made before the refresh");

        // the designer still knows that a change is not saved, and a canvas the user emptied stays empty
        designer.addMessageChannel("orders.dlq");
        designer.refresh();
        designer.awaitText("orders.dlq");
        designer.newCanvasWithoutSaving();
        designer.refresh();
        designer.addMessageChannel("orders.new");
        assertThat(designer.figures()).extracting(Figure::id).filteredOn(id -> id.startsWith("MESSAGE_CHANNEL:") || id.startsWith("FLOW:"))
            .singleElement().asString().startsWith("MESSAGE_CHANNEL:orders.new:");
    }

    /** The designer is offered (and opens) only to users with business stream administration. */
    @Test
    @org.ikasan.testharness.junit.LoginAs("access-reader")
    void theDesignerTurnsAwayUsersWithoutBusinessStreamAccess(Page page)
    {
        Vaadin.gotoRoute(page, "designer");
        assertThat(page.getByText("Flow Status", new Page.GetByTextOptions().setExact(true)).first()).isVisible();
        assertThat(page.locator("[id^='canvas-viewport-']")).hasCount(0);
    }

    @Test
    void anIntegratedSystemIsAddedByDoubleClickingItsImage(DesignerPage designer)
    {
        designer.open();
        designer.openPalette("Integrated Systems");
        designer.page().locator("#canvas-palette img[src$='computer.png']").first().dblclick();
        Vaadin.waitForVaadin(designer.page());
        designer.page().waitForFunction("() => document.querySelector(\"[id^='canvas-viewport-']\").$connector.designer"
            + ".getFigures().asArray().some(f => f.getId().startsWith('INTEGRATED_SYSTEM:'))");
        assertThat(designer.figures()).anyMatch(f -> f.id().startsWith("INTEGRATED_SYSTEM:"));
    }

    // ------------------------------------------------------------------------------------------------- helpers

    /**
     * Modules whose configuration joins their flows: intake feeds pricing by a queue, pricing feeds billing by a topic,
     * and by a queue on a broker its configuration does not name. Each module writes the broker's address its own way.
     * The module bs-elsewhere has the queue on another broker, and a queue with the topic's name.
     */
    private static void registerConnectedModules(HarnessSession session)
    {
        DashboardApi dashboard = new DashboardApi(session.config());
        String broker = "failover:(tcp://broker-a:61616)?jms.clientID=";
        module.registerConfigured(dashboard, "bs-intake", "Receives orders", List.of(
            new ConfiguredFlow("Receive Orders", null, List.of(jms(broker + "intake", "dynamicQueues/orders.new", false)))));
        module.registerConfigured(dashboard, PRICING, "Prices orders", List.of(
            new ConfiguredFlow("Price Orders", jms(broker + "pricing&jms.prefetchPolicy.all=1", "orders.new", false), List.of(
                jms(broker + "pricing", "orders.priced", true), jms(null, "orders.audit", false)))));
        module.registerConfigured(dashboard, "bs-billing", "Bills orders", List.of(
            new ConfiguredFlow("Bill Orders", jms("tcp://broker-a:61616", "dynamicTopics/orders.priced", false), List.of()),
            new ConfiguredFlow("Audit Orders", jms("tcp://broker-a:61616", "orders.audit", false), List.of())));
        module.registerConfigured(dashboard, "bs-elsewhere", "Not connected", List.of(
            new ConfiguredFlow("Other Broker", jms("tcp://broker-b:61616", "orders.new", false), List.of()),
            new ConfiguredFlow("Other Kind", jms("tcp://broker-a:61616", "orders.priced", false), List.of())));
    }

    /** A module with a flow that consumes from the queue given, and two that produce to moves.before and moves.after. */
    private static void registerModuleThatMoves(HarnessSession session, String queue)
    {
        String broker = "tcp://broker-a:61616";
        module.registerConfigured(new DashboardApi(session.config()), "bs-moves", "Consumes from another queue", List.of(
            new ConfiguredFlow("Send Before", null, List.of(jms(broker, "moves.before", false))),
            new ConfiguredFlow("Send After", null, List.of(jms(broker, "moves.after", false))),
            new ConfiguredFlow("Receive", jms(broker, queue, false), List.of())));
    }

    /**
     * Modules that sort parcels, as they are configured in one environment: its name is part of the names of its servers.
     * {@code Sort Parcels} writes to a queue parcels.sorted on each of two brokers.
     *
     * @param withScales whether a further flow, {@code Weigh Parcels}, consumes from the queue of the second broker.
     */
    private static void registerParcelModules(HarnessSession session, String environment, boolean withScales)
    {
        DashboardApi dashboard = new DashboardApi(session.config());
        String broker = "tcp://broker-" + environment + ":61616";
        String second = "tcp://broker-" + environment + "-2:61616";
        String files = "files-" + environment;
        module.registerConfigured(dashboard, "bs-parcels-desk", "Takes parcels", List.of(
            new ConfiguredFlow("Take Parcels", null, List.of(jms(broker, "parcels.new", false))),
            new ConfiguredFlow("Tell Sender", jms(broker, "parcels.sorted", false), List.of())));
        module.registerConfigured(dashboard, "bs-parcels", "Sorts parcels", List.of(
            new ConfiguredFlow("Sort Parcels", jms(broker, "parcels.new", false), List.of(jms(broker, "parcels.sorted", false),
                jms(second, "parcels.sorted", false)))));
        List<ConfiguredFlow> depot = new ArrayList<>(List.of(
            new ConfiguredFlow("Load Van", jms(second, "parcels.sorted", false), List.of(new Configuration(
                "org.ikasan.endpoint.sftp.producer.SftpProducerConfiguration", Map.of("remoteHost", files, "remotePort", 22,
                    "username", "esb", "password", "a-secret", "outputDirectory", "/parcels")))),
            new ConfiguredFlow("File Parcels", sftp(files, "esb", "/parcels", ".*"), List.of())));
        if (withScales)
        {
            depot.add(new ConfiguredFlow("Weigh Parcels", jms(second, "parcels.sorted", false), List.of()));
        }
        module.registerConfigured(dashboard, "bs-parcels-depot", "Loads parcels", depot);
    }

    /** Ask for the connection details of {@code Sort Parcels} until all its modules are configured for the environment. */
    private static void awaitParcelConnections(DesignerPage designer, String environment, boolean withScales)
    {
        String broker = " on broker-" + environment + ":61616 -> ";
        String second = " on broker-" + environment + "-2:61616 -> ";
        Set<String> expected = new HashSet<>(Set.of("queue parcels.new" + broker + "bs-parcels.Sort Parcels",
            "queue parcels.sorted" + broker + "bs-parcels-desk.Tell Sender", "queue parcels.sorted" + second + "bs-parcels-depot.Load Van",
            "directory /parcels on files-" + environment + ":22 -> bs-parcels-depot.File Parcels"));
        if (withScales)
        {
            expected.add("queue parcels.sorted" + second + "bs-parcels-depot.Weigh Parcels");
        }
        long deadline = System.nanoTime() + WAIT.toNanos();
        Set<String> found;
        do
        {
            found = designer.connectionsOf("bs-parcels", "Sort Parcels").stream()
                .map(connection -> connection.get("Through") + " -> " + connection.get("To")).collect(Collectors.toSet());
            if (found.equals(expected))
            {
                return;
            }
        }
        while (System.nanoTime() < deadline);
        throw new AssertionError("The connections are " + found + " after " + WAIT + ", not " + expected);
    }

    /** Ask for the connection details of a flow until they say that it is connected to the flow given, and to no other. */
    private static void awaitConnectionFrom(DesignerPage designer, String moduleName, String flow, String from)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        List<Map<String, String>> connections;
        do
        {
            connections = designer.connectionsOf(moduleName, flow);
            if (connections.stream().map(connection -> connection.get("From")).toList().equals(List.of(from)))
            {
                return;
            }
        }
        while (System.nanoTime() < deadline);
        throw new AssertionError(moduleName + "." + flow + " is not connected to " + from + " after " + WAIT + ": " + connections);
    }

    /** The configuration of a JMS consumer or producer, as far as it says what it connects to. */
    private static Configuration jms(String providerUrl, String destination, boolean topic)
    {
        return new Configuration("org.ikasan.component.endpoint.jms.JmsConfiguration", Map.of("destinationJndiName", destination,
            "pubSubDomain", topic, "connectionFactoryJndiProperties",
            providerUrl == null ? Map.of() : Map.of("java.naming.provider.url", providerUrl)));
    }

    /**
     * Modules that exchange files. {@code Export Orders} delivers to a directory of an SFTP server, whose files have names the
     * configuration does not know, and {@code Write Report} writes one file on the host of the modules. The harness's
     * settings say that files-a and files-a.example.com are the same server.
     */
    private static void registerFileModules(HarnessSession session)
    {
        DashboardApi dashboard = new DashboardApi(session.config());
        module.registerConfigured(dashboard, "bs-export", "Delivers files", List.of(
            new ConfiguredFlow("Export Orders", jms("tcp://broker-a:61616", "orders.to.export", false), List.of(new Configuration("org.ikasan.endpoint.sftp.producer.SftpProducerConfiguration",
                Map.of("remoteHost", "files-a", "remotePort", 22, "username", "esb", "password", "a-secret", "outputDirectory", "/outbound/orders")))),
            new ConfiguredFlow("Write Report", null, List.of(localFile("/reports/daily.csv")))));
        module.registerConfigured(dashboard, "bs-import", "Fetches files", List.of(
            new ConfiguredFlow("Load Orders", sftp("files-a.example.com", "esb", "/outbound/orders/", ".*"), List.of()),
            new ConfiguredFlow("Load Invoices", sftp("files-a", "esb", "/outbound/orders", "invoice.*\\.csv"), List.of()),
            new ConfiguredFlow("Archive Orders", sftp("files-a", "archive", "/outbound/orders", ".*"), List.of()),
            new ConfiguredFlow("Load Prices", sftp("files-a", "esb", "/outbound/prices", ".*"), List.of()),
            new ConfiguredFlow("Read Csv", localFiles("/reports", ".*\\.csv"), List.of()),
            new ConfiguredFlow("Read Xml", localFiles("/reports", ".*\\.xml"), List.of())));
    }

    private static Configuration sftp(String host, String user, String directory, String filenamePattern)
    {
        return new Configuration("org.ikasan.endpoint.sftp.consumer.SftpConsumerConfiguration", Map.of("remoteHost", host, "remotePort", 22,
            "username", user, "password", "a-secret", "sourceDirectory", directory, "filenamePattern", filenamePattern, "isRecursive", false));
    }

    private static Configuration localFiles(String directory, String filenames)
    {
        return new Configuration("org.ikasan.component.endpoint.filesystem.messageprovider.FileConsumerConfiguration",
            Map.of("filePath", directory, "filenames", List.of(filenames), "directoryDepth", 1, "dynamicFileName", false));
    }

    private static Configuration localFile(String filename)
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("filename", filename);
        parameters.put("tempFilename", null);
        return new Configuration("org.ikasan.component.endpoint.filesystem.producer.FileProducerConfiguration", parameters);
    }

    /**
     * A module with producers of an organisation's own: one for which the harness's settings have a rule, that says it
     * writes to a Kafka topic, and one for which it has none. Two flows consume from a topic of that name, on two clusters.
     */
    private static void registerModulesOfTheOrganisation(HarnessSession session)
    {
        DashboardApi dashboard = new DashboardApi(session.config());
        module.registerConfigured(dashboard, "bs-acme", "Publishes prices", List.of(new ConfiguredFlow("Publish Prices", null, List.of(
            new Configuration("com.acme.esb.PricePublisherConfiguration", Map.of("brokers", List.of("kafka-b:9092", "kafka-a:9092"),
                "stream", "prices.published", "batchSize", 100)),
            new Configuration("com.acme.esb.AuditTrailConfiguration", Map.of("auditTable", "price_audit", "auditPassword", "a-secret"))))));
        module.registerConfigured(dashboard, "bs-prices", "Consumes prices", List.of(
            new ConfiguredFlow("Load Prices", kafka("kafka-a:9092", "kafka-b:9092"), List.of()),
            new ConfiguredFlow("Other Cluster", kafka("kafka-c:9092"), List.of())));
    }

    private static Configuration kafka(String... bootstrapServers)
    {
        return new Configuration("org.ikasan.component.endpoint.kafka.client.reactive.consumer.KafkaConsumerConfiguration",
            Map.of("bootstrapServers", List.of(bootstrapServers), "topicName", "prices.published", "groupId", "prices"));
    }

    /** Wait until the stored diagram's figure ids satisfy the condition (the save is asynchronous). */
    private static void awaitStoredDiagram(HarnessSession session, String name, java.util.function.Predicate<List<String>> condition,
                                           String description)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        List<String> ids = List.of();
        do
        {
            Optional<Map<String, Object>> stored = stream(session, name);
            if (stored.isPresent())
            {
                ids = JSON.readTree(String.valueOf(stored.get().get("payload"))).valueStream().map(n -> n.path("id").asString()).toList();
                if (condition.test(ids))
                {
                    return;
                }
            }
            sleep();
        }
        while (System.nanoTime() < deadline);
        throw new AssertionError("Not " + description + " after " + WAIT + ": " + ids);
    }

    private static void sleep()
    {
        try
        {
            Thread.sleep(250);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static void reportState(DashboardApi dashboard, String flow, String state)
    {
        dashboard.request("PUT", "/rest/flowStates/cache",
            JSON.writeValueAsString(Map.of("moduleName", MODULE, "flowName", flow, "state", state)));
    }

    /** Wait until the flows' frames (the boundaries drawn around them) have exactly these colours, in any order. */
    private static void awaitFrames(DesignerPage viewer, List<String> colours)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        List<String> frames;
        do
        {
            frames = viewer.figures().stream().filter(f -> f.type().equals("draw2d.shape.basic.Rectangle"))
                .map(f -> String.valueOf(f.color()).toUpperCase()).sorted().toList();
            if (frames.equals(colours.stream().map(String::toUpperCase).sorted().toList()))
            {
                return;
            }
            viewer.page().waitForTimeout(500);
        }
        while (System.nanoTime() < deadline);
        throw new AssertionError("Flow frames " + frames + " are not " + colours + " after " + WAIT);
    }

    /** Search until the streams are found, for those written to the store: the dashboard reads it by a scheduled job. */
    private static void awaitFound(HomePage home, String text, Map<String, String> expected)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!foundHarnessStreams(home, text).equals(expected) && System.nanoTime() < deadline)
        {
            sleep();
        }
        assertFound(home, text, expected);
    }

    private static void assertFound(HomePage home, String text, Map<String, String> expected)
    {
        assertThat(foundHarnessStreams(home, text)).as("found by [" + text + "]").isEqualTo(expected);
    }

    /** The other tests have streams with the same flows. */
    private static Map<String, String> foundHarnessStreams(HomePage home, String text)
    {
        return home.searchBusinessStreams(text).entrySet().stream().filter(found -> found.getKey().startsWith(FOUND))
            .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private static Map<String, Object> flowIcon(String moduleName, String flow)
    {
        return icon("FLOW:" + moduleName + "." + flow + ":" + UUID.randomUUID(), "frontend/images/flow.png");
    }

    private static Map<String, Object> icon(String id, String path)
    {
        return Map.of("type", "draw2d.shape.basic.Image", "id", id, "path", path, "x", 200, "y", 200, "width", 95, "height", 63);
    }

    /** An Ikasan flow on a diagram: its image, with one port. */
    private static Map<String, Object> flowImage(String id, int x, String port, String locator)
    {
        Map<String, Object> image = new LinkedHashMap<>();
        image.put("type", "draw2d.shape.basic.Image");
        image.put("id", id);
        image.put("x", x);
        image.put("y", 200);
        image.put("width", 95);
        image.put("height", 63);
        image.put("path", "frontend/images/flow.png");
        image.put("ports", List.of(Map.of("type", "draw2d.HybridPort", "id", id + "-" + port, "name", port,
            "port", "draw2d.HybridPort", "locator", locator)));
        return image;
    }

    /** Write a business stream document: id and name are the same, the description is kept in flowName. */
    private static void seedStream(HarnessSession session, String name, String description, List<Map<String, Object>> diagram)
    {
        Map<String, Object> stream = new LinkedHashMap<>();
        stream.put("id", name);
        stream.put("type", "businessStreamMetaData");
        stream.put("moduleName", name);
        stream.put("flowName", description);
        stream.put("payload", JSON.writeValueAsString(diagram));
        stream.put("timestamp", System.currentTimeMillis());
        try (Seeder seeder = Seeder.create(session.config()))
        {
            seeder.load(List.of(stream));
        }
    }

    static Optional<Map<String, Object>> stream(HarnessSession session, String name)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            return seeder.dump(List.of("businessStreamMetaData")).stream().filter(d -> name.equals(d.get("moduleName"))).findFirst();
        }
    }

    private static void removeHarnessStreams(HarnessSession session)
    {
        removeStreams(session, "Harness ");
    }

    static void removeStreams(HarnessSession session, String beginningOfTheirNames)
    {
        try (Seeder seeder = Seeder.create(session.config()))
        {
            List<String> ids = seeder.dump(List.of("businessStreamMetaData")).stream()
                .filter(d -> String.valueOf(d.get("moduleName")).startsWith(beginningOfTheirNames))
                .map(d -> String.valueOf(d.get("id"))).toList();
            if (!ids.isEmpty())
            {
                seeder.delete(ids);
            }
        }
    }
}
