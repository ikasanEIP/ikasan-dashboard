package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * Which flows are connected: a flow that produces to an endpoint is upstream of every flow that consumes from it.
 * <p>
 * A queue or topic whose broker is not known may be on any broker that has one of its name. Its flow is linked to each
 * of them, as a suggestion. Files are compared flow by flow, since two flows that use one directory need not take each
 * other's files.
 */
final class FlowLinks
{
    /** The regular expressions that take every name. */
    private static final Pattern EVERY_NAME = Pattern.compile("\\^?\\(?\\.[*+]\\)?\\$?");

    private static final Set<Doubt> NONE = Set.of();

    private final Map<SimplifiedFlow, List<FlowConnection>> downstream = new LinkedHashMap<>();
    private final Map<SimplifiedFlow, List<FlowConnection>> upstream = new LinkedHashMap<>();
    private final Map<EndpointType, Set<Endpoint>> located = new LinkedHashMap<>();

    /** A flow and one use of an endpoint by it. */
    private record Side(SimplifiedFlow flow, EndpointUse use) {}

    FlowLinks(Collection<SimplifiedFlow> flows)
    {
        List<Side> producers = sides(flows, SimplifiedFlow::producesTo);
        Map<EndpointType, List<Side>> consumers = new LinkedHashMap<>();
        sides(flows, SimplifiedFlow::consumesFrom)
            .forEach(side -> consumers.computeIfAbsent(side.use().endpoint().type(), type -> new ArrayList<>()).add(side));

        List<Side> all = new ArrayList<>(producers);
        consumers.values().forEach(all::addAll);
        all.stream().map(Side::use).filter(use -> use.endpoint().isLocated() && !use.namePattern()).map(EndpointUse::endpoint)
            .forEach(endpoint -> located.computeIfAbsent(endpoint.type(), type -> new LinkedHashSet<>()).add(endpoint));

        flows.forEach(flow -> {
            downstream.put(flow, new ArrayList<>());
            upstream.put(flow, new ArrayList<>());
        });
        producers.forEach(producer -> consumers.getOrDefault(producer.use().endpoint().type(), List.of()).forEach(consumer -> {
            if(producer.use().endpoint().type().equals(EndpointType.FILE_LOCATION)) {
                doubtsAboutFiles(producer.use(), consumer.use())
                    .ifPresent(doubts -> connect(producer, consumer, producer.use().endpoint(), NONE, doubts));
            }
            else {
                connectByName(producer, consumer);
            }
        }));
    }

    /**
     * Follow the links from a flow, upstream and downstream, as far as they go.
     */
    ConnectedFlows connectedTo(SimplifiedFlow start)
    {
        Set<SimplifiedFlow> flows = new LinkedHashSet<>();
        flows.add(start);
        flows.addAll(follow(start, upstream, connection -> connection.producer().flow()));
        flows.addAll(follow(start, downstream, connection -> connection.consumer().flow()));

        List<FlowConnection> connections = flows.stream()
            .flatMap(flow -> downstream.get(flow).stream())
            .filter(connection -> flows.contains(connection.consumer().flow()))
            .toList();

        return new ConnectedFlows(start, flows, links(connections), connections, endpoints());
    }

    /**
     * What each flow uses, by the flow's name. Where a flow meets another, the endpoint is the one they meet at: it can name
     * the server when the flow's own configuration does not.
     */
    private Map<String, Set<FlowEndpoint>> endpoints()
    {
        Map<String, Set<FlowEndpoint>> endpoints = new HashMap<>();
        downstream.keySet().forEach(flow -> {
            Set<FlowEndpoint> used = endpoints.computeIfAbsent(flow.qualifiedName(), name -> new LinkedHashSet<>());
            downstream.get(flow).forEach(connection -> used.add(new FlowEndpoint(connection.endpoint(), Direction.PRODUCES_TO)));
            upstream.get(flow).forEach(connection -> used.add(new FlowEndpoint(connection.endpoint(), Direction.CONSUMES_FROM)));
            flow.producesTo().stream().filter(use -> !use.namePattern())
                .forEach(use -> used.add(new FlowEndpoint(use.endpoint(), Direction.PRODUCES_TO)));
            flow.consumesFrom().stream().filter(use -> !use.namePattern())
                .forEach(use -> used.add(new FlowEndpoint(use.endpoint(), Direction.CONSUMES_FROM)));
        });
        return endpoints;
    }

    /** The flows reached by leaving each flow in one direction. Each is visited once, so a circle of flows ends. */
    private static Set<SimplifiedFlow> follow(SimplifiedFlow start, Map<SimplifiedFlow, List<FlowConnection>> connections,
                                              Function<FlowConnection, SimplifiedFlow> otherSide)
    {
        Set<SimplifiedFlow> found = new LinkedHashSet<>();
        Deque<SimplifiedFlow> toVisit = new ArrayDeque<>(List.of(start));

        while(!toVisit.isEmpty()) {
            connections.get(toVisit.remove()).stream().map(otherSide).filter(found::add).forEach(toVisit::add);
        }

        return found;
    }

