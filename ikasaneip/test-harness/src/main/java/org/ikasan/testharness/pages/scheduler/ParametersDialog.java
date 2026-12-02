package org.ikasan.testharness.pages.scheduler;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.support.Vaadin;

import java.util.List;

/**
 * A job plan parameters dialog: the plan's parameters (ContextParameterDialog: name and default value, rows can be
 * added) or an instance's (ContextInstanceParameterDialog: name and value). Each row's fields carry
 * {@code data-param-field} (name/value) and {@code data-param} (the parameter's current name).
 */
public class ParametersDialog
{
    public static final String ADD = "Add Job Plan Parameter";

    private final Page page;
    private final Locator dialog;

    private ParametersDialog(Page page, Locator dialog)
    {
        this.page = page;
        this.dialog = dialog;
    }

    /** The parameters dialog now open on the page. */
    public static ParametersDialog open(Page page)
    {
        Locator dialog = page.locator("vaadin-dialog[opened], vaadin-dialog-overlay[opened]")
            .filter(new Locator.FilterOptions().setHas(page.locator("[data-param-field]"))).last();
        try
        {
            // the dialog's host element has no box of its own (the overlay draws it), so wait for it to be attached
            dialog.waitFor(new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.ATTACHED));
            dialog.locator("[data-param-field]").first().waitFor();
        }
        catch (com.microsoft.playwright.TimeoutError e)
        {
            Object open = page.evaluate("() => Array.from(document.querySelectorAll('vaadin-dialog[opened], vaadin-confirm-dialog[opened]'))"
                + ".map(d => d.tagName + ' [' + (d.getAttribute('aria-label') || '') + '] ' + (d.textContent || '').trim().slice(0, 200))");
            List<String> tabs = page.context().pages().stream().map(Page::url).toList();
            throw new AssertionError("no parameters dialog on " + page.url() + "; open dialogs: " + open + "; tabs: " + tabs, e);
        }
        return new ParametersDialog(page, dialog);
    }

    public Locator root()
    {
        return dialog;
    }

    private Locator field(String parameter, String which)
    {
        return dialog.locator("vaadin-text-field[data-param='" + parameter + "'][data-param-field='" + which + "']");
    }

    /** The value (or default value) shown for a parameter. */
    public String value(String parameter)
    {
        return field(parameter, "value").locator("input").inputValue();
    }

    public boolean has(String parameter)
    {
        return field(parameter, "name").count() > 0;
    }

    public ParametersDialog setValue(String parameter, String value)
    {
        Vaadin.fillField(field(parameter, "value"), value);
        Vaadin.waitForVaadin(page);
        return this;
    }

    /** Add a row (at the top): it has an empty name until one is typed. */
    public ParametersDialog add()
    {
        dialog.locator("vaadin-icon[title='" + ADD + "']").click();
        Vaadin.waitForVaadin(page);
        field("", "name").first().waitFor();
        return this;
    }

    /** Name the newly added (unnamed) row; its fields then carry the new name. */
    public ParametersDialog nameNewRow(String name)
    {
        return typeName(field("", "name").first(), name);
    }

    /** Rename a row, e.g. a duplicate name to a unique one. Picks the first row with that name. */
    public ParametersDialog rename(String from, String to)
    {
        return typeName(field(from, "name").first(), to);
    }

    /**
     * Type a row's name. Committing it changes the field's {@code data-param}, so the field is pinned first with a
     * marker of the test's own; otherwise the locator would lose the field part way through.
     */
    private ParametersDialog typeName(Locator nameField, String name)
    {
        String marker = "harness-" + System.nanoTime();
        nameField.evaluate("(el, m) => el.setAttribute('data-harness-pin', m)", marker);
        Locator pinned = dialog.locator("[data-harness-pin='" + marker + "']");
        Vaadin.fillField(pinned, name);
        Vaadin.waitForVaadin(page);
        pinned.evaluate("el => el.removeAttribute('data-harness-pin')");
        return this;
    }

    /** Click OK (plan parameters) or Save (instance parameters). */
    public void submit(String buttonText)
    {
        Vaadin.button(dialog, buttonText).click();
        Vaadin.waitForVaadin(page);
    }

    public boolean isOpen()
    {
        // the locator only matches while the dialog is [opened]
        return dialog.count() > 0;
    }
}
