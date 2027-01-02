package org.ikasan.dashboard.ui.visualisation.actions;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.ikasan.designer.function.SaveChangesFunction;
import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.mongo.persistence.business.stream.metadata.model.BusinessStreamMetaDataImpl;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Saves the changes of a business stream that was opened in the designer. When the stored stream is not the one that was
 * opened any more, as someone else saved or deleted it, the user is asked first.
 */
public class BusinessStreamSaveFunction implements SaveChangesFunction {
    Logger logger = LoggerFactory.getLogger(BusinessStreamSaveFunction.class);

    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;

    public BusinessStreamSaveFunction(BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService) {
        this.businessStreamMetaDataService = businessStreamMetaDataService;
    }

    @Override
    public void save(StoredDiagram diagram, String json, SerializableConsumer<StoredDiagram> saved) {
        BusinessStreamMetaData<?> stored;
        try {
            stored = this.businessStreamMetaDataService.findById(diagram.id());
        }
        catch (Exception e) {
            this.reportError(diagram, e);
            return;
        }

        if(stored == null) {
            this.ask("businessStreamDeletedDialog", "header.business-stream-deleted", "label.business-stream-deleted",
                "button.save-again", diagram, json, saved);
        }
        else if(!StoredBusinessStreams.describe(stored).version().equals(diagram.version())) {
            this.ask("businessStreamChangedDialog", "header.business-stream-changed", "label.business-stream-changed",
                "button.replace", diagram, json, saved);
        }
        else {
            this.store(diagram, json, saved);
        }
    }

    private void ask(String id, String header, String text, String confirm, StoredDiagram diagram, String json
        , SerializableConsumer<StoredDiagram> saved) {
        UI ui = UI.getCurrent();
        ConfirmDialog dialog = new ConfirmDialog(ui.getTranslation(header), String.format(ui.getTranslation(text), diagram.name()),
            ui.getTranslation(confirm), event -> this.store(diagram, json, saved),
            ui.getTranslation("button.cancel"), event -> {});
        dialog.setId(id);
        dialog.setConfirmButtonTheme("error primary");
        dialog.open();
    }

    private void store(StoredDiagram diagram, String json, SerializableConsumer<StoredDiagram> saved) {
        BusinessStreamMetaData<?> businessStreamMetaData = new BusinessStreamMetaDataImpl();
        businessStreamMetaData.setId(diagram.id());
        businessStreamMetaData.setName(diagram.name());
        businessStreamMetaData.setDescription(diagram.description());
        businessStreamMetaData.setJson(json);

        try {
            this.businessStreamMetaDataService.save(businessStreamMetaData);
        }
        catch (Exception e) {
            this.reportError(diagram, e);
            return;
        }

        saved.accept(StoredBusinessStreams.describe(businessStreamMetaData));
        NotificationHelper.showUserNotification(UI.getCurrent().getTranslation("notification.business-stream-saved"));
    }

    private void reportError(StoredDiagram diagram, Exception e) {
        logger.error(String.format("An error has occurred saving business stream[%s]", diagram.name()), e);
        NotificationHelper.showUserNotification(UI.getCurrent().getTranslation("notification.error-saving-business-stream"));
    }
}
