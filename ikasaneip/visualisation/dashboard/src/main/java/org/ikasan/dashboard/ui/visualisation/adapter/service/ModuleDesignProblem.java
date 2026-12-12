package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;

import java.util.List;

/**
 * Something that stops a module design becoming a module: where it is and what is wrong. It names no text: the
 * problems dialog translates the code (error.module-designer.problem.&lt;CODE&gt;, with the arguments) and the place.
 *
 * @param flowId the flow it is in, or null for the module itself
 * @param flowName that flow's name (may be null: a flow without a name is itself a problem)
 * @param place what kind of thing it is about
 * @param figureId the component's or route's id on the canvas, or null
 * @param componentType the component's type (for a component without a name), or null
 * @param name the component's name, or the route as "from → to", or null
 * @param code what is wrong
 * @param arguments the values the message needs, e.g. how many
 */
public record ModuleDesignProblem(String flowId, String flowName, Place place, String figureId,
                                  ModuleComponentType componentType, String name, Code code, List<String> arguments)
{
    public enum Place
    {
        MODULE, FLOW, COMPONENT, ROUTE
    }

    public enum Code
    {
        MODULE_NAME_EMPTY,
        NO_FLOWS,
        FLOW_NAME_EMPTY,
        FLOW_NAME_TAKEN,
        CANVAS_UNREADABLE,
        NO_CONSUMER,
        TOO_MANY_CONSUMERS,
        COMPONENT_NAME_EMPTY,
        COMPONENT_NAME_TAKEN,
        IMPLEMENTING_CLASS_EMPTY,
        CONSUMER_HAS_INCOMING,
        PRODUCER_HAS_OUTGOING,
        NO_OUTGOING,
        TOO_MANY_OUTGOING,
        ROUTER_HAS_NO_ROUTE,
        TOO_MANY_INCOMING,
        ROUTE_NAME_EMPTY,
        ROUTE_NAME_TAKEN,
        IN_A_LOOP,
        UNREACHABLE;

        /** The translation key of its message. */
        public String messageKey()
        {
            return "error.module-designer.problem." + name();
        }
    }

    public ModuleDesignProblem
    {
        arguments = arguments == null ? List.of() : List.copyOf(arguments);
    }

    static ModuleDesignProblem module(Code code)
    {
        return new ModuleDesignProblem(null, null, Place.MODULE, null, null, null, code, List.of());
    }

    static ModuleDesignProblem flow(String flowId, String flowName, Code code, String... arguments)
    {
        return new ModuleDesignProblem(flowId, flowName, Place.FLOW, null, null, null, code, List.of(arguments));
    }
}
