package org.ikasan.dashboard.ui.visualisation.actions;

import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignManageDialog;
import org.ikasan.designer.function.ManageFunction;
import org.ikasan.esb.service.module.design.ModuleDesignService;

/** File &gt; Manage in the module designer: the saved designs, to delete. */
public class ModuleDesignManageFunction implements ManageFunction
{
    private final ModuleDesignService service;

    public ModuleDesignManageFunction(ModuleDesignService service)
    {
        this.service = service;
    }

    @Override
    public void open()
    {
        new ModuleDesignManageDialog(service).open();
    }
}
