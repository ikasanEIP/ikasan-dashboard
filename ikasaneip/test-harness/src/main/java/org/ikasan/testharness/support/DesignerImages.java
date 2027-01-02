package org.ikasan.testharness.support;

import org.ikasan.testharness.config.ConfigLoader;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * The images of the business stream designer's integrated systems ({@code integrated.systems.image.path}). Users upload
 * images to this directory, so the dashboard gets a copy of {@code docker/dashboard/images} under {@code target}.
 */
public final class DesignerImages
{
    private DesignerImages()
    {
    }

    /** The directory the dashboard reads the images from and writes uploaded ones to. */
    public static Path directory()
    {
        return ConfigLoader.resolve("target/dashboard-images");
    }

    /** Before the dashboard starts: the images of the harness, and none that an earlier run uploaded. */
    static void reset()
    {
        try
        {
            Files.createDirectories(directory());
            // the files only: a container may have the directory mounted
            for (Path image : files(directory()))
            {
                Files.delete(image);
            }
            for (Path image : files(ConfigLoader.resolveOrDefault("docker/dashboard").resolve("images")))
            {
                Files.copy(image, directory().resolve(image.getFileName().toString()));
            }
        }
        catch (IOException e)
        {
            throw new UncheckedIOException("cannot prepare the designer's images in " + directory(), e);
        }
    }

    private static List<Path> files(Path directory) throws IOException
    {
        try (Stream<Path> files = Files.list(directory))
        {
            return files.filter(Files::isRegularFile).toList();
        }
    }
}
