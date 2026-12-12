package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;

/**
 * The properties of the module a design describes: its name, description and version. Its type is an integration
 * module, always: scheduler agents are not designed here. Nothing here is required: the Validate action (Phase 6) says what is
 * missing.
 */
public class ModuleDesignerModuleDialog extends AbstractCloseableResizableDialog
{
    /**
     * @param model the design, whose module properties the dialog sets when the user saves
     * @param onSaved run after they are set
     */
    public ModuleDesignerModuleDialog(ModuleDesignModel model, Runnable onSaved)
    {
        this.setId("moduleDesignerModuleDialog");
        this.title.setText(translate("header.module-designer.module-properties"));

        TextField name = new TextField(translate("label.module-designer.module-name"));
        name.setId("moduleDesignerModuleNameField");
        name.setWidthFull();
        name.setValue(ModuleDesignerFlowDialog.valueOf(model.getModuleName()));

        TextField version = new TextField(translate("label.module-designer.module-version"));
        version.setId("moduleDesignerModuleVersionField");
        version.setWidthFull();
        version.setValue(ModuleDesignerFlowDialog.valueOf(model.getVersion()));

        TextArea description = new TextArea(translate("label.module-designer.module-description"));
        description.setId("moduleDesignerModuleDescriptionField");
        description.setWidthFull();
        description.setValue(ModuleDesignerFlowDialog.valueOf(model.getDescription()));

        Select<String> type = new Select<>();
        type.setId("moduleDesignerModuleTypeSelect");
        type.setLabel(translate("label.module-designer.module-type"));
        type.setItems(ModuleDesignModel.DEFAULT_MODULE_TYPE);
        type.setItemLabelGenerator(value -> translate("label.module-designer.module-type." + value));
        type.setValue(ModuleDesignModel.DEFAULT_MODULE_TYPE);
        type.setReadOnly(true);
        type.setWidthFull();

        Button save = new Button(translate("button.save"));
        save.setId("moduleDesignerModuleSaveButton");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        save.addClickListener(event -> {
            model.setModuleName(ModuleDesignerFlowDialog.blankToNull(name.getValue()));
            model.setVersion(ModuleDesignerFlowDialog.blankToNull(version.getValue()));
            model.setDescription(ModuleDesignerFlowDialog.blankToNull(description.getValue()));
            model.setModuleType(type.getValue());
            this.close();
            onSaved.run();
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignerModuleCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(name, version, description, type), save, cancel);
        this.setWidth("500px");
        this.setHeight("520px");
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
