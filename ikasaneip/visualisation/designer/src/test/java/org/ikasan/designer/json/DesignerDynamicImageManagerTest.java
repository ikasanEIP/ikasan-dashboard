package org.ikasan.designer.json;

import com.vaadin.flow.component.html.Image;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * DesignerDynamicImageManager points each image of a saved design at the dynamic image of the same file name, and
 * leaves an image whose file is no longer among the dynamic images as it was saved (it used to fail with a
 * NullPointerException, so the whole design could not be opened).
 */
public class DesignerDynamicImageManagerTest
{
    private static final String DYNAMIC = "VAADIN/dynamic/resource/";

    private final DesignerDynamicImageManager manager = new DesignerDynamicImageManager(List.of(
        new Image("VAADIN/dynamic/resource/7/abc-123/orders.png", "orders"),
        new Image("VAADIN/dynamic/resource/7/def-456/billing.png", "billing")));

    private static JSONObject image(String path)
    {
        return new JSONObject().put("type", DesignerDynamicImageManager.IMAGE).put("id", path).put("path", path);
    }

    private JSONArray parse(JSONObject... figures) throws IOException
    {
        JSONArray design = new JSONArray();
        for (JSONObject figure : figures)
        {
            design.put(figure);
        }
        return new JSONArray(manager.parse(design.toString()));
    }

    @Test
    public void anImageIsPointedAtTheDynamicImageOfTheSameFileName() throws IOException
    {
        JSONObject parsed = parse(image(DYNAMIC + "1/old-session/orders.png")).getJSONObject(0);

        assertEquals("VAADIN/dynamic/resource/7/abc-123/orders.png", parsed.getString("path"));
        assertTrue(parsed.getBoolean("keepAspectRatio"));
    }

    @Test
    public void anImageWhoseFileIsNoLongerThereIsLeftAsItWasSaved() throws IOException
    {
        JSONArray parsed = parse(image(DYNAMIC + "1/old-session/removed.png"), image(DYNAMIC + "1/old-session/billing.png"));

        JSONObject missing = parsed.getJSONObject(0);
        assertEquals(DYNAMIC + "1/old-session/removed.png", missing.getString("path"));
        assertFalse("keepAspectRatio is only set on a replaced image", missing.has("keepAspectRatio"));
        assertEquals("the images after it are still replaced", "VAADIN/dynamic/resource/7/def-456/billing.png",
            parsed.getJSONObject(1).getString("path"));
    }

    @Test
    public void noImageIsReplacedWhenThereAreNoDynamicImages() throws IOException
    {
        DesignerDynamicImageManager none = new DesignerDynamicImageManager(List.of());
        JSONObject parsed = new JSONArray(none.parse(new JSONArray().put(image(DYNAMIC + "1/s/orders.png")).toString()))
            .getJSONObject(0);

        assertEquals(DYNAMIC + "1/s/orders.png", parsed.getString("path"));
        assertFalse(parsed.has("keepAspectRatio"));
    }

    /** Another user can upload an image while the designer is open: it is looked for when a design has it, and only then. */
    @Test
    public void anImageThatIsAddedLaterIsFound() throws IOException
    {
        List<Image> directory = new ArrayList<>(List.of(new Image(DYNAMIC + "7/abc-123/orders.png", "orders")));
        AtomicInteger looked = new AtomicInteger();
        DesignerDynamicImageManager later = new DesignerDynamicImageManager(() -> {
            looked.incrementAndGet();
            List<Image> added = List.copyOf(directory);
            directory.clear();
            return added;
        });
        directory.add(new Image(DYNAMIC + "7/ghi-789/shipping.png", "shipping"));

        later.parse(new JSONArray().put(image(DYNAMIC + "1/s/orders.png")).toString());
        assertEquals("the directory is not read for an image that is known", 1, looked.get());

        JSONArray parsed = new JSONArray(later.parse(new JSONArray().put(image(DYNAMIC + "1/s/shipping.png"))
            .put(image(DYNAMIC + "1/s/orders.png")).toString()));
        assertEquals(DYNAMIC + "7/ghi-789/shipping.png", parsed.getJSONObject(0).getString("path"));
        assertEquals(DYNAMIC + "7/abc-123/orders.png", parsed.getJSONObject(1).getString("path"));
        assertEquals(2, looked.get());
    }

    @Test
    public void otherPathsAndFiguresAreNotTouched() throws IOException
    {
        JSONObject staticImage = image("frontend/images/orders.png");
        JSONObject connection = new JSONObject().put("type", "draw2d.Connection").put("path", DYNAMIC + "1/s/orders.png");

        JSONArray parsed = parse(staticImage, connection);

        assertEquals("frontend/images/orders.png", parsed.getJSONObject(0).getString("path"));
        assertFalse(parsed.getJSONObject(0).has("keepAspectRatio"));
        assertEquals(DYNAMIC + "1/s/orders.png", parsed.getJSONObject(1).getString("path"));
    }
}
