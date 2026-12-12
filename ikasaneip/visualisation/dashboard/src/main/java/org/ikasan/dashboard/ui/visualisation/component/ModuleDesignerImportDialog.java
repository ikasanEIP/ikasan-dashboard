package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;

import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/**
 * Choose a deployed integration module to start a design from. Every integration module is offered, as the module
 * view and the business stream designer list them (decided 2026-12-11). Double-click a module, or choose it and press
 * Import.
 */
public class ModuleDesignerImportDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignerImportDialog(ModuleMetaDataService moduleMetaDataService, Consumer<ModuleMetaData> onChosen)
    {
        this.setId("moduleDesignerImportDialog");
        this.title.setText(translate("header.module-designer.import"));

        List<ModuleMetaData> modules = moduleMetaDataService.findAll().stream()
            .filter(module -> module.getType() == ModuleType.INTEGRATION_MODULE && module.getName() != null)
            .sorted(Comparator.comparing(module -> module.getName().toLowerCase()))
            .toList();

        Grid<ModuleMetaData> grid = new Grid<>();
        grid.setId("moduleDesignerImportGrid");
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES);
        grid.addColumn(ModuleMetaData::getName).setHeader(translate("table-header.module-designer.module")).setFlexGrow(2);
        grid.addColumn(ModuleMetaData::getDescription).setHeader(translate("table-header.module-designer.description")).setFlexGrow(3);
        grid.addColumn(module -> module.getFlows() == null ? 0 : module.getFlows().size())
            .setHeader(translate("table-header.module-designer.flows")).setFlexGrow(1);
        grid.setItems(modules);
        grid.setSizeFull();

        Button importButton = new Button(translate("button.module-designer.import"));
        importButton.setId("moduleDesignerImportConfirmButton");
        importButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        importButton.setEnabled(false);
        grid.addSelectionListener(event -> importButton.setEnabled(event.getFirstSelectedItem().isPresent()));
        importButton.addClickListener(event -> grid.getSelectedItems().stream().findFirst().ifPresent(module -> {
            this.close();
            onChosen.accept(module);
        }));
        grid.addItemDoubleClickListener(event -> {
            this.close();
            onChosen.accept(event.getItem());
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignerImportCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(grid), importButton, cancel);
        this.setWidth("900px");
        this.setHeight("600px");
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
