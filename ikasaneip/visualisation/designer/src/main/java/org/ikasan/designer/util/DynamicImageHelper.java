package org.ikasan.designer.util;

import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.server.StreamResource;

import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.function.Predicate;
import java.util.stream.Stream;

public class DynamicImageHelper {

    /**
     * Helper methog to load the dynamic images.
     * @param imagePath
     * @param wanted whether the image in a file of this name is to be loaded.
     * @return
     * @throws IOException
     */
    public static ArrayList<Image> loadDynamicImages(String imagePath, Predicate<String> wanted) throws IOException {
        ArrayList<Image> images = new ArrayList<>();

        try(Stream<Path> files = Files.list(Paths.get(imagePath))) {
            files.filter(file -> wanted.test(file.getFileName().toString())).forEach(file -> {
                Image image = getImage(file);
                if(image != null) {
                    images.add(image);
                }
            });
        }

        return images;
    }

    private static Image getImage(Path file) {

        StreamResource res = new StreamResource(file.getFileName().toString(), () -> {
            // eg. load image data from classpath (src/main/resources/images/image.png)
            try {
                return new FileInputStream(file.toFile());
            }
            catch (FileNotFoundException e) {
                return null;
            }
            catch (IOException e) {
                return null;
            }
        });

        return new Image(res, "");
    }
}
