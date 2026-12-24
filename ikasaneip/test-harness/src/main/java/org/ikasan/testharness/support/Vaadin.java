package org.ikasan.testharness.support;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Helpers for driving Vaadin Flow components. Playwright CSS selectors pierce shadow DOM, so component
 * internals can be reached directly; these helpers wrap the common interactions.
 */
public final class Vaadin
{
    private static final Locator.WaitForOptions ATTACHED =
        new Locator.WaitForOptions().setState(com.microsoft.playwright.options.WaitForSelectorState.ATTACHED);

    private Vaadin() {}

    /**
     * Wait until the page's Flow client has started and no Vaadin client is busy with a server round trip. The
     * dashboard's pages have two clients: {@code TypeScript} (the client-side router), registered first and idle at
     * once, and the Flow application's ({@code ROOT}), which draws the view once the server has answered. A page just
     * navigated to (gotoRoute waits only for the response) can hold only the first: "every client is idle" is true
     * then, while the view is not drawn yet (ContextInstanceTabsIT read no tabs so). A Flow client must be there.
     */
    public static void waitForVaadin(Page page)
    {
        page.waitForFunction(VAADIN_READY);
    }

    /** The readiness check of {@link #waitForVaadin}, as a JavaScript function of no arguments. */
    static final String VAADIN_READY = """
        () => {
          const clients = window.Vaadin && window.Vaadin.Flow && window.Vaadin.Flow.clients;
          if (!clients) return false;
          const all = Object.entries(clients).filter(([, c]) => typeof c.isActive === 'function');
          return all.some(([name]) => name !== 'TypeScript') && all.every(([, c]) => !c.isActive());
        }""";

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(Vaadin.class);

    /**
     * Navigate to a dashboard route (relative to the base url) and wait for the UI to settle. The navigation waits
     * only for the response to be committed, not for the page's "load" event: a busy dashboard (straight after a large
     * plan run on remote-solr) held "load" back for over 120 s, while the page was usable long before. Readiness is
     * Vaadin's own ({@link #waitForVaadin}: its client has started and has no round trip in flight), within the normal
     * timeout. When that times out the page is loaded once more, with a WARN naming the time spent, and only a second
     * time out fails.
     */
    public static void gotoRoute(Page page, String route)
    {
        String path = route.startsWith("/") ? route : "/" + route;
        Page.NavigateOptions commit = new Page.NavigateOptions()
            .setWaitUntil(com.microsoft.playwright.options.WaitUntilState.COMMIT);
        withOneReload(path,
            () -> page.navigate(path, commit),
            () -> page.navigate(path, commit),
            () -> waitForVaadin(page));
    }

    /**
     * Load a page and wait until it is ready; if either times out (a Playwright {@link
     * com.microsoft.playwright.TimeoutError}), log a WARN with the time spent, load it again once and wait again.
     * Any other failure, and a second time out, is thrown (the first time out is added to it as suppressed).
     */
    static void withOneReload(String what, Runnable load, Runnable reload, Runnable ready)
    {
        long start = System.nanoTime();
        try
        {
            load.run();
            ready.run();
            return;
        }
        catch (com.microsoft.playwright.TimeoutError first)
        {
            LOG.warn("{} was not ready after {} s; loading it again once: {}", what,
                (System.nanoTime() - start) / 1_000_000_000L, firstLine(first.getMessage()));
            try
            {
                reload.run();
                ready.run();
            }
            catch (RuntimeException again)
            {
                again.addSuppressed(first);
                throw again;
            }
        }
    }

    private static String firstLine(String message)
    {
        return message == null ? "" : message.lines().findFirst().orElse("");
    }

    /**
     * Set the value of a vaadin text-like field (text-field, text-area, ...) and commit it. Enter is only pressed
     * for single-line inputs: in a text area it would add a newline to the value.
     */
    public static void fillField(Locator field, String value)
    {
        // accept the vaadin field element or its input (getByLabel resolves to the input itself)
        Object tag = field.evaluate("el => el.tagName");
        Locator input = "INPUT".equals(tag) || "TEXTAREA".equals(tag) ? field : field.locator("input, textarea").first();
        input.fill(value);
        if ("INPUT".equals(input.evaluate("el => el.tagName")))
        {
            input.press("Enter");
        }
        input.blur();
        input.evaluate("el => el.dispatchEvent(new Event('change', { bubbles: true }))");
    }

    /** Set a vaadin-date-picker by ISO date (yyyy-MM-dd), independent of the display locale. */
    public static void setDatePicker(Locator picker, String isoDate)
    {
        picker.evaluate("(el, v) => { el.value = v; el.dispatchEvent(new CustomEvent('change', { bubbles: true })); }", isoDate);
    }

