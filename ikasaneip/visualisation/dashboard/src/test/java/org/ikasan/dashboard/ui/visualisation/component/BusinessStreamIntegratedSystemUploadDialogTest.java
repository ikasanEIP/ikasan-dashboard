package org.ikasan.dashboard.ui.visualisation.component;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.UploadKt;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.upload.Upload;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static com.github.mvysny.kaributesting.v10.LocatorJ._click;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The business stream designer's "add integrated system" upload: an image is saved in the upload folder under the name it
 * was uploaded with. Anything else is refused, with a message and without a trace in the folder.
 */
public class BusinessStreamIntegratedSystemUploadDialogTest
{
    private static final NotificationHelper MESSAGES = new NotificationHelper();

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private File uploadPath;
    private BusinessStreamIntegratedSystemUploadDialog dialog;

    @Before
    public void openDialog() throws Exception
    {
        MockVaadin.setup();
        MESSAGES.resetLastMessage();
        uploadPath = folder.newFolder("integrated-systems");
        dialog = new BusinessStreamIntegratedSystemUploadDialog(uploadPath.getAbsolutePath());
        dialog.open();
    }

    @After
    public void tearDown()
    {
        MockVaadin.tearDown();
    }

    private Button button(String key)
    {
        String text = UI.getCurrent().getTranslation(key, UI.getCurrent().getLocale());
        return _get(dialog, Button.class, spec -> spec.withText(text));
    }

    @Test
    public void theUploadedFileIsSavedUnderItsOwnName() throws Exception
    {
        byte[] image = image("png");
        UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", image);

        _click(button("button.save"));

        Path saved = uploadPath.toPath().resolve("orders-system.png");
        assertTrue("saved as " + saved, Files.isRegularFile(saved));
        assertArrayEquals(image, Files.readAllBytes(saved));
        assertFalse("no file named null", Files.exists(uploadPath.toPath().resolve("null")));
        assertEquals(saved, dialog.getFilePath());
        assertTrue(dialog.isUploaded());
        assertFalse("Save closes the dialog", dialog.isOpened());
    }

    @Test
    public void aSecondUploadIsSavedUnderTheSecondName() throws Exception
    {
        Upload upload = _get(dialog, Upload.class);
        byte[] second = image("gif");
        UploadKt._upload(upload, "first.png", "image/png", image("png"));
        UploadKt._upload(upload, "second.gif", "image/gif", second);

        _click(button("button.save"));

        assertArrayEquals(second, Files.readAllBytes(uploadPath.toPath().resolve("second.gif")));
        assertEquals(uploadPath.toPath().resolve("second.gif"), dialog.getFilePath());
    }

    @Test
    public void cancelSavesNothing() throws Exception
    {
        UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", image("png"));

        _click(button("button.cancel"));

        assertNothingIsSaved();
        assertFalse(dialog.isOpened());
    }

    @Test
    public void everyFormatTheDesignerShowsIsSaved() throws Exception
    {
        for (String file : List.of("a.png", "b.jpg", "c.jpeg", "d.GIF", "e.bmp"))
        {
            BusinessStreamIntegratedSystemUploadDialog another = new BusinessStreamIntegratedSystemUploadDialog(uploadPath.getAbsolutePath());
            another.open();
            String format = file.substring(file.indexOf('.') + 1).toLowerCase();
            byte[] image = image(format);
            UploadKt._upload(_get(another, Upload.class), file, "image/" + format, image);

            _click(_get(another, Button.class, spec -> spec.withId("integratedSystemUploadSaveButton")));

            assertTrue(file, another.isUploaded());
            assertArrayEquals(file, image, Files.readAllBytes(uploadPath.toPath().resolve(file)));
        }
    }

    /** The name is not enough: a file that only calls itself an image cannot be shown. */
    @Test
    public void aFileThatIsNotAnImageIsRefused() throws Exception
    {
        byte[] svg = "<svg xmlns=\"http://www.w3.org/2000/svg\"/>".getBytes(StandardCharsets.UTF_8);
        byte[] cutOff = Arrays.copyOf(image("png"), 40);
        for (byte[] file : List.of(svg, "a text".getBytes(StandardCharsets.UTF_8), new byte[0], cutOff, image("tiff")))
        {
            UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", file);
            expectMessage("error.integrated-system-not-an-image");

            _click(button("button.save"));
            expectMessage("error.integrated-system-no-image");
            assertTrue("the user can choose again", dialog.isOpened());
            assertNothingIsSaved();
        }
    }

    @Test
    public void aRefusedFileDoesNotLeaveTheOneBeforeItToBeSaved() throws Exception
    {
        UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", image("png"));
        UploadKt._upload(_get(dialog, Upload.class), "notes.png", "image/png", "a text".getBytes(StandardCharsets.UTF_8));
        expectMessage("error.integrated-system-not-an-image");

        _click(button("button.save"));

        expectMessage("error.integrated-system-no-image");
        assertNothingIsSaved();
    }

    @Test
    public void saveWithoutAFileAsksForOne() throws Exception
    {
        _click(button("button.save"));

        expectMessage("error.integrated-system-no-image");
        assertTrue(dialog.isOpened());
        assertNothingIsSaved();
    }

    @Test
    public void anImageThatCannotBeWrittenIsNotReportedAsSaved() throws Exception
    {
        UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", image("png"));
        Files.delete(uploadPath.toPath());

        _click(button("button.save"));

        expectMessage("error.integrated-system-not-saved");
        assertTrue(dialog.isOpened());
        assertFalse(dialog.isUploaded());
    }

    /** An image of two by two pixels. */
    private static byte[] image(String format) throws Exception
    {
        ByteArrayOutputStream image = new ByteArrayOutputStream();
        assertTrue(format, ImageIO.write(new BufferedImage(2, 2, BufferedImage.TYPE_INT_RGB), format, image));
        return image.toByteArray();
    }

    private static void expectMessage(String key)
    {
        assertEquals(UI.getCurrent().getTranslation(key, UI.getCurrent().getLocale()), MESSAGES.getLastMessage());
        MESSAGES.resetLastMessage();
    }

    private void assertNothingIsSaved() throws Exception
    {
        try (var files = Files.list(uploadPath.toPath()))
        {
            assertEquals("nothing written", 0, files.count());
        }
        assertFalse(dialog.isUploaded());
    }
}
