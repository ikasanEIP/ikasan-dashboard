package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FoundIn.Kind;
import org.ikasan.dashboard.business.stream.link.FoundStreams.FoundStream;
import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.spec.metadata.BusinessStreamMetadataSearchResults;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.ikasan.spec.metadata.service.ConfigurationMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.IntStream;

import static org.ikasan.dashboard.business.stream.link.TestModules.files;
import static org.ikasan.dashboard.business.stream.link.TestModules.flow;
import static org.ikasan.dashboard.business.stream.link.TestModules.jms;
import static org.ikasan.dashboard.business.stream.link.TestModules.module;
import static org.ikasan.dashboard.business.stream.link.TestStreams.channel;
import static org.ikasan.dashboard.business.stream.link.TestStreams.flowIcon;
import static org.ikasan.dashboard.business.stream.link.TestStreams.system;
import static org.ikasan.dashboard.business.stream.link.TestStreams.text;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Which business streams a user finds, with streams and configurations as each datastore gives them.
 */
@RunWith(Parameterized.class)
public class BusinessStreamSearchServiceTest
{
    private static final StreamAccess ALL = new StreamAccess(true, module -> true);

    @Parameterized.Parameters(name = "{0}")
    public static Store[] stores()
    {
        return Store.values();
    }

    @Parameterized.Parameter
    public Store store;

    private final ModuleMetaDataService modules = Mockito.mock(ModuleMetaDataService.class);
    private final ConfigurationMetaDataService configurations = Mockito.mock(ConfigurationMetaDataService.class);
    @SuppressWarnings("unchecked")
    private final BusinessStreamMetaDataService<BusinessStreamMetaData> stored = Mockito.mock(BusinessStreamMetaDataService.class);
    private final Map<String, ConfigurationMetaData> configured = new HashMap<>();
    private final Map<String, BusinessStreamMetaData> streams = new LinkedHashMap<>();
    private final BusinessStreamSearchService service = new BusinessStreamSearchService(stored,
        new FlowLinkService(modules, configurations, TestModules.rules("")));

    /** orders.Intake puts orders on a queue, billing.Invoice takes them from it and reads files. The agent has a job. */
    @Before
    public void setUp()
    {
        Mockito.when(configurations.findByIdList(Mockito.anyList())).thenAnswer(call -> call.<List<String>>getArgument(0).stream()
            .map(configured::get).filter(Objects::nonNull).toList());
        Mockito.when(stored.findAll(Mockito.anyInt(), Mockito.anyInt())).thenAnswer(call -> streams.values().stream()
            .skip(call.<Integer>getArgument(0)).limit(call.<Integer>getArgument(1)).toList());

        configured.put("intake-out", store.configuration("intake-out", jms("tcp://b:1", "dynamicQueues/orders.new")));
        configured.put("ask-in", store.configuration("ask-in", jms("tcp://b:1", "dynamicTopics/Prices::Live")));
        configured.put("invoice-in", store.configuration("invoice-in", jms("tcp://b:1", "orders.new")));
        Map<String, Object> prices = files("sourceDirectory", "files", 22, "esb", "/data/in/prices");
        prices.put("filenamePattern", "prices_\\d{8}\\.csv");
        configured.put("prices-in", store.configuration("prices-in", prices));
        ModuleMetaData agent = module("agent", "h", flow("Nightly Job", null));
        agent.setType(ModuleType.SCHEDULER_AGENT);
        given(module("orders", "h", flow("Intake", null, "intake-out")),
            module("billing", "h", flow("Invoice", "invoice-in"), flow("Load Prices", "prices-in"), flow("Ask", "ask-in")), agent);
    }

