package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.adapter.service.FlowMetaDataToFlowCanvasAdapter.LeftOut;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleMetaDataToModuleDesignAdapter.ModuleDesignImport;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.model.Transition;
import org.ikasan.spec.module.ModuleType;
import org.ikasan.topology.metadata.model.DecoratorMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowElementMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowMetaDataImpl;
import org.ikasan.topology.metadata.model.ModuleMetaDataImpl;
import org.ikasan.topology.metadata.model.TransitionImpl;
import org.junit.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** A deployed module to a module design: what is kept, what is left out and said, and where components are drawn. */
public class ModuleMetaDataToModuleDesignAdapterTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String CONSUMER = "org.ikasan.spec.component.endpoint.Consumer";
    private static final String CONVERTER = "org.ikasan.spec.component.transformation.Converter";
    private static final String ROUTER = "org.ikasan.spec.component.routing.SingleRecipientRouter";
    private static final String PRODUCER = "org.ikasan.spec.component.endpoint.Producer";

    private final ModuleMetaDataToModuleDesignAdapter adapter = new ModuleMetaDataToModuleDesignAdapter();

    private static FlowElementMetaDataImpl element(String name, String type)
    {
        FlowElementMetaDataImpl element = new FlowElementMetaDataImpl();
        element.setComponentName(name);
        element.setComponentType(type);
        element.setImplementingClass("com.acme." + name.replace(" ", ""));
        element.setDecorators(new ArrayList<>());
        return element;
    }

    private static Transition transition(String from, String to, String name)
    {
        TransitionImpl transition = new TransitionImpl();
        transition.setFrom(from);
        transition.setTo(to);
        transition.setName(name);
        return transition;
    }

    private static FlowMetaDataImpl flow(String name, List<FlowElementMetaData> elements, List<Transition> transitions)
    {
        FlowMetaDataImpl flow = new FlowMetaDataImpl();
        flow.setName(name);
        flow.setConsumer(elements.get(0));
        flow.setFlowElements(elements);
        flow.setTransitions(transitions);
        return flow;
    }

    private static ModuleMetaDataImpl module(FlowMetaData... flows)
    {
        ModuleMetaDataImpl module = new ModuleMetaDataImpl();
        module.setName("orders-module");
        module.setDescription("Takes orders in");
        module.setVersion("1.0.0");
        module.setType(ModuleType.INTEGRATION_MODULE);
        module.setFlows(List.of(flows));
        return module;
    }

    private static JsonNode canvas(ModuleDesignFlow flow)
    {
        return JSON.readTree(flow.getCanvasJson());
    }

    /** Component name to its figure, and connections as "from -route-> to" ("-" for no route name). */
    private static Map<String, JsonNode> components(JsonNode canvas)
    {
        Map<String, JsonNode> components = new HashMap<>();
        canvas.forEach(f -> {
            if (f.has("userData") && f.get("userData").has("componentName"))
            {
                components.put(f.get("userData").get("componentName").asString(), f);
            }
        });
        return components;
    }

    private static List<String> connections(JsonNode canvas)
    {
        Map<String, String> names = new HashMap<>();
        components(canvas).forEach((name, figure) -> names.put(figure.get("id").asString(), name));
        List<String> connections = new ArrayList<>();
        canvas.forEach(f -> {
            if ("draw2d.Connection".equals(f.path("type").asString()))
            {
                String route = f.path("userData").path("transitionName").asString("-");
                connections.add(names.get(f.get("source").get("node").asString()) + " -" + route + "-> "
                    + names.get(f.get("target").get("node").asString()));
            }
        });
        return connections;
    }

    @Test
    public void a_module_becomes_a_new_design_with_its_properties_and_every_flow_the_first_current()
    {
        FlowMetaDataImpl intake = flow("Order Intake", List.of(element("In", CONSUMER), element("Out", PRODUCER)),
            List.of(transition("In", "Out", "default")));
        intake.setConfigurationId("orderIntake");
        intake.setFlowStartupType("MANUAL");
        intake.setFlowStartupComment("started by hand");
        FlowMetaDataImpl returns = flow("Order Returns", List.of(element("Back", CONSUMER), element("Away", PRODUCER)),
            List.of(transition("Back", "Away", "default")));

        ModuleDesignImport imported = adapter.convert(module(intake, returns));
        ModuleDesignModel design = imported.design();

        assertEquals("orders-module", design.getModuleName());
        assertEquals("Takes orders in", design.getDescription());
        assertEquals("1.0.0", design.getVersion());
        assertEquals(List.of("Order Intake", "Order Returns"), design.getFlows().stream().map(ModuleDesignFlow::getFlowName).toList());
        assertEquals(design.getFlows().get(0).getId(), design.getCurrentFlowId());
        ModuleDesignFlow first = design.getFlows().get(0);
        assertEquals("orderIntake", first.getConfigurationId());
        assertEquals("MANUAL", first.getFlowStartupType());
        assertEquals("started by hand", first.getFlowStartupComment());
        assertEquals(ModuleDesignFlow.DEFAULT_STARTUP_TYPE, design.getFlows().get(1).getFlowStartupType());
        assertTrue(imported.leftOut().isEmpty());
    }

    @Test
    public void elements_become_components_with_their_properties_and_a_router_keeps_its_route_names()
    {
        FlowElementMetaDataImpl in = element("In", CONSUMER);
        in.setDescription("Reads orders");
        in.setConfigurationId("ordersIn");
        in.setInvokerConfigurationId("ordersInInvoker");
        FlowMetaDataImpl flow = flow("Order Intake", List.of(in, element("To Order", CONVERTER), element("By Region", ROUTER),
                element("Europe", PRODUCER), element("Asia", PRODUCER)),
            List.of(transition("In", "To Order", "default"), transition("To Order", "By Region", "default"),
                transition("By Region", "Europe", "europe"), transition("By Region", "Asia", "asia")));

        JsonNode canvas = canvas(adapter.convert(module(flow)).design().getFlows().get(0));

        JsonNode consumer = components(canvas).get("In");
        assertTrue(consumer.get("id").asString().startsWith("MODULE_COMPONENT:CONSUMER:"));
        assertEquals(CONSUMER, consumer.get("userData").get("componentType").asString());
        assertEquals("com.acme.In", consumer.get("userData").get("implementingClass").asString());
        assertEquals("Reads orders", consumer.get("userData").get("description").asString());
        assertEquals("ordersIn", consumer.get("userData").get("configurationId").asString());
        assertEquals("ordersInInvoker", consumer.get("userData").get("invokerConfigurationId").asString());
        assertEquals("In", consumer.get("userData").get("caption").asString());
        assertEquals(List.of("In ---> To Order", "To Order ---> By Region",
            "By Region -europe-> Europe", "By Region -asia-> Asia"), connections(canvas));
    }

    @Test
    public void components_are_drawn_in_layers_by_their_distance_from_the_consumer()
    {
        FlowMetaDataImpl flow = flow("Order Intake", List.of(element("In", CONSUMER), element("By Region", ROUTER),
                element("Europe", PRODUCER), element("Asia", PRODUCER)),
            List.of(transition("In", "By Region", "default"), transition("By Region", "Europe", "europe"),
                transition("By Region", "Asia", "asia")));

        Map<String, JsonNode> components = components(canvas(adapter.convert(module(flow)).design().getFlows().get(0)));

        assertEquals(List.of(60, 80), place(components.get("In")));
        assertEquals(List.of(360, 80), place(components.get("By Region")));
        assertEquals(List.of(660, 80), place(components.get("Europe")));
        assertEquals(List.of(660, 280), place(components.get("Asia")));
    }

    private static List<Integer> place(JsonNode figure)
    {
        return List.of(figure.get("x").asInt(), figure.get("y").asInt());
    }

    @Test
    public void what_the_designer_cannot_show_is_left_out_and_said()
    {
        FlowElementMetaDataImpl wiretapped = element("Out", PRODUCER);
        DecoratorMetaDataImpl wiretap = new DecoratorMetaDataImpl();
        wiretap.setName("BEFORE Out");
        wiretap.setType("Wiretap");
        wiretapped.setDecorators(List.of(wiretap));
        FlowMetaDataImpl flow = flow("Order Intake", List.of(element("In", CONSUMER),
                element("Batches", "org.ikasan.spec.component.sequencing.Sequencer"), wiretapped),
            List.of(transition("In", "Batches", "default"), transition("Batches", "Out", "default")));

        ModuleDesignImport imported = adapter.convert(module(flow));

        assertEquals(List.of(
                new LeftOut("Order Intake", "Batches (org.ikasan.spec.component.sequencing.Sequencer)", LeftOut.Reason.COMPONENT_TYPE),
                new LeftOut("Order Intake", "Out", LeftOut.Reason.DECORATORS),
                new LeftOut("Order Intake", "In → Batches", LeftOut.Reason.TRANSITION),
                new LeftOut("Order Intake", "Batches → Out", LeftOut.Reason.TRANSITION)),
            imported.leftOut());
        JsonNode canvas = canvas(imported.design().getFlows().get(0));
        assertEquals(List.of("In", "Out"), components(canvas).keySet().stream().sorted().toList());
        assertTrue(connections(canvas).isEmpty());
        // the component the consumer no longer reaches is drawn in a layer after the others
        assertEquals(List.of(360, 80), place(components(canvas).get("Out")));
    }

    @Test
    public void a_consumer_named_only_as_the_flow_consumer_is_still_imported()
    {
        FlowMetaDataImpl flow = flow("Order Intake", List.of(element("In", CONSUMER), element("Out", PRODUCER)),
            List.of(transition("In", "Out", "default")));
        flow.setFlowElements(List.of(flow.getFlowElements().get(1)));

        JsonNode canvas = canvas(adapter.convert(module(flow)).design().getFlows().get(0));

        assertEquals(List.of("In ---> Out"), connections(canvas));
    }

    @Test
    public void a_module_without_flows_is_a_design_without_flows()
    {
        ModuleDesignModel design = adapter.convert(module()).design();

        assertTrue(design.getFlows().isEmpty());
        assertNull(design.getCurrentFlowId());
    }

    @Test
    public void a_module_the_designer_made_imports_back_to_the_same_module() throws Exception
    {
        ModuleDesignModel original;
        try (InputStream in = getClass().getResourceAsStream("/data/moduleDesigner/two-flow-module.json"))
        {
            original = ModuleDesignEnvelope.fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
        ModuleDesignToModuleMetaDataAdapter toMetaData = new ModuleDesignToModuleMetaDataAdapter();
        ModuleMetaData exported = toMetaData.convert(original).moduleMetaData();

        ModuleDesignImport imported = adapter.convert(exported);
        ModuleDesignConversion again = toMetaData.convert(imported.design());

        assertTrue(imported.leftOut().isEmpty());
        assertTrue(again.problems().toString(), again.isComplete());
        assertEquals(ModuleMetaDataJson.toNode(exported), ModuleMetaDataJson.toNode(again.moduleMetaData()));
    }
}
