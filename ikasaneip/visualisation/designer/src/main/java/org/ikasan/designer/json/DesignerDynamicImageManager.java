package org.ikasan.designer.json;

import com.vaadin.flow.component.html.Image;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public class DesignerDynamicImageManager {

    public static final String IMAGE = "draw2d.shape.basic.Image";

    private final Map<String, Image> imageHashMap = new HashMap<>();
    private final Supplier<List<Image>> newImages;

    public DesignerDynamicImageManager(List<Image> images) {
        this(List::of);
        this.addImages(images);
    }

    /**
     * Constructor
     *
     * @param newImages gives the images it has not given before. It is asked again when a diagram has an image that is not
     *                  known, as another user can upload one at any time.
     */
    public DesignerDynamicImageManager(Supplier<List<Image>> newImages) {
        this.newImages = newImages;
        this.addImages(newImages.get());
    }

    public String parse(String json) throws IOException {

        JSONArray jsonArray = new JSONArray(json);
        List<JSONObject> images = new ArrayList<>();

        jsonArray.forEach(item -> {
            if(item instanceof JSONObject) {
                String type = ((JSONObject)item).getString("type");

                if(type.equals(IMAGE) && ((JSONObject)item).getString("path").startsWith("VAADIN/dynamic/resource/")){
                    images.add((JSONObject)item);
                }
            }
        });

        if(images.stream().anyMatch(image -> !this.imageHashMap.containsKey(imageName(image.getString("path"))))) {
            this.addImages(this.newImages.get());
        }
        images.forEach(this::manageImage);

        return jsonArray.toString();
    }


    private void manageImage(JSONObject image) {
        Image image1 = this.imageHashMap.get(imageName(image.getString("path")));

        if(image1 != null) {
            image.remove("path");
            image.put("path", image1.getSrc());
            image.put("keepAspectRatio", true);
        }
    }

    private void addImages(List<Image> images)  {
        images.forEach(image -> this.imageHashMap.put(imageName(image.getSrc()), image));
    }

    private static String imageName(String path) {
        return path.substring(path.lastIndexOf("/") + 1);
    }

}
