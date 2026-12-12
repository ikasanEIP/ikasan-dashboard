package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;

import java.util.function.Consumer;

/** The name of a route: a connection leaving a router. The router sends events down the route of that name. */
public class ModuleDesignerTransitionDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignerTransitionDialog(String existingName, Consumer<String> onSaved)
    {
        this.setId("moduleDesignerTransitionDialog");
        this.title.setText(translate("header.module-designer.route"));

        TextField name = new TextField(translate("label.module-designer.route-name"));
        name.setId("moduleDesignerRouteNameField");
        name.setWidthFull();
        name.setRequiredIndicatorVisible(true);
        name.setValue(ModuleDesignerFlowDialog.valueOf(existingName));

        Button save = new Button(translate("button.save"));
        save.setId("moduleDesignerRouteSaveButton");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        save.addClickListener(event -> {
            if (name.getValue() == null || name.getValue().isBlank())
            {
                name.setErrorMessage(translate("error.module-designer.route-name-empty"));
                name.setInvalid(true);
                return;
            }
            this.close();
            onSaved.accept(name.getValue().trim());
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignerRouteCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(name), save, cancel);
        this.setWidth("420px");
        this.setHeight("260px");
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
