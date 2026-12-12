package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.general.component.TableButton;
import org.ikasan.esb.service.module.design.ModuleDesignService;

/** File &gt; Manage in the module designer: the saved designs, each of which can be deleted. */
public class ModuleDesignManageDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignManageDialog(ModuleDesignService service)
    {
        this.setId("moduleDesignManageDialog");
        this.title.setText(translate("header.module-designer.manage"));

        ModuleDesignGrid grid = new ModuleDesignGrid(service, "moduleDesignManageGrid");
        grid.setHeight("90%");
        grid.addColumn(new ComponentRenderer<>(design -> {
            Button delete = new TableButton(VaadinIcon.TRASH.create());
            delete.setId("moduleDesignDelete-" + design.getName());
            delete.getElement().setAttribute("title", translate("tooltip.module-designer.delete-design"));
            delete.addClickListener(event -> {
                // deleting cannot be undone: ask first
                ConfirmDialog confirm = new ConfirmDialog();
                confirm.setId("moduleDesignDeleteConfirm");
                confirm.setHeader(translate("header.module-designer.delete-design"));
                confirm.setText(String.format(translate("label.module-designer.delete-design"), design.getName()));
                confirm.setConfirmText(translate("button.delete"));
                confirm.setCancelText(translate("button.cancel"));
                confirm.setCancelable(true);
                confirm.addConfirmListener(confirmed -> {
                    service.deleteByName(design.getName());
                    grid.refresh();
                });
                confirm.open();
            });
            return delete;
        })).setKey("delete").setWidth("60px").setFlexGrow(0);

        this.content.add(grid);
        this.setWidth("800px");
        this.setHeight("600px");
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
