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

import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

public class BusinessStreamIntegratedSystemUploadDialog extends AbstractCloseableResizableDialog
{
    private static final Logger logger = LoggerFactory.getLogger(BusinessStreamIntegratedSystemUploadDialog.class);

    private byte[] businessStreamFile;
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


        UploadHandler inMemoryHandler = UploadHandler.inMemory((metadata, dataStream) -> {
            this.filename = metadata.fileName();
            businessStreamFile = dataStream;
        });
        Upload upload = new Upload(inMemoryHandler);
        upload.setMaxFiles(1);

        Button saveButton = new Button(getTranslation("button.save", UI.getCurrent().getLocale()));
        saveButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent ->
        {
            try {
                this.writeFile();
                this.uploaded = true;
            }
            catch (IOException e) {
                logger.error("Error uploading integrated system file", e);
            }

            this.close();
        });

        Button cancelButton = new Button(getTranslation("button.cancel", UI.getCurrent().getLocale()));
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

    private void writeFile() throws IOException {
        FileOutputStream fileWriter = null;
        try {
            fileWriter = new FileOutputStream(this.uploadPath + "/" + filename);
            fileWriter.write(this.businessStreamFile);
        }
        catch (IOException e) {
            logger.error("Could not write integrated system file [{}]", filename, e);
        }
        finally {
            if(fileWriter != null) {
                fileWriter.flush();
                fileWriter.close();
            }
        }
    }

    public Path getFilePath() {
        return Paths.get(this.uploadPath + "/" +this.filename);
    }

    public boolean isUploaded() {
        return uploaded;
    }
}
