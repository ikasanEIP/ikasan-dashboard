package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem.Code;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem.Place;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.Transition;
import org.ikasan.topology.metadata.model.FlowElementMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowMetaDataImpl;
import org.ikasan.topology.metadata.model.TransitionImpl;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One flow of a module design, as drawn, to the flow's metadata. Only components (figures whose id is
 * MODULE_COMPONENT:...) and the connections between them count: anything else on the canvas is ignored.
 * <p>
 * The rules (the plan's "Validation"): a component needs a name no other component of the flow has, and an
 * implementing class. A flow has exactly one consumer, which receives from nothing and sends to one component.
 * Converters, translators, brokers, filters and splitters send to exactly one component, by the transition
 * "default"; a producer sends to nothing; a router sends to at least one, each route named, no two routes of a router
 * with one name. A component receives from one component at most; every component is reached from the consumer, and
 * none is in a loop.
 * <p>
 * The flow's elements and transitions are listed depth first from the consumer, the consumer first, as the flows of
 * a running module are described (JsonFlowMetaDataProvider). Nothing here throws for a design that breaks a rule.
 */
public class FlowCanvasToFlowMetaDataAdapter
{
    /** The name of the transition out of a component that is not a router, as Ikasan names it. */
    public static final String DEFAULT_TRANSITION = "default";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One flow converted: its metadata when it has no problem, else null, and its problems. */
    public record FlowConversion(FlowMetaData flowMetaData, List<ModuleDesignProblem> problems)
    {
    }

    private record Component(String id, ModuleComponentType type, ModuleDesignCanvas.ComponentProperties properties)
    {
        String name()
        {
            return properties.componentName();
        }
    }

    private record Connection(String id, String from, String to, String name)
    {
    }

    public FlowConversion convert(ModuleDesignFlow flow)
    {
        List<ModuleDesignProblem> problems = new ArrayList<>();
        if (blank(flow.getFlowName()))
        {
            problems.add(ModuleDesignProblem.flow(flow.getId(), flow.getFlowName(), Code.FLOW_NAME_EMPTY));
        }

        JsonNode canvas;
        try
        {
            canvas = JSON.readTree(flow.getCanvasJson() == null ? ModuleDesignFlow.EMPTY_CANVAS : flow.getCanvasJson());
        }
        catch (RuntimeException e)
        {
            canvas = null;
        }
        if (canvas == null || !canvas.isArray())
        {
            problems.add(ModuleDesignProblem.flow(flow.getId(), flow.getFlowName(), Code.CANVAS_UNREADABLE));
            return new FlowConversion(null, problems);
        }

        Map<String, Component> components = new LinkedHashMap<>();
        List<Connection> connections = new ArrayList<>();
        read(canvas, components, connections);

        Problems found = new Problems(flow, problems);
        check(components, connections, found);

        return new FlowConversion(problems.isEmpty() ? build(flow, components, connections) : null, problems);
    }

    // ------------------------------------------------------------------------------------------------- reading

    /**
     * The drawing's components and the connections between them. Connections are in the order the user sees their
     * targets, top to bottom then left to right: the canvas's own order changes whenever a connection is selected
     * (draw2d brings it to the front), so it would make the module depend on what was clicked last.
     */
    private static void read(JsonNode canvas, Map<String, Component> components, List<Connection> connections)
    {
        Map<String, double[]> places = ModuleDesignCanvas.places(canvas);
        for (JsonNode figure : canvas)
        {
            String id = figure.path("id").asString(null);
            ModuleComponentType.ofFigureId(id).ifPresent(type -> components.put(id, new Component(id, type,
                ModuleDesignCanvas.componentProperties(figure).orElse(
                    new ModuleDesignCanvas.ComponentProperties(null, null, null, null, null)))));
        }
        for (JsonNode figure : canvas)
        {
            String from = ModuleDesignCanvas.sourceFigureId(figure);
            String to = figure.path("target").path("node").asString(null);
            if (from != null && to != null && components.containsKey(from) && components.containsKey(to))
            {
                connections.add(new Connection(figure.path("id").asString(null), from, to,
                    ModuleDesignCanvas.transitionName(figure)));
            }
        }
        // a stable sort: connections to components in the same place keep the canvas's order
        connections.sort(ModuleDesignCanvas.byPlaceOf(places, Connection::to));
    }

    // ------------------------------------------------------------------------------------------------- the rules

    /** Collects a flow's problems, naming the flow in each. */
    private record Problems(ModuleDesignFlow flow, List<ModuleDesignProblem> list)
    {
        void flow(Code code, String... arguments)
        {
            list.add(ModuleDesignProblem.flow(flow.getId(), flow.getFlowName(), code, arguments));
        }

        void component(Component component, Code code, String... arguments)
        {
            list.add(new ModuleDesignProblem(flow.getId(), flow.getFlowName(), Place.COMPONENT, component.id(),
                component.type(), blank(component.name()) ? null : component.name(), code, List.of(arguments)));
        }

        void route(Connection connection, Map<String, Component> components, Code code)
        {
            list.add(new ModuleDesignProblem(flow.getId(), flow.getFlowName(), Place.ROUTE, connection.id(), null,
                label(components.get(connection.from())) + " → " + label(components.get(connection.to())), code, List.of()));
        }

        private static String label(Component component)
        {
            return blank(component.name()) ? "?" : component.name();
        }
    }

    private static void check(Map<String, Component> components, List<Connection> connections, Problems problems)
    {
        List<Component> consumers = components.values().stream()
            .filter(c -> c.type() == ModuleComponentType.CONSUMER).toList();
        if (consumers.isEmpty())
        {
            problems.flow(Code.NO_CONSUMER);
        }
        else if (consumers.size() > 1)
        {
            problems.flow(Code.TOO_MANY_CONSUMERS, String.valueOf(consumers.size()));
        }

        Map<String, List<Connection>> outgoing = new HashMap<>();
        Map<String, List<Connection>> incoming = new HashMap<>();
        for (Connection connection : connections)
        {
            outgoing.computeIfAbsent(connection.from(), k -> new ArrayList<>()).add(connection);
            incoming.computeIfAbsent(connection.to(), k -> new ArrayList<>()).add(connection);
        }

        Set<String> namesSeen = new HashSet<>();
        for (Component component : components.values())
        {
            List<Connection> out = outgoing.getOrDefault(component.id(), List.of());
            List<Connection> in = incoming.getOrDefault(component.id(), List.of());

            if (blank(component.name()))
            {
                problems.component(component, Code.COMPONENT_NAME_EMPTY);
            }
            else if (!namesSeen.add(component.name().trim().toLowerCase(Locale.ROOT)))
            {
                problems.component(component, Code.COMPONENT_NAME_TAKEN);
            }
            if (blank(component.properties().implementingClass()))
            {
                problems.component(component, Code.IMPLEMENTING_CLASS_EMPTY);
            }

            switch (component.type())
            {
                case CONSUMER ->
                {
                    if (!in.isEmpty())
                    {
                        problems.component(component, Code.CONSUMER_HAS_INCOMING);
                    }
                    oneOutgoing(component, out, problems);
                }
                case PRODUCER ->
                {
                    if (!out.isEmpty())
                    {
                        problems.component(component, Code.PRODUCER_HAS_OUTGOING);
                    }
                }
                case SINGLE_RECIPIENT_ROUTER, MULTI_RECIPIENT_ROUTER -> routes(component, out, components, problems);
                default -> oneOutgoing(component, out, problems);
            }

            if (component.type() != ModuleComponentType.CONSUMER && in.size() > 1)
            {
                problems.component(component, Code.TOO_MANY_INCOMING, String.valueOf(in.size()));
            }
        }

        if (consumers.size() == 1)
        {
            reach(consumers.get(0), components, outgoing, problems);
        }
    }

    private static void oneOutgoing(Component component, List<Connection> out, Problems problems)
    {
        if (out.isEmpty())
        {
            problems.component(component, Code.NO_OUTGOING);
        }
        else if (out.size() > 1)
        {
            problems.component(component, Code.TOO_MANY_OUTGOING, String.valueOf(out.size()));
        }
    }

    private static void routes(Component router, List<Connection> out, Map<String, Component> components, Problems problems)
    {
        if (out.isEmpty())
        {
            problems.component(router, Code.ROUTER_HAS_NO_ROUTE);
        }
        Set<String> routeNames = new HashSet<>();
        for (Connection route : out)
        {
            if (blank(route.name()))
            {
                problems.route(route, components, Code.ROUTE_NAME_EMPTY);
            }
            else if (!routeNames.add(route.name().trim()))
            {
                problems.route(route, components, Code.ROUTE_NAME_TAKEN);
            }
        }
    }

    /** Every component is reached from the consumer, and none is in a loop. */
    private static void reach(Component consumer, Map<String, Component> components,
                              Map<String, List<Connection>> outgoing, Problems problems)
    {
        Set<String> reached = new HashSet<>();
        Set<String> onPath = new HashSet<>();
        Set<String> inALoop = new HashSet<>();
        visit(consumer.id(), outgoing, reached, onPath, inALoop);
        for (Component component : components.values())
        {
            if (inALoop.contains(component.id()))
            {
                problems.component(component, Code.IN_A_LOOP);
            }
            else if (!reached.contains(component.id()))
            {
                problems.component(component, Code.UNREACHABLE);
            }
        }
    }

    private static void visit(String id, Map<String, List<Connection>> outgoing, Set<String> reached, Set<String> onPath,
                              Set<String> inALoop)
    {
        reached.add(id);
        onPath.add(id);
        for (Connection connection : outgoing.getOrDefault(id, List.of()))
        {
            if (onPath.contains(connection.to()))
            {
                inALoop.add(connection.to());
            }
            else if (!reached.contains(connection.to()))
            {
                visit(connection.to(), outgoing, reached, onPath, inALoop);
            }
        }
        onPath.remove(id);
    }

    // ------------------------------------------------------------------------------------------------- building

    private static FlowMetaData build(ModuleDesignFlow flow, Map<String, Component> components, List<Connection> connections)
    {
        Map<String, List<Connection>> outgoing = new HashMap<>();
        connections.forEach(c -> outgoing.computeIfAbsent(c.from(), k -> new ArrayList<>()).add(c));
        Component consumer = components.values().stream().filter(c -> c.type() == ModuleComponentType.CONSUMER)
            .findFirst().orElseThrow();

        List<FlowElementMetaData> elements = new ArrayList<>();
        List<Transition> transitions = new ArrayList<>();
        emit(consumer, components, outgoing, elements, transitions);

        FlowMetaDataImpl metaData = new FlowMetaDataImpl();
        metaData.setName(flow.getFlowName().trim());
        metaData.setConsumer(elements.get(0));
        metaData.setFlowElements(elements);
        metaData.setTransitions(transitions);
        metaData.setConfigurationId(flow.getConfigurationId());
        metaData.setFlowStartupType(flow.getFlowStartupType());
        metaData.setFlowStartupComment(flow.getFlowStartupComment());
        return metaData;
    }

    private static void emit(Component component, Map<String, Component> components, Map<String, List<Connection>> outgoing,
                             List<FlowElementMetaData> elements, List<Transition> transitions)
    {
        elements.add(element(component));
        for (Connection connection : outgoing.getOrDefault(component.id(), List.of()))
        {
            Component next = components.get(connection.to());
            TransitionImpl transition = new TransitionImpl();
            transition.setFrom(component.name().trim());
            transition.setTo(next.name().trim());
            transition.setName(component.type().isRouter() ? connection.name().trim() : DEFAULT_TRANSITION);
            transitions.add(transition);
            emit(next, components, outgoing, elements, transitions);
        }
    }

    private static FlowElementMetaData element(Component component)
    {
        ModuleDesignCanvas.ComponentProperties properties = component.properties();
        FlowElementMetaDataImpl element = new FlowElementMetaDataImpl();
        element.setComponentName(properties.componentName().trim());
        element.setComponentType(component.type().getComponentType());
        element.setImplementingClass(properties.implementingClass().trim());
        element.setDescription(properties.description());
        element.setConfigurationId(properties.configurationId());
        element.setInvokerConfigurationId(properties.invokerConfigurationId());
        // a component with a configuration id is taken to be configured by it
        element.setConfigurable(!blank(properties.configurationId()));
        element.setDecorators(new ArrayList<>());
        return element;
    }

    private static boolean blank(String value)
    {
        return value == null || value.isBlank();
    }
}
