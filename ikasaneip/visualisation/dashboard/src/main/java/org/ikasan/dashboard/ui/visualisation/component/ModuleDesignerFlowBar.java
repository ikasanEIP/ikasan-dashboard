package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.data.provider.ListDataProvider;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;

import java.util.function.Consumer;

/**
 * The bar above the module designer's canvas: the module's properties, which flow is on the canvas, and adding,
 * describing and deleting flows. It also says which saved design is open.
 */
public class ModuleDesignerFlowBar extends HorizontalLayout
{
    private final Select<ModuleDesignFlow> flowSelect = new Select<>();
    private final Button flowProperties;
    private final Button deleteFlow;
    private final Button tidyFlow;
    private final Span design = new Span();
    private final Span noFlow = new Span();
    private boolean refreshing = false;

    /**
     * @param onModule the Module button
     * @param onSelect the user chose another flow: its id
     * @param onAdd the Add Flow button
     * @param onProperties the Flow Properties button
     * @param onDelete the Delete Flow button
     * @param onValidate the Validate button
     * @param onExport the Export button
     * @param onImport the Import Module button
     * @param onTidy the Tidy Flow button
     */
    public ModuleDesignerFlowBar(Runnable onModule, Consumer<String> onSelect, Runnable onAdd, Runnable onProperties,
                                 Runnable onDelete, Runnable onValidate, Runnable onExport, Runnable onImport,
                                 Runnable onTidy)
    {
        this.setId("moduleDesignerFlowBar");
        this.setWidthFull();
        this.setAlignItems(FlexComponent.Alignment.BASELINE);

        Button module = new Button(translate("button.module-designer.module"), VaadinIcon.PACKAGE.create());
        module.setId("moduleDesignerModulePropertiesButton");
        module.addClickListener(event -> onModule.run());

        flowSelect.setId("moduleDesignerFlowSelect");
        flowSelect.setLabel(translate("label.module-designer.flow"));
        flowSelect.setItemLabelGenerator(ModuleDesignFlow::getFlowName);
        flowSelect.setWidth("280px");
        flowSelect.addValueChangeListener(event -> {
            if (!refreshing && event.isFromClient() && event.getValue() != null)
            {
                onSelect.accept(event.getValue().getId());
            }
        });

        Button addFlow = new Button(translate("button.module-designer.add-flow"), VaadinIcon.PLUS.create());
        addFlow.setId("moduleDesignerAddFlowButton");
        addFlow.addClickListener(event -> onAdd.run());

        flowProperties = new Button(translate("button.module-designer.flow-properties"), VaadinIcon.EDIT.create());
        flowProperties.setId("moduleDesignerFlowPropertiesButton");
        flowProperties.addClickListener(event -> onProperties.run());

        deleteFlow = new Button(translate("button.module-designer.delete-flow"), VaadinIcon.TRASH.create());
        deleteFlow.setId("moduleDesignerDeleteFlowButton");
        deleteFlow.addClickListener(event -> onDelete.run());

        Button validate = new Button(translate("button.module-designer.validate"), VaadinIcon.CHECK_SQUARE_O.create());
        validate.setId("moduleDesignerValidateButton");
        validate.addClickListener(event -> onValidate.run());

        Button export = new Button(translate("button.module-designer.export"), VaadinIcon.DOWNLOAD.create());
        export.setId("moduleDesignerExportButton");
        export.addClickListener(event -> onExport.run());

        tidyFlow = new Button(translate("button.module-designer.tidy-flow"), VaadinIcon.SITEMAP.create());
        tidyFlow.setId("moduleDesignerTidyButton");
        tidyFlow.addClickListener(event -> onTidy.run());

        Button importModule = new Button(translate("button.module-designer.import-module"), VaadinIcon.UPLOAD.create());
        importModule.setId("moduleDesignerImportButton");
        importModule.addClickListener(event -> onImport.run());

        noFlow.setId("moduleDesignerNoFlowHint");
        noFlow.setText(translate("label.module-designer.no-flow"));
        noFlow.getStyle().set("font-style", "italic");

        design.setId("moduleDesignerDesignName");
        design.getStyle().set("margin-left", "auto");

        this.add(module, flowSelect, addFlow, flowProperties, deleteFlow, tidyFlow, validate, export, importModule, noFlow, design);
    }

    /** Show the design's flows, with its current flow chosen, and the name it is saved under (null: not saved). */
    public void refresh(ModuleDesignModel model, String designName)
    {
        refreshing = true;
        try
        {
            ModuleDesignFlow current = model.currentFlow();
            // a flow is known by its id: its drawing, and so its hash code, changes while it is listed
            flowSelect.setItems(new ListDataProvider<>(model.getFlows())
            {
                @Override
                public Object getId(ModuleDesignFlow flow)
                {
                    return flow.getId();
                }
            });
            flowSelect.setValue(current);
            boolean hasFlow = current != null;
            flowSelect.setEnabled(!model.getFlows().isEmpty());
            flowProperties.setEnabled(hasFlow);
            deleteFlow.setEnabled(hasFlow);
            tidyFlow.setEnabled(hasFlow);
            noFlow.setVisible(model.getFlows().isEmpty());
            design.setText(designName == null ? translate("label.module-designer.unsaved-design")
                : String.format(translate("label.module-designer.design"), designName));
        }
        finally
        {
            refreshing = false;
        }
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