    @Test
    public void aStreamIsFoundByWhatIsDrawn()
    {
        given("Order to Cash", flowIcon("orders.Intake"), channel("Invoices"), system("VAADIN/dynamic/resource/0/a-b/Ledger%20Two.png"),
            text("Month end\nclosing"));
        given("Other", flowIcon("orders.Intake"));

        assertEquals(found("Order to Cash", FoundIn.of(Kind.STREAM, "Order to Cash")), find("to cash"));
        assertEquals(found("Order to Cash", FoundIn.of(Kind.CHANNEL, "Invoices")), find("VOICE"));
        assertEquals(found("Order to Cash", FoundIn.of(Kind.SYSTEM, "Ledger Two")), find("ledger"));
        assertEquals(found("Order to Cash", FoundIn.of(Kind.TEXT, "Month end closing")), find(" end  closing "));
        assertEquals(List.of("Order to Cash", "Other"), names(find("intake")));
        assertEquals(List.of(FoundIn.of(Kind.FLOW, "orders.Intake")), find("intake").getFirst().foundIn());
        assertEquals(List.of(FoundIn.of(Kind.FLOW, "orders.Intake")), find("orders.in").getFirst().foundIn());
        assertEquals(List.of(FoundIn.of(Kind.MODULE, "orders"), FoundIn.place(EndpointType.QUEUE, "orders.new")), find("ORDERS").getFirst().foundIn());
        assertTrue(find("no such name").isEmpty());
    }

    @Test
    public void aStreamIsFoundByTheConfigurationOfItsFlows()
    {
        given("Sales", flowIcon("orders.Intake"));
        given("Prices", flowIcon("billing.Load Prices"));
        given("Nothing", text("no flows"));

        assertEquals(found("Sales", FoundIn.place(EndpointType.QUEUE, "orders.new")), find("orders.new"));
        assertEquals(found("Prices", FoundIn.place(EndpointType.FILE_LOCATION, "/data/in/prices")), find("/data/in"));
        FoundIn files = FoundIn.of(Kind.FILE, "prices_\\d{8}\\.csv");
        assertEquals(found("Prices", files), find("prices_"));
        assertEquals(found("Prices", files), find("PRICES_20261230.csv"));
        assertTrue(find("prices_2026.csv").isEmpty(), "a name that the flow does not take");
        assertTrue(find("prices_" + "2".repeat(300) + ".csv").isEmpty(), "longer than a name can be");
        assertTrue(find("tcp://b").isEmpty(), "a server");
        assertTrue(find("a-secret").isEmpty(), "a password");
    }

    /** By name alone, "Load Orders" would be before "Orders", and "archive.orders" before "orders". */
    @Test
    public void whatIsOfOneTypeIsTogetherWithTheNameMostLikeTheTextFirst()
    {
        configured.put("archive", store.configuration("archive", jms("tcp://b:1", "dynamicQueues/archive.orders")));
        configured.put("late", store.configuration("late", jms("tcp://b:1", "dynamicQueues/orders.late")));
        configured.put("queue", store.configuration("queue", jms("tcp://b:1", "dynamicQueues/Orders")));
        configured.put("topic", store.configuration("topic", jms("tcp://b:1", "dynamicTopics/all.orders")));
        given(module("orders-desk", "h", flow("Load Orders", null, "archive", "late"), flow("Orders", null, "queue"),
            flow("Orders Late", null, "topic")));
        given("My orders", flowIcon("orders-desk.Load Orders"), flowIcon("orders-desk.Orders"), flowIcon("orders-desk.Orders Late"),
            text("Late orders"), text("Orders of today"));

        assertEquals(found("My orders", FoundIn.of(Kind.STREAM, "My orders"), FoundIn.of(Kind.MODULE, "orders-desk"),
            FoundIn.of(Kind.FLOW, "orders-desk.Orders"), FoundIn.of(Kind.FLOW, "orders-desk.Orders Late"), FoundIn.of(Kind.FLOW, "orders-desk.Load Orders"),
            FoundIn.place(EndpointType.QUEUE, "Orders"), FoundIn.place(EndpointType.QUEUE, "orders.late"), FoundIn.place(EndpointType.QUEUE, "archive.orders"),
            FoundIn.place(EndpointType.TOPIC, "all.orders"),
            FoundIn.of(Kind.TEXT, "Orders of today"), FoundIn.of(Kind.TEXT, "Late orders")), find("orders"));
        assertEquals(List.of(FoundIn.of(Kind.FLOW, "orders-desk.Orders Late")), find("desk.orders l").getFirst().foundIn(),
            "from the name of the module into that of the flow");
    }

