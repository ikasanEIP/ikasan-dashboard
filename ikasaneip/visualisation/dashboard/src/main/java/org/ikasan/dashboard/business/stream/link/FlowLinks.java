package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which flows are connected: a flow that produces to an endpoint is upstream of every flow that consumes from it.
 * <p>
 * A queue or topic whose broker is not known may be on any broker that has one of its name. Its flow is linked to each
 * of them, as a suggestion.
 */
final class FlowLinks
{
    private final Map<SimplifiedFlow, List<FlowLink>> linksOfFlow = new LinkedHashMap<>();
    private final Map<Endpoint, List<FlowLink>> linksOfEndpoint = new LinkedHashMap<>();

    FlowLinks(Collection<SimplifiedFlow> flows)
    {
        Set<Endpoint> located = new LinkedHashSet<>();
        flows.forEach(flow -> endpointsOf(flow).stream().filter(Endpoint::isLocated).forEach(located::add));

        flows.forEach(flow -> {
            linksOfFlow.put(flow, new ArrayList<>());
            flow.producesTo().forEach(endpoint -> link(flow, endpoint, Direction.PRODUCES_TO, located));
            if(flow.consumesFrom() != null) {
                link(flow, flow.consumesFrom(), Direction.CONSUMES_FROM, located);
            }
        });
    }

    /**
     * Follow the links from a flow, upstream and downstream, as far as they go.
     */
    ConnectedFlows connectedTo(SimplifiedFlow start)
    {
        Set<SimplifiedFlow> flows = new LinkedHashSet<>();
        flows.add(start);
        flows.addAll(follow(start, Direction.CONSUMES_FROM));
        flows.addAll(follow(start, Direction.PRODUCES_TO));

        // a link belongs to the result when a flow of the result is at the other side of its endpoint
        List<FlowLink> links = flows.stream()
            .flatMap(flow -> linksOfFlow.get(flow).stream())
            .filter(link -> otherSide(link).stream().anyMatch(flows::contains))
            .toList();

        return new ConnectedFlows(start, flows, links);
    }

    /** The flows reached by leaving each flow in one direction. Each is visited once, so a circle of flows ends. */
    private Set<SimplifiedFlow> follow(SimplifiedFlow start, Direction direction)
    {
        Set<SimplifiedFlow> found = new LinkedHashSet<>();
        Deque<SimplifiedFlow> toVisit = new ArrayDeque<>(List.of(start));

        while(!toVisit.isEmpty()) {
            linksOfFlow.get(toVisit.remove()).stream()
                .filter(link -> link.direction() == direction)
                .flatMap(link -> otherSide(link).stream())
                .filter(found::add)
                .forEach(toVisit::add);
        }

        return found;
    }

    /** The flows that use the link's endpoint the other way: the consumers of what the link's flow produces, or the reverse. */
    private List<SimplifiedFlow> otherSide(FlowLink link)
    {
        return linksOfEndpoint.get(link.endpoint()).stream()
            .filter(other -> other.direction() != link.direction())
            .map(FlowLink::flow)
            .toList();
    }

    private void link(SimplifiedFlow flow, Endpoint endpoint, Direction direction, Set<Endpoint> located)
    {
        if(endpoint.isLocated()) {
            add(new FlowLink(flow, endpoint, direction,
                endpoint.type() == EndpointType.FILE_LOCATION ? LinkCertainty.SUGGESTED : LinkCertainty.CONFIRMED));
            return;
        }

        List<Endpoint> candidates = located.stream().filter(endpoint::hasSameName).toList();
        (candidates.isEmpty() ? List.of(endpoint) : candidates)
            .forEach(candidate -> add(new FlowLink(flow, candidate, direction, LinkCertainty.SUGGESTED)));
    }

    private void add(FlowLink link)
    {
        // a flow with one producer that knows its broker and one that does not may reach the same endpoint twice
        List<FlowLink> links = linksOfFlow.get(link.flow());
        if(links.stream().anyMatch(other -> sameUse(link, other) && other.certainty() == LinkCertainty.CONFIRMED)) {
            return;
        }

        links.removeIf(other -> sameUse(link, other));
        links.add(link);

        List<FlowLink> linksToEndpoint = linksOfEndpoint.computeIfAbsent(link.endpoint(), endpoint -> new ArrayList<>());
        linksToEndpoint.removeIf(other -> sameUse(link, other));
        linksToEndpoint.add(link);
    }

    private static boolean sameUse(FlowLink link, FlowLink other)
    {
        return link.flow().equals(other.flow()) && link.endpoint().equals(other.endpoint()) && link.direction() == other.direction();
    }

    private static List<Endpoint> endpointsOf(SimplifiedFlow flow)
    {
        List<Endpoint> endpoints = new ArrayList<>(flow.producesTo());
        if(flow.consumesFrom() != null) {
            endpoints.add(flow.consumesFrom());
        }
        return endpoints;
    }
}
