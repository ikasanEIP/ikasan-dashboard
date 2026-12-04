package org.ikasan.dashboard.ui.general.component;

import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.html.NativeLabel;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.progressbar.ProgressBar;
import com.vaadin.flow.theme.lumo.LumoUtility;


/**
 * A dialog shown while work runs in the background; the work closes it, and shows its outcome, through server push.
 * A push can be lost on its way to the browser, and the page would then show the dialog until the user's next action.
 * So while the dialog is open its page also asks the server for changes every {@link #POLL_MILLIS} ms.
 */
public class ProgressIndicatorDialog extends Dialog
{
    /** How often the page asks the server for changes while a progress dialog is open. */
    static final int POLL_MILLIS = 1000;

    /** The number of progress dialogs open in a UI, kept as data of the UI. */
    private static final String OPEN_COUNT = ProgressIndicatorDialog.class.getName() + ".open";

    private boolean showCancelButton;
    private boolean isCancelled = false;
    private UI polling;

    public ProgressIndicatorDialog(boolean showCancelButton)
    {
        this.showCancelButton = showCancelButton;
        this.addOpenedChangeListener(event -> {
            if (event.isOpened() && this.polling == null) {
                // open() attaches the dialog to the current UI
                UI ui = this.getUI().orElse(UI.getCurrent());
                if (ui != null) {
                    this.polling = ui;
                    poll(ui, 1);
                }
            }
            else if (!event.isOpened()) {
                this.stopPolling();
            }
        });
        // removed from the page without being closed
        this.addDetachListener(event -> this.stopPolling());
    }

    private void stopPolling()
    {
        if (this.polling != null) {
            poll(this.polling, -1);
            this.polling = null;
        }
    }

    /** Polls while any progress dialog of the UI is open, and stops when the last one closes. */
    private static void poll(UI ui, int change)
    {
        Integer open = (Integer) ComponentUtil.getData(ui, OPEN_COUNT);
        int now = Math.max(0, (open == null ? 0 : open) + change);
        ComponentUtil.setData(ui, OPEN_COUNT, now);
        ui.setPollInterval(now > 0 ? POLL_MILLIS : -1);
    }

    public void open(String label, String text)
    {
        this.setCloseOnEsc(false);
        this.setCloseOnOutsideClick(false);

        ProgressBar progressBar = new ProgressBar();
        progressBar.setIndeterminate(true);
        NativeLabel progressBarLabel = new NativeLabel(label + "...");
        progressBarLabel.setId("pblbl");
        progressBarLabel.addClassName(LumoUtility.TextColor.SECONDARY);

        Span progressBarSubLabel = new Span(text);
        progressBarSubLabel.setId("sublbl");
        progressBarSubLabel.addClassNames(LumoUtility.TextColor.SECONDARY,
            LumoUtility.FontSize.XSMALL);


        progressBar.getElement().setAttribute("aria-labelledby", "pblbl");
        progressBar.getElement().setAttribute("aria-describedby", "sublbl");

        Button cancelButton = new Button(getTranslation("button.cancel", UI.getCurrent().getLocale()));
        cancelButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent -> {
            this.isCancelled = true;
            this.close();
        });

        VerticalLayout layout = new VerticalLayout();
        layout.add(progressBarLabel, progressBar, progressBarSubLabel, cancelButton);

        layout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, cancelButton);

        layout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, progressBar);
        layout.setSizeFull();

        this.add(layout);

        cancelButton.setVisible(this.showCancelButton);

        this.open();
    }

    public boolean isCancelled()
    {
        return isCancelled;
    }

    public void cancel() {
        this.isCancelled = true;
    }
}