    /** The name of a flow counts without its module, also when the module does not have the text in it. */
    @Test
    public void aFlowOfTheNameSearchedIsBeforeOneWithALongerName()
    {
        given(module("desk", "h", flow("Also Intake", null), flow("Intake", null), flow("Intake Late", null)));
        given("Sales", flowIcon("desk.Also Intake"), flowIcon("desk.Intake"), flowIcon("desk.Intake Late"));

        assertEquals(found("Sales", FoundIn.of(Kind.FLOW, "desk.Intake"), FoundIn.of(Kind.FLOW, "desk.Intake Late"),
            FoundIn.of(Kind.FLOW, "desk.Also Intake")), find("intake"));
    }

    @Test
    public void aPatternThatTakesTheFileIsBeforeALongerName()
    {
        Map<String, Object> written = new HashMap<>();
        written.put("filename", "/data/out/old_prices_20261230.csv");
        written.put("tempFilename", null);
        configured.put("prices-out", store.configuration("prices-out", written));
        given(module("billing", "h", flow("Load Prices", "prices-in", "prices-out")));
        given("Prices", flowIcon("billing.Load Prices"));

        assertEquals(found("Prices", FoundIn.of(Kind.FILE, "prices_\\d{8}\\.csv"), FoundIn.of(Kind.FILE, "old_prices_20261230.csv")),
            find("prices_20261230.csv"));
    }

    /** Whatever is typed is a name that such a pattern takes. */
    @Test
    public void aFlowThatTakesEveryFileIsNotFoundByEachName()
    {
        Map<String, Object> everything = files("sourceDirectory", "files", 22, "esb", "/inbox");
        everything.put("filenamePattern", ".*");
        configured.put("prices-in", store.configuration("prices-in", everything));
        given("Prices", flowIcon("billing.Load Prices"));

        assertTrue(find("anything.csv").isEmpty());
        assertEquals(List.of("Prices"), names(find("inbox")));
    }

    @Test
    public void aFlowInSeveralStreamsFindsAllOfThem()
    {
        given("second", flowIcon("billing.Invoice"), flowIcon("orders.Intake"));
        given("First", flowIcon("billing.Invoice"), flowIcon("billing.Invoice"));
        given("Third", flowIcon("orders.Intake"));

        assertEquals(List.of("First", "second"), names(find("Invoice")));
        assertEquals(List.of(FoundIn.of(Kind.FLOW, "billing.Invoice")), find("Invoice").getFirst().foundIn());
        assertEquals(List.of("First", "second", "Third"), names(find("orders.new")));
    }

    /** The queue is on the drawing and in the configuration: it is one place. The drawing alone does not say what kind. */
    @Test
    public void aDrawnPlaceIsTheOneThatAFlowOfTheStreamUses()
    {
        given("Connected", flowIcon("orders.Intake"), channel("orders.new"));
        given("Drawn only", channel("orders.new"));
        given("With a colon", flowIcon("billing.Ask"), channel("Prices__Live"));

        assertEquals(found("With a colon", FoundIn.place(EndpointType.TOPIC, "Prices::Live")), find("live"));
        assertEquals(List.of(new FoundStream("Connected", "About Connected", List.of(FoundIn.place(EndpointType.QUEUE, "orders.new"))),
            new FoundStream("Drawn only", "About Drawn only", List.of(FoundIn.of(Kind.CHANNEL, "orders.new")))), find("orders.new"));
    }

