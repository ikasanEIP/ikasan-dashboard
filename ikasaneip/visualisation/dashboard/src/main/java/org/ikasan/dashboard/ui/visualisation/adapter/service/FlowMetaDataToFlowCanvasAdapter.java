package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas.ComponentProperties;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.Transition;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * One flow of a deployed module to a flow of a module design, drawn: each element of one of the designer's nine
 * component types becomes a component, each transition between two of them a connection (a router's keeps its name as
 * the route's). What the designer cannot show is left out and said: elements of other types, the transitions to and
 * from them, and decorators (wiretaps).
 * <p>
 * Layout: layers by distance from the consumer, left to right, one row per component in a layer; what the consumer
 * does not reach goes in a last layer.
 */
public class FlowMetaDataToFlowCanvasAdapter
{
    static final int LEFT = 60;
    static final int TOP = 80;
    /** The module view's spacing (LayoutManagerBase), as Tidy Flow uses. */
    static final int LAYER_WIDTH = 300;
    static final int ROW_HEIGHT = 200;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** One flow imported: the design's flow, and what was left out, said in the user's terms (flow: what). */
    public record FlowImport(ModuleDesignFlow flow, List<LeftOut> leftOut)
    {
    }

    /** Something of a flow the design does not hold. */
    public record LeftOut(String flowName, String what, Reason reason)
    {
        public enum Reason
        {
            /** a component of a type the designer does not have; what is "name (type)" */
            COMPONENT_TYPE,
            /** a transition to or from a component left out; what is "from → to" */
            TRANSITION,
            /** a component's decorators (wiretaps); what is the component's name */
            DECORATORS
        }
    }

    private record Element(String figureId, ModuleComponentType type, FlowElementMetaData metaData)
    {
    }

    public FlowImport convert(FlowMetaData flowMetaData)
    {
        String flowName = flowMetaData.getName();
        List<LeftOut> leftOut = new ArrayList<>();

        // the flow's elements by name, the consumer first (it may be listed only as the consumer)
        Map<String, FlowElementMetaData> byName = new LinkedHashMap<>();
        if (flowMetaData.getConsumer() != null && flowMetaData.getConsumer().getComponentName() != null)
        {
            byName.put(flowMetaData.getConsumer().getComponentName(), flowMetaData.getConsumer());
        }
        if (flowMetaData.getFlowElements() != null)
        {
            flowMetaData.getFlowElements().stream().filter(e -> e.getComponentName() != null)
                .forEach(e -> byName.putIfAbsent(e.getComponentName(), e));
        }

        Map<String, Element> elements = new LinkedHashMap<>();
        for (FlowElementMetaData element : byName.values())
        {
            Optional<ModuleComponentType> type = ModuleComponentType.ofComponentType(element.getComponentType());
            if (type.isEmpty())
            {
                leftOut.add(new LeftOut(flowName, element.getComponentName() + " (" + element.getComponentType() + ")",
                    LeftOut.Reason.COMPONENT_TYPE));
                continue;
            }
            if (element.getDecorators() != null && !element.getDecorators().isEmpty())
            {
                leftOut.add(new LeftOut(flowName, element.getComponentName(), LeftOut.Reason.DECORATORS));
            }
            String figureId = ModuleComponentType.FIGURE_ID_PREFIX + ":" + type.get().name() + ":" + UUID.randomUUID();
            elements.put(element.getComponentName(), new Element(figureId, type.get(), element));
        }

        List<Transition> transitions = new ArrayList<>();
        for (Transition transition : flowMetaData.getTransitions() == null ? List.<Transition>of() : flowMetaData.getTransitions())
        {
            if (elements.containsKey(transition.getFrom()) && elements.containsKey(transition.getTo()))
            {
                transitions.add(transition);
            }
            else
            {
                leftOut.add(new LeftOut(flowName, transition.getFrom() + " → " + transition.getTo(), LeftOut.Reason.TRANSITION));
            }
        }

        ArrayNode canvas = JsonNodeFactory.instance.arrayNode();
        Map<String, int[]> places = layout(elements, transitions);
        for (Element element : elements.values())
        {
            FlowElementMetaData m = element.metaData();
            int[] place = places.get(m.getComponentName());
            canvas.add(ModuleDesignCanvas.savedComponentFigure(element.figureId(), element.type(),
                new ComponentProperties(m.getComponentName(), m.getImplementingClass(), m.getDescription(),
                    m.getConfigurationId(), m.getInvokerConfigurationId()), place[0], place[1]));
        }
        for (Transition transition : transitions)
        {
            Element from = elements.get(transition.getFrom());
            Element to = elements.get(transition.getTo());
            canvas.add(ModuleDesignCanvas.savedConnection(UUID.randomUUID().toString(), from.figureId(), to.figureId(),
                from.type().isRouter() ? transition.getName() : null));
        }

        ModuleDesignFlow flow = ModuleDesignFlow.create(flowName);
        flow.setConfigurationId(flowMetaData.getConfigurationId());
        if (flowMetaData.getFlowStartupType() != null && !flowMetaData.getFlowStartupType().isBlank())
        {
            flow.setFlowStartupType(flowMetaData.getFlowStartupType());
        }
        flow.setFlowStartupComment(flowMetaData.getFlowStartupComment());
        flow.setCanvasJson(JSON.writeValueAsString(canvas));
        return new FlowImport(flow, leftOut);
    }

    /** Each component's x and y: its layer by distance from the consumer, its row by order within the layer. */
    private static Map<String, int[]> layout(Map<String, Element> elements, List<Transition> transitions)
    {
        Map<String, List<String>> next = new HashMap<>();
        transitions.forEach(t -> next.computeIfAbsent(t.getFrom(), k -> new ArrayList<>()).add(t.getTo()));

        Map<String, Integer> layer = new LinkedHashMap<>();
        Deque<String> queue = new ArrayDeque<>();
        elements.values().stream().filter(e -> e.type() == ModuleComponentType.CONSUMER).findFirst()
            .ifPresent(consumer -> {
                layer.put(consumer.metaData().getComponentName(), 0);
                queue.add(consumer.metaData().getComponentName());
            });
        while (!queue.isEmpty())
        {
            String name = queue.poll();
            for (String to : next.getOrDefault(name, List.of()))
            {
                if (!layer.containsKey(to))
                {
                    layer.put(to, layer.get(name) + 1);
                    queue.add(to);
                }
            }
        }
        int last = layer.values().stream().mapToInt(Integer::intValue).max().orElse(-1) + 1;
        elements.keySet().forEach(name -> layer.putIfAbsent(name, last));

        Map<Integer, Integer> rows = new HashMap<>();
        Map<String, int[]> places = new HashMap<>();
        for (String name : elements.keySet())
        {
            int l = layer.get(name);
            int row = rows.merge(l, 1, Integer::sum) - 1;
            places.put(name, new int[] {LEFT + l * LAYER_WIDTH, TOP + row * ROW_HEIGHT});
        }
        return places;
    }
}
