package org.ikasan.dashboard.ui.visualisation.actions;

import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignOpenDialog;
import org.ikasan.designer.DesignerCanvas;
import org.ikasan.designer.function.OpenFunction;
import org.ikasan.esb.service.module.design.ModuleDesign;
import org.ikasan.esb.service.module.design.ModuleDesignService;

import java.util.function.Consumer;

/**
 * File &gt; Open in the module designer. The chosen design is handed to the view, which puts its current flow on the
 * canvas; it is also the design the designer's Save then saves to, until the view says to {@link #forget()} it.
 */
public class ModuleDesignOpenFunction implements OpenFunction
{
    private final ModuleDesignService service;
    private final Consumer<ModuleDesign> onOpen;
    private ModuleDesign opened;

    public ModuleDesignOpenFunction(ModuleDesignService service, Consumer<ModuleDesign> onOpen)
    {
        this.service = service;
        this.onOpen = onOpen;
    }

    @Override
    public void open(DesignerCanvas designerCanvas)
    {
        new ModuleDesignOpenDialog(service, design -> {
            this.opened = design;
            onOpen.accept(design);
        }).open();
    }

    /** Another design is now the one open: Save must not save to this one. */
    public void forget()
    {
        this.opened = null;
    }

    @Override
    public String getName()
    {
        return opened == null ? null : opened.getName();
    }

    @Override
    public String getId()
    {
        return opened == null ? null : opened.getId();
    }

    @Override
    public String getDescription()
    {
        return opened == null ? null : opened.getDescription();
    }

    @Override
    public String getJson()
    {
        return opened == null ? null : opened.getJson();
    }
}