    @Test
    public void whatIsOnlyInTheJsonFindsNothing()
    {
        given("Sales", flowIcon("orders.Intake"), channel("orders.new"), system("frontend/images/computer.png"));

        List.of("draw2d", "image", "NOT_APPLICABLE", "MESSAGE_CHANNEL", "computer", "png", "frontend", "rgba", "width", "95").forEach(text ->
            assertTrue(find(text).isEmpty(), text));
    }

    @Test
    public void aUserFindsTheStreamsOfTheModulesTheyMaySee()
    {
        given("Sales", flowIcon("orders.Intake"), flowIcon("billing.Invoice"), channel("drawn"));
        given("Prices", flowIcon("billing.Load Prices"), channel("drawn"));
        given("Jobs", flowIcon("agent.Nightly Job"), channel("drawn"));
        given("Gone", flowIcon("old.Flow"), channel("drawn"));
        given("No flows", channel("drawn"));

        assertEquals(List.of("Gone", "Jobs", "No flows", "Prices", "Sales"), names(find("drawn")));
        assertEquals(List.of("Sales"), names(find("drawn", modules("orders"))));
        assertEquals(List.of("Prices", "Sales"), names(find("drawn", modules("billing"))));
        assertEquals(List.of("Jobs"), names(find("drawn", modules("agent"))));
        assertTrue(find("drawn", modules("old")).isEmpty(), "a module the dashboard does not know any more");
        assertTrue(find("drawn", modules()).isEmpty());

        // the same without a text, and only those are counted
        assertEquals(List.of("Prices", "Sales"), names(find("", modules("billing"))));
        FoundStreams page = service.find(null, modules("billing"), 1, 50);
        assertEquals(List.of("Sales"), names(page.streams()));
        assertEquals(2, page.total());
        assertEquals(new FoundStreams(List.of(), 1), service.find("drawn", modules("orders"), 0, 0));
    }

    /** A user who may see orders is not shown the streams of my-orders or orders-eu, nor of a flow whose name begins the same. */
    @Test
    public void modulesAreComparedByTheirWholeName()
    {
        given(module("orders", "h", flow("Load", null)), module("my-orders", "h", flow("Load", null)), module("orders-eu", "h", flow("Load", null)),
            module("orders.uk", "h", flow("Load", null)));
        given("Mine", flowIcon("my-orders.Load"));
        given("EU", flowIcon("orders-eu.Load"));
        given("Island", flowIcon("orders.uk.Load"));
        given("Longer", flowIcon("orders.Load All"));

        assertTrue(find("", modules("orders")).isEmpty());
        assertEquals(List.of("Island"), names(find("", modules("orders.uk"))));
        assertEquals(List.of(FoundIn.of(Kind.MODULE, "orders.uk")), find("uk").getFirst().foundIn());
    }

    @Test
    public void theConfigurationOfAModuleTheUserMayNotSeeIsNotSearched()
    {
        given("Sales", flowIcon("orders.Intake"), flowIcon("billing.Load Prices"));
        given("Drawn", flowIcon("orders.Intake"), flowIcon("billing.Invoice"), channel("/data/in/prices"));

        assertEquals(List.of("Drawn", "Sales"), names(find("/data/in")));
        // drawn, so shown to who sees the stream, but not as what: only the configuration says that it is a directory
        assertEquals(List.of(new FoundStream("Drawn", "About Drawn", List.of(FoundIn.of(Kind.CHANNEL, "/data/in/prices")))), find("/data/in", modules("orders")));
        assertTrue(find("prices_20261230.csv", modules("orders")).isEmpty());
        // the name of its module and flow are on the drawing
        assertEquals(List.of("Sales"), names(find("Load Prices", modules("orders"))));

        // a business stream administrator is listed every stream, and still sees only the modules of their roles
        StreamAccess administrator = new StreamAccess(true, "orders"::equals);
        given("Prices", flowIcon("billing.Load Prices"));
        service.refresh();
        assertEquals(List.of("Prices", "Sales"), names(find("Load Prices", administrator)));
        assertEquals(List.of("Drawn"), names(find("/data/in", administrator)));
    }