    /** One link for each side of the connections. Of several between a flow and an endpoint, the one with the fewest doubts. */
    private static List<FlowLink> links(List<FlowConnection> connections)
    {
        record Line(SimplifiedFlow flow, Endpoint endpoint, Direction direction) {}

        Map<Line, FlowLink> links = new LinkedHashMap<>();
        connections.stream().flatMap(connection -> List.of(connection.producer(), connection.consumer()).stream())
            .forEach(link -> links.merge(new Line(link.flow(), link.endpoint(), link.direction()), link,
                (first, second) -> second.doubts().size() < first.doubts().size() ? second : first));

        return List.copyOf(links.values());
    }

    private void connectByName(Side producer, Side consumer)
    {
        Endpoint from = producer.use().endpoint();
        Endpoint to = consumer.use().endpoint();
        boolean byPattern = consumer.use().namePattern();
        if(byPattern ? !EndpointRule.matchesExpression(to.name(), from.name()).orElse(false) : !from.name().equals(to.name())) {
            return;
        }

        Set<Doubt> doubts = byPattern ? Set.of(Doubt.NAME_PATTERN) : NONE;
        if(from.isLocated() && to.isLocated()) {
            if(from.location().equals(to.location())) {
                connect(producer, consumer, from, NONE, doubts);
            }
            else if(from.sharesServer(to)) {
                connect(producer, consumer, from, NONE, and(doubts, Doubt.SOME_SERVERS));
            }
        }
        else if(from.isLocated()) {
            connect(producer, consumer, from, NONE, and(doubts, Doubt.SERVER_NOT_NAMED));
        }
        else if(to.isLocated()) {
            connect(producer, consumer, new Endpoint(from.type(), to.location(), from.name()), Set.of(Doubt.SERVER_NOT_NAMED), doubts);
        }
        else {
            List<Endpoint> candidates = located.getOrDefault(from.type(), Set.of()).stream().filter(from::hasSameName).toList();
            (candidates.isEmpty() ? List.of(from) : candidates).forEach(candidate
                -> connect(producer, consumer, candidate, Set.of(Doubt.SERVER_NOT_NAMED), and(doubts, Doubt.SERVER_NOT_NAMED)));
        }
    }

    private void connect(Side producer, Side consumer, Endpoint endpoint, Set<Doubt> producerDoubts, Set<Doubt> consumerDoubts)
    {
        FlowConnection connection = new FlowConnection(
            new FlowLink(producer.flow(), producer.use(), endpoint, Direction.PRODUCES_TO, producerDoubts),
            new FlowLink(consumer.flow(), consumer.use(), endpoint, Direction.CONSUMES_FROM, consumerDoubts));
        downstream.get(producer.flow()).add(connection);
        upstream.get(consumer.flow()).add(connection);
    }

    /**
     * Whether a consumer can take the files a producer writes.
     *
     * @return what is uncertain about it, or empty when it cannot.
     */
    private static Optional<Set<Doubt>> doubtsAboutFiles(EndpointUse producer, EndpointUse consumer)
    {
        Endpoint to = producer.endpoint();
        Endpoint from = consumer.endpoint();
        if(!Objects.equals(to.location(), from.location())) {
            return Optional.empty();
        }

        Set<Doubt> doubts = EnumSet.noneOf(Doubt.class);
        if(!to.name().equals(from.name())) {
            if(!consumer.subdirectories() || !isInside(to.name(), from.name())) {
                return Optional.empty();
            }
            doubts.add(Doubt.SUBDIRECTORY);
        }
        if(!Objects.equals(producer.user(), consumer.user()) || to.location().startsWith(Endpoint.UNKNOWN_USER + "@")) {
            doubts.add(Doubt.OTHER_USER);
        }

        Optional<Boolean> takesTheFile = takesTheFile(producer, consumer);
        if(takesTheFile.isEmpty()) {
            doubts.add(Doubt.FILE_NAMES);
        }
        return takesTheFile.orElse(true) ? Optional.of(doubts) : Optional.empty();
    }

    /** Whether the consumer takes files of the name the producer writes, or empty when that is not known. */
    private static Optional<Boolean> takesTheFile(EndpointUse producer, EndpointUse consumer)
    {
        if(consumer.filePattern() != null && takesEveryName(consumer.filePattern())) {
            return Optional.of(true);
        }
        if(producer.fileName() == null || (consumer.fileName() == null && consumer.filePattern() == null)) {
            return Optional.empty();
        }
        return consumer.filePattern() == null ? Optional.of(consumer.fileName().equals(producer.fileName()))
            : EndpointRule.matchesExpression(consumer.filePattern(), producer.fileName());
    }

    /**
     * Whether a pattern of file, queue or topic names is one that every name matches.
     */
    static boolean takesEveryName(String pattern)
    {
        return EVERY_NAME.matcher(pattern).matches();
    }

    private static boolean isInside(String directory, String parent)
    {
        if(parent.equals(".")) {
            return !directory.startsWith("..");
        }
        return directory.startsWith(parent.endsWith("/") ? parent : parent + "/");
    }

    private static Set<Doubt> and(Set<Doubt> doubts, Doubt doubt)
    {
        Set<Doubt> all = EnumSet.of(doubt);
        all.addAll(doubts);
        return all;
    }

    private static List<Side> sides(Collection<SimplifiedFlow> flows, Function<SimplifiedFlow, List<EndpointUse>> uses)
    {
        return flows.stream().flatMap(flow -> uses.apply(flow).stream().map(use -> new Side(flow, use))).toList();
    }
}
