package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextArea;
import com.vaadin.flow.component.textfield.TextField;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;

import java.util.function.Consumer;

/**
 * A flow's properties: a new flow's (Add Flow) or the current flow's (Flow Properties). The name is required and no
 * other flow of the module may have it.
 */
public class ModuleDesignerFlowDialog extends AbstractCloseableResizableDialog
{
    static final String[] STARTUP_TYPES = {"AUTOMATIC", "MANUAL", "DISABLED"};

    /**
     * @param model the design, to check the name against its other flows
     * @param flow the flow to edit, or null to describe a new one
     * @param onSaved given the flow, its properties set, when the user saves (a new flow is not yet in the design)
     */
    public ModuleDesignerFlowDialog(ModuleDesignModel model, ModuleDesignFlow flow, Consumer<ModuleDesignFlow> onSaved)
    {
        boolean isNew = flow == null;
        this.setId("moduleDesignerFlowDialog");
        this.title.setText(translate(isNew ? "header.module-designer.new-flow" : "header.module-designer.flow-properties"));

        TextField name = new TextField(translate("label.module-designer.flow-name"));
        name.setId("moduleDesignerFlowNameField");
        name.setWidthFull();
        name.setRequiredIndicatorVisible(true);

        TextField configurationId = new TextField(translate("label.module-designer.flow-configuration-id"));
        configurationId.setId("moduleDesignerFlowConfigurationIdField");
        configurationId.setWidthFull();

        Select<String> startupType = new Select<>();
        startupType.setId("moduleDesignerFlowStartupTypeSelect");
        startupType.setLabel(translate("label.module-designer.flow-startup-type"));
        startupType.setItems(STARTUP_TYPES);
        startupType.setItemLabelGenerator(type -> translate("label.module-designer.flow-startup-type." + type));
        startupType.setWidthFull();

        TextArea startupComment = new TextArea(translate("label.module-designer.flow-startup-comment"));
        startupComment.setId("moduleDesignerFlowStartupCommentField");
        startupComment.setWidthFull();

        if (isNew)
        {
            startupType.setValue(ModuleDesignFlow.DEFAULT_STARTUP_TYPE);
        }
        else
        {
            name.setValue(valueOf(flow.getFlowName()));
            configurationId.setValue(valueOf(flow.getConfigurationId()));
            startupType.setValue(flow.getFlowStartupType() == null ? ModuleDesignFlow.DEFAULT_STARTUP_TYPE : flow.getFlowStartupType());
            startupComment.setValue(valueOf(flow.getFlowStartupComment()));
        }

        Button save = new Button(translate("button.save"));
        save.setId("moduleDesignerFlowSaveButton");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        save.addClickListener(event -> {
            String flowName = name.getValue() == null ? "" : name.getValue().trim();
            if (flowName.isEmpty())
            {
                name.setErrorMessage(translate("error.module-designer.flow-name-empty"));
                name.setInvalid(true);
                return;
            }
            if (model.isFlowNameTaken(flowName, isNew ? null : flow.getId()))
            {
                name.setErrorMessage(translate("error.module-designer.flow-name-taken"));
                name.setInvalid(true);
                return;
            }
            ModuleDesignFlow result = isNew ? ModuleDesignFlow.create(flowName) : flow;
            result.setFlowName(flowName);
            result.setConfigurationId(blankToNull(configurationId.getValue()));
            result.setFlowStartupType(startupType.getValue());
            result.setFlowStartupComment(blankToNull(startupComment.getValue()));
            this.close();
            onSaved.accept(result);
        });

        Button cancel = new Button(translate("button.cancel"));
        cancel.setId("moduleDesignerFlowCancelButton");
        cancel.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(name, configurationId, startupType, startupComment), save, cancel);
        this.setWidth("500px");
        this.setHeight("520px");
    }

    static String valueOf(String value)
    {
        return value == null ? "" : value;
    }

    static String blankToNull(String value)
    {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
