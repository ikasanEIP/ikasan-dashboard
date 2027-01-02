package org.ikasan.dashboard.ui.visualisation.actions;

import com.vaadin.flow.function.SerializableBiConsumer;
import org.ikasan.dashboard.ui.visualisation.component.BusinessStreamOpenDialog;
import org.ikasan.designer.function.OpenFunction;
import org.ikasan.designer.model.StoredDiagram;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;

public class BusinessStreamOpenFunction implements OpenFunction {

    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;
    private ModuleMetaDataService moduleMetaDataService;

    public BusinessStreamOpenFunction(BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService, ModuleMetaDataService moduleMetaDataService) {
        this.businessStreamMetaDataService = businessStreamMetaDataService;
        this.moduleMetaDataService = moduleMetaDataService;
    }

    @Override
    public void open(SerializableBiConsumer<StoredDiagram, String> opened) {
        BusinessStreamOpenDialog businessStreamOpenDialog
            = new BusinessStreamOpenDialog(this.businessStreamMetaDataService, moduleMetaDataService);
        businessStreamOpenDialog.open();

        businessStreamOpenDialog.addOpenedChangeListener(dialogOpenedChangeEvent -> {
            BusinessStreamMetaData<?> chosen = businessStreamOpenDialog.getBusinessStreamMetaData();
            if(!businessStreamOpenDialog.isOpened() && chosen != null) {
                opened.accept(StoredBusinessStreams.describe(chosen), chosen.getJson());
            }
        });
    }
}
