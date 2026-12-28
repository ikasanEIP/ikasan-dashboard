package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Doubt;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.EndpointUse;
import org.ikasan.dashboard.business.stream.link.FlowConnection;
import org.ikasan.dashboard.business.stream.link.FlowLink;
import org.ikasan.dashboard.business.stream.link.SimplifiedFlow;
import org.ikasan.dashboard.business.stream.link.UnrecognisedComponent;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/**
 * Puts into words, for the user of the business stream designer, why flows are connected and which consumers and producers
 * are not recognised.
 */
public class ConnectionDetailsAdapter
{
    private static final String NOBODY = "";

    private final UnaryOperator<String> translation;

    /**
     * A connection, or a place of the flow itself with no flow on the other side.
     *
     * @param from the producing flow, or empty.
     * @param through where the flows meet.
     * @param to the consuming flow, or empty.
     * @param certainty how sure it is.
     * @param reason why the flows are connected, and why it is uncertain.
     */
    public record Connection(String from, String through, String to, String certainty, String reason) {}

    /**
     * A consumer or producer whose endpoint is not recognised.
     */
    public record Unrecognised(String flow, String component, String componentClass, String configurationClass, String properties, String reason) {}

    /**
     * @param translation gives the text of a key of the translation files.
     */
    public ConnectionDetailsAdapter(UnaryOperator<String> translation)
    {
        this.translation = translation;
    }

    /**
     * @return the connections between the flows, then the places the start flow uses that no other flow does.
     */
    public List<Connection> connections(ConnectedFlows connectedFlows)
    {
        SimplifiedFlow start = connectedFlows.start();
        List<Connection> connections = new ArrayList<>(connectedFlows.connections().stream().map(this::connection).toList());

        start.consumesFrom().stream()
            .filter(use -> isAlone(use, connectedFlows.connections().stream().map(FlowConnection::consumer), start))
            .forEach(use -> connections.add(notLinked(NOBODY, use, start.qualifiedName())));
        start.producesTo().stream()
            .filter(use -> isAlone(use, connectedFlows.connections().stream().map(FlowConnection::producer), start))
            .forEach(use -> connections.add(notLinked(start.qualifiedName(), use, NOBODY)));

        return connections;
    }

    /**
     * @return the consumers and producers of the flows that are not recognised.
     */
    public List<Unrecognised> unrecognised(ConnectedFlows connectedFlows)
    {
        return connectedFlows.flows().stream().flatMap(flow -> flow.unrecognised().stream().map(component ->
            new Unrecognised(flow.qualifiedName(), component.name(), Objects.requireNonNullElse(component.componentClass(), ""),
                Objects.requireNonNullElse(component.configurationClass(), ""), String.join(", ", component.properties()), reason(component))))
            .toList();
    }

    private static boolean isAlone(EndpointUse use, Stream<FlowLink> links, SimplifiedFlow flow)
    {
        return links.noneMatch(link -> link.flow().equals(flow) && link.use().equals(use));
    }

    private Connection connection(FlowConnection connection)
    {
        return new Connection(connection.producer().flow().qualifiedName(), place(connection.endpoint()), connection.consumer().flow().qualifiedName(),
            text(connection.doubts().isEmpty() ? "label.link-certain" : "label.link-suggested"), String.join(" ", reasons(connection)));
    }

    private Connection notLinked(String from, EndpointUse use, String to)
    {
        List<String> reasons = new ArrayList<>(List.of(text("text.link-no-other-flow")));
        if(use.user() != null) {
            reasons.add(text("text.link-user", use.user()));
        }
        if(use.filePattern() != null) {
            reasons.add(text("text.link-files-taken", use.filePattern()));
        }
        if(use.fileName() != null) {
            reasons.add(text("text.link-file", use.fileName()));
        }
        return new Connection(from, place(use.endpoint()), to, text("label.link-none"), String.join(" ", reasons));
    }

    private String place(Endpoint endpoint)
    {
        return endpoint.location() == null || endpoint.location().isEmpty() ? text("text.endpoint", endpoint.type().label(), endpoint.name())
            : text("text.endpoint-on-server", endpoint.type().label(), endpoint.name(), endpoint.location());
    }

    private List<String> reasons(FlowConnection connection)
    {
        EndpointUse producer = connection.producer().use();
        EndpointUse consumer = connection.consumer().use();
        if(connection.endpoint().type().equals(EndpointType.FILE_LOCATION)) {
            return fileReasons(connection.doubts(), producer, consumer);
        }

        List<String> reasons = new ArrayList<>();
        Stream.of(connection.producer(), connection.consumer())
            .filter(link -> link.doubts().contains(Doubt.SERVER_NOT_NAMED) && !link.use().endpoint().isLocated())
            .forEach(link -> reasons.add(text("text.doubt-server-not-named", link.flow().qualifiedName())));
        if(connection.doubts().contains(Doubt.SOME_SERVERS)) {
            reasons.add(text("text.doubt-some-servers", producer.endpoint().location(), consumer.endpoint().location()));
        }
        if(connection.doubts().contains(Doubt.NAME_PATTERN)) {
            reasons.add(text("text.doubt-name-pattern", consumer.endpoint().name()));
        }
        return reasons.isEmpty() ? List.of(text("text.link-same-name")) : reasons;
    }

    private List<String> fileReasons(Set<Doubt> doubts, EndpointUse producer, EndpointUse consumer)
    {
        List<String> reasons = new ArrayList<>();
        reasons.add(doubts.contains(Doubt.SUBDIRECTORY) ? text("text.doubt-subdirectory", consumer.endpoint().name()) : text("text.link-same-directory"));

        if(!doubts.contains(Doubt.OTHER_USER)) {
            if(producer.user() != null) {
                reasons.add(text("text.link-user", producer.user()));
            }
        }
        else if(producer.user() != null && consumer.user() != null) {
            reasons.add(text("text.doubt-other-user", producer.user(), consumer.user()));
        }
        else {
            reasons.add(text("text.doubt-unknown-user"));
        }

        if(producer.fileName() != null) {
            reasons.add(text("text.link-file", producer.fileName()));
        }
        String taken = consumer.filePattern() != null ? consumer.filePattern() : consumer.fileName();
        reasons.add(taken == null ? text("text.doubt-files-not-known") : text("text.link-files-taken", taken));
        if(taken != null && doubts.contains(Doubt.FILE_NAMES)) {
            reasons.add(text("text.doubt-file-names"));
        }
        return reasons;
    }

    private String reason(UnrecognisedComponent component)
    {
        if(component.rule() != null) {
            return text("text.unrecognised-no-value", component.missing(), component.rule());
        }
        return text(component.configurationClass() == null && component.properties().isEmpty() ? "text.unrecognised-no-configuration"
            : "text.unrecognised-no-rule");
    }

    private String text(String key, Object... values)
    {
        return String.format(translation.apply(key), values);
    }
}
