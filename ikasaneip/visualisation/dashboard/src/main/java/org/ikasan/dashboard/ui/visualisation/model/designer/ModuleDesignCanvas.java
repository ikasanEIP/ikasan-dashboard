package org.ikasan.dashboard.ui.visualisation.model.designer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.UUID;

/**
 * What the module designer's canvas holds, in draw2d's terms. A component is an image whose id is
 * MODULE_COMPONENT:&lt;type&gt;:&lt;uuid&gt; and whose user data holds its properties; a transition is a connection whose
 * user data holds its name (routers name their routes). The user data's "caption" is the text the canvas shows with
 * the figure. Names never go into ids. The key "itemType" is never used: the shared JS takes it for a scheduler item.
 */
public final class ModuleDesignCanvas
{
    public static final String KIND = "kind";
    public static final String COMPONENT = "COMPONENT";
    public static final String TRANSITION = "TRANSITION";
    public static final String CAPTION = "caption";

    /**
     * Every component is drawn this wide, as the module view draws them (ImageBuilder's 95 x 63); its height follows
     * its image's own shape (see imageHeight), 63 for the 1161 x 775 images. draw2d draws an image at both its width
     * and height, stretching it to fit, so the two must keep the image's proportions.
     */
    public static final int IMAGE_WIDTH = 95;

    private static final Map<String, Integer> IMAGE_HEIGHTS = new ConcurrentHashMap<>();

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private ModuleDesignCanvas()
    {
    }

    /** A component's properties, as its dialog edits them. */
    public record ComponentProperties(String componentName, String implementingClass, String description,
                                      String configurationId, String invokerConfigurationId)
    {
    }

    /** A new component figure of this type, for DesignerCanvas.addImageFigure: its image, ports and user data. */
    public static String newComponentFigure(ModuleComponentType type, ComponentProperties properties)
    {
        ObjectNode figure = NODES.objectNode();
        figure.put("type", "draw2d.shape.basic.Image");
        figure.put("id", ModuleComponentType.FIGURE_ID_PREFIX + ":" + type.name() + ":" + UUID.randomUUID());
        figure.put("path", type.getImage());
        figure.put("width", IMAGE_WIDTH);
        figure.put("height", imageHeight(type));
        figure.put("keepAspectRatio", true);
        ArrayNode ports = figure.putArray("ports");
        if (type.receives())
        {
            ports.addObject().put("type", "draw2d.InputPort").put("locator", "draw2d.layout.locator.LeftLocator");
        }
        if (type.sends())
        {
            ports.addObject().put("type", "draw2d.OutputPort").put("locator", "draw2d.layout.locator.RightLocator");
        }
        figure.set("userData", componentUserData(type, properties));
        return JSON.writeValueAsString(figure);
    }

    /** The name of a component's input port in a saved canvas, which a connection to it names. */
    public static final String INPUT_PORT = "input0";
    /** The name of a component's output port in a saved canvas, which a connection from it names. */
    public static final String OUTPUT_PORT = "output0";

    /**
     * A component as a saved canvas holds it (as the canvas imports it): its id, place, image, named ports and user
     * data. For drawings made outside the canvas, such as an imported module's.
     */
    public static ObjectNode savedComponentFigure(String id, ModuleComponentType type, ComponentProperties properties,
                                                  int x, int y)
    {
        ObjectNode figure = NODES.objectNode();
        figure.put("type", "draw2d.shape.basic.Image");
        figure.put("id", id);
        figure.put("x", x);
        figure.put("y", y);
        figure.put("width", IMAGE_WIDTH);
        figure.put("height", imageHeight(type));
        figure.put("alpha", 1);
        figure.put("angle", 0);
        figure.put("path", type.getImage());
        figure.put("keepAspectRatio", true);
        ArrayNode ports = figure.putArray("ports");
        if (type.receives())
        {
            ports.addObject().put("type", "draw2d.InputPort").put("name", INPUT_PORT).put("port", "draw2d.InputPort")
                .put("locator", "draw2d.layout.locator.LeftLocator");
        }
        if (type.sends())
        {
            ports.addObject().put("type", "draw2d.OutputPort").put("name", OUTPUT_PORT).put("port", "draw2d.OutputPort")
                .put("locator", "draw2d.layout.locator.RightLocator");
        }
        figure.set("userData", componentUserData(type, properties));
        return figure;
    }

    /** A connection as a saved canvas holds it, from one component's output to another's input, with a route name or none. */
    public static ObjectNode savedConnection(String id, String fromFigureId, String toFigureId, String routeName)
    {
        ObjectNode connection = NODES.objectNode();
        connection.put("type", "draw2d.Connection");
        connection.put("id", id);
        connection.put("alpha", 1);
        connection.put("stroke", 2);
        connection.put("router", "draw2d.layout.connection.InteractiveManhattanConnectionRouter");
        connection.putObject("source").put("node", fromFigureId).put("port", OUTPUT_PORT);
        connection.putObject("target").put("node", toFigureId).put("port", INPUT_PORT);
        if (routeName != null)
        {
            connection.set("userData", transitionUserData(routeName));
        }
        return connection;
    }

