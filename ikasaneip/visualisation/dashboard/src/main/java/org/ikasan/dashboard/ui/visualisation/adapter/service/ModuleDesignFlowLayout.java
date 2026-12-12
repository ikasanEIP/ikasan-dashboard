package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.layout.IkasanFlowLayoutManager;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.dashboard.ui.visualisation.model.flow.Flow;
import org.ikasan.dashboard.ui.visualisation.model.flow.Node;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.Transition;
import org.ikasan.spec.module.ModuleType;
import org.ikasan.topology.metadata.model.FlowElementMetaDataImpl;
import org.ikasan.topology.metadata.model.FlowMetaDataImpl;
import org.ikasan.topology.metadata.model.ModuleMetaDataImpl;
import org.ikasan.topology.metadata.model.TransitionImpl;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Tidy Flow: where each component of a flow's drawing goes, as the module view lays out a deployed flow. The drawing
 * is handed to ModuleDraw2DAdapter and IkasanFlowLayoutManager, and only the components' places are kept, at half the
 * module view's spacing, and each component is given the module view's size (95 wide, its image's height).
 * <p>
 * The layout follows connections from the consumer. It is given a tree, each component once, so that an unfinished
 * drawing (a loop, a component with two ways in) cannot upset it; and each component is laid out by its shape in that
 * tree, never changing its type: with nothing after it as an end, with one next step as itself, with several as a
 * router. Components the consumer does not reach go in a row underneath, in the order they were drawn.
 */
public class ModuleDesignFlowLayout
{
    /** The module view's spacing (LayoutManagerBase): 300 across and 200 down. */
    static final int LEFT = 60;
    static final int TOP = 80;
    static final int ACROSS = 300;
    static final int DOWN = 200;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** A component's new place on the canvas, and its size there. */
    public record Place(int x, int y, int width, int height)
    {
    }

    private record Component(String id, ModuleComponentType type)
    {
    }

    /**
     * Each component's new place, by figure id; empty when the drawing cannot be read or has no consumer to lay out
     * from.
     */
    public Optional<Map<String, Place>> layout(String canvasJson)
    {
        JsonNode canvas;
        try
        {
            canvas = JSON.readTree(canvasJson);
        }
        catch (RuntimeException e)
        {
            return Optional.empty();
        }
        if (canvas == null || !canvas.isArray())
        {
            return Optional.empty();
        }

        Map<String, Component> components = new LinkedHashMap<>();
        for (JsonNode figure : canvas)
        {
            String id = figure.path("id").asString(null);
            ModuleComponentType.ofFigureId(id).ifPresent(type -> components.put(id, new Component(id, type)));
        }
        Map<String, List<String>> outgoing = new LinkedHashMap<>();
        for (JsonNode figure : canvas)
        {
            String from = ModuleDesignCanvas.sourceFigureId(figure);
            String to = figure.path("target").path("node").asString(null);
            if (from != null && to != null && components.containsKey(from) && components.containsKey(to))
            {
                outgoing.computeIfAbsent(from, k -> new ArrayList<>()).add(to);
            }
        }
        // the order the user sees, as the module's export has it (FlowCanvasToFlowMetaDataAdapter)
        Map<String, double[]> drawn = ModuleDesignCanvas.places(canvas);
        outgoing.values().forEach(targets -> targets.sort(ModuleDesignCanvas.byPlaceOf(drawn, t -> t)));
        Optional<Component> consumer = components.values().stream()
            .filter(c -> c.type() == ModuleComponentType.CONSUMER).findFirst();
        if (consumer.isEmpty())
        {
            return Optional.empty();
        }

        // the tree from the consumer: each component once, reached by its first way in
        Map<String, List<String>> children = new LinkedHashMap<>();
        Set<String> reached = new LinkedHashSet<>();
        Deque<String> queue = new ArrayDeque<>();
        reached.add(consumer.get().id());
        queue.add(consumer.get().id());
        while (!queue.isEmpty())
        {
            String id = queue.poll();
            List<String> next = new ArrayList<>();
            for (String to : outgoing.getOrDefault(id, List.of()))
            {
                // a consumer has one next step
                boolean room = components.get(id).type() != ModuleComponentType.CONSUMER || next.isEmpty();
                if (room && reached.add(to))
                {
                    next.add(to);
                    queue.add(to);
                }
            }
            children.put(id, next);
        }

        Map<String, Place> places = new LinkedHashMap<>();
        if (children.get(consumer.get().id()).isEmpty())
        {
            places.put(consumer.get().id(), place(LEFT, TOP, components.get(consumer.get().id())));
        }
        else
        {
            places.putAll(layoutTree(consumer.get().id(), children, components));
        }

        // what the consumer does not reach: a row underneath
        int row = places.values().stream().mapToInt(Place::y).max().orElse(TOP - DOWN) + DOWN;
        int x = LEFT;
        for (String id : components.keySet())
        {
            if (!places.containsKey(id))
            {
                places.put(id, place(x, row, components.get(id)));
                x += ACROSS;
            }
        }
        return Optional.of(places);
    }

    private static Place place(int x, int y, Component component)
    {
        return new Place(x, y, ModuleDesignCanvas.IMAGE_WIDTH, ModuleDesignCanvas.imageHeight(component.type()));
    }

    /** The places IkasanFlowLayoutManager gives the tree's components, moved to the canvas's top left. */
    private static Map<String, Place> layoutTree(String consumerId, Map<String, List<String>> children,
                                                 Map<String, Component> components)
    {
        List<FlowElementMetaData> elements = new ArrayList<>();
        List<Transition> transitions = new ArrayList<>();
        FlowElementMetaDataImpl consumer = null;
        for (Map.Entry<String, List<String>> entry : children.entrySet())
        {
            String id = entry.getKey();
            List<String> next = entry.getValue();
            ModuleComponentType shape = id.equals(consumerId) ? ModuleComponentType.CONSUMER
                : next.isEmpty() ? ModuleComponentType.PRODUCER
                : next.size() > 1 ? ModuleComponentType.MULTI_RECIPIENT_ROUTER
                : components.get(id).type().isRouter() || components.get(id).type() == ModuleComponentType.PRODUCER
                    ? ModuleComponentType.MULTI_RECIPIENT_ROUTER : components.get(id).type();
            FlowElementMetaDataImpl element = new FlowElementMetaDataImpl();
            // named by figure id, so each node the layout places names its figure
            element.setComponentName(id);
            element.setComponentType(shape.getComponentType());
            element.setImplementingClass(shape.getComponentType());
            element.setDecorators(new ArrayList<>());
            elements.add(element);
            if (id.equals(consumerId))
            {
                consumer = element;
            }
            for (String to : next)
            {
                TransitionImpl transition = new TransitionImpl();
                transition.setFrom(id);
                transition.setTo(to);
                // a router's routes are told apart by name
                transition.setName(shape.isRouter() ? to : "default");
                transitions.add(transition);
            }
        }

        FlowMetaDataImpl flowMetaData = new FlowMetaDataImpl();
        flowMetaData.setName("tidy");
        flowMetaData.setConsumer(consumer);
        flowMetaData.setFlowElements(elements);
        flowMetaData.setTransitions(transitions);
        ModuleMetaDataImpl module = new ModuleMetaDataImpl();
        module.setName("tidy");
        module.setType(ModuleType.INTEGRATION_MODULE);
        module.setFlows(List.of(flowMetaData));

        Flow flow = new ModuleDraw2DAdapter().adapt(module, List.of()).getFlows().get(0);
        List<Node> nodes = new IkasanFlowLayoutManager(flow).layout().getFlowComponents().stream()
            .filter(node -> children.containsKey(node.getName())).toList();
        int minX = nodes.stream().mapToInt(Node::getX).min().orElse(0);
        int minY = nodes.stream().mapToInt(Node::getY).min().orElse(0);
        Map<String, Place> places = new LinkedHashMap<>();
        for (Node node : nodes)
        {
            places.putIfAbsent(node.getName(), place(LEFT + node.getX() - minX, TOP + node.getY() - minY,
                components.get(node.getName())));
        }
        return places;
    }
}
