package org.ikasan.dashboard.ui.visualisation.adapter.service;

import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.model.mxGeometry;
import com.mxgraph.model.mxICell;
import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.FlowEndpoint;
import org.ikasan.dashboard.business.stream.link.FlowLink;
import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.ikasan.dashboard.business.stream.link.LinkCertainty;
import org.ikasan.dashboard.ui.visualisation.util.BusinessStreamItemTypes;
import org.ikasan.designer.model.CanvasAdditions;
import org.ikasan.designer.pallet.DesignerItemIdentifier;
import org.jgrapht.ext.JGraphXAdapter;
import org.jgrapht.graph.DefaultDirectedGraph;
import org.jgrapht.graph.DefaultEdge;
import org.json.JSONArray;
import org.json.JSONObject;

import javax.swing.SwingConstants;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Works out what the business stream designer has to add to a diagram to show a flow's connected flows: the flows and
 * endpoints the diagram does not have yet, the connections between them, and where to put them.
 * <p>
 * What is on the diagram stays as it is. A flow on the diagram is recognised by its module and name, and an endpoint by its
 * name and the flows it is connected to. Users move saved diagrams to environments where the same modules use other
 * servers, so nothing that is added here says which server an endpoint is on.
 */
public class ConnectedFlowsCanvasAdapter
{
    static final int ICON_WIDTH = 95;
    static final int ICON_HEIGHT = 63;

    private static final String FLOW_IMAGE = "frontend/images/flow.png";
    private static final String CHANNEL_IMAGE = "frontend/images/message-channel.png";
    private static final String FILE_LOCATION_IMAGE = "frontend/images/file-location.png";

    /** The room a label needs: the designer writes it 10 below the icon in 14pt Roboto Mono. */
    private static final double LABEL_CHARACTER_WIDTH = 11.3;
    private static final int LABEL_HEIGHT = 40;

    private static final int GAP_BETWEEN_ROWS = 30;
    private static final int GAP_BETWEEN_COLUMNS = 90;
    private static final int MARGIN = 20;

    private ConnectedFlowsCanvasAdapter() {}

    /**
     * The flow an item of the diagram stands for.
     *
     * @param identifier the item's identifier.
     * @return the flow's name, {@code <module>.<flow>}, or empty when the item is not a flow.
     */
    public static Optional<String> flowName(String identifier)
    {
        return Item.of(identifier)
            .filter(item -> item.type().equals(BusinessStreamItemTypes.FLOW.name()))
            .map(Item::name);
    }

    /**
     * Work out what to add.
     *
     * @param connectedFlows the flows to show, and the links between them.
     * @param startIdentifier the identifier of the item on the diagram the connected flows are for. It keeps its place, and
     *                        the others are laid out around it.
     * @param diagram the diagram's JSON.
     * @return the additions, with no icons and no links when the diagram has everything already.
     */
    public static CanvasAdditions toAdditions(ConnectedFlows connectedFlows, String startIdentifier, String diagram)
    {
        Diagram existing = Diagram.of(diagram);
        Rectangle2D start = existing.icons.get(startIdentifier);
        if(start == null) {
            throw new IllegalArgumentException("The diagram has no item " + startIdentifier);
        }

        Map<Object, Node> nodes = nodes(connectedFlows, startIdentifier, existing);
        List<CanvasAdditions.Link> links = links(connectedFlows, nodes);
        List<CanvasAdditions.Link> newLinks = links.stream()
            .filter(link -> !existing.isConnected(link, links))
            .toList();
        List<Node> newNodes = nodes.values().stream().filter(node -> !node.exists()).toList();

        Map<Node, Rectangle2D> places = place(nodes.values(), newNodes, links, nodes.get(connectedFlows.start()), start, existing);

        // the canvas starts at 0,0: when something would be left of it or above it, the whole diagram makes room
        double moveX = Math.ceil(Math.max(0, MARGIN - places.values().stream().mapToDouble(Rectangle2D::getX).min().orElse(MARGIN)));
        double moveY = Math.ceil(Math.max(0, MARGIN - places.values().stream().mapToDouble(Rectangle2D::getY).min().orElse(MARGIN)));

        List<CanvasAdditions.Icon> icons = newNodes.stream()
            .map(node -> new CanvasAdditions.Icon(node.identifier(), node.image(), node.label(),
                places.get(node).getCenterX() - (ICON_WIDTH / 2d) + moveX, places.get(node).getY() + moveY, ICON_WIDTH, ICON_HEIGHT))
            .toList();

        return new CanvasAdditions(moveX, moveY, icons, newLinks);
    }

