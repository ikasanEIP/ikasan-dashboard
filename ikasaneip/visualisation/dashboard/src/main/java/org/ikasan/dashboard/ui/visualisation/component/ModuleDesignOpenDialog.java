package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignService;

import java.util.function.Consumer;

/** File &gt; Open in the module designer: double-click a saved design to open it. */
public class ModuleDesignOpenDialog extends AbstractCloseableResizableDialog
{
    public ModuleDesignOpenDialog(ModuleDesignService service, Consumer<ModuleDesign> onChosen)
    {
        this.setId("moduleDesignOpenDialog");
        this.title.setText(getTranslation("header.module-designer.open", UI.getCurrent().getLocale()));

        ModuleDesignGrid grid = new ModuleDesignGrid(service, "moduleDesignOpenGrid");
        grid.setHeight("90%");
        grid.addItemDoubleClickListener(event -> {
            this.close();
            onChosen.accept(event.getItem());
        });

        this.content.add(grid);
        this.setWidth("800px");
        this.setHeight("600px");
    }
}
