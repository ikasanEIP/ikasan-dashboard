package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Doubt;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.EndpointUse;
import org.ikasan.dashboard.business.stream.link.FlowConnection;
import org.ikasan.dashboard.business.stream.link.FlowLink;
import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.ikasan.dashboard.business.stream.link.SimplifiedFlow;
import org.ikasan.dashboard.business.stream.link.UnrecognisedComponent;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectionDetailsAdapter.Connection;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectionDetailsAdapter.Unrecognised;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;

import static org.junit.Assert.assertEquals;

public class ConnectionDetailsAdapterTest
{
    private static final Endpoint QUEUE = new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders");
    private static final Endpoint OUT = new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/out");

    private final ResourceBundle texts = ResourceBundle.getBundle("ikasanapp", Locale.ENGLISH);
    private final ConnectionDetailsAdapter adapter = new ConnectionDetailsAdapter(texts::getString);

    @Test
    public void aCertainConnectionSaysWhatTheFlowsShare()
    {
        assertEquals(new Connection("sales.Write", "queue orders on broker1:61616", "billing.Read", "Certain", "The configuration of both flows names it."),
            connection(EndpointUse.of(QUEUE), EndpointUse.of(QUEUE), QUEUE, Set.of(), Set.of()));

        assertEquals(new Connection("sales.Write", "directory /out on files1:22", "billing.Read", "Certain",
                "Both flows use this directory. User: ikasan. File written: orders.csv. Files taken: .*\\.csv."),
            connection(file("ikasan", "orders.csv", null, OUT), file("ikasan", null, ".*\\.csv", OUT), OUT, Set.of(), Set.of()));
    }

    @Test
    public void aSuggestedConnectionSaysWhatIsUncertain()
    {
        Endpoint unlocated = new Endpoint(EndpointType.QUEUE, null, "orders");
        assertReason("The configuration of sales.Write does not say on which server it is.",
            connection(EndpointUse.of(unlocated), EndpointUse.of(QUEUE), QUEUE, Set.of(Doubt.SERVER_NOT_NAMED), Set.of()));
        assertReason("The configuration of billing.Read does not say on which server it is.",
            connection(EndpointUse.of(QUEUE), EndpointUse.of(unlocated), QUEUE, Set.of(), Set.of(Doubt.SERVER_NOT_NAMED)));

        Endpoint otherServers = new Endpoint(EndpointType.QUEUE, "broker1:61616,broker2:61616", "orders");
        assertReason("Only some of the servers are the same: broker1:61616 and broker1:61616,broker2:61616.",
            connection(EndpointUse.of(QUEUE), EndpointUse.of(otherServers), QUEUE, Set.of(), Set.of(Doubt.SOME_SERVERS)));
        assertReason("The consumer takes every one whose name matches ord.*.",
            connection(EndpointUse.of(QUEUE), new EndpointUse(new Endpoint(EndpointType.QUEUE, "broker1:61616", "ord.*"), true, null, null, null, false),
                QUEUE, Set.of(), Set.of(Doubt.NAME_PATTERN)));

        assertReason("Both flows use this directory. The flows log in as different users, who may not see the same files: writer and reader. "
                + "Files taken: .*\\.csv. It is not known whether the producer writes files with such names.",
            connection(file("writer", null, null, OUT), file("reader", null, ".*\\.csv", OUT), OUT, Set.of(), Set.of(Doubt.OTHER_USER, Doubt.FILE_NAMES)));
        assertReason("The consumer takes files from / and the directories in it. It is not known whether both flows log in as the same user. "
                + "The configuration does not say which files the consumer takes.",
            connection(file(null, null, null, OUT), file("reader", null, null, new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/")), OUT,
                Set.of(), Set.of(Doubt.OTHER_USER, Doubt.FILE_NAMES, Doubt.SUBDIRECTORY)));
    }

    /** It tells the user what was looked for, when a connection they expect is not there. */
    @Test
    public void aPlaceWithoutAnotherFlowIsListed()
    {
        SimplifiedFlow start = new SimplifiedFlow("sales", "Pass On", List.of(file("ikasan", null, ".*", OUT)),
            List.of(EndpointUse.of(new Endpoint(new EndpointType("BUCKET"), "", "archive"))), List.of());

        assertEquals(List.of(
                new Connection("", "directory /out on files1:22", "sales.Pass On", "Not linked", "No flow was found on the other side. User: ikasan. Files taken: .*."),
                new Connection("sales.Pass On", "bucket archive", "", "Not linked", "No flow was found on the other side.")),
            adapter.connections(new ConnectedFlows(start, Set.of(start), List.of(), List.of(), Map.of())));
    }

    @Test
    public void aComponentThatIsNotRecognisedSaysWhatARuleNeeds()
    {
        SimplifiedFlow start = new SimplifiedFlow("sales", "Pass On", List.of(), List.of(), List.of(
            new UnrecognisedComponent("Feed", "com.acme.FeedConsumer", "com.acme.FeedConfiguration", List.of("feed", "host"), null, null),
            new UnrecognisedComponent("Upload", null, "org.ikasan.SftpProducerConfiguration", List.of("outputDirectory"), "sftp-producer", "outputDirectory"),
            new UnrecognisedComponent("Dev Null", "org.ikasan.DevNull", null, List.of(), null, null)));

        assertEquals(List.of(
                new Unrecognised("sales.Pass On", "Feed", "com.acme.FeedConsumer", "com.acme.FeedConfiguration", "feed, host", "There is no rule for this configuration."),
                new Unrecognised("sales.Pass On", "Upload", "", "org.ikasan.SftpProducerConfiguration", "outputDirectory",
                    "The configuration has no value for outputDirectory. Rule: sftp-producer."),
                new Unrecognised("sales.Pass On", "Dev Null", "org.ikasan.DevNull", "", "", "The dashboard has no configuration for it.")),
            adapter.unrecognised(new ConnectedFlows(start, Set.of(start), List.of(), List.of(), Map.of())));
    }

    private void assertReason(String reason, Connection connection)
    {
        assertEquals("Suggested", connection.certainty());
        assertEquals(reason, connection.reason());
    }

    private Connection connection(EndpointUse producer, EndpointUse consumer, Endpoint endpoint, Set<Doubt> producerDoubts, Set<Doubt> consumerDoubts)
    {
        SimplifiedFlow from = new SimplifiedFlow("sales", "Write", List.of(), List.of(producer), List.of());
        SimplifiedFlow to = new SimplifiedFlow("billing", "Read", List.of(consumer), List.of(), List.of());
        FlowConnection connection = new FlowConnection(new FlowLink(from, producer, endpoint, Direction.PRODUCES_TO, producerDoubts),
            new FlowLink(to, consumer, endpoint, Direction.CONSUMES_FROM, consumerDoubts));

        List<Connection> connections = adapter.connections(new ConnectedFlows(from, Set.of(from, to),
            new ArrayList<>(List.of(connection.producer(), connection.consumer())), List.of(connection), Map.of()));
        assertEquals("the flow's own place has a flow on the other side", 1, connections.size());
        return connections.getFirst();
    }

    private static EndpointUse file(String user, String name, String pattern, Endpoint location)
    {
        return new EndpointUse(location, false, user, name, pattern, false);
    }
}