    @Test
    public void aTextOfOneCharacterIsNotSearched()
    {
        given("Sales", flowIcon("orders.Intake"), channel("UK east"));
        given("FX", flowIcon("billing.Load Prices"), text("\u6CE8\u6587"));

        // the last is one character, though Java counts two
        for(String text : new String[]{"U", " k ", "\uD842\uDFB7"}) {
            assertFalse(BusinessStreamSearchService.isSearched(text), text);
            assertEquals(List.of(new FoundStream("Sales", "About Sales", List.of())), find(text, modules("orders")), text);
        }
        for(String text : List.of("UK", " uk ", "k e", "uk ea")) {
            assertTrue(BusinessStreamSearchService.isSearched(text), text);
            assertEquals(found("Sales", FoundIn.of(Kind.CHANNEL, "UK east")), find(text), text);
        }
        assertEquals(found("FX", FoundIn.of(Kind.STREAM, "FX")), find("fx"));
        assertEquals(found("FX", FoundIn.of(Kind.TEXT, "\u6CE8\u6587")), find("\u6CE8\u6587"), "a Japanese word");
        assertTrue(find("ux", modules("orders")).isEmpty());
    }

    /** What another dashboard has just saved is in the store, and not in the memory of this one. */
    @Test
    public void withoutATextAUserWhoSeesEveryStreamIsListedWhatIsInTheStore()
    {
        BusinessStreamMetaData first = TestStreams.stream(store, "First");
        Mockito.when(stored.find(null, 10, 5)).thenReturn(new BusinessStreamMetadataSearchResults(List.of(first), 11, 0));

        for(String text : new String[]{null, "", "  ", "o"}) {
            assertEquals(new FoundStreams(List.of(new FoundStream("First", "About First", List.of())), 11), service.find(text, ALL, 10, 5));
        }
        Mockito.verify(stored, Mockito.never()).findAll(Mockito.anyInt(), Mockito.anyInt());
    }

    @Test
    public void aSearchReadsNothingOnceTheStreamsAreRead()
    {
        given("Sales", flowIcon("orders.Intake"));
        service.refresh();
        find("orders");
        Mockito.clearInvocations(stored, modules, configurations);

        assertEquals(1, find("orders").size());
        assertEquals(1, find("orders", modules("orders")).size());
        Mockito.verifyNoInteractions(stored, modules, configurations);
    }

    @Test
    public void aStreamIsFoundAsItWasLastSavedAndNotOnceItIsDeleted()
    {
        given("Sales", channel("before"));
        given("Kept", channel("before"));
        assertEquals(List.of("Kept", "Sales"), names(find("before")));

        service.saved(TestStreams.stream(store, "Sales", channel("after")));
        service.saved(TestStreams.stream(store, "New", channel("after")));
        assertEquals(List.of("Kept"), names(find("before")));
        assertEquals(List.of("New", "Sales"), names(find("after")));

        service.deleted("New");
        service.deleted("Not there");
        assertEquals(List.of("Sales"), names(find("after")));
    }

    /** The reading takes a while. What it read before the change must not replace the change. */
    @Test
    public void whatIsSavedWhileTheStreamsAreReadIsNotLost()
    {
        given("Changed", channel("before"));
        given("Deleted", channel("before"));
        find("before");
        Mockito.doAnswer(call -> {
            List<BusinessStreamMetaData> read = List.copyOf(streams.values());
            service.saved(TestStreams.stream(store, "Changed", channel("after")));
            service.saved(TestStreams.stream(store, "New", channel("after")));
            service.deleted("Deleted");
            return read;
        }).when(stored).findAll(0, BusinessStreamSearchService.STREAMS_AT_A_TIME);

        service.refresh();

        assertTrue(find("before").isEmpty());
        assertEquals(List.of("Changed", "New"), names(find("after")));
    }

