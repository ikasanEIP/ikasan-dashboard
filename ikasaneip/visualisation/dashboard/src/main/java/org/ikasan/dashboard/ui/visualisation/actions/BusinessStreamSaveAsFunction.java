package org.ikasan.dashboard.ui.visualisation.actions;

import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.dashboard.ui.visualisation.component.BusinessStreamSaveAsDialog;
import org.ikasan.designer.function.SaveAsFunction;
import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;

public class BusinessStreamSaveAsFunction implements SaveAsFunction {

    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;

    public BusinessStreamSaveAsFunction(BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService) {
        this.businessStreamMetaDataService = businessStreamMetaDataService;
    }

    @Override
    public void saveAs(String json, SerializableConsumer<StoredDiagram> saved) {
        new BusinessStreamSaveAsDialog(this.businessStreamMetaDataService, json,
            businessStream -> saved.accept(StoredBusinessStreams.describe(businessStream))).open();
    }
}