    /** The flows and endpoints, each with its identifier on the diagram: the one it has there, or a new one. */
    private static Map<Object, Node> nodes(ConnectedFlows connectedFlows, String startIdentifier, Diagram existing)
    {
        Map<Object, Node> nodes = new LinkedHashMap<>();
        connectedFlows.flows().forEach(flow -> {
            Optional<String> identifier = flow.equals(connectedFlows.start()) ? Optional.of(startIdentifier)
                : existing.findFlow(flow.qualifiedName());
            nodes.put(flow, new Node(identifier.orElseGet(() -> newIdentifier(BusinessStreamItemTypes.FLOW, flow.qualifiedName())),
                FLOW_IMAGE, flow.qualifiedName(), identifier.isPresent()));
        });

        Set<Endpoint> endpoints = new LinkedHashSet<>();
        connectedFlows.links().forEach(link -> endpoints.add(link.endpoint()));
        Map<Endpoint, Match> channels = channels(endpoints, connectedFlows.endpoints(), existing);
        Set<Endpoint> onTheDiagram = new HashSet<>(endpoints);
        existing.flowNames().forEach(flow -> connectedFlows.endpoints().getOrDefault(flow, Set.of())
            .forEach(use -> onTheDiagram.add(use.endpoint())));
        endpoints.forEach(endpoint -> {
            Optional<String> identifier = Optional.ofNullable(channels.get(endpoint)).map(Match::channel);
            nodes.put(endpoint, new Node(
                identifier.orElseGet(() -> newIdentifier(BusinessStreamItemTypes.MESSAGE_CHANNEL, plainName(endpoint.name()))),
                endpoint.type().equals(EndpointType.FILE_LOCATION) ? FILE_LOCATION_IMAGE : CHANNEL_IMAGE,
                label(endpoint, onTheDiagram), identifier.isPresent()));
        });

        return nodes;
    }

    /**
     * Find the endpoints that are on the diagram already.
     *
     * @param endpoints the endpoints to find.
     * @param used what each flow uses, by the flow's name.
     * @return the channel that stands for an endpoint. Endpoints that are not on the diagram are not in it.
     */
    private static Map<Endpoint, Match> channels(Set<Endpoint> endpoints, Map<String, Set<FlowEndpoint>> used, Diagram existing)
    {
        return existing.channels().stream()
            .flatMap(channel -> match(channel, endpoints, used, existing).stream())
            .collect(Collectors.toMap(Match::endpoint, Function.identity(), BinaryOperator.maxBy(Comparator.comparingInt(Match::agreement))));
    }

    /**
     * Which endpoint a channel on the diagram stands for: the one of its name that the flows connected to it use. For a
     * channel with no such flow, the name is enough when only one endpoint has it.
     *
     * @return the endpoint, or empty when it is none of them, or when it could be several.
     */
    private static Optional<Match> match(String channel, Set<Endpoint> endpoints, Map<String, Set<FlowEndpoint>> used, Diagram existing)
    {
        String name = plainName(Item.of(channel).orElseThrow().name());
        List<Connected> connected = existing.flowsConnectedTo(channel);
        List<Match> matches = endpoints.stream()
            .filter(endpoint -> plainName(endpoint.name()).equals(name))
            .flatMap(endpoint -> agreement(endpoint, connected, used).stream().map(agreement -> new Match(channel, endpoint, agreement)))
            .sorted(Comparator.comparingInt(Match::agreement).reversed())
            .toList();

        boolean isClear = matches.size() == 1 || (matches.size() > 1 && matches.get(0).agreement() > matches.get(1).agreement());
        return isClear ? Optional.of(matches.getFirst()) : Optional.empty();
    }

    /**
     * How far the flows connected to a channel on the diagram say that it is an endpoint. A flow that is not known, or uses
     * nothing of that name, says nothing. One that uses the endpoint the other way round counts for less, since users draw
     * connections from their end to their start too.
     *
     * @return the agreement, 0 when no flow says anything, or empty when a flow uses another endpoint of that name instead.
     */
    private static Optional<Integer> agreement(Endpoint endpoint, List<Connected> connected, Map<String, Set<FlowEndpoint>> used)
    {
        int agreement = 0;
        for(Connected flow : connected) {
            List<FlowEndpoint> sameName = used.getOrDefault(flow.name(), Set.of()).stream()
                .filter(use -> use.endpoint().name().equals(endpoint.name()))
                .toList();
            if(sameName.contains(new FlowEndpoint(endpoint, flow.direction()))) {
                agreement += 2;
            }
            else if(sameName.stream().anyMatch(use -> use.endpoint().equals(endpoint))) {
                agreement += 1;
            }
            else if(!sameName.isEmpty()) {
                return Optional.empty();
            }
        }
        return Optional.of(agreement);
    }

