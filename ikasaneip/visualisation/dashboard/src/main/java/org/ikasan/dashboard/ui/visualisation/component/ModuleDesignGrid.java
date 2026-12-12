package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignService;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/** The saved module designs, by name, read a page at a time: the list the Open and Manage dialogs show. */
public class ModuleDesignGrid extends Grid<ModuleDesign>
{
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public ModuleDesignGrid(ModuleDesignService service, String id)
    {
        this.setId(id);
        this.setWidthFull();
        this.addColumn(ModuleDesign::getName).setHeader(translate("table-header.module-designer.name"))
            .setKey("name").setFlexGrow(16);
        this.addColumn(ModuleDesign::getDescription).setHeader(translate("table-header.module-designer.description"))
            .setKey("description").setFlexGrow(24);
        this.addColumn(ModuleDesign::getModifiedBy).setHeader(translate("table-header.module-designer.modified-by"))
            .setKey("modifiedBy").setFlexGrow(8);
        this.addColumn(design -> design.getTimestamp() <= 0 ? "" : WHEN.format(Instant.ofEpochMilli(design.getTimestamp())
                .atZone(ZoneId.systemDefault())))
            .setHeader(translate("table-header.module-designer.modified")).setKey("modified").setFlexGrow(10);
        this.setItems(query -> service.findAll(query.getOffset(), query.getLimit()).stream());
    }

    public void refresh()
    {
        this.getDataProvider().refreshAll();
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
