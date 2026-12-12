package org.ikasan.dashboard.ui.visualisation.adapter.service;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem.Code;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem.Place;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas.ComponentProperties;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import org.ikasan.dashboard.ui.visualisation.model.flow.Module;
import org.ikasan.spec.metadata.model.DecoratorMetaData;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.model.Transition;
import org.ikasan.spec.module.ModuleType;
import org.ikasan.topology.metadata.JsonFlowMetaDataProvider;
import org.ikasan.topology.metadata.JsonModuleMetaDataProvider;
import org.ikasan.topology.metadata.model.DecoratorMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowElementMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowMetaDataImpl;
import org.ikasan.topology.metadata.model.ModuleMetaDataImpl;
import org.ikasan.topology.metadata.model.TransitionImpl;
import org.junit.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * A module design to ModuleMetaData: what a complete design becomes, that the three readers of module metadata take
 * it, and each rule that stops a design becoming a module.
 */
public class ModuleDesignToModuleMetaDataAdapterTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final ModuleDesignToModuleMetaDataAdapter adapter = new ModuleDesignToModuleMetaDataAdapter();

    // ------------------------------------------------------------------------------------------------- a complete design

    private static ModuleDesignModel twoFlowModule() throws Exception
    {
        try (InputStream in = ModuleDesignToModuleMetaDataAdapterTest.class.getResourceAsStream("/data/moduleDesigner/two-flow-module.json"))
        {
            return ModuleDesignEnvelope.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static List<String> names(List<FlowElementMetaData> elements)
    {
        return elements.stream().map(FlowElementMetaData::getComponentName).toList();
    }

    private static List<String> transitions(List<Transition> transitions)
    {
        return transitions.stream().map(t -> t.getFrom() + " -" + t.getName() + "-> " + t.getTo()).toList();
    }

    private static void assertTwoFlowModule(ModuleMetaData module)
    {
        assertEquals("orders-module", module.getName());
        assertEquals("Takes orders in", module.getDescription());
        assertEquals("1.0.0", module.getVersion());
        assertEquals(ModuleType.INTEGRATION_MODULE, module.getType());
        assertEquals(2, module.getFlows().size());

        FlowMetaData intake = module.getFlows().get(0);
        assertEquals("Order Intake", intake.getName());
        assertEquals("orderIntake", intake.getConfigurationId());
        assertEquals("AUTOMATIC", intake.getFlowStartupType());
        assertEquals("Orders In", intake.getConsumer().getComponentName());
        assertEquals(List.of("Orders In", "To Order", "By Region", "Europe Out", "Asia Out"), names(intake.getFlowElements()));
        assertEquals(List.of("Orders In -default-> To Order", "To Order -default-> By Region",
            "By Region -europe-> Europe Out", "By Region -asia-> Asia Out"), transitions(intake.getTransitions()));
        Map<String, FlowElementMetaData> byName = intake.getFlowElements().stream()
            .collect(Collectors.toMap(FlowElementMetaData::getComponentName, Function.identity()));
        assertEquals("org.ikasan.spec.component.endpoint.Consumer", byName.get("Orders In").getComponentType());
        assertEquals("com.acme.OrdersConsumer", byName.get("Orders In").getImplementingClass());
        assertEquals("ordersIn", byName.get("Orders In").getConfigurationId());
        assertTrue(byName.get("Orders In").isConfigurable());
        assertFalse(byName.get("To Order").isConfigurable());
        assertEquals("org.ikasan.spec.component.routing.SingleRecipientRouter", byName.get("By Region").getComponentType());
        assertEquals("org.ikasan.spec.component.endpoint.Producer", byName.get("Asia Out").getComponentType());

        FlowMetaData returns = module.getFlows().get(1);
        assertEquals("Order Returns", returns.getName());
        assertEquals("MANUAL", returns.getFlowStartupType());
        assertEquals("started by hand", returns.getFlowStartupComment());
        assertEquals(List.of("Returns In", "Returns Out"), names(returns.getFlowElements()));
        assertEquals(List.of("Returns In -default-> Returns Out"), transitions(returns.getTransitions()));
    }

    @Test
    public void a_complete_design_becomes_its_module_with_every_flow_depth_first_from_the_consumer() throws Exception
    {
        ModuleDesignConversion conversion = adapter.convert(twoFlowModule());

        assertTrue(conversion.problems().toString(), conversion.isComplete());
        assertTwoFlowModule(conversion.moduleMetaData());
    }

    @Test
    public void the_module_reads_back_as_a_running_module_describes_itself() throws Exception
    {
        String json = ModuleMetaDataJson.toJson(adapter.convert(twoFlowModule()).moduleMetaData());

        assertTwoFlowModule(new JsonModuleMetaDataProvider(new JsonFlowMetaDataProvider()).deserialiseModule(json));
    }

    @Test
    public void the_module_reads_back_as_the_module_metadata_rest_endpoint_reads_it() throws Exception
    {
        String json = ModuleMetaDataJson.toJson(adapter.convert(twoFlowModule()).moduleMetaData());

        // set up as MetaDataController (rest-dashboard) sets up its mapper
        ObjectMapper mapper = new ObjectMapper();
        mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        SimpleModule m = new SimpleModule();
        m.addAbstractTypeMapping(FlowMetaData.class, FlowMetaDataImpl.class);
        m.addAbstractTypeMapping(FlowElementMetaData.class, FlowElementMetaDataImpl.class);
        m.addAbstractTypeMapping(Transition.class, TransitionImpl.class);
        m.addAbstractTypeMapping(DecoratorMetaData.class, DecoratorMetaDataImpl.class);
        mapper.registerModule(m);

        assertTwoFlowModule(mapper.readValue(json, ModuleMetaDataImpl.class));
    }

    @Test
    public void the_module_can_be_drawn_as_the_module_view_draws_a_deployed_module() throws Exception
    {
        Module module = new ModuleDraw2DAdapter().adapt(adapter.convert(twoFlowModule()).moduleMetaData(), List.of());

        assertNotNull(module);
        assertEquals("orders-module", module.getName());
        assertEquals(2, module.getFlows().size());
    }

    @Test
    public void the_envelope_holds_the_module_when_complete_and_how_many_problems_otherwise() throws Exception
    {
        ModuleDesignModel design = twoFlowModule();
        String complete = ModuleDesignEnvelope.toJson(design, adapter.convert(design));
        assertEquals("orders-module", JSON.readTree(complete).get("moduleMetaData").get("name").asString());
        assertEquals(0, JSON.readTree(complete).get("problems").asInt());

        design.setModuleName(" ");
        String incomplete = ModuleDesignEnvelope.toJson(design, adapter.convert(design));
        assertTrue(JSON.readTree(incomplete).get("moduleMetaData").isNull());
        assertEquals(1, JSON.readTree(incomplete).get("problems").asInt());
        assertEquals(design, ModuleDesignEnvelope.fromJson(incomplete));
    }

    // ------------------------------------------------------------------------------------------------- the rules

    /** A flow's drawing, built as the canvas saves it. */
    private static final class Canvas
    {
        private final ArrayNode figures = JsonNodeFactory.instance.arrayNode();
        private int connections;

        String add(ModuleComponentType type, String name)
        {
            return add(type, name, "com.acme." + (name == null ? "Nameless" : name.replace(" ", "")));
        }

        String add(ModuleComponentType type, String name, String implementingClass)
        {
            ObjectNode figure = (ObjectNode) JSON.readTree(ModuleDesignCanvas.newComponentFigure(type,
                new ComponentProperties(name, implementingClass, null, null, null)));
            figures.add(figure);
            return figure.get("id").asString();
        }

        /** Put a component at x, y. */
        void place(String id, int x, int y)
        {
            figures.forEach(f -> {
                if (id.equals(f.path("id").asString(null)))
                {
                    ((ObjectNode) f).put("x", x).put("y", y);
                }
            });
        }

        String connect(String from, String to)
        {
            return connect(from, to, null);
        }

        String connect(String from, String to, String route)
        {
            ObjectNode connection = figures.addObject();
            String id = "connection-" + (++connections);
            connection.put("type", "draw2d.Connection");
            connection.put("id", id);
            connection.putObject("source").put("node", from).put("port", "output0");
            connection.putObject("target").put("node", to).put("port", "input0");
            if (route != null)
            {
                connection.set("userData", ModuleDesignCanvas.transitionUserData(route));
            }
            return id;
        }

        /** A canvas with a consumer sending to a producer: the smallest complete flow. */
        static Canvas minimal()
        {
            Canvas canvas = new Canvas();
            canvas.connect(canvas.add(ModuleComponentType.CONSUMER, "In"), canvas.add(ModuleComponentType.PRODUCER, "Out"));
            return canvas;
        }
    }

    private static ModuleDesignModel design(Canvas... canvases)
    {
        ModuleDesignModel design = new ModuleDesignModel();
        design.setModuleName("orders-module");
        for (int i = 0; i < canvases.length; i++)
        {
            ModuleDesignFlow flow = ModuleDesignFlow.create("Flow " + (i + 1));
            flow.setCanvasJson(JSON.writeValueAsString(canvases[i].figures));
            design.addFlow(flow);
        }
        return design;
    }

    private List<ModuleDesignProblem> problems(ModuleDesignModel design)
    {
        ModuleDesignConversion conversion = adapter.convert(design);
        assertNull("no module while there are problems", conversion.moduleMetaData());
        assertFalse(conversion.problems().isEmpty());
        return conversion.problems();
    }

    private List<ModuleDesignProblem> problems(Canvas canvas)
    {
        return problems(design(canvas));
    }

    private static List<String> codes(List<ModuleDesignProblem> problems)
    {
        return problems.stream().map(p -> p.code() + (p.name() == null ? "" : " " + p.name())).toList();
    }

    @Test
    public void the_smallest_complete_flow_is_a_consumer_sending_to_a_producer()
    {
        ModuleDesignConversion conversion = adapter.convert(design(Canvas.minimal()));

        assertTrue(conversion.problems().toString(), conversion.isComplete());
        assertEquals(List.of("In -default-> Out"), transitions(conversion.moduleMetaData().getFlows().get(0).getTransitions()));
    }

    /**
     * A router's routes are in the order the user sees their components, top to bottom: the canvas's own order of
     * connections changes whenever one is selected, so it must not decide the module.
     */
    @Test
    public void a_routers_routes_follow_where_their_components_are_drawn_not_the_canvas_order()
    {
        Canvas canvas = new Canvas();
        String in = canvas.add(ModuleComponentType.CONSUMER, "In");
        String router = canvas.add(ModuleComponentType.SINGLE_RECIPIENT_ROUTER, "By Region");
        String asia = canvas.add(ModuleComponentType.PRODUCER, "Asia");
        String europe = canvas.add(ModuleComponentType.PRODUCER, "Europe");
        canvas.place(in, 100, 200);
        canvas.place(router, 300, 200);
        canvas.place(europe, 500, 100);
        canvas.place(asia, 500, 300);
        canvas.connect(in, router);
        // as the canvas holds them after the Asia connection was selected last: Asia's first
        canvas.connect(router, asia, "asia");
        canvas.connect(router, europe, "europe");

        FlowMetaData flow = adapter.convert(design(canvas)).moduleMetaData().getFlows().get(0);

        assertEquals(List.of("In", "By Region", "Europe", "Asia"), names(flow.getFlowElements()));
        assertEquals(List.of("In -default-> By Region", "By Region -europe-> Europe", "By Region -asia-> Asia"),
            transitions(flow.getTransitions()));
    }

    @Test
    public void the_module_needs_a_name()
    {
        ModuleDesignModel design = design(Canvas.minimal());
        design.setModuleName("  ");

        List<ModuleDesignProblem> problems = problems(design);

        assertEquals(List.of("MODULE_NAME_EMPTY"), codes(problems));
        assertEquals(Place.MODULE, problems.get(0).place());
        assertNull(problems.get(0).flowId());
    }

    @Test
    public void the_module_needs_a_flow()
    {
        assertEquals(List.of("NO_FLOWS"), codes(problems(design())));
    }

    @Test
    public void a_flow_needs_a_name_no_other_flow_has()
    {
        ModuleDesignModel design = design(Canvas.minimal(), Canvas.minimal(), Canvas.minimal());
        design.getFlows().get(0).setFlowName(null);
        design.getFlows().get(2).setFlowName(" flow 2 ");

        List<ModuleDesignProblem> problems = problems(design);

        assertEquals(List.of("FLOW_NAME_EMPTY", "FLOW_NAME_TAKEN"), codes(problems));
        assertEquals(design.getFlows().get(0).getId(), problems.get(0).flowId());
        assertEquals(design.getFlows().get(2).getId(), problems.get(1).flowId());
        assertEquals(Place.FLOW, problems.get(1).place());
    }

    @Test
    public void a_flow_whose_drawing_cannot_be_read_says_so()
    {
        ModuleDesignModel design = design(Canvas.minimal());
        design.getFlows().get(0).setCanvasJson("{not json");

        assertEquals(List.of("CANVAS_UNREADABLE"), codes(problems(design)));
    }

    @Test
    public void a_flow_needs_a_consumer()
    {
        Canvas canvas = new Canvas();
        canvas.add(ModuleComponentType.PRODUCER, "Out");

        assertEquals(List.of("NO_CONSUMER"), codes(problems(canvas)));
        assertEquals(List.of("NO_CONSUMER"), codes(problems(new Canvas())));
    }

    @Test
    public void a_flow_has_one_consumer_only()
    {
        Canvas canvas = Canvas.minimal();
        String second = canvas.add(ModuleComponentType.CONSUMER, "Second In");
        canvas.connect(second, canvas.add(ModuleComponentType.PRODUCER, "Second Out"));

        List<ModuleDesignProblem> problems = problems(canvas);

        assertEquals(List.of("TOO_MANY_CONSUMERS"), codes(problems));
        assertEquals(List.of("2"), problems.get(0).arguments());
    }

    @Test
    public void a_component_needs_a_name_and_an_implementing_class()
    {
        Canvas canvas = new Canvas();
        String in = canvas.add(ModuleComponentType.CONSUMER, "In");
        String converter = canvas.add(ModuleComponentType.CONVERTER, " ", null);
        canvas.connect(in, converter);
        canvas.connect(converter, canvas.add(ModuleComponentType.PRODUCER, "Out"));

        List<ModuleDesignProblem> problems = problems(canvas);

        assertEquals(List.of("COMPONENT_NAME_EMPTY", "IMPLEMENTING_CLASS_EMPTY"), codes(problems));
        assertEquals(converter, problems.get(0).figureId());
        assertEquals(ModuleComponentType.CONVERTER, problems.get(0).componentType());
        assertEquals(Place.COMPONENT, problems.get(0).place());
    }

    @Test
    public void no_two_components_of_a_flow_share_a_name()
    {
        Canvas canvas = new Canvas();
        String in = canvas.add(ModuleComponentType.CONSUMER, "Orders");
        canvas.connect(in, canvas.add(ModuleComponentType.PRODUCER, " orders "));

        assertEquals(List.of("COMPONENT_NAME_TAKEN  orders "), codes(problems(canvas)));
    }

    @Test
    public void a_consumer_sends_to_exactly_one_component()
    {
        Canvas alone = new Canvas();
        alone.add(ModuleComponentType.CONSUMER, "In");
        assertEquals(List.of("NO_OUTGOING In"), codes(problems(alone)));

        Canvas twice = new Canvas();
        String in = twice.add(ModuleComponentType.CONSUMER, "In");
        twice.connect(in, twice.add(ModuleComponentType.PRODUCER, "A"));
        twice.connect(in, twice.add(ModuleComponentType.PRODUCER, "B"));
        List<ModuleDesignProblem> problems = problems(twice);
        assertEquals(List.of("TOO_MANY_OUTGOING In"), codes(problems));
        assertEquals(List.of("2"), problems.get(0).arguments());
    }

    @Test
    public void a_consumer_receives_from_nothing()
    {
        Canvas canvas = Canvas.minimal();
        String converter = canvas.add(ModuleComponentType.CONVERTER, "Back");
        String consumer = ((ObjectNode) canvas.figures.get(0)).get("id").asString();
        canvas.connect(converter, consumer);

        assertTrue(codes(problems(canvas)).contains("CONSUMER_HAS_INCOMING In"));
    }

    @Test
    public void a_producer_sends_to_nothing()
    {
        Canvas canvas = Canvas.minimal();
        String producer = ((ObjectNode) canvas.figures.get(1)).get("id").asString();
        canvas.connect(producer, canvas.add(ModuleComponentType.PRODUCER, "After"));

        assertEquals(List.of("PRODUCER_HAS_OUTGOING Out"), codes(problems(canvas)));
    }

    @Test
    public void converters_translators_brokers_filters_and_splitters_send_to_exactly_one_component()
    {
        for (ModuleComponentType type : List.of(ModuleComponentType.CONVERTER, ModuleComponentType.TRANSLATOR,
            ModuleComponentType.BROKER, ModuleComponentType.FILTER, ModuleComponentType.SPLITTER))
        {
            Canvas none = new Canvas();
            none.connect(none.add(ModuleComponentType.CONSUMER, "In"), none.add(type, "Middle"));
            assertEquals(type.name(), List.of("NO_OUTGOING Middle"), codes(problems(none)));

            Canvas two = new Canvas();
            String middle = two.add(type, "Middle");
            two.connect(two.add(ModuleComponentType.CONSUMER, "In"), middle);
            two.connect(middle, two.add(ModuleComponentType.PRODUCER, "A"));
            two.connect(middle, two.add(ModuleComponentType.PRODUCER, "B"));
            assertEquals(type.name(), List.of("TOO_MANY_OUTGOING Middle"), codes(problems(two)));
        }
    }

    @Test
    public void a_router_has_at_least_one_route_each_with_a_name_of_its_own()
    {
        for (ModuleComponentType type : List.of(ModuleComponentType.SINGLE_RECIPIENT_ROUTER,
            ModuleComponentType.MULTI_RECIPIENT_ROUTER))
        {
            Canvas none = new Canvas();
            none.connect(none.add(ModuleComponentType.CONSUMER, "In"), none.add(type, "Router"));
            assertEquals(type.name(), List.of("ROUTER_HAS_NO_ROUTE Router"), codes(problems(none)));

            Canvas routes = new Canvas();
            String router = routes.add(type, "Router");
            routes.connect(routes.add(ModuleComponentType.CONSUMER, "In"), router);
            routes.connect(router, routes.add(ModuleComponentType.PRODUCER, "A"), "europe");
            String unnamed = routes.connect(router, routes.add(ModuleComponentType.PRODUCER, "B"));
            routes.connect(router, routes.add(ModuleComponentType.PRODUCER, "C"), " europe ");
            List<ModuleDesignProblem> problems = problems(routes);
            assertEquals(type.name(), List.of("ROUTE_NAME_EMPTY Router → B", "ROUTE_NAME_TAKEN Router → C"), codes(problems));
            assertEquals(unnamed, problems.get(0).figureId());
            assertEquals(Place.ROUTE, problems.get(0).place());
        }
    }

    @Test
    public void a_component_receives_from_one_component_at_most()
    {
        Canvas canvas = new Canvas();
        String router = canvas.add(ModuleComponentType.MULTI_RECIPIENT_ROUTER, "Copies");
        String a = canvas.add(ModuleComponentType.CONVERTER, "A");
        String b = canvas.add(ModuleComponentType.CONVERTER, "B");
        String out = canvas.add(ModuleComponentType.PRODUCER, "Out");
        canvas.connect(canvas.add(ModuleComponentType.CONSUMER, "In"), router);
        canvas.connect(router, a, "a");
        canvas.connect(router, b, "b");
        canvas.connect(a, out);
        canvas.connect(b, out);

        List<ModuleDesignProblem> problems = problems(canvas);

        assertEquals(List.of("TOO_MANY_INCOMING Out"), codes(problems));
        assertEquals(List.of("2"), problems.get(0).arguments());
    }

    @Test
    public void every_component_is_reached_from_the_consumer()
    {
        Canvas canvas = Canvas.minimal();
        String island = canvas.add(ModuleComponentType.CONVERTER, "Island");
        canvas.connect(island, canvas.add(ModuleComponentType.PRODUCER, "Island Out"));

        assertEquals(List.of("UNREACHABLE Island", "UNREACHABLE Island Out"), codes(problems(canvas)));
    }

    @Test
    public void no_component_is_in_a_loop()
    {
        Canvas canvas = new Canvas();
        String router = canvas.add(ModuleComponentType.SINGLE_RECIPIENT_ROUTER, "Router");
        String converter = canvas.add(ModuleComponentType.CONVERTER, "Again");
        canvas.connect(canvas.add(ModuleComponentType.CONSUMER, "In"), router);
        canvas.connect(router, canvas.add(ModuleComponentType.PRODUCER, "Out"), "out");
        canvas.connect(router, converter, "again");
        canvas.connect(converter, router);

        List<String> codes = codes(problems(canvas));

        assertTrue(codes.toString(), codes.contains("IN_A_LOOP Router"));
        assertTrue(codes.toString(), codes.contains("TOO_MANY_INCOMING Router"));
    }

    @Test
    public void what_is_not_a_component_is_left_out()
    {
        Canvas canvas = Canvas.minimal();
        canvas.figures.addObject().put("type", "draw2d.shape.basic.Rectangle").put("id", "a-box");
        canvas.figures.addObject().put("type", "draw2d.shape.basic.Label").put("id", "a-note");

        ModuleDesignConversion conversion = adapter.convert(design(canvas));

        assertTrue(conversion.problems().toString(), conversion.isComplete());
        assertEquals(List.of("In", "Out"), names(conversion.moduleMetaData().getFlows().get(0).getFlowElements()));
    }

    @Test
    public void problems_come_in_the_order_the_design_shows_them_each_naming_its_flow()
    {
        Canvas first = new Canvas();
        first.add(ModuleComponentType.PRODUCER, "Out");
        ModuleDesignModel design = design(first, Canvas.minimal(), new Canvas());
        design.setModuleName(null);

        List<ModuleDesignProblem> problems = problems(design);

        assertEquals(List.of("MODULE_NAME_EMPTY", "NO_CONSUMER", "NO_CONSUMER"), codes(problems));
        List<String> flows = new ArrayList<>();
        problems.forEach(p -> flows.add(p.flowName()));
        assertEquals(java.util.Arrays.asList(null, "Flow 1", "Flow 3"), flows);
    }
}