    /** The endpoint's name, with its kind when there is one of another kind with that name. */
    private static String label(Endpoint endpoint, Set<Endpoint> onTheDiagram)
    {
        boolean otherKind = onTheDiagram.stream()
            .anyMatch(other -> other.name().equals(endpoint.name()) && !other.type().equals(endpoint.type()));
        return otherKind ? endpoint.name() + " (" + endpoint.type().label() + ")" : endpoint.name();
    }

    private static String newIdentifier(BusinessStreamItemTypes type, String name)
    {
        return new DesignerItemIdentifier(type.name(), name, UUID.randomUUID().toString()).toString();
    }

    /** An identifier has its parts between colons, so a name in it can have none. */
    private static String plainName(String name)
    {
        return name.replace(':', '_');
    }

    private static List<CanvasAdditions.Link> links(ConnectedFlows connectedFlows, Map<Object, Node> nodes)
    {
        return connectedFlows.links().stream().map(link -> {
            String flow = nodes.get(link.flow()).identifier();
            String endpoint = nodes.get(link.endpoint()).identifier();
            boolean suggested = link.certainty() == LinkCertainty.SUGGESTED;
            return link.direction() == Direction.PRODUCES_TO
                ? new CanvasAdditions.Link(flow, endpoint, suggested)
                : new CanvasAdditions.Link(endpoint, flow, suggested);
        }).toList();
    }

    /**
     * Lay the flows and endpoints out from left to right, as the data goes, with the start where it is on the diagram, and
     * move a new one down when its place is taken.
     *
     * @return the place of each new icon with its label.
     */
    private static Map<Node, Rectangle2D> place(Iterable<Node> nodes, List<Node> newNodes, List<CanvasAdditions.Link> links,
                                                Node startNode, Rectangle2D start, Diagram existing)
    {
        DefaultDirectedGraph<String, DefaultEdge> graph = new DefaultDirectedGraph<>(DefaultEdge.class);
        nodes.forEach(node -> graph.addVertex(node.identifier()));
        links.forEach(link -> graph.addEdge(link.source(), link.target()));

        JGraphXAdapter<String, DefaultEdge> adapter = new JGraphXAdapter<>(graph);
        Map<String, mxICell> cells = adapter.getVertexToCellMap();
        nodes.forEach(node -> {
            mxGeometry geometry = cells.get(node.identifier()).getGeometry();
            geometry.setWidth(Math.max(ICON_WIDTH, node.label().length() * LABEL_CHARACTER_WIDTH));
            geometry.setHeight(ICON_HEIGHT + LABEL_HEIGHT);
        });

        mxHierarchicalLayout layout = new mxHierarchicalLayout(adapter);
        layout.setOrientation(SwingConstants.WEST);
        layout.setIntraCellSpacing(GAP_BETWEEN_ROWS);
        layout.setInterRankCellSpacing(GAP_BETWEEN_COLUMNS);
        layout.execute(adapter.getDefaultParent());

        mxGeometry startCell = cells.get(startNode.identifier()).getGeometry();
        double dx = start.getCenterX() - startCell.getCenterX();
        double dy = start.getY() - startCell.getY();

        List<Rectangle2D> taken = new ArrayList<>(existing.taken);
        Map<Node, Rectangle2D> places = new HashMap<>();
        newNodes.stream()
            .sorted(Comparator.comparingDouble(node -> cells.get(node.identifier()).getGeometry().getY()))
            .forEach(node -> {
                mxGeometry cell = cells.get(node.identifier()).getGeometry();
                Rectangle2D place = new Rectangle2D.Double(cell.getX() + dx, cell.getY() + dy, cell.getWidth(), cell.getHeight());
                Optional<Rectangle2D> inTheWay = firstOverlapping(taken, place);
                while(inTheWay.isPresent()) {
                    place = new Rectangle2D.Double(place.getX(), inTheWay.get().getMaxY() + GAP_BETWEEN_ROWS, place.getWidth(), place.getHeight());
                    inTheWay = firstOverlapping(taken, place);
                }
                taken.add(place);
                places.put(node, place);
            });

        return places;
    }

