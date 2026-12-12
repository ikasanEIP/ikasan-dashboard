package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleComponentType;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignCanvas.ComponentProperties;

import java.util.function.Consumer;

/**
 * A component's properties: a new component's, before it is put on the canvas, or one's on the canvas (double-click).
 * Its name and implementing class are required.
 */
public class ModuleDesignerComponentDialog extends AbstractCloseableResizableDialog
{
    /**
     * @param type the component's type, shown in the title
     * @param existing its properties, or null for a new component
     * @param onSaved given the properties when the user saves
     */
    public ModuleDesignerComponentDialog(ModuleComponentType type, ComponentProperties existing,
                                         Consumer<ComponentProperties> onSaved)
    {
        this.setId("moduleDesignerComponentDialog");
        this.title.setText(String.format(translate("header.module-designer.component"), translate(type.labelKey())));

        TextField name = field("label.module-designer.component-name", "moduleDesignerComponentNameField");
        name.setRequiredIndicatorVisible(true);
        TextField implementingClass = field("label.module-designer.component-implementing-class",
            "moduleDesignerComponentImplementingClassField");
        implementingClass.setRequiredIndicatorVisible(true);
        TextArea description = new TextArea(translate("label.module-designer.component-description"));
        description.setId("moduleDesignerComponentDescriptionField");
        description.setWidthFull();
        TextField configurationId = field("label.module-designer.component-configuration-id",
            "moduleDesignerComponentConfigurationIdField");
        TextField invokerConfigurationId = field("label.module-designer.component-invoker-configuration-id",
            "moduleDesignerComponentInvokerConfigurationIdField");

        if (existing != null)
        {
            name.setValue(ModuleDesignerFlowDialog.valueOf(existing.componentName()));
            implementingClass.setValue(ModuleDesignerFlowDialog.valueOf(existing.implementingClass()));
            description.setValue(ModuleDesignerFlowDialog.valueOf(existing.description()));
            configurationId.setValue(ModuleDesignerFlowDialog.valueOf(existing.configurationId()));
            invokerConfigurationId.setValue(ModuleDesignerFlowDialog.valueOf(existing.invokerConfigurationId()));
        }

        Button save = new Button(translate("button.save"));
        save.setId("moduleDesignerComponentSaveButton");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        save.addClickListener(event -> {
            boolean valid = required(name, "error.module-designer.component-name-empty");
            valid = required(implementingClass, "error.module-designer.component-implementing-class-empty") && valid;
            if (!valid)
            {
                return;
            }
            this.close();
            onSaved.accept(new ComponentProperties(name.getValue().trim(), implementingClass.getValue().trim(),
                ModuleDesignerFlowDialog.blankToNull(description.getValue()),
                ModuleDesignerFlowDialog.blankToNull(configurationId.getValue()),
                ModuleDesignerFlowDialog.blankToNull(invokerConfigurationId.getValue())));
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignerComponentCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content,
            List.of(name, implementingClass, description, configurationId, invokerConfigurationId), save, cancel);
        this.setWidth("560px");
        this.setHeight("620px");
    }

    private TextField field(String labelKey, String id)
    {
        TextField field = new TextField(translate(labelKey));
        field.setId(id);
        field.setWidthFull();
        return field;
    }

    private boolean required(TextField field, String errorKey)
    {
        if (field.getValue() == null || field.getValue().isBlank())
        {
            field.setErrorMessage(translate(errorKey));
            field.setInvalid(true);
            return false;
        }
        field.setInvalid(false);
        return true;
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
