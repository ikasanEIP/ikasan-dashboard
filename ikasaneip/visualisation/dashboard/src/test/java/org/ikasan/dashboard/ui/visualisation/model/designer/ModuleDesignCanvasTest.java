package org.ikasan.dashboard.ui.visualisation.model.designer;

import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas.ComponentProperties;
import org.junit.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** What a component and a route are on the canvas: ids that name the type, ports by type, properties in user data. */
public class ModuleDesignCanvasTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final ComponentProperties ORDERS = new ComponentProperties("Orders In", "com.acme.OrdersConsumer",
        "Reads orders", "ordersIn", "ordersInInvoker");

    private static List<String> ports(JsonNode figure)
    {
        List<String> ports = new ArrayList<>();
        figure.get("ports").forEach(port -> ports.add(port.get("type").asString() + "@" + port.get("locator").asString()));
        return ports;
    }

    @Test
    public void a_component_figure_names_its_type_in_its_id_and_holds_its_properties()
    {
        JsonNode figure = JSON.readTree(ModuleDesignCanvas.newComponentFigure(ModuleComponentType.CONSUMER, ORDERS));

        assertEquals("draw2d.shape.basic.Image", figure.get("type").asString());
        assertTrue(figure.get("id").asString().matches("MODULE_COMPONENT:CONSUMER:[0-9a-f-]{36}"));
        assertEquals("frontend/images/event-driven-consumer.png", figure.get("path").asString());
        JsonNode userData = figure.get("userData");
        assertEquals("COMPONENT", userData.get("kind").asString());
        assertEquals("org.ikasan.spec.component.endpoint.Consumer", userData.get("componentType").asString());
        assertEquals("Orders In", userData.get("componentName").asString());
        assertEquals("Orders In", userData.get("caption").asString());
        assertEquals("com.acme.OrdersConsumer", userData.get("implementingClass").asString());
        assertFalse("the shared JS takes itemType for a scheduler item", userData.has("itemType"));
    }

    @Test
    public void a_consumer_only_sends_a_producer_only_receives_and_the_rest_do_both()
    {
        String in = "draw2d.InputPort@draw2d.layout.locator.LeftLocator";
        String out = "draw2d.OutputPort@draw2d.layout.locator.RightLocator";
        for (ModuleComponentType type : ModuleComponentType.values())
        {
            List<String> ports = ports(JSON.readTree(ModuleDesignCanvas.newComponentFigure(type, ORDERS)));
            List<String> expected = switch (type)
            {
                case CONSUMER -> List.of(out);
                case PRODUCER -> List.of(in);
                default -> List.of(in, out);
            };
            assertEquals(type.name(), expected, ports);
        }
    }

    @Test
    public void the_properties_read_back_from_the_figure_as_a_mouse_event_carries_it()
    {
        String figure = ModuleDesignCanvas.newComponentFigure(ModuleComponentType.SPLITTER, ORDERS);

        assertEquals(ORDERS, ModuleDesignCanvas.componentProperties(ModuleDesignCanvas.attributes(figure)).orElseThrow());
        assertTrue(ModuleDesignCanvas.componentProperties(ModuleDesignCanvas.attributes("{\"userData\":{}}")).isEmpty());
        assertTrue(ModuleDesignCanvas.componentProperties(ModuleDesignCanvas.attributes("not json")).isEmpty());
    }

    @Test
    public void a_route_has_its_name_as_its_caption_and_is_known_by_the_figure_it_leaves()
    {
        JsonNode route = ModuleDesignCanvas.transitionUserData("urgent");
        String attributes = "{\"source\":{\"node\":\"MODULE_COMPONENT:SINGLE_RECIPIENT_ROUTER:1\",\"port\":\"p\"},\"userData\":"
            + ModuleDesignCanvas.toJson(route) + "}";

        assertEquals("TRANSITION", route.get("kind").asString());
        assertEquals("urgent", route.get("caption").asString());
        assertEquals("urgent", ModuleDesignCanvas.transitionName(ModuleDesignCanvas.attributes(attributes)));
        assertEquals("MODULE_COMPONENT:SINGLE_RECIPIENT_ROUTER:1",
            ModuleDesignCanvas.sourceFigureId(ModuleDesignCanvas.attributes(attributes)));
        assertNull(ModuleDesignCanvas.transitionName(ModuleDesignCanvas.attributes("{}")));
    }

    @Test
    public void a_figure_id_gives_the_component_type_only_for_a_component()
    {
        assertEquals(ModuleComponentType.MULTI_RECIPIENT_ROUTER,
            ModuleComponentType.ofFigureId("MODULE_COMPONENT:MULTI_RECIPIENT_ROUTER:abc").orElseThrow());
        assertTrue(ModuleComponentType.ofFigureId("MODULE_COMPONENT:MULTI_RECIPIENT_ROUTER:abc").orElseThrow().isRouter());
        assertTrue(ModuleComponentType.ofFigureId("FLOW:orders.intake:abc").isEmpty());
        assertTrue(ModuleComponentType.ofFigureId("MODULE_COMPONENT:NO_SUCH:abc").isEmpty());
        assertTrue(ModuleComponentType.ofFigureId(null).isEmpty());
        assertFalse(ModuleComponentType.CONVERTER.isRouter());
        assertEquals(ModuleComponentType.PRODUCER,
            ModuleComponentType.ofComponentType("org.ikasan.spec.component.endpoint.Producer").orElseThrow());
    }

    @Test
    public void every_component_is_drawn_with_its_images_proportions()
    {
        for (ModuleComponentType type : ModuleComponentType.values())
        {
            // the images are 1161 x 775; the module view draws them 95 x 63
            assertEquals(type.name(), 63, ModuleDesignCanvas.imageHeight(type));
            JsonNode figure = JSON.readTree(ModuleDesignCanvas.newComponentFigure(type, ORDERS));
            assertEquals(type.name(), 95, figure.get("width").asInt());
            assertEquals(type.name(), 63, figure.get("height").asInt());
            JsonNode saved = ModuleDesignCanvas.savedComponentFigure("MODULE_COMPONENT:" + type.name() + ":1", type, ORDERS, 0, 0);
            assertEquals(type.name(), 63, saved.get("height").asInt());
        }
    }

    @Test
    public void a_drawing_saved_with_stretched_components_is_given_their_proportions_back()
    {
        String drawing = "[{\"type\":\"draw2d.shape.basic.Image\",\"id\":\"MODULE_COMPONENT:CONSUMER:1\",\"width\":60,\"height\":60},"
            + "{\"type\":\"draw2d.shape.basic.Image\",\"id\":\"MODULE_COMPONENT:PRODUCER:2\",\"width\":90,\"height\":90},"
            + "{\"type\":\"draw2d.shape.basic.Rectangle\",\"id\":\"box\",\"width\":60,\"height\":60},"
            + "{\"type\":\"draw2d.Connection\",\"id\":\"line\"}]";

        JsonNode fixed = JSON.readTree(ModuleDesignCanvas.keepImageProportions(drawing));

        assertEquals(60, fixed.get(0).get("width").asInt());
        assertEquals(40, fixed.get(0).get("height").asInt());
        // a width the user chose is kept
        assertEquals(90, fixed.get(1).get("width").asInt());
        assertEquals(60, fixed.get(1).get("height").asInt());
        // what is not a component is not touched
        assertEquals(60, fixed.get(2).get("height").asInt());
        assertFalse(fixed.get(3).has("height"));
    }

    @Test
    public void a_drawing_already_in_proportion_or_unreadable_is_returned_as_it_is()
    {
        String proportioned = "[{\"id\":\"MODULE_COMPONENT:CONSUMER:1\",\"width\":60,\"height\":40}]";
        assertEquals(proportioned, ModuleDesignCanvas.keepImageProportions(proportioned));
        assertEquals("not json", ModuleDesignCanvas.keepImageProportions("not json"));
        assertEquals("[]", ModuleDesignCanvas.keepImageProportions("[]"));
    }
}
