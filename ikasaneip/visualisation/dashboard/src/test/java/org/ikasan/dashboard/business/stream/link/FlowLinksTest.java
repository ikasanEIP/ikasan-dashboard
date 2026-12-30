package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FlowLinksTest
{
    @Test
    public void flowsAreLinkedThroughAQueueOnTheSameBroker()
    {
        SimplifiedFlow intake = flow("Intake", null, queue("b1", "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));

        assertEquals(links("Dispatch <- orders@b1", "Intake -> orders@b1"), linksOf(connected(intake, intake, dispatch)));
        assertEquals(links("Dispatch <- orders@b1", "Intake -> orders@b1"), linksOf(connected(dispatch, intake, dispatch)));
    }

    @Test
    public void theSameNameOnAnotherBrokerIsNotLinked()
    {
        SimplifiedFlow intake = flow("Intake", null, queue("b1", "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b2", "orders"));

        ConnectedFlows connected = connected(intake, intake, dispatch);

        assertTrue(connected.isEmpty());
        assertEquals(Set.of(intake), connected.flows());
    }

    @Test
    public void aQueueAndATopicOfTheSameNameAreNotLinked()
    {
        SimplifiedFlow located = flow("Intake", null, queue("b1", "orders"));
        SimplifiedFlow unlocated = flow("Other Intake", null, queue(null, "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", new Endpoint(EndpointType.TOPIC, "b1", "orders"));

        assertTrue(connected(dispatch, located, unlocated, dispatch).isEmpty());
    }

    @Test
    public void aFlowIsLinkedThroughEachOfItsProducers()
    {
        SimplifiedFlow intake = flow("Intake", null, queue("b1", "orders"), queue("b1", "audit"), queue("b1", "unread"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));
        SimplifiedFlow audit = flow("Audit", queue("b1", "audit"));

        // nothing consumes "unread": it is not between two flows
        assertEquals(links("Intake -> orders@b1", "Dispatch <- orders@b1", "Intake -> audit@b1", "Audit <- audit@b1"),
            linksOf(connected(intake, intake, dispatch, audit)));
    }

    @Test
    public void linksAreFollowedUpstreamAndDownstreamButNotToSiblings()
    {
        SimplifiedFlow source = flow("Source", null, queue("b1", "in"));
        SimplifiedFlow start = flow("Start", queue("b1", "in"), queue("b1", "out"));
        SimplifiedFlow sibling = flow("Sibling", queue("b1", "in"));
        SimplifiedFlow target = flow("Target", queue("b1", "out"), queue("b1", "end"));
        SimplifiedFlow last = flow("Last", queue("b1", "end"));
        SimplifiedFlow otherSource = flow("Other Source", null, queue("b1", "out"));

        assertEquals(Set.of(source, start, target, last), connected(start, source, start, sibling, target, last, otherSource).flows());
    }

    @Test
    public void aLinkThatBypassesTheStartIsPartOfTheResult()
    {
        SimplifiedFlow source = flow("Source", null, queue("b1", "in"), queue("b1", "bypass"));
        SimplifiedFlow start = flow("Start", queue("b1", "in"), queue("b1", "bypass"));
        SimplifiedFlow target = flow("Target", queue("b1", "bypass"));

        assertEquals(links("Source -> in@b1", "Start <- in@b1", "Source -> bypass@b1", "Start -> bypass@b1", "Target <- bypass@b1"),
            linksOf(connected(start, source, start, target)));
    }

    @Test
    public void aCircleOfFlowsEnds()
    {
        SimplifiedFlow first = flow("First", queue("b1", "a"), queue("b1", "b"));
        SimplifiedFlow second = flow("Second", queue("b1", "b"), queue("b1", "a"));
        SimplifiedFlow retry = flow("Retry", queue("b1", "retry"), queue("b1", "retry"));

        assertEquals(Set.of(first, second), connected(first, first, second, retry).flows());
        assertEquals(links("First <- a@b1", "First -> b@b1", "Second <- b@b1", "Second -> a@b1"),
            linksOf(connected(first, first, second, retry)));
        assertEquals(links("Retry <- retry@b1", "Retry -> retry@b1"), linksOf(connected(retry, first, second, retry)));
    }

    @Test
    public void aQueueWithoutABrokerIsSuggestedOnTheBrokersThatHaveIt()
    {
        SimplifiedFlow intake = flow("Intake", null, queue(null, "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));
        SimplifiedFlow archive = flow("Archive", queue("b2", "orders"));

        assertEquals(links("Intake ~> orders@b1", "Dispatch <- orders@b1", "Intake ~> orders@b2", "Archive <- orders@b2"),
            linksOf(connected(intake, intake, dispatch, archive)));
    }

    @Test
    public void aQueueWhoseBrokerNoModuleKnowsIsSuggested()
    {
        SimplifiedFlow intake = flow("Intake", null, queue(null, "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue(null, "orders"));

        assertEquals(links("Intake ~> orders@null", "Dispatch <~ orders@null"), linksOf(connected(intake, intake, dispatch)));
    }

    @Test
    public void aConfirmedUseOfAnEndpointWinsOverASuggestedOne()
    {
        SimplifiedFlow intake = flow("Intake", null, queue(null, "orders"), queue("b1", "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));

        assertEquals(links("Intake -> orders@b1", "Dispatch <- orders@b1"), linksOf(connected(intake, intake, dispatch)));
        assertEquals(2, connected(intake, intake, dispatch).links().size());
    }

    @Test
    public void aConsumerThatTakesEveryFileOfADirectoryIsLinked()
    {
        for(String pattern : List.of(".*", ".+", "^.*$", "(.*)")) {
            assertEquals(Set.of(), doubts(file("/out", "ikasan", null), files("/out", "ikasan", pattern)), pattern);
        }
    }

    @Test
    public void aConsumerThatTakesFilesByNameIsLinkedByTheNameOfTheProducersFile()
    {
        assertEquals(Set.of(), doubts(file("/out", "ikasan", "orders.csv"), files("/out", "ikasan", ".*\\.csv")));
        assertNotLinked(file("/out", "ikasan", "orders.xml"), files("/out", "ikasan", ".*\\.csv"));
        // the pattern is for the whole name, as in ikasan
        assertNotLinked(file("/out", "ikasan", "orders.csv.tmp"), files("/out", "ikasan", ".*\\.csv"));

        // the consumer of a custom component can name one file
        assertEquals(Set.of(), doubts(file("/out", "ikasan", "orders.csv"), file("/out", "ikasan", "orders.csv")));
        assertNotLinked(file("/out", "ikasan", "orders.csv"), file("/out", "ikasan", "invoices.csv"));
    }

    @Test
    public void aConsumerThatTakesFilesByNameIsSuggestedWhenTheProducersNamesAreNotKnown()
    {
        assertEquals(Set.of(Doubt.FILE_NAMES), doubts(file("/out", "ikasan", null), files("/out", "ikasan", ".*\\.csv")));
        assertEquals(Set.of(Doubt.FILE_NAMES), doubts(file("/out", "ikasan", "orders.csv"), files("/out", "ikasan", null)));
        // not a regular expression: ikasan would not take any file with it, and the user should see the flows it is between
        assertEquals(Set.of(Doubt.FILE_NAMES), doubts(file("/out", "ikasan", "orders.csv"), files("/out", "ikasan", "*.csv")));
    }

    @Test
    public void filesOfAnotherUserAreSuggested()
    {
        assertEquals(Set.of(Doubt.OTHER_USER), doubts(file("/out", "writer", null), files("/out", "reader", ".*")));
        assertEquals(Set.of(Doubt.OTHER_USER), doubts(file("/out", null, null), files("/out", "reader", ".*")));
        assertEquals(Set.of(Doubt.OTHER_USER, Doubt.FILE_NAMES), doubts(file("/out", "writer", null), files("/out", "reader", ".*\\.csv")));

        Endpoint unknownHome = new Endpoint(EndpointType.FILE_LOCATION, "?@files1:22", "out");
        assertEquals(Set.of(Doubt.OTHER_USER), doubts(new EndpointUse(unknownHome, false, null, null, null, false),
            new EndpointUse(unknownHome, false, null, null, ".*", false)));
    }

    @Test
    public void aConsumerThatReadsSubdirectoriesIsSuggestedForThem()
    {
        EndpointUse everything = new EndpointUse(location("/out"), false, "ikasan", null, ".*", true);

        assertEquals(Set.of(), doubts(file("/out", "ikasan", null), everything));
        assertEquals(Set.of(Doubt.SUBDIRECTORY), doubts(file("/out/2026/orders", "ikasan", null), everything));
        assertNotLinked(file("/outbox", "ikasan", null), everything);
        assertNotLinked(file("/", "ikasan", null), everything);
        assertNotLinked(file("/out/2026", "ikasan", null), files("/out", "ikasan", ".*"));
        assertEquals(Set.of(Doubt.SUBDIRECTORY), doubts(file("/out", "ikasan", null), new EndpointUse(location("/"), false, "ikasan", null, ".*", true)));
    }

    /** Two flows that read one directory, each for its own files, are not both linked to a flow whose file is known. */
    @Test
    public void onlyTheConsumerOfAFileIsLinkedToItsProducer()
    {
        SimplifiedFlow writer = flow("Writer", List.of(), List.of(file("/out", "ikasan", "orders.csv")));
        SimplifiedFlow orders = flow("Orders", List.of(files("/out", "ikasan", "orders.*")), List.of());
        SimplifiedFlow invoices = flow("Invoices", List.of(files("/out", "ikasan", "invoices.*")), List.of());

        assertEquals(links("Writer -> /out@files1:22", "Orders <- /out@files1:22"), linksOf(connected(writer, writer, orders, invoices)));
        assertTrue(connected(invoices, writer, orders, invoices).isEmpty());
    }

    @Test
    public void topicsOnSomeOfTheSameServersAreSuggested()
    {
        EndpointType kafka = EndpointType.of("kafka-topic");
        EndpointUse producer = EndpointUse.of(new Endpoint(kafka, "k1:9092,k2:9092", "orders"));

        assertEquals(Set.of(), doubts(producer, EndpointUse.of(new Endpoint(kafka, "k1:9092,k2:9092", "orders"))));
        assertEquals(Set.of(Doubt.SOME_SERVERS), doubts(producer, EndpointUse.of(new Endpoint(kafka, "k2:9092,k3:9092", "orders"))));
        assertNotLinked(producer, EndpointUse.of(new Endpoint(kafka, "k3:9092", "orders")));
        assertNotLinked(producer, EndpointUse.of(new Endpoint(EndpointType.TOPIC, "k1:9092,k2:9092", "orders")));
    }

    @Test
    public void topicsNamedByAPatternAreSuggested()
    {
        EndpointUse producer = EndpointUse.of(new Endpoint(EndpointType.PULSAR_TOPIC, "p1:6650", "orders.new"));

        assertEquals(Set.of(Doubt.NAME_PATTERN), doubts(producer, pattern("p1:6650", "orders\\..*")));
        assertEquals(Set.of(Doubt.NAME_PATTERN, Doubt.SERVER_NOT_NAMED), doubts(producer, pattern(null, "orders\\..*")));
        assertNotLinked(producer, pattern("p1:6650", "invoices\\..*"));
        assertNotLinked(producer, pattern("p2:6650", "orders\\..*"));
    }

    @Test
    public void aConnectionSaysWhyItIsSuggested()
    {
        SimplifiedFlow intake = flow("Intake", null, queue(null, "orders"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));

        FlowConnection connection = connected(intake, intake, dispatch).connections().getFirst();

        assertEquals(List.of(intake, dispatch), List.of(connection.producer().flow(), connection.consumer().flow()));
        assertEquals(queue("b1", "orders"), connection.endpoint());
        assertEquals(queue(null, "orders"), connection.producer().use().endpoint());
        assertEquals(Set.of(Doubt.SERVER_NOT_NAMED), connection.doubts());
    }

    /** Those of flows that are not connected to the start too, as a diagram can have them. */
    @Test
    public void theEndpointsOfEachFlowAreGivenWhereItMeetsOthers()
    {
        SimplifiedFlow intake = flow("Intake", null, queue(null, "orders"), queue("b1", "unread"));
        SimplifiedFlow dispatch = flow("Dispatch", queue("b1", "orders"));
        SimplifiedFlow other = flow("Other", queue("b2", "other"));

        ConnectedFlows connected = connected(dispatch, intake, dispatch, other);

        assertEquals(Set.of("Intake", "Dispatch", "Other"),
            connected.endpoints().keySet().stream().map(name -> name.substring(name.indexOf('.') + 1)).collect(Collectors.toSet()));
        // its own configuration does not name the broker: the flow it meets does
        assertTrue(connected.endpoints().get(intake.qualifiedName()).contains(new FlowEndpoint(queue("b1", "orders"), Direction.PRODUCES_TO)));
        assertTrue(connected.endpoints().get(intake.qualifiedName()).contains(new FlowEndpoint(queue("b1", "unread"), Direction.PRODUCES_TO)));
        assertEquals(Set.of(new FlowEndpoint(queue("b1", "orders"), Direction.CONSUMES_FROM)), connected.endpoints().get(dispatch.qualifiedName()));
        assertEquals(Set.of(new FlowEndpoint(queue("b2", "other"), Direction.CONSUMES_FROM)), connected.endpoints().get(other.qualifiedName()));
    }

    /** What is uncertain about the connection of a flow with this producer and one with this consumer. */
    private static Set<Doubt> doubts(EndpointUse producer, EndpointUse consumer)
    {
        SimplifiedFlow from = flow("From", List.of(), List.of(producer));
        List<FlowConnection> connections = connected(from, from, flow("To", List.of(consumer), List.of())).connections();
        assertEquals(1, connections.size());
        assertEquals(producer.endpoint(), connections.getFirst().endpoint());
        return connections.getFirst().doubts();
    }

    private static void assertNotLinked(EndpointUse producer, EndpointUse consumer)
    {
        SimplifiedFlow from = flow("From", List.of(), List.of(producer));
        assertTrue(connected(from, from, flow("To", List.of(consumer), List.of())).isEmpty());
    }

    private static Endpoint location(String directory)
    {
        return new Endpoint(EndpointType.FILE_LOCATION, "files1:22", directory);
    }

    private static EndpointUse file(String directory, String user, String name)
    {
        return new EndpointUse(location(directory), false, user, name, null, false);
    }

    private static EndpointUse files(String directory, String user, String pattern)
    {
        return new EndpointUse(location(directory), false, user, null, pattern, false);
    }

    private static EndpointUse pattern(String server, String topics)
    {
        return new EndpointUse(new Endpoint(EndpointType.PULSAR_TOPIC, server, topics), true, null, null, null, false);
    }

    private static ConnectedFlows connected(SimplifiedFlow start, SimplifiedFlow... flows)
    {
        return new FlowLinks(Arrays.asList(flows)).connectedTo(start);
    }

    private static SimplifiedFlow flow(String name, Endpoint consumesFrom, Endpoint... producesTo)
    {
        return flow(name, consumesFrom == null ? List.of() : List.of(EndpointUse.of(consumesFrom)),
            Arrays.stream(producesTo).map(EndpointUse::of).toList());
    }

    private static SimplifiedFlow flow(String name, List<EndpointUse> consumesFrom, List<EndpointUse> producesTo)
    {
        return new SimplifiedFlow("orders", name, consumesFrom, producesTo, List.of());
    }

    private static Endpoint queue(String broker, String name)
    {
        return new Endpoint(EndpointType.QUEUE, broker, name);
    }

    private static Set<String> links(String... links)
    {
        return new TreeSet<>(Arrays.asList(links));
    }

    /** Each link as text: -> produces to, <- consumes from, with ~ when it is suggested. */
    private static Set<String> linksOf(ConnectedFlows connected)
    {
        return connected.links().stream().map(link -> {
            String line = link.certainty() == LinkCertainty.CONFIRMED ? "-" : "~";
            return link.flow().flowName() + (link.direction() == Direction.PRODUCES_TO ? " " + line + "> " : " <" + line + " ")
                + link.endpoint().name() + "@" + link.endpoint().location();
        }).collect(Collectors.toCollection(TreeSet::new));
    }
}
