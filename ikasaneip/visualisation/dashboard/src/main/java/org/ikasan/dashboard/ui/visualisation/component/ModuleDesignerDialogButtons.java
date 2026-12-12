package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;

import java.util.List;

/**
 * The buttons of a module designer dialog (Save and Cancel, Import and Cancel, Close...): one row at the bottom
 * centre of the dialog, always in view. {@link #layOut} puts the dialog's fields above the row in a part of their own
 * that scrolls when the dialog is too short for them, so the buttons never need scrolling to (module-designer.css).
 */
@CssImport("./styles/module-designer.css")
public class ModuleDesignerDialogButtons extends HorizontalLayout
{
    /** The class on the dialog, so module-designer.css lays it out. */
    public static final String DIALOG_CLASS_NAME = "module-designer-dialog";

    /** The class on the part above the buttons, which scrolls. */
    public static final String BODY_CLASS_NAME = "module-designer-dialog-body";

    /** The class the row carries, so the harness can find it in any of the dialogs. */
    public static final String CLASS_NAME = "module-designer-dialog-buttons";

    public ModuleDesignerDialogButtons(Component... buttons)
    {
        super(buttons);
        this.addClassName(CLASS_NAME);
        this.setWidthFull();
        this.setJustifyContentMode(FlexComponent.JustifyContentMode.CENTER);
    }

    /**
     * Fill a dialog's content: the body components in a part that scrolls, then this row of buttons below them. The
     * content then takes the height the dialog has under its header, not a share of the whole dialog.
     *
     * @return the row of buttons
     */
    public static ModuleDesignerDialogButtons layOut(Dialog dialog, VerticalLayout content, List<Component> body, Component... buttons)
    {
        dialog.addClassName(DIALOG_CLASS_NAME);
        VerticalLayout fields = new VerticalLayout();
        fields.addClassName(BODY_CLASS_NAME);
        fields.setPadding(false);
        fields.setSpacing(false);
        fields.setWidthFull();
        fields.setAlignItems(FlexComponent.Alignment.STRETCH);
        body.forEach(fields::add);
        content.setHeight(null);
        ModuleDesignerDialogButtons row = new ModuleDesignerDialogButtons(buttons);
        content.add(fields, row);
        return row;
    }
}