    /** Set a vaadin-time-picker by HH:mm. */
    public static void setTimePicker(Locator picker, String time)
    {
        picker.evaluate("(el, v) => { el.value = v; el.dispatchEvent(new CustomEvent('change', { bubbles: true })); }", time);
    }

    /** Set a toggle button that exposes {@code aria-pressed} to the wanted state. */
    public static void setPressed(Locator button, boolean pressed)
    {
        if (!String.valueOf(pressed).equals(button.getAttribute("aria-pressed")))
        {
            button.click();
            assertThat(button).hasAttribute("aria-pressed", String.valueOf(pressed));
        }
    }

    /** Set a vaadin-checkbox to the wanted state. */
    public static void setChecked(Locator checkbox, boolean checked)
    {
        if (!Boolean.valueOf(checked).equals(checkbox.evaluate("c => !!c.checked")))
        {
            // click the box itself: the host can be wider than its label, and its centre is then empty space
            Locator box = checkbox.locator("input[type='checkbox']");
            (box.count() > 0 ? box.first() : checkbox).click();
            // the change must reach the server before anything that reads it (a confirm button straight after)
            checkbox.page().waitForFunction("a => !!a[0].checked === a[1]", java.util.List.of(checkbox.elementHandle(), checked));
            waitForVaadin(checkbox.page());
        }
    }

    /**
     * Click a side-menu item by id. The drawer opens on hover of its toggle; items under a parent
     * (e.g. Administration, {@code #adminMenuItem}) are revealed by expanding the parent first.
     */
    public static void openMenuItem(Page page, String itemId)
    {
        openMenuItem(page, itemId, null);
    }

    public static void openMenuItem(Page page, String itemId, String parentItemId)
    {
        Locator item = page.locator("#" + itemId);
        if (!item.isVisible())
        {
            page.locator("vaadin-drawer-toggle").hover();
        }
        if (parentItemId != null && !item.isVisible())
        {
            Locator parent = page.locator("#" + parentItemId);
            parent.waitFor();
            // vaadin-side-nav-item expands via its toggle button
            Locator toggle = parent.locator("button[part='toggle-button']");
            if (toggle.count() > 0)
            {
                toggle.first().click();
            }
            else
            {
                parent.click();
            }
        }
        item.click();
        waitForVaadin(page);
    }

    /**
     * The most recently opened dialog. Vaadin 25 renders dialog content in the light DOM of
     * {@code vaadin-dialog[opened]}, whose host element has no layout box of its own (the overlay renders in the
     * top layer), so the dialog is awaited as attached and visibility is asserted on its content. Earlier
     * versions teleport the content into a {@code vaadin-dialog-overlay}; both are matched.
     */
    public static Locator dialog(Page page)
    {
        Locator dialog = page.locator("vaadin-dialog[opened], vaadin-dialog-overlay[opened]").last();
        dialog.waitFor(ATTACHED);
        return dialog;
    }

    /** Wait for a dialog with the given text (e.g. its title) and return it. */
    public static Locator dialog(Page page, String containingText)
    {
        Locator dialog = page.locator("vaadin-dialog[opened], vaadin-dialog-overlay[opened]")
            .filter(new Locator.FilterOptions().setHasText(containingText)).last();
        dialog.waitFor(ATTACHED);
        assertThat(dialog.getByText(containingText).first()).isVisible();
        return dialog;
    }

    /** Close the dialog with its header close button (AbstractCloseableResizableDialog), else Escape. */
    public static void closeDialog(Page page, Locator dialog)
    {
        Locator close = dialog.locator("vaadin-icon[icon='vaadin:close-small']");
        if (close.count() > 0)
        {
            close.last().click();
        }
        else
        {
            page.keyboard().press("Escape");
        }
        waitForVaadin(page);
    }

