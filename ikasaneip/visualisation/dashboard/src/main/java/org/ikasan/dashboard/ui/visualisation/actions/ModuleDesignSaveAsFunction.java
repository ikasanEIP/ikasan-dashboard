package org.ikasan.dashboard.ui.visualisation.actions;

import org.ikasan.dashboard.ui.visualisation.component.ModuleDesignSaveAsDialog;
import org.ikasan.designer.function.SaveAsFunction;
import org.ikasan.esb.service.module.design.ModuleDesignDao;
import org.ikasan.esb.service.module.design.ModuleDesignService;

import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * File &gt; Save as in the module designer. The designer hands over the current flow's drawing; the view keeps it,
 * then the dialog names the design and the view saves it. The name saved under is the design the designer's Save then
 * saves to, until the view says to {@link #forget()} it.
 */
public class ModuleDesignSaveAsFunction implements SaveAsFunction
{
    private final ModuleDesignService service;
    private final Consumer<String> onCanvas;
    private final BiPredicate<String, String> save;
    private final Runnable onClosed;
    private String name;
    private String description;

    /**
     * @param onCanvas given the current flow's drawing before the dialog opens
     * @param save saves the design under a name and description; false if it could not
     * @param onClosed run when the dialog closes, saved or not
     */
    public ModuleDesignSaveAsFunction(ModuleDesignService service, Consumer<String> onCanvas,
                                      BiPredicate<String, String> save, Runnable onClosed)
    {
        this.service = service;
        this.onCanvas = onCanvas;
        this.save = save;
        this.onClosed = onClosed;
    }

    @Override
    public void saveAs(String payload)
    {
        onCanvas.accept(payload);
        ModuleDesignSaveAsDialog dialog = new ModuleDesignSaveAsDialog(service, save);
        dialog.addOpenedChangeListener(event -> {
            if (!event.isOpened())
            {
                if (dialog.getName() != null)
                {
                    this.name = dialog.getName();
                    this.description = dialog.getDescription();
                }
                onClosed.run();
            }
        });
        dialog.open();
    }

    /** Another design is now the one open: Save must not save to this one. */
    public void forget()
    {
        this.name = null;
        this.description = null;
    }

    @Override
    public String getName()
    {
        return name;
    }

    @Override
    public String getId()
    {
        return name == null ? null : ModuleDesignDao.idFor(name);
    }

    @Override
    public String getDescription()
    {
        return description;
    }
}
