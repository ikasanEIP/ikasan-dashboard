package org.ikasan.dashboard.ui.visualisation.adapter.service;

import com.mxgraph.layout.hierarchical.mxHierarchicalLayout;
import com.mxgraph.model.mxGeometry;
import com.mxgraph.model.mxICell;
import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.FlowLink;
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
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Works out what the business stream designer has to add to a diagram to show a flow's connected flows: the flows and
 * endpoints the diagram does not have yet, the connections between them, and where to put them.
 * <p>
 * What is on the diagram stays as it is. A flow on the diagram is recognised by its module and name. An endpoint added
 * here is recognised by the UUID in its identifier, which is made from the endpoint, so the saved format is the one it
 * always was. A message channel the user drew is recognised by its name.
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

    /** The version of a UUID made from a name, as the ones of the endpoints added here are. */
    private static final int NAME_UUID_VERSION = 3;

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
                : existing.find(BusinessStreamItemTypes.FLOW, item -> item.name().equals(flow.qualifiedName()));
            nodes.put(flow, new Node(identifier.orElseGet(() -> identifier(BusinessStreamItemTypes.FLOW, flow.qualifiedName(),
                UUID.randomUUID())), FLOW_IMAGE, flow.qualifiedName(), identifier.isPresent()));
        });

        Set<Endpoint> endpoints = new LinkedHashSet<>();
        connectedFlows.links().forEach(link -> endpoints.add(link.endpoint()));
        endpoints.forEach(endpoint -> nodes.put(endpoint, node(endpoint, endpoints, existing)));

        return nodes;
    }

    private static Node node(Endpoint endpoint, Set<Endpoint> endpoints, Diagram existing)
    {
        String name = plainName(endpoint.name());
        UUID uuid = uuid(endpoint);
        boolean onlyOneOfTheName = endpoints.stream().filter(other -> plainName(other.name()).equals(name)).count() == 1;

        Optional<String> identifier = existing.find(BusinessStreamItemTypes.MESSAGE_CHANNEL, item -> item.uuid().equals(uuid.toString()));
        if(identifier.isEmpty() && onlyOneOfTheName) {
            identifier = existing.find(BusinessStreamItemTypes.MESSAGE_CHANNEL,
                item -> plainName(item.name()).equals(name) && !item.isAddedEndpoint());
        }

        boolean nameIsTaken = existing.find(BusinessStreamItemTypes.MESSAGE_CHANNEL, item -> plainName(item.name()).equals(name)).isPresent();
        String label = onlyOneOfTheName && !nameIsTaken ? endpoint.name() : endpoint.name() + " (" + whichOne(endpoint) + ")";

        return new Node(identifier.orElseGet(() -> identifier(BusinessStreamItemTypes.MESSAGE_CHANNEL, name, uuid)),
            endpoint.type() == EndpointType.FILE_LOCATION ? FILE_LOCATION_IMAGE : CHANNEL_IMAGE, label, identifier.isPresent());
    }

    /** Tells endpoints of the same name apart. */
    private static String whichOne(Endpoint endpoint)
    {
        String type = switch(endpoint.type()) {
            case QUEUE -> "queue";
            case TOPIC -> "topic";
            case FILE_LOCATION -> "directory";
        };
        return endpoint.isLocated() ? type + ", " + endpoint.location() : type;
    }

    private static UUID uuid(Endpoint endpoint)
    {
        return UUID.nameUUIDFromBytes((endpoint.type() + "\n" + endpoint.location() + "\n" + endpoint.name())
            .getBytes(StandardCharsets.UTF_8));
    }

    private static String identifier(BusinessStreamItemTypes type, String name, UUID uuid)
    {
        return new DesignerItemIdentifier(type.name(), name, uuid.toString()).toString();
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
            return link.direction() == FlowLink.Direction.PRODUCES_TO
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
    private record Item(String type, String name, String uuid)
    {
        /** A flow's name may have colons in it: the type is before the first colon and the UUID after the last. */
        private static Optional<Item> of(String identifier)
        {
            int first = identifier.indexOf(':');
            int last = identifier.lastIndexOf(':');
            return first == last ? Optional.empty()
                : Optional.of(new Item(identifier.substring(0, first), identifier.substring(first + 1, last), identifier.substring(last + 1)));
        }

        /** Whether this is an endpoint added here, rather than a channel the user drew. */
        private boolean isAddedEndpoint()
        {
            try {
                return UUID.fromString(uuid).version() == NAME_UUID_VERSION;
            }
            catch(IllegalArgumentException e) {
                return false;
            }
        }
    }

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

        private Optional<String> find(BusinessStreamItemTypes type, Predicate<Item> condition)
        {
            return icons.keySet().stream()
                .filter(identifier -> Item.of(identifier).filter(item -> item.type().equals(type.name())).filter(condition).isPresent())
                .findFirst();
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
