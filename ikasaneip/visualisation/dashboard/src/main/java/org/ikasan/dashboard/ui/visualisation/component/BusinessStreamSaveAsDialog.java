package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.ModalityMode;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.html.NativeLabel;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.ikasan.mongo.persistence.business.stream.metadata.model.BusinessStreamMetaDataImpl;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BusinessStreamSaveAsDialog extends AbstractCloseableResizableDialog {

    Logger logger = LoggerFactory.getLogger(BusinessStreamSaveAsDialog.class);

    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;

    private SerializableConsumer<BusinessStreamMetaData> saved;

    /**
     * Constructor
     *
     * @param businessStreamMetaDataService
     * @param businessStreamJson
     * @param saved called once the business stream is stored.
     */
    public BusinessStreamSaveAsDialog(BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService,
                                      String businessStreamJson, SerializableConsumer<BusinessStreamMetaData> saved)
    {
        this.businessStreamMetaDataService = businessStreamMetaDataService;
        this.saved = saved;
        if(this.businessStreamMetaDataService == null)
        {
            throw new IllegalArgumentException("businessStreamMetaDataService cannot be null!");
        }
        this.init(businessStreamJson);
    }

    private void init(String businessStreamJson)
    {
        this.setModality(ModalityMode.STRICT);

        VerticalLayout verticalLayout = new VerticalLayout();

        Image mrSquidImage = new Image("/frontend/images/mr-squid-head.png", "");
        mrSquidImage.setHeight("35px");

        NativeLabel businessStreamHeader = new NativeLabel(String.format(getTranslation("label.upload-business-stream", UI.getCurrent().getLocale())));

        HorizontalLayout header = new HorizontalLayout();
        header.setWidthFull();
        header.setHeight("40px");
        header.add(mrSquidImage, businessStreamHeader);
        header.setVerticalComponentAlignment(FlexComponent.Alignment.CENTER, mrSquidImage, businessStreamHeader);

        verticalLayout.add(header);
        verticalLayout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, header);

        TextField businessStreamNameTextfield = new TextField(getTranslation("label.business-stream-name", UI.getCurrent().getLocale()));
        businessStreamNameTextfield.setWidthFull();

        TextArea businessStreamDescriptionTextfield = new TextArea(getTranslation("label.business-stream-description", UI.getCurrent().getLocale()));
        businessStreamDescriptionTextfield.setWidthFull();
        businessStreamDescriptionTextfield.setHeight("200px");


        Button saveButton = new Button(getTranslation("button.save", UI.getCurrent().getLocale()));
        saveButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent ->
        {
            try {
                boolean isValid = true;
                if (businessStreamNameTextfield.getValue() == null || businessStreamNameTextfield.getValue().isEmpty()) {
                    businessStreamNameTextfield.setErrorMessage(getTranslation("error.business-stream-name-empty", UI.getCurrent().getLocale()));
                    businessStreamNameTextfield.setInvalid(true);
                    isValid = false;
                }

                if (businessStreamDescriptionTextfield.getValue() == null || businessStreamDescriptionTextfield.getValue().isEmpty()) {
                    businessStreamDescriptionTextfield.setErrorMessage(getTranslation("error.business-stream-description-empty", UI.getCurrent().getLocale()));
                    businessStreamDescriptionTextfield.setInvalid(true);
                    isValid = false;
                }


                if (!isValid) {
                    return;
                }


                BusinessStreamMetaData businessStream = new BusinessStreamMetaDataImpl();
                businessStream.setId(businessStreamNameTextfield.getValue());
                businessStream.setName(businessStreamNameTextfield.getValue());
                businessStream.setDescription(businessStreamDescriptionTextfield.getValue());
                businessStream.setJson(businessStreamJson);

                if (this.businessStreamMetaDataService.findById(businessStream.getId()) != null) {
                    this.askBeforeReplacing(businessStream);
                    return;
                }

                this.save(businessStream);
            }
            catch (Exception e) {
                this.reportError(businessStreamNameTextfield.getValue(), e);
            }
        });

        Button cancelButton = new Button(getTranslation("button.cancel", UI.getCurrent().getLocale()));
        cancelButton.addClickListener(buttonClickEvent -> this.close());

        HorizontalLayout buttonLayout = new HorizontalLayout();
        buttonLayout.add(saveButton, cancelButton);

        verticalLayout.add(businessStreamNameTextfield, businessStreamDescriptionTextfield, buttonLayout);
        verticalLayout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, buttonLayout);
        this.content.add(verticalLayout);
        super.setWidth("600px");
        super.setHeight("600px");
    }


    private void askBeforeReplacing(BusinessStreamMetaData businessStream) {
        ConfirmDialog dialog = new ConfirmDialog(getTranslation("header.replace-business-stream", UI.getCurrent().getLocale()),
            String.format(getTranslation("label.replace-business-stream", UI.getCurrent().getLocale()), businessStream.getName()),
            getTranslation("button.replace", UI.getCurrent().getLocale()), event -> {
                try {
                    this.save(businessStream);
                }
                catch (Exception e) {
                    this.reportError(businessStream.getName(), e);
                }
            },
            getTranslation("button.cancel", UI.getCurrent().getLocale()), event -> {});
        dialog.setId("replaceBusinessStreamDialog");
        dialog.setConfirmButtonTheme("error primary");
        dialog.open();
    }

    private void save(BusinessStreamMetaData businessStream) {
        this.businessStreamMetaDataService.save(businessStream);
        this.saved.accept(businessStream);

        NotificationHelper.showUserNotification(getTranslation("notification.business-stream-saved", UI.getCurrent().getLocale()));
        this.close();
    }

    private void reportError(String name, Exception e) {
        logger.error(String.format("An error has occurred saving business stream[%s]", name), e);
        NotificationHelper.showUserNotification(getTranslation("notification.error-saving-business-stream", UI.getCurrent().getLocale()));
        this.close();
    }
}