    private static Optional<Rectangle2D> firstOverlapping(List<Rectangle2D> taken, Rectangle2D place)
    {
        return taken.stream().filter(place::intersects).findFirst();
    }

    /** A flow or endpoint as the diagram shows it. */
    private record Node(String identifier, String image, String label, boolean exists) {}

    /** What the identifier of a flow, channel or system on the diagram says. */
    private record Item(String type, String name)
    {
        /** A flow's name may have colons in it: the type is before the first colon and the UUID after the last. */
        private static Optional<Item> of(String identifier)
        {
            int first = identifier.indexOf(':');
            int last = identifier.lastIndexOf(':');
            return first == last ? Optional.empty()
                : Optional.of(new Item(identifier.substring(0, first), identifier.substring(first + 1, last)));
        }
    }

    /** A flow a channel is connected to on the diagram, and which way the connection is drawn. */
    private record Connected(String name, Direction direction) {}

    /** A channel on the diagram, by its identifier, the endpoint it stands for, and how far its flows say so. */
    private record Match(String channel, Endpoint endpoint, int agreement) {}

    /**
     * What is on the diagram already.
     *
     * @param icons the icons by identifier.
     * @param taken the places where something is that a new icon must not cover. Shapes are not in it: users draw them
     *              around things.
     * @param connections the source and target of each connection.
     */
    private record Diagram(Map<String, Rectangle2D> icons, List<Rectangle2D> taken, Set<List<String>> connections)
    {
        private static Diagram of(String json)
        {
            Diagram diagram = new Diagram(new LinkedHashMap<>(), new ArrayList<>(), new LinkedHashSet<>());
            for(Object element : new JSONArray(json)) {
                JSONObject figure = (JSONObject) element;
                String type = figure.optString("type");
                if(type.equals("draw2d.Connection")) {
                    diagram.connections.add(List.of(figure.getJSONObject("source").getString("node"),
                        figure.getJSONObject("target").getString("node")));
                }
                else if(type.equals("draw2d.shape.basic.Image")) {
                    diagram.icons.put(figure.getString("id"), bounds(figure));
                    diagram.taken.add(bounds(figure));
                }
                else if(type.equals("draw2d.shape.composite.Group") || type.endsWith("Label")) {
                    diagram.taken.add(bounds(figure));
                }
            }
            return diagram;
        }

        private static Rectangle2D bounds(JSONObject figure)
        {
            return new Rectangle2D.Double(figure.getDouble("x"), figure.getDouble("y"), figure.optDouble("width", ICON_WIDTH),
                figure.optDouble("height", ICON_HEIGHT));
        }

        private Optional<String> findFlow(String name)
        {
            return icons.keySet().stream().filter(identifier -> flowName(identifier).filter(name::equals).isPresent()).findFirst();
        }

        private List<String> flowNames()
        {
            return icons.keySet().stream().map(ConnectedFlowsCanvasAdapter::flowName).flatMap(Optional::stream).toList();
        }

        /** The identifiers of the message channels. */
        private List<String> channels()
        {
            return icons.keySet().stream()
                .filter(identifier -> Item.of(identifier).filter(item -> item.type().equals(BusinessStreamItemTypes.MESSAGE_CHANNEL.name())).isPresent())
                .toList();
        }

        private List<Connected> flowsConnectedTo(String channel)
        {
            List<Connected> connected = new ArrayList<>();
            connections.forEach(connection -> {
                if(connection.getLast().equals(channel)) {
                    flowName(connection.getFirst()).ifPresent(flow -> connected.add(new Connected(flow, Direction.PRODUCES_TO)));
                }
                else if(connection.getFirst().equals(channel)) {
                    flowName(connection.getLast()).ifPresent(flow -> connected.add(new Connected(flow, Direction.CONSUMES_FROM)));
                }
            });
            return connected;
        }

        /**
         * A user may have drawn a connection from its end to its start and put the arrow on the other side, so one in the
         * other direction counts too, unless the other direction is a link of its own.
         */
        private boolean isConnected(CanvasAdditions.Link link, List<CanvasAdditions.Link> links)
        {
            return connections.contains(List.of(link.source(), link.target()))
                || (connections.contains(List.of(link.target(), link.source()))
                    && links.stream().noneMatch(other -> other.source().equals(link.target()) && other.target().equals(link.source())));
        }
    }
}