    /**
     * Installed in every page (see HarnessSession): records each notification the page shows, with its theme, in
     * {@code window.__harnessNotifications}. The dashboard closes notifications after a few seconds, which a slow
     * machine can spend between an action and the check that follows it; the record keeps them.
     */
    /**
     * Records the page's websockets (Vaadin's server push) in {@code window.__harnessSockets}: the first message, which
     * carries the push connection's id as the dashboard logs it, how many messages arrived and when the last did, and
     * whether the socket closed. It only listens. For the CI failure report.
     */
    public static final String PUSH_RECORDER = """
        (() => {
          const W = window.WebSocket;
          if (!W || W.__harness) return;
          window.__harnessSockets = [];
          function Recorded(url, protocols) {
            const ws = protocols === undefined ? new W(url) : new W(url, protocols);
            const rec = { url: String(url).replace(/^.*?v-r=push/, 'push').slice(0, 60), opened: null, first: null,
              messages: 0, last: null, closed: null };
            window.__harnessSockets.push(rec);
            const now = () => new Date().toISOString().slice(11, 23);
            ws.addEventListener('open', () => rec.opened = now());
            ws.addEventListener('message', e => {
              if (rec.first === null) rec.first = String(e.data).slice(0, 80);
              rec.messages++;
              rec.last = now();
            });
            ws.addEventListener('close', e => rec.closed = now() + ' code ' + e.code);
            return ws;
          }
          Recorded.prototype = W.prototype;
          Object.assign(Recorded, { CONNECTING: 0, OPEN: 1, CLOSING: 2, CLOSED: 3, __harness: true });
          window.WebSocket = Recorded;
        })();
        """;

    /**
     * From now on the dashboard cannot push to this page, and neither knows it: the page's push websocket opens and
     * gets a handshake as from the dashboard, but never reaches it. The dashboard keeps its changes for the page until
     * the page's next request, as when a push connection is lost on the way. The page's own requests, and their
     * answers, still go through. Call it before the page opens the dashboard.
     */
    public static void holdPushes(Page page)
    {
        page.routeWebSocket(java.util.regex.Pattern.compile(".*v-r=push.*"), socket -> {
            // Atmosphere's handshake: the message length, then the connection id, a heartbeat interval and padding
            String handshake = java.util.UUID.randomUUID() + "|0|X|";
            socket.send(handshake.length() + "|" + handshake);
        });
    }

    public static final String NOTIFICATION_RECORDER = """
        (() => {
          if (window.__harnessNotifications) return;
          window.__harnessNotifications = [];
          // a card's text can sit in its shadow DOM or be slotted into it: read it as rendered, across both
          const text = node => {
            if (node.nodeType === Node.TEXT_NODE) return node.textContent;
            if (node.nodeType !== Node.ELEMENT_NODE && node.nodeType !== Node.DOCUMENT_FRAGMENT_NODE) return '';
            let t = '';
            if (node.shadowRoot) t += ' ' + [...node.shadowRoot.childNodes].map(text).join(' ');
            if (node.localName === 'slot') t += ' ' + node.assignedNodes({ flatten: true }).map(text).join(' ');
            else t += ' ' + [...node.childNodes].map(text).join(' ');
            return t;
          };
          const cards = () => [...document.querySelectorAll('vaadin-notification-card'),
            ...[...document.querySelectorAll('vaadin-notification-container')]
              .flatMap(c => c.shadowRoot ? [...c.shadowRoot.querySelectorAll('vaadin-notification-card')] : [])];
          const seen = new WeakMap();
          // polled, not observed: a mutation observer does not see into shadow roots. Notifications stay for seconds.
          setInterval(() => cards().forEach(card => {
            const t = text(card).replace(/\\s+/g, ' ').trim();
            if (t && seen.get(card) !== t) {
              seen.set(card, t);
              window.__harnessNotifications.push({ text: t, theme: card.getAttribute('theme') || '' });
            }
          }), 100);
        })();
        """;

    /**
     * Assert a notification containing the text has been shown (even if it has closed since), and return its theme
     * (e.g. "error"). Each shown notification satisfies one check: a later check for the same text needs a new one.
     */
    public static String expectNotification(Page page, String text)
    {
        try
        {
            Object theme = page.waitForFunction("t => { const n = window.__harnessNotifications || [];"
                + " const i = n.findIndex(x => x.text.includes(t)); if (i < 0) return false;"
                + " return n.splice(i, 1)[0].theme || ' '; }", normalise(text),
                new Page.WaitForFunctionOptions().setTimeout(Timeouts.millis(
                    org.ikasan.testharness.config.ConfigLoader.get().run().expectTimeoutSeconds() * 1000.0))).jsonValue();
            return String.valueOf(theme).trim();
        }
        catch (com.microsoft.playwright.TimeoutError e)
        {
            throw new AssertionError("no notification containing \"" + text + "\" was shown; shown: "
                + page.evaluate("() => window.__harnessNotifications ? window.__harnessNotifications.map(n => n.text)"
                + " : 'no recorder in ' + location.href")
                + "; on screen: " + page.locator("vaadin-notification-card").allInnerTexts(), e);
        }
    }

