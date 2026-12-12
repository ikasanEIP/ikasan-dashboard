package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Span;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.adapter.service.FlowMetaDataToFlowCanvasAdapter.LeftOut;

import java.util.List;

/** What of an imported module the design does not hold, one row each: its flow, what, and why. */
public class ModuleDesignerImportNotesDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignerImportNotesDialog(String moduleName, List<LeftOut> leftOut)
    {
        this.setId("moduleDesignerImportNotesDialog");
        this.title.setText(translate("header.module-designer.import-notes"));

        Span intro = new Span(String.format(translate("label.module-designer.import-notes"), moduleName));
        intro.setId("moduleDesignerImportNotesIntro");

        Grid<LeftOut> grid = new Grid<>();
        grid.setId("moduleDesignerImportNotes");
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_WRAP_CELL_CONTENT);
        grid.addColumn(LeftOut::flowName).setHeader(translate("table-header.module-designer.flow")).setFlexGrow(2);
        grid.addColumn(LeftOut::what).setHeader(translate("table-header.module-designer.left-out")).setFlexGrow(3);
        grid.addColumn(note -> translate("label.module-designer.left-out." + note.reason().name()))
            .setHeader(translate("table-header.module-designer.why")).setFlexGrow(4);
        grid.setItems(leftOut);
        grid.setSizeFull();

        Button close = new Button(translate("button.close"));
        close.setId("moduleDesignerImportNotesCloseButton");
        close.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(intro, grid), close);
        this.setWidth("900px");
        this.setHeight("500px");
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
