package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignFlowLayout.Place;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas.ComponentProperties;
import org.junit.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/** Tidy Flow's places: IkasanFlowLayoutManager's layout, at its spacing and size, from the canvas's top left. */
public class ModuleDesignFlowLayoutTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final ModuleDesignFlowLayout layout = new ModuleDesignFlowLayout();
    private final ArrayNode canvas = JsonNodeFactory.instance.arrayNode();

    private String component(String name, ModuleComponentType type, int x, int y)
    {
        String id = "MODULE_COMPONENT:" + type.name() + ":" + name;
        canvas.add(ModuleDesignCanvas.savedComponentFigure(id, type,
            new ComponentProperties(name, "com.acme." + name, null, null, null), x, y));
        return id;
    }

    private void connect(String from, String to, String route)
    {
        canvas.add(ModuleDesignCanvas.savedConnection(java.util.UUID.randomUUID().toString(), from, to, route));
    }

    /** A component's place at the module view's size. */
    private static Place at(int x, int y)
    {
        return new Place(x, y, 95, 63);
    }

    private Map<String, Place> tidy()
    {
        return layout.layout(JSON.writeValueAsString(canvas)).orElseThrow();
    }

    @Test
    public void a_jumbled_flow_is_laid_out_left_to_right_with_a_routers_routes_one_above_the_other()
    {
        String europe = component("Europe", ModuleComponentType.PRODUCER, 30, 500);
        String router = component("By Region", ModuleComponentType.SINGLE_RECIPIENT_ROUTER, 700, 40);
        String in = component("In", ModuleComponentType.CONSUMER, 400, 300);
        String convert = component("Convert", ModuleComponentType.CONVERTER, 10, 10);
        String asia = component("Asia", ModuleComponentType.PRODUCER, 250, 250);
        connect(in, convert, null);
        connect(convert, router, null);
        connect(router, europe, "europe");
        connect(router, asia, "asia");

        Map<String, Place> places = tidy();

        assertEquals(at(60, 80), places.get(in));
        assertEquals(at(360, 80), places.get(convert));
        assertEquals(at(660, 80), places.get(router));
        // the routes keep the order they are drawn in, top to bottom: Asia (250) above Europe (500)
        assertEquals(at(960, 80), places.get(asia));
        assertEquals(at(960, 280), places.get(europe));
    }

    @Test
    public void what_the_consumer_does_not_reach_goes_in_a_row_underneath()
    {
        String in = component("In", ModuleComponentType.CONSUMER, 400, 300);
        String out = component("Out", ModuleComponentType.PRODUCER, 10, 10);
        String loose = component("Loose", ModuleComponentType.FILTER, 300, 30);
        String spare = component("Spare", ModuleComponentType.PRODUCER, 20, 600);
        connect(in, out, null);

        Map<String, Place> places = tidy();

        assertEquals(at(60, 80), places.get(in));
        assertEquals(at(360, 80), places.get(out));
        assertEquals(at(60, 280), places.get(loose));
        assertEquals(at(360, 280), places.get(spare));
    }

    @Test
    public void an_unfinished_flow_is_still_laid_out()
    {
        // a converter going nowhere, a loop back to it, and a converter with two next steps
        String in = component("In", ModuleComponentType.CONSUMER, 0, 0);
        String a = component("A", ModuleComponentType.CONVERTER, 0, 0);
        String b = component("B", ModuleComponentType.CONVERTER, 0, 0);
        String c = component("C", ModuleComponentType.TRANSLATOR, 0, 0);
        String d = component("D", ModuleComponentType.FILTER, 0, 0);
        connect(in, a, null);
        connect(a, b, null);
        connect(b, a, null);
        connect(b, c, null);
        connect(b, d, null);

        Map<String, Place> places = tidy();

        assertEquals(5, places.size());
        assertEquals(60, places.get(in).x());
        assertTrue(places.get(a).x() < places.get(b).x());
        assertTrue(places.get(b).x() < places.get(c).x());
        assertEquals(places.get(c).x(), places.get(d).x());
    }

    @Test
    public void a_flow_without_a_consumer_or_an_unreadable_drawing_is_not_laid_out()
    {
        component("Out", ModuleComponentType.PRODUCER, 0, 0);

        assertTrue(layout.layout(JSON.writeValueAsString(canvas)).isEmpty());
        assertTrue(layout.layout("not json").isEmpty());
    }

    @Test
    public void a_consumer_alone_goes_to_the_top_left()
    {
        String in = component("In", ModuleComponentType.CONSUMER, 500, 500);

        assertEquals(Map.of(in, at(60, 80)), tidy());
    }
}
