package org.ikasan.dashboard.ui.visualisation.component;

import java.util.List;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import de.f0rce.ace.AceEditor;
import de.f0rce.ace.enums.AceMode;
import de.f0rce.ace.enums.AceTheme;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

/**
 * The module a complete design makes, as module metadata JSON: shown read-only in an Ace editor set up as the
 * dashboard's other JSON viewers are ({@code JsonViewerDialog}), and downloaded as &lt;module name&gt;.json. It holds
 * every flow of the module. The dialog takes 90% of the window each way.
 */
public class ModuleDesignerExportDialog extends AbstractCloseableResizableDialog
{
    /**
     * @param moduleName the module's name, which names the file
     * @param json the module metadata
     */
    public ModuleDesignerExportDialog(String moduleName, String json)
    {
        this.setId("moduleDesignerExportDialog");
        this.title.setText(translate("header.module-designer.export"));

        AceEditor preview = new AceEditor();
        preview.setId("moduleDesignerExportPreview");
        preview.setTheme(AceTheme.dracula);
        preview.setMode(AceMode.json);
        preview.setFontSize(11);
        preview.setTabSize(4);
        preview.setReadOnly(true);
        preview.setWrap(false);
        preview.setValue(json);
        preview.setSizeFull();

        String fileName = fileName(moduleName);
        Button downloadButton = new Button(translate("button.module-designer.download"), VaadinIcon.DOWNLOAD.create());
        downloadButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Anchor download = new Anchor(DownloadHandler.fromInputStream(event -> new DownloadResponse(
            new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), fileName, "application/json", -1)), "");
        download.setId("moduleDesignerExportDownload");
        download.add(downloadButton);

        Button close = new Button(translate("button.close"));
        close.setId("moduleDesignerExportCloseButton");
        close.addClickListener(event -> this.close());

        ModuleDesignerDialogButtons.layOut(this, this.content, List.of(preview), download, close)
            .getStyle().set("margin-top", "10px");
        this.setWidth("90vw");
        this.setHeight("90vh");
    }

    /** The download's file name: the module's name, with anything but letters, digits, '.', '_' and '-' made '-'. */
    static String fileName(String moduleName)
    {
        String name = moduleName == null ? "" : moduleName.trim().replaceAll("[^A-Za-z0-9._-]", "-");
        return (name.isEmpty() ? "module" : name) + ".json";
    }

    private String translate(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