    /**
     * Whether a notification containing the text is shown within a few seconds (the recorder polls); like
     * expectNotification, it uses it up. For checks where no notification is also an acceptable outcome.
     */
    public static boolean wasNotified(Page page, String text)
    {
        waitForVaadin(page);
        try
        {
            page.waitForFunction("t => { const n = window.__harnessNotifications || [];"
                + " const i = n.findIndex(x => x.text.includes(t)); if (i < 0) return false; n.splice(i, 1); return true; }",
                normalise(text), new Page.WaitForFunctionOptions().setTimeout(Timeouts.millis(3000)));
            return true;
        }
        catch (com.microsoft.playwright.TimeoutError e)
        {
            return false;
        }
    }

    private static String normalise(String text)
    {
        return text.replaceAll("\\s+", " ").trim();
    }

    /** A button by its visible text inside the given scope (exact match on the accessible name). */
    public static Locator button(Locator scope, String text)
    {
        return scope.getByRole(com.microsoft.playwright.options.AriaRole.BUTTON,
            new Locator.GetByRoleOptions().setName(text).setExact(true));
    }

    /** A Vaadin field (text-field, password-field, text-area, combo-box, ...) by its label inside the scope. */
    public static Locator field(Locator scope, String label)
    {
        return scope.getByLabel(label, new Locator.GetByLabelOptions().setExact(true)).first();
    }

    /** Expand an accordion panel / details by its summary text. */
    public static void expandPanel(Locator scope, String summary)
    {
        scope.locator("vaadin-accordion-heading, vaadin-details-summary")
            .filter(new Locator.FilterOptions().setHasText(summary)).first().click();
        waitForVaadin(scope.page());
    }

    /** Click the confirm button of the open vaadin-confirm-dialog. */
    public static void confirm(Page page)
    {
        // the buttons are light-DOM children of vaadin-confirm-dialog; the overlay's shadow DOM re-slots them,
        // so match the vaadin-button itself, not just any [slot=confirm-button] element
        page.locator("vaadin-confirm-dialog[opened] vaadin-button[slot='confirm-button']").last().click();
        waitForVaadin(page);
    }

    /** Choose an item of a vaadin-combo-box: type to filter, then click the item whose text is exactly the value. */
    public static void selectComboBox(Locator comboBox, String item)
    {
        // Items render lazily in a virtualised overlay, so clicking one is fragile: filter by typing, let the
        // server answer, then take the first filtered item with the keyboard and check it was selected.
        Locator input = comboBox.locator("input").first();
        Page page = comboBox.page();
        input.click();
        input.fill(item);
        waitForVaadin(page);
        page.waitForFunction("c => c.filteredItems && c.filteredItems.length > 0 && !c.loading", comboBox.elementHandle());
        input.press("ArrowDown");
        input.press("Enter");
        waitForVaadin(page);
        assertThat(input).hasValue(java.util.regex.Pattern.compile(".*" + item.replaceAll("[.*+?^${}()|\\[\\]\\\\/]", "\\\\$0") + ".*"));
    }

    /**
     * Whether a component is shown to the user, judged by the dashboard's own visibility: it is rendered and neither
     * it nor an ancestor has {@code hidden} (Vaadin's {@code setVisible(false)}). Unlike {@code isVisible} this does not
     * depend on a collapsed menu or drawer, so it answers "may this user see it?" for menu items and controls alike.
     * Waits for the view to settle first.
     */
    public static boolean isShown(Locator locator)
    {
        waitForVaadin(locator.page());
        if (locator.count() == 0)
        {
            return false;
        }
        return (Boolean) locator.first().evaluate(
            "el => { for (let e = el; e; e = e.parentElement) { if (e.hasAttribute('hidden')) return false; } return true; }");
    }

    /** The text of the (read-only) Ace editor in the scope, e.g. an event dialog's payload. */
    public static String editorText(Locator scope)
    {
        waitForVaadin(scope.page());
        // lit-ace keeps the text in its Ace editor instance
        return (String) scope.locator("lit-ace").first().evaluate("el => el.editor ? el.editor.getValue() : el.value");
    }

    /** Choose an item of a vaadin-select by its text: open it with its value button, then pick the option. */
    public static void selectOption(Locator select, String item)
    {
        Locator button = select.locator("vaadin-select-value-button");
        (button.count() > 0 ? button.first() : select).click();
        select.page().getByRole(com.microsoft.playwright.options.AriaRole.OPTION,
            new Page.GetByRoleOptions().setName(item).setExact(true)).first().click();
        waitForVaadin(select.page());
    }
}
