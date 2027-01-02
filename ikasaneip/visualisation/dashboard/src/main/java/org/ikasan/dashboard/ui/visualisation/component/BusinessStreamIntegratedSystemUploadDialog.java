package org.ikasan.dashboard.ui.visualisation.component;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.NativeLabel;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.server.streams.UploadHandler;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;

/**
 * Adds an image for integrated systems to the directory of these images. Only an image the designer can show is taken.
 */
public class BusinessStreamIntegratedSystemUploadDialog extends AbstractCloseableResizableDialog
{
    private static final Logger logger = LoggerFactory.getLogger(BusinessStreamIntegratedSystemUploadDialog.class);

    private static final String[] EXTENSIONS = {".png", ".jpg", ".jpeg", ".gif", ".bmp"};
    // the same formats, as ImageIO names them
    private static final Set<String> FORMATS = Set.of("png", "jpeg", "gif", "bmp");

    private byte[] image;
    private String filename;
    private String uploadPath;
    private boolean uploaded=false;

    /**
     * Constructor
     *
     */
    public BusinessStreamIntegratedSystemUploadDialog(String uploadPath)
    {
        this.uploadPath = uploadPath;
        init();
    }


    private void init()
    {
        this.setModality(ModalityMode.STRICT);

        VerticalLayout verticalLayout = new VerticalLayout();

        Image mrSquidImage = new Image("/frontend/images/mr-squid-head.png", "");
        mrSquidImage.setHeight("35px");

        NativeLabel businessStreamHeader = new NativeLabel(getTranslation("label.add-integrated-system", UI.getCurrent().getLocale()));

        HorizontalLayout header = new HorizontalLayout();
        header.setWidthFull();
        header.setHeight("40px");
        header.add(mrSquidImage, businessStreamHeader);
        header.setVerticalComponentAlignment(FlexComponent.Alignment.CENTER, mrSquidImage, businessStreamHeader);

        verticalLayout.add(header);
        verticalLayout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, header);


        Upload upload = new Upload();
        upload.setId("integratedSystemUpload");
        upload.setUploadHandler(UploadHandler.inMemory((metadata, file) -> {
            if(canBeShown(file)) {
                this.filename = new File(metadata.fileName()).getName();
                this.image = file;
            }
            else {
                this.image = null;
                upload.clearFileList();
                this.showError("error.integrated-system-not-an-image");
            }
        }));
        upload.setMaxFiles(1);
        upload.setAcceptedFileExtensions(EXTENSIONS);
        upload.addFileRejectedListener(event -> this.showError("error.integrated-system-not-an-image"));
        upload.addFileRemovedListener(event -> this.image = null);

        Button saveButton = new Button(getTranslation("button.save", UI.getCurrent().getLocale()));
        saveButton.setId("integratedSystemUploadSaveButton");
        saveButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent -> this.save());

        Button cancelButton = new Button(getTranslation("button.cancel", UI.getCurrent().getLocale()));
        cancelButton.setId("integratedSystemUploadCancelButton");
        cancelButton.addClickListener(buttonClickEvent -> this.close());

        HorizontalLayout buttonLayout = new HorizontalLayout();
        buttonLayout.add(saveButton, cancelButton);

        verticalLayout.add(upload, buttonLayout);
        verticalLayout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, upload, buttonLayout);
        this.content.add(verticalLayout);
        super.setWidth("400px");
        super.setHeight("300px");
        super.showResize(false);
    }

    /**
     * Store the image and close, or say why it cannot be stored and let the user choose again.
     */
    private void save() {
        if(this.image == null) {
            this.showError("error.integrated-system-no-image");
            return;
        }

        try {
            Files.write(this.getFilePath(), this.image);
        }
        catch (IOException e) {
            logger.error("Could not write integrated system file [{}]", this.getFilePath(), e);
            this.showError("error.integrated-system-not-saved");
            return;
        }

        this.uploaded = true;
        this.close();
    }

    /**
     * Whether the designer can show a file, whatever its name says: it reads the size of the image, and the browser draws it.
     */
    private static boolean canBeShown(byte[] file) {
        try(ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            return readers.hasNext() && FORMATS.contains(readers.next().getFormatName().toLowerCase(Locale.ROOT))
                && ImageIO.read(new ByteArrayInputStream(file)) != null;
        }
        catch (IOException | RuntimeException e) {
            logger.debug("Not an image that can be read", e);
            return false;
        }
    }

    private void showError(String key) {
        NotificationHelper.showErrorNotification(getTranslation(key, UI.getCurrent().getLocale()));
    }

    public Path getFilePath() {
        return Paths.get(this.uploadPath, this.filename);
    }

    public boolean isUploaded() {
        return uploaded;
    }
}
