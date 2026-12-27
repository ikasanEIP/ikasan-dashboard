package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.junit.Test;

import java.util.Arrays;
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
    public void aFileLocationIsSuggested()
    {
        Endpoint directory = new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/out");
        SimplifiedFlow writer = flow("Writer", null, directory);
        SimplifiedFlow reader = flow("Reader", directory);

        assertEquals(links("Writer ~> /out@files1:22", "Reader <~ /out@files1:22"), linksOf(connected(writer, writer, reader)));
    }

    private static ConnectedFlows connected(SimplifiedFlow start, SimplifiedFlow... flows)
    {
        return new FlowLinks(Arrays.asList(flows)).connectedTo(start);
    }

    private static SimplifiedFlow flow(String name, Endpoint consumesFrom, Endpoint... producesTo)
    {
        return new SimplifiedFlow("orders", name, consumesFrom, Set.of(producesTo));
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
