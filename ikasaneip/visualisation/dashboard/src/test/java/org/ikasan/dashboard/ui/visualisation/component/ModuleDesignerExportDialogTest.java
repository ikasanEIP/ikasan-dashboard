package org.ikasan.dashboard.ui.visualisation.component;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** The export's file name is the module's name, made safe for a file. */
public class ModuleDesignerExportDialogTest
{
    @Test
    public void the_file_is_named_after_the_module()
    {
        assertEquals("orders-module.json", ModuleDesignerExportDialog.fileName("orders-module"));
        assertEquals("orders_module.v2.json", ModuleDesignerExportDialog.fileName(" orders_module.v2 "));
    }

    @Test
    public void characters_a_file_name_cannot_safely_hold_become_dashes()
    {
        assertEquals("Orders-In-Out-.json", ModuleDesignerExportDialog.fileName("Orders In/Out?"));
        assertEquals("module.json", ModuleDesignerExportDialog.fileName("  "));
        assertEquals("module.json", ModuleDesignerExportDialog.fileName(null));
    }
}
