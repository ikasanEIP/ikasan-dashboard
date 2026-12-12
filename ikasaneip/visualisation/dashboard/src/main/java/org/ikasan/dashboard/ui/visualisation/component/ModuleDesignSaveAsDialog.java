package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.esb.service.module.design.ModuleDesignService;

import java.util.function.BiPredicate;

/**
 * File &gt; Save as in the module designer: name and describe the design. The name must be new: an existing design
 * is replaced only by opening it and saving.
 */
public class ModuleDesignSaveAsDialog extends AbstractCloseableResizableDialog
{
    private String name;
    private String description;

    /**
     * @param service to check that no design has the name already
     * @param save saves the design under the name and description; false if it could not
     */
    public ModuleDesignSaveAsDialog(ModuleDesignService service, BiPredicate<String, String> save)
    {
        this.setId("moduleDesignSaveAsDialog");
        this.title.setText(translate("header.module-designer.save-as"));

        TextField nameField = new TextField(translate("label.module-designer.design-name"));
        nameField.setId("moduleDesignNameField");
        nameField.setWidthFull();
        nameField.setRequiredIndicatorVisible(true);

        TextArea descriptionField = new TextArea(translate("label.module-designer.design-description"));
        descriptionField.setId("moduleDesignDescriptionField");
        descriptionField.setWidthFull();
        descriptionField.setHeight("160px");

        Button saveButton = new Button(translate("button.save"));
        saveButton.setId("moduleDesignSaveAsButton");
        saveButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        saveButton.addClickListener(event -> {
            String wanted = nameField.getValue() == null ? "" : nameField.getValue().trim();
            if (wanted.isEmpty())
            {
                nameField.setErrorMessage(translate("error.module-designer.design-name-empty"));
                nameField.setInvalid(true);
                return;
            }
            if (service.findByName(wanted) != null)
            {
                nameField.setErrorMessage(translate("error.module-designer.design-name-taken"));
                nameField.setInvalid(true);
                return;
            }
            String wantedDescription = ModuleDesignerFlowDialog.blankToNull(descriptionField.getValue());
            if (save.test(wanted, wantedDescription))
            {
                // only a saved design becomes the one the designer's Save saves to
                this.name = wanted;
                this.description = wantedDescription;
            }
            this.close();
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignSaveAsCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(nameField, descriptionField), saveButton, cancel);
        this.setWidth("500px");
        this.setHeight("420px");
    }

    /** The name the design was saved under, or null if it was not. */
    public String getName()
    {
        return name;
    }

    public String getDescription()
    {
        return description;
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
