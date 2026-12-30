package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Doubt;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.EndpointUse;
import org.ikasan.dashboard.business.stream.link.FlowEndpoint;
import org.ikasan.dashboard.business.stream.link.FlowLink;
import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.ikasan.dashboard.business.stream.link.SimplifiedFlow;
import org.ikasan.designer.model.CanvasAdditions;
import org.ikasan.designer.model.CanvasAdditions.Icon;
import org.ikasan.designer.model.CanvasAdditions.Link;
import org.ikasan.designer.pallet.DesignerItemIdentifier;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class ConnectedFlowsCanvasAdapterTest
{
    private static final String START_ID = "FLOW:orders.Enrich:11111111-1111-4111-8111-111111111111";
    private static final String DRAWN_CHANNEL_ID = "MESSAGE_CHANNEL:orders.in:22222222-2222-4222-8222-222222222222";

    private static final Endpoint IN = new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders.in");
    private static final Endpoint OUT = new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders.out");

    private static final SimplifiedFlow INTAKE = flow("intake", "Receive", null, IN);
    private static final SimplifiedFlow ENRICH = flow("orders", "Enrich", IN, OUT);
    private static final SimplifiedFlow DISPATCH = flow("dispatch", "Send", OUT);

    /** intake.Receive -> orders.in -> orders.Enrich -> orders.out -> dispatch.Send */
    private static final ConnectedFlows CHAIN = connected(ENRICH, List.of(INTAKE, ENRICH, DISPATCH),
        link(INTAKE, IN, Direction.PRODUCES_TO), link(ENRICH, IN, Direction.CONSUMES_FROM),
        link(ENRICH, OUT, Direction.PRODUCES_TO), link(DISPATCH, OUT, Direction.CONSUMES_FROM));

    @Test
    public void theFlowsAndEndpointsAreAddedInTheDirectionOfTheData()
    {
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(icon(START_ID, 2000, 500)));

        Icon intake = icon(additions, "intake.Receive");
        Icon in = icon(additions, "orders.in");
        Icon out = icon(additions, "orders.out");
        Icon dispatch = icon(additions, "dispatch.Send");
        assertEquals(4, additions.icons().size());
        assertTrue(intake.x() < in.x() && in.x() < 2000 && 2000 < out.x() && out.x() < dispatch.x());
        // what is on the diagram stays where it is, and a straight line is laid out as one
        assertEquals(0, additions.moveX(), 0);
        assertEquals(0, additions.moveY(), 0);
        additions.icons().forEach(icon -> assertEquals(icon.label(), 500, icon.y(), 0.5));

        assertEquals(Set.of(new Link(intake.identifier(), in.identifier(), false), new Link(in.identifier(), START_ID, false),
            new Link(START_ID, out.identifier(), false), new Link(out.identifier(), dispatch.identifier(), false)),
            Set.copyOf(additions.links()));
        assertEquals("frontend/images/flow.png", intake.image());
        assertEquals("frontend/images/message-channel.png", in.image());
    }

    /** What reads saved streams takes an identifier apart at its colons. */
    @Test
    public void theIdentifiersAreOnesTheSavedFormatHas()
    {
        Endpoint directory = new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "C:/orders");
        SimplifiedFlow writer = flow("files", "Write", null, directory);
        ConnectedFlows connectedFlows = connected(writer, List.of(writer, flow("files", "Read", directory)),
            link(writer, directory, Direction.PRODUCES_TO), link(flow("files", "Read", directory), directory, Direction.CONSUMES_FROM));

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(icon(START_ID, 500, 500)));

        DesignerItemIdentifier flow = DesignerItemIdentifier.getIdentifier(icon(additions, "files.Read").identifier());
        assertEquals("FLOW", flow.getType());
        assertEquals("files.Read", flow.getName());
        Icon location = icon(additions, "C:/orders");
        DesignerItemIdentifier channel = DesignerItemIdentifier.getIdentifier(location.identifier());
        assertEquals("MESSAGE_CHANNEL", channel.getType());
        assertEquals("C_/orders", channel.getName());
        assertEquals("frontend/images/file-location.png", location.image());
    }

    /** A diagram is moved to environments with other servers, and must not say where it was made. */
    @Test
    public void nothingThatIsAddedSaysWhichServerItIsOn()
    {
        Endpoint otherBroker = new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders.out");
        SimplifiedFlow enrich = flow("orders", "Enrich", IN, OUT, otherBroker);
        SimplifiedFlow audit = flow("audit", "Record", otherBroker);
        ConnectedFlows connectedFlows = connected(enrich, List.of(enrich, DISPATCH, audit),
            link(enrich, OUT, Direction.PRODUCES_TO), link(DISPATCH, OUT, Direction.CONSUMES_FROM),
            link(enrich, otherBroker, Direction.PRODUCES_TO), link(audit, otherBroker, Direction.CONSUMES_FROM));

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(icon(START_ID, 500, 500)));
        CanvasAdditions again = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(icon(START_ID, 500, 500)));

        List<Icon> queues = icons(additions, "orders.out");
        assertEquals(2, queues.size());
        assertFalse(queues.get(0).identifier().equals(queues.get(1).identifier()));
        assertFalse(additions.toString(), additions.toString().contains("broker"));
        // nor by an identifier made from the server
        icons(again, "orders.out").forEach(queue -> assertTrue(queues.stream().noneMatch(first -> first.identifier().equals(queue.identifier()))));
    }

    /** The same modules, with another broker. */
    @Test
    public void whatIsOnADiagramFromAnotherEnvironmentIsNotAddedAgain()
    {
        JSONObject start = icon(START_ID, 500, 500);
        CanvasAdditions there = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(start));

        CanvasAdditions here = ConnectedFlowsCanvasAdapter.toAdditions(chainOn("broker2:61616"), START_ID, diagram(there, start));

        assertTrue(here.icons() + "", here.icons().isEmpty());
        assertTrue(here.links() + "", here.links().isEmpty());
    }

    /** Endpoints used to have an identifier made from their server, and labels with it. */
    @Test
    public void whatWasAddedWithTheServerInItsIdentifierIsNotAddedAgain()
    {
        String in = "MESSAGE_CHANNEL:orders.in:0f66e3e2-0656-313f-aeef-7984f1bde60c";
        String intake = "FLOW:intake.Receive:33333333-3333-4333-8333-333333333333";
        JSONObject[] saved = {icon(intake, 100, 500), icon(in, 300, 500), icon(START_ID, 500, 500), connection(intake, in), connection(in, START_ID)};

        for(String broker : List.of("broker1:61616", "broker2:61616")) {
            CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(chainOn(broker), START_ID, diagram(saved));

            assertEquals(broker, Set.of("orders.out", "dispatch.Send"), labels(additions));
            assertEquals(broker, 2, additions.links().size());
        }
    }

    @Test
    public void onlyWhatIsMissingIsAddedToADiagramFromAnotherEnvironment()
    {
        JSONObject start = icon(START_ID, 500, 500);
        CanvasAdditions there = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(start));
        Endpoint in = new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders.in");
        SimplifiedFlow enrich = flow("orders", "Enrich", in);
        SimplifiedFlow resend = flow("support", "Resend", null, in);
        SimplifiedFlow intake = flow("intake", "Receive", null, in);
        ConnectedFlows connectedFlows = connected(enrich, List.of(intake, enrich, resend), link(intake, in, Direction.PRODUCES_TO),
            link(resend, in, Direction.PRODUCES_TO), link(enrich, in, Direction.CONSUMES_FROM));

        CanvasAdditions here = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(there, start));

        assertEquals(Set.of("support.Resend"), labels(here));
        assertEquals(List.of(new Link(icon(here, "support.Resend").identifier(), icon(there, "orders.in").identifier(), false)), here.links());
    }

    /** orders.Enrich writes to a queue orders.out on two brokers: dispatch reads the one, audit the other. */
    @Test
    public void queuesOfOneNameAreToldApartByTheirFlows()
    {
        JSONObject start = icon(START_ID, 500, 500);
        CanvasAdditions there = ConnectedFlowsCanvasAdapter.toAdditions(twoQueuesOfOneName("a:1", "b:1", false), START_ID, diagram(start));

        // the brokers have other names, and the one that came first comes last
        CanvasAdditions here = ConnectedFlowsCanvasAdapter.toAdditions(twoQueuesOfOneName("z:1", "y:1", true), START_ID, diagram(there, start));

        assertEquals(Set.of("billing.Charge"), labels(here));
        String queueOfDispatch = there.links().stream().filter(link -> link.target().equals(icon(there, "dispatch.Send").identifier()))
            .findFirst().orElseThrow().source();
        assertEquals(List.of(new Link(queueOfDispatch, icon(here, "billing.Charge").identifier(), false)), here.links());
    }

    /** With the same flow on both sides, only the direction of the connections says which queue is which. */
    @Test
    public void queuesOfOneNameAreToldApartByTheDirectionOfTheData()
    {
        String read = "MESSAGE_CHANNEL:orders:44444444-4444-4444-8444-444444444444";
        String written = "MESSAGE_CHANNEL:orders:55555555-5555-4555-8555-555555555555";
        Endpoint from = new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders");
        Endpoint to = new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders");
        SimplifiedFlow bridge = flow("orders", "Enrich", from, to);
        SimplifiedFlow writer = flow("intake", "Receive", null, from);
        SimplifiedFlow reader = flow("dispatch", "Send", to);
        ConnectedFlows connectedFlows = connected(bridge, List.of(writer, bridge, reader), link(writer, from, Direction.PRODUCES_TO),
            link(bridge, from, Direction.CONSUMES_FROM), link(bridge, to, Direction.PRODUCES_TO), link(reader, to, Direction.CONSUMES_FROM));

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(icon(written, 800, 500),
            icon(read, 200, 500), icon(START_ID, 500, 500), connection(START_ID, written), connection(read, START_ID)));

        assertEquals(Set.of(new Link(icon(additions, "intake.Receive").identifier(), read, false),
            new Link(written, icon(additions, "dispatch.Send").identifier(), false)), Set.copyOf(additions.links()));
    }

    /** A wrong connection would be worse than a second icon. */
    @Test
    public void aChannelThatCouldBeEitherOfTwoEndpointsIsNotUsed()
    {
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(twoQueuesOfOneName("a:1", "b:1", false), START_ID,
            diagram(icon(START_ID, 500, 500), icon("MESSAGE_CHANNEL:orders.out:44444444-4444-4444-8444-444444444444", 800, 500),
                connection(START_ID, "MESSAGE_CHANNEL:orders.out:44444444-4444-4444-8444-444444444444")));

        assertEquals(2, icons(additions, "orders.out").size());
    }

    /** One that is gone, is of a module the user may not see, or uses nothing of that name now. */
    @Test
    public void aFlowThatIsNotKnownSaysNothingAboutAChannel()
    {
        String gone = "FLOW:old.Gone:66666666-6666-4666-8666-666666666666";

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(icon(START_ID, 2000, 500),
            icon(DRAWN_CHANNEL_ID, 1500, 500), icon(gone, 1000, 500), connection(gone, DRAWN_CHANNEL_ID)));

        assertEquals(Set.of("intake.Receive", "orders.out", "dispatch.Send"), labels(additions));
        assertTrue(additions.links().contains(new Link(DRAWN_CHANNEL_ID, START_ID, false)));
    }

    @Test
    public void whatIsOnTheDiagramIsNotAddedAgain()
    {
        JSONObject start = icon(START_ID, 500, 500);
        CanvasAdditions first = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(start));

        CanvasAdditions second = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(first, start));

        assertTrue(second.icons().isEmpty());
        assertTrue(second.links().isEmpty());
    }

    @Test
    public void aFlowOnTheDiagramIsConnectedWhereItIs()
    {
        String dispatch = "FLOW:dispatch.Send:33333333-3333-4333-8333-333333333333";

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID,
            diagram(icon(START_ID, 2000, 500), icon(dispatch, 100, 900)));

        assertTrue(additions.icons().stream().noneMatch(icon -> icon.label().equals("dispatch.Send")));
        assertTrue(additions.links().contains(new Link(icon(additions, "orders.out").identifier(), dispatch, false)));
    }

    @Test
    public void aChannelTheUserDrewIsUsedForTheEndpointOfItsName()
    {
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID,
            diagram(icon(START_ID, 2000, 500), icon(DRAWN_CHANNEL_ID, 1500, 500), connection(DRAWN_CHANNEL_ID, START_ID)));

        assertEquals(3, additions.icons().size());
        assertTrue(additions.links().contains(new Link(icon(additions, "intake.Receive").identifier(), DRAWN_CHANNEL_ID, false)));
        assertFalse("the connection the user drew is there already",
            additions.links().contains(new Link(DRAWN_CHANNEL_ID, START_ID, false)));
    }

    /** From its end to its start, with the arrow on the other side. */
    @Test
    public void aConnectionTheUserDrewBackwardsCounts()
    {
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID,
            diagram(icon(START_ID, 2000, 500), icon(DRAWN_CHANNEL_ID, 1500, 500), connection(START_ID, DRAWN_CHANNEL_ID)));

        assertEquals(3, additions.links().size());
        assertFalse(additions.links().contains(new Link(DRAWN_CHANNEL_ID, START_ID, false)));
    }

    @Test
    public void endpointsOfTheSameNameAreKeptApart()
    {
        Endpoint otherBroker = new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders.in");
        Endpoint topic = new Endpoint(EndpointType.TOPIC, null, "orders.in");
        SimplifiedFlow copy = flow("copy", "Copy", IN, otherBroker, topic);
        SimplifiedFlow reader = flow("copy", "Read", otherBroker);
        SimplifiedFlow listener = flow("copy", "Listen", topic);
        ConnectedFlows connectedFlows = connected(copy, List.of(INTAKE, copy, reader, listener),
            link(INTAKE, IN, Direction.PRODUCES_TO), link(copy, IN, Direction.CONSUMES_FROM),
            link(copy, otherBroker, Direction.PRODUCES_TO), link(reader, otherBroker, Direction.CONSUMES_FROM),
            link(copy, topic, Direction.PRODUCES_TO), link(listener, topic, Direction.CONSUMES_FROM));

        // which of the three the user's channel stands for is not known
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID,
            diagram(icon(START_ID, 2000, 500), icon(DRAWN_CHANNEL_ID, 1500, 100)));

        List<Icon> queues = icons(additions, "orders.in (queue)");
        assertEquals(2, queues.size());
        Set<String> identifiers = Set.of(queues.get(0).identifier(), queues.get(1).identifier(), icon(additions, "orders.in (topic)").identifier());
        assertFalse(identifiers.contains(DRAWN_CHANNEL_ID));
    }

    /** dispatch.Send reads from another broker now, while orders.Enrich still writes to the one before. */
    @Test
    public void anEndpointAddedBeforeIsNotUsedForAnotherOfItsName()
    {
        JSONObject start = icon(START_ID, 500, 500);
        CanvasAdditions first = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(start));
        Endpoint otherBroker = new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders.out");
        SimplifiedFlow dispatchElsewhere = flow("dispatch", "Send", otherBroker);
        SimplifiedFlow archive = flow("archive", "Copy", null, otherBroker);
        ConnectedFlows elsewhere = connected(dispatchElsewhere, List.of(archive, dispatchElsewhere), List.of(ENRICH, INTAKE),
            link(archive, otherBroker, Direction.PRODUCES_TO), link(dispatchElsewhere, otherBroker, Direction.CONSUMES_FROM));

        CanvasAdditions second = ConnectedFlowsCanvasAdapter.toAdditions(elsewhere, icon(first, "dispatch.Send").identifier(),
            diagram(first, start));

        assertEquals(2, second.icons().size());
        assertFalse(icon(first, "orders.out").identifier().equals(icon(second, "orders.out").identifier()));
    }

    @Test
    public void aSuggestedLinkIsMarked()
    {
        FlowLink suggestion = new FlowLink(DISPATCH, EndpointUse.of(OUT), OUT, Direction.CONSUMES_FROM, Set.of(Doubt.SERVER_NOT_NAMED));
        ConnectedFlows connectedFlows = connected(ENRICH, List.of(ENRICH, DISPATCH), link(ENRICH, OUT, Direction.PRODUCES_TO), suggestion);

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID, diagram(icon(START_ID, 500, 500)));

        String out = icon(additions, "orders.out").identifier();
        assertEquals(Set.of(new Link(START_ID, out, false), new Link(out, icon(additions, "dispatch.Send").identifier(), true)),
            Set.copyOf(additions.links()));
    }

    /** The canvas starts at 0,0, and nothing can be left of it or above it. */
    @Test
    public void theDiagramMakesRoomForWhatWouldBeOffTheCanvas()
    {
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, diagram(icon(START_ID, 30, 5)));

        assertTrue(additions.moveX() > 0);
        assertTrue(additions.moveY() > 0);
        additions.icons().forEach(icon -> assertTrue(icon + "", icon.x() >= 0 && icon.y() >= 0));
        assertTrue(icon(additions, "orders.in").x() < 30 + additions.moveX());
        assertTrue(30 + additions.moveX() < icon(additions, "orders.out").x());
        // on the line of the flow that moved
        assertEquals(5 + additions.moveY(), icon(additions, "orders.in").y(), 0.5);
    }

    @Test
    public void nothingIsPutOnTopOfAnythingElse()
    {
        // everything right of the start, where the endpoint and the flow downstream belong, is taken
        JSONObject inTheWay = figure("draw2d.shape.composite.Group", "group", 700, 450, 900, 200);
        // a shape the user drew around the diagram is not in the way
        JSONObject frame = figure("draw2d.shape.basic.Rectangle", "frame", 0, 0, 5000, 5000);

        SimplifiedFlow second = flow("dispatch", "Copy", OUT);
        SimplifiedFlow third = flow("dispatch", "Audit", OUT);
        ConnectedFlows connectedFlows = connected(ENRICH, List.of(ENRICH, DISPATCH, second, third),
            link(ENRICH, OUT, Direction.PRODUCES_TO), link(DISPATCH, OUT, Direction.CONSUMES_FROM),
            link(second, OUT, Direction.CONSUMES_FROM), link(third, OUT, Direction.CONSUMES_FROM));
        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, START_ID,
            diagram(icon(START_ID, 500, 500), inTheWay, frame));

        List<Rectangle2D> places = new ArrayList<>(List.of(new Rectangle2D.Double(500, 500, 95, 63), new Rectangle2D.Double(700, 450, 900, 200)));
        assertEquals(4, additions.icons().size());
        additions.icons().forEach(icon -> {
            Rectangle2D place = new Rectangle2D.Double(icon.x(), icon.y(), icon.width(), icon.height());
            places.forEach(other -> assertFalse(icon + " covers " + other, other.intersects(place)));
            places.add(place);
            assertTrue("below the canvas's top", icon.y() < 2000);
        });
    }

    @Test
    public void aCircleOfFlowsIsLaidOut()
    {
        SimplifiedFlow back = flow("dispatch", "Return", OUT, IN);
        ConnectedFlows circle = connected(ENRICH, List.of(ENRICH, back),
            link(ENRICH, IN, Direction.CONSUMES_FROM), link(ENRICH, OUT, Direction.PRODUCES_TO),
            link(back, OUT, Direction.CONSUMES_FROM), link(back, IN, Direction.PRODUCES_TO));

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(circle, START_ID, diagram(icon(START_ID, 500, 500)));

        assertEquals(3, additions.icons().size());
        assertEquals(4, additions.links().size());
    }

    /** A flow that puts what it cannot handle back on its own queue. */
    @Test
    public void aFlowThatFeedsItselfIsConnectedBothWays()
    {
        SimplifiedFlow retry = flow("orders", "Enrich", IN, IN);
        ConnectedFlows itself = connected(retry, List.of(retry),
            link(retry, IN, Direction.CONSUMES_FROM), link(retry, IN, Direction.PRODUCES_TO));

        CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(itself, START_ID,
            diagram(icon(START_ID, 500, 500), icon(DRAWN_CHANNEL_ID, 200, 500), connection(DRAWN_CHANNEL_ID, START_ID)));

        assertTrue(additions.icons().isEmpty());
        assertEquals(List.of(new Link(START_ID, DRAWN_CHANNEL_ID, false)), additions.links());
    }

    @Test
    public void theStartHasToBeOnTheDiagram()
    {
        assertThrows(IllegalArgumentException.class, () -> ConnectedFlowsCanvasAdapter.toAdditions(CHAIN, START_ID, "[]"));
    }

    @Test
    public void onlyAFlowHasAFlowName()
    {
        assertEquals(Optional.of("orders.Enrich"), ConnectedFlowsCanvasAdapter.flowName(START_ID));
        assertEquals(Optional.of("orders.Enrich: again"), ConnectedFlowsCanvasAdapter.flowName("FLOW:orders.Enrich: again:uuid"));
        Arrays.asList(DRAWN_CHANNEL_ID, "", "FLOW", "FLOW:orders.Enrich", "95a1b61d-9217-ec43-b64a-6aa616d4c366")
            .forEach(identifier -> assertEquals(identifier, Optional.empty(), ConnectedFlowsCanvasAdapter.flowName(identifier)));
    }

    // helpers

    private static SimplifiedFlow flow(String module, String name, Endpoint consumesFrom, Endpoint... producesTo)
    {
        return new SimplifiedFlow(module, name, consumesFrom == null ? List.of() : List.of(EndpointUse.of(consumesFrom)),
            Arrays.stream(producesTo).map(EndpointUse::of).toList(), List.of());
    }

    private static FlowLink link(SimplifiedFlow flow, Endpoint endpoint, Direction direction)
    {
        return new FlowLink(flow, EndpointUse.of(endpoint), endpoint, direction, Set.of());
    }

    /** The flows of {@link #CHAIN}, on another broker. */
    private static ConnectedFlows chainOn(String broker)
    {
        Endpoint in = new Endpoint(EndpointType.QUEUE, broker, "orders.in");
        Endpoint out = new Endpoint(EndpointType.QUEUE, broker, "orders.out");
        SimplifiedFlow intake = flow("intake", "Receive", null, in);
        SimplifiedFlow enrich = flow("orders", "Enrich", in, out);
        SimplifiedFlow dispatch = flow("dispatch", "Send", out);
        return connected(enrich, List.of(intake, enrich, dispatch), link(intake, in, Direction.PRODUCES_TO), link(enrich, in, Direction.CONSUMES_FROM),
            link(enrich, out, Direction.PRODUCES_TO), link(dispatch, out, Direction.CONSUMES_FROM));
    }

    /** orders.Enrich writes to orders.out on two brokers. When there is billing, it reads the same one as dispatch. */
    private static ConnectedFlows twoQueuesOfOneName(String brokerOfDispatch, String brokerOfAudit, boolean withBilling)
    {
        Endpoint one = new Endpoint(EndpointType.QUEUE, brokerOfDispatch, "orders.out");
        Endpoint other = new Endpoint(EndpointType.QUEUE, brokerOfAudit, "orders.out");
        SimplifiedFlow enrich = flow("orders", "Enrich", null, other, one);
        SimplifiedFlow dispatch = flow("dispatch", "Send", one);
        SimplifiedFlow audit = flow("audit", "Record", other);
        SimplifiedFlow billing = flow("billing", "Charge", one);
        List<FlowLink> links = new ArrayList<>(List.of(link(enrich, other, Direction.PRODUCES_TO), link(audit, other, Direction.CONSUMES_FROM),
            link(enrich, one, Direction.PRODUCES_TO), link(dispatch, one, Direction.CONSUMES_FROM)));
        if(withBilling) {
            links.add(link(billing, one, Direction.CONSUMES_FROM));
        }
        return connected(enrich, withBilling ? List.of(enrich, dispatch, audit, billing) : List.of(enrich, dispatch, audit), links.toArray(FlowLink[]::new));
    }

    private static ConnectedFlows connected(SimplifiedFlow start, List<SimplifiedFlow> flows, FlowLink... links)
    {
        return connected(start, flows, List.of(), links);
    }

    /** @param others flows the user may see that are not connected to the start. */
    private static ConnectedFlows connected(SimplifiedFlow start, List<SimplifiedFlow> flows, List<SimplifiedFlow> others, FlowLink... links)
    {
        Map<String, Set<FlowEndpoint>> endpoints = new HashMap<>();
        Stream.concat(flows.stream(), others.stream()).forEach(flow -> {
            Set<FlowEndpoint> used = endpoints.computeIfAbsent(flow.qualifiedName(), name -> new LinkedHashSet<>());
            flow.producesTo().forEach(use -> used.add(new FlowEndpoint(use.endpoint(), Direction.PRODUCES_TO)));
            flow.consumesFrom().forEach(use -> used.add(new FlowEndpoint(use.endpoint(), Direction.CONSUMES_FROM)));
        });
        return new ConnectedFlows(start, new LinkedHashSet<>(flows), List.of(links), List.of(), endpoints);
    }

    private static List<Icon> icons(CanvasAdditions additions, String label)
    {
        return additions.icons().stream().filter(icon -> icon.label().equals(label)).toList();
    }

    private static Set<String> labels(CanvasAdditions additions)
    {
        return additions.icons().stream().map(Icon::label).collect(Collectors.toSet());
    }

    private static Icon icon(CanvasAdditions additions, String label)
    {
        return additions.icons().stream().filter(icon -> icon.label().equals(label)).findFirst()
            .orElseThrow(() -> new AssertionError("no icon labelled " + label + " in " + additions.icons()));
    }

    private static String diagram(JSONObject... figures)
    {
        return new JSONArray(figures).toString();
    }

    /** The diagram with what was added to it. */
    private static String diagram(CanvasAdditions added, JSONObject... figures)
    {
        List<JSONObject> all = new ArrayList<>(List.of(figures));
        added.icons().forEach(icon -> all.add(icon(icon.identifier(), icon.x(), icon.y())));
        added.links().forEach(link -> all.add(connection(link.source(), link.target())));
        return new JSONArray(all).toString();
    }

    private static JSONObject icon(String identifier, double x, double y)
    {
        return figure("draw2d.shape.basic.Image", identifier, x, y, 95, 63);
    }

    private static JSONObject figure(String type, String identifier, double x, double y, double width, double height)
    {
        return new JSONObject().put("type", type).put("id", identifier).put("x", x).put("y", y).put("width", width).put("height", height);
    }

    private static JSONObject connection(String source, String target)
    {
        return new JSONObject().put("type", "draw2d.Connection").put("id", source + target)
            .put("source", new JSONObject().put("node", source).put("port", "hybrid4"))
            .put("target", new JSONObject().put("node", target).put("port", "hybrid1"));
    }
}