    /**
     * Solr moves a stream that is saved to the end. When that happens between two parts, the first of the second part is in the
     * first one by then, and in neither that was read.
     */
    @Test
    public void aStreamThatMovesWhileTheStreamsAreReadIsStillFound()
    {
        IntStream.range(0, BusinessStreamSearchService.STREAMS_AT_A_TIME + 5).forEach(i -> given("Stream " + i, channel("drawn")));
        find("drawn");
        given("Deleted by another dashboard", channel("drawn"));
        service.refresh();
        streams.remove("Deleted by another dashboard");
        List<BusinessStreamMetaData> firstPart = streams.values().stream().limit(BusinessStreamSearchService.STREAMS_AT_A_TIME).toList();
        Mockito.doAnswer(call -> {
            streams.put("Stream 3", streams.remove("Stream 3"));
            Mockito.doAnswer(again -> streams.values().stream().limit(BusinessStreamSearchService.STREAMS_AT_A_TIME).toList())
                .when(stored).findAll(0, BusinessStreamSearchService.STREAMS_AT_A_TIME);
            return firstPart;
        }).when(stored).findAll(0, BusinessStreamSearchService.STREAMS_AT_A_TIME);

        service.refresh();

        assertEquals(streams.keySet(), Set.copyOf(names(find("drawn"))));
    }

    @Test
    public void theStreamsAreReadInParts()
    {
        int count = 2 * BusinessStreamSearchService.STREAMS_AT_A_TIME;
        IntStream.range(0, count).forEach(i -> given("Stream " + i, channel("drawn")));

        assertEquals(count, find("drawn").size());
        Mockito.verify(stored, Mockito.times(3)).findAll(Mockito.anyInt(), Mockito.eq(BusinessStreamSearchService.STREAMS_AT_A_TIME));
    }

    @Test
    public void theSearchGoesOnWhenTheStreamsCannotBeReadAgain()
    {
        given("Sales", channel("drawn"));
        Mockito.doThrow(new IllegalStateException("no datastore")).when(stored).findAll(Mockito.anyInt(), Mockito.anyInt());
        assertThrows(IllegalStateException.class, () -> find("drawn"));

        Mockito.doReturn(List.copyOf(streams.values())).when(stored).findAll(Mockito.anyInt(), Mockito.anyInt());
        assertEquals(List.of("Sales"), names(find("drawn")));

        Mockito.doThrow(new IllegalStateException("no datastore")).when(stored).findAll(Mockito.anyInt(), Mockito.anyInt());
        assertThrows(IllegalStateException.class, service::refresh);
        assertEquals(List.of("Sales"), names(find("drawn")));
        service.saved(TestStreams.stream(store, "Later", channel("drawn")));
        assertEquals(List.of("Later", "Sales"), names(find("drawn")));
    }

    private void given(ModuleMetaData... metaData)
    {
        Mockito.doReturn(List.of(metaData)).when(modules).findAll();
    }

    private void given(String name, String... figures)
    {
        streams.put(name, TestStreams.stream(store, name, figures));
    }

    private List<FoundStream> find(String text)
    {
        return find(text, ALL);
    }

    private List<FoundStream> find(String text, StreamAccess access)
    {
        FoundStreams found = service.find(text, access, 0, 1000);
        assertEquals(found.streams().size(), found.total());
        return found.streams();
    }

    private static StreamAccess modules(String... modules)
    {
        return new StreamAccess(false, List.of(modules)::contains);
    }

    private static List<FoundStream> found(String name, FoundIn... foundIn)
    {
        return new ArrayList<>(List.of(new FoundStream(name, "About " + name, List.of(foundIn))));
    }

    private static List<String> names(List<FoundStream> streams)
    {
        return streams.stream().map(FoundStream::name).toList();
    }
}
