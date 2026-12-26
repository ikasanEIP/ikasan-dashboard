package org.ikasan.dashboard.ui.visualisation.component;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.github.mvysny.kaributesting.v10.UploadKt;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.upload.Upload;
import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static com.github.mvysny.kaributesting.v10.LocatorJ._click;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * The business stream designer's "add integrated system" upload: the uploaded file is saved in the upload folder
 * under the name it was uploaded with (it used to be saved as "null", as the name was never taken from the upload).
 */
public class BusinessStreamIntegratedSystemUploadDialogTest
{
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    private File uploadPath;
    private BusinessStreamIntegratedSystemUploadDialog dialog;

    @Before
    public void openDialog() throws Exception
    {
        MockVaadin.setup();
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
        byte[] image = "an integrated system's image".getBytes(StandardCharsets.UTF_8);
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
        UploadKt._upload(upload, "first.png", "image/png", new byte[] {1});
        UploadKt._upload(upload, "second.png", "image/png", new byte[] {2});

        _click(button("button.save"));

        assertArrayEquals(new byte[] {2}, Files.readAllBytes(uploadPath.toPath().resolve("second.png")));
        assertEquals(uploadPath.toPath().resolve("second.png"), dialog.getFilePath());
    }

    @Test
    public void cancelSavesNothing() throws Exception
    {
        UploadKt._upload(_get(dialog, Upload.class), "orders-system.png", "image/png", new byte[] {1, 2, 3});

        _click(button("button.cancel"));

        try (var files = Files.list(uploadPath.toPath()))
        {
            assertEquals("nothing written", 0, files.count());
        }
        assertFalse(dialog.isUploaded());
        assertFalse(dialog.isOpened());
    }
}
