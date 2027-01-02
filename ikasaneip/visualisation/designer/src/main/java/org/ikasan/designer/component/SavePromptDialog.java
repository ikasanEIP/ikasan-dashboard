package org.ikasan.designer.component;

import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import org.ikasan.designer.action.DesignerAction;

public class SavePromptDialog extends ConfirmDialog {
    /**
     * Constructor
     *
     * @param designerAction what to do when the user goes on without saving
     * @param cancelAction what to do when the user does not
     */
    public SavePromptDialog(DesignerAction designerAction, DesignerAction cancelAction, String header, String text,
                            String okButton, String cancelButton) {
        super(header, text, okButton
            , (ComponentEventListener<ConfirmDialog.ConfirmEvent>) confirmEvent -> {
                if(designerAction != null) {
               designerAction.execute();
            }
        }, cancelButton, (ComponentEventListener<ConfirmDialog.CancelEvent>) cancelEvent -> cancelAction.execute());
        super.setConfirmButtonTheme("error primary");
    }
}