    /**
     * The height that draws this type's image IMAGE_WIDTH wide without stretching it: from the image's own size, read
     * once from the dashboard's resources. An image that cannot be read is drawn square.
     */
    public static int imageHeight(ModuleComponentType type)
    {
        return IMAGE_HEIGHTS.computeIfAbsent(type.getImage(), path -> {
            try (InputStream in = ModuleDesignCanvas.class.getResourceAsStream("/META-INF/resources/" + path))
            {
                BufferedImage image = in == null ? null : ImageIO.read(in);
                return image == null || image.getWidth() == 0 ? IMAGE_WIDTH
                    : Math.max(1, Math.round((float) IMAGE_WIDTH * image.getHeight() / image.getWidth()));
            }
            catch (IOException e)
            {
                return IMAGE_WIDTH;
            }
        });
    }

    /**
     * The drawing with each component's height set to keep its image's proportions at the width it has (drawings
     * saved before this was done drew every component square, stretching its image). Anything else is left as it is;
     * a drawing that cannot be read is returned unchanged.
     */
    public static String keepImageProportions(String canvasJson)
    {
        JsonNode canvas;
        try
        {
            canvas = JSON.readTree(canvasJson);
        }
        catch (RuntimeException e)
        {
            return canvasJson;
        }
        if (canvas == null || !canvas.isArray())
        {
            return canvasJson;
        }
        boolean changed = false;
        for (JsonNode node : canvas)
        {
            Optional<ModuleComponentType> type = node.isObject() ? ModuleComponentType.ofFigureId(node.path("id").asString(""))
                : Optional.empty();
            if (type.isEmpty() || !node.path("width").isNumber())
            {
                continue;
            }
            double width = node.get("width").asDouble();
            long height = Math.max(1, Math.round(width * imageHeight(type.get()) / IMAGE_WIDTH));
            if (!node.path("height").isNumber() || Math.round(node.get("height").asDouble()) != height)
            {
                ((ObjectNode) node).put("height", height);
                changed = true;
            }
        }
        return changed ? JSON.writeValueAsString(canvas) : canvasJson;
    }

    /** Each figure's place on the canvas, by id: x then y. */
    public static Map<String, double[]> places(JsonNode canvas)
    {
        Map<String, double[]> places = new java.util.HashMap<>();
        for (JsonNode figure : canvas)
        {
            String id = figure.path("id").asString(null);
            if (id != null && figure.path("x").isNumber() && figure.path("y").isNumber())
            {
                places.put(id, new double[] {figure.get("x").asDouble(), figure.get("y").asDouble()});
            }
        }
        return places;
    }

    /** Orders things by where the figure each names is drawn: top to bottom, then left to right. */
    public static <T> java.util.Comparator<T> byPlaceOf(Map<String, double[]> places, java.util.function.Function<T, String> figureId)
    {
        double[] nowhere = {Double.MAX_VALUE, Double.MAX_VALUE};
        return java.util.Comparator.<T>comparingDouble(t -> places.getOrDefault(figureId.apply(t), nowhere)[1])
            .thenComparingDouble(t -> places.getOrDefault(figureId.apply(t), nowhere)[0]);
    }

    /** A component's user data: its kind, Ikasan component type, properties, and its name as the caption. */
    public static ObjectNode componentUserData(ModuleComponentType type, ComponentProperties properties)
    {
        ObjectNode userData = NODES.objectNode();
        userData.put(KIND, COMPONENT);
        userData.put("componentType", type.getComponentType());
        userData.put("componentName", properties.componentName());
        userData.put("implementingClass", properties.implementingClass());
        userData.put("description", properties.description());
        userData.put("configurationId", properties.configurationId());
        userData.put("invokerConfigurationId", properties.invokerConfigurationId());
        userData.put(CAPTION, properties.componentName());
        return userData;
    }

    /** A transition's user data: its name, also its caption. */
    public static ObjectNode transitionUserData(String transitionName)
    {
        ObjectNode userData = NODES.objectNode();
        userData.put(KIND, TRANSITION);
        userData.put("transitionName", transitionName);
        userData.put(CAPTION, transitionName);
        return userData;
    }

    public static String toJson(JsonNode node)
    {
        return JSON.writeValueAsString(node);
    }

    /** The persistent attributes of a figure or connection, as a mouse event carries them; empty if unreadable. */
    public static JsonNode attributes(String attributesJson)
    {
        if (attributesJson == null || attributesJson.isBlank())
        {
            return NODES.objectNode();
        }
        try
        {
            return JSON.readTree(attributesJson);
        }
        catch (RuntimeException e)
        {
            return NODES.objectNode();
        }
    }

    /** A component's properties, from its figure's user data; empty when the figure is not a component. */
    public static Optional<ComponentProperties> componentProperties(JsonNode attributes)
    {
        JsonNode userData = attributes.path("userData");
        if (!COMPONENT.equals(text(userData, KIND)))
        {
            return Optional.empty();
        }
        return Optional.of(new ComponentProperties(text(userData, "componentName"), text(userData, "implementingClass"),
            text(userData, "description"), text(userData, "configurationId"), text(userData, "invokerConfigurationId")));
    }

    /** A connection's name, from its user data; null when it has none. */
    public static String transitionName(JsonNode attributes)
    {
        return text(attributes.path("userData"), "transitionName");
    }

    /** The id of the figure a connection leaves from. */
    public static String sourceFigureId(JsonNode attributes)
    {
        return text(attributes.path("source"), "node");
    }

    private static String text(JsonNode node, String field)
    {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}
