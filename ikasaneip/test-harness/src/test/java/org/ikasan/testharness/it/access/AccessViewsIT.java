package org.ikasan.testharness.it.access;

import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.config.ConfigLoader;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.LoginAs;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.support.Scenario;
import com.microsoft.playwright.BrowserContext;
import java.util.stream.Stream;
import org.opentest4j.AssertionFailedError;
import tools.jackson.dataformat.yaml.YAMLMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which views users with narrower access than admin may open, and whether the side menu offers exactly those.
 * For every persona ({@code data/personas.yaml}) and every view that checks authorities on entry
 * ({@code expectations/access/views.yaml}):
 * <ul>
 *     <li>the view's menu item is shown if and only if the persona may open the view</li>
 *     <li>a deep link to the view opens it if the persona may, and otherwise lands elsewhere</li>
 * </ul>
 * Every mismatch of a persona is reported together.
 */
@HarnessTest
@Tag("access")
// logging in as a persona writes its user and role to the store: run after the read-only classes (AdminGridsIT lists users)
@Tag("mutating")
class AccessViewsIT
{
    record Marker(String text, String selector) {}

    record View(String route, String menuItem, Marker marker) {}

    record Spec(List<View> views) {}

    private static Spec spec;

    /** The views every persona is checked against: the {@code views:} list of expectations/access/views.yaml. */
    private static synchronized Spec spec()
    {
        if (spec == null)
        {
            try
            {
                spec = YAMLMapper.builder().configure(tools.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false)
                    .build().readValue(Files.readString(ConfigLoader.resolve("expectations/access/views.yaml")), Spec.class);
            }
            catch (IOException e)
            {
                throw new UncheckedIOException(e);
            }
        }
        return spec;
    }

    static Stream<Scenario> personas()
    {
        return Scenarios.load("access/views", "access", "mutating", Scenarios.PORTABLE);
    }

    /** One scenario per persona: its name, or {@code input.persona}, is the persona; {@code expect.views} its views. */
    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("personas")
    void aPersonaIsOfferedExactlyTheViewsItMayOpen(Scenario scenario, Page page, BrowserContext context, HarnessSession session)
    {
        Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        String persona = String.valueOf(scenario.input().getOrDefault("persona", scenario.name()));
        session.loginAs(context, persona);
        @SuppressWarnings("unchecked")
        List<String> allowed = (List<String>) scenario.expect().get("views");
        check(page, persona, allowed);
    }

    /** A user with neither the dashboard nor the scheduler to land on is told so and may log out. */
    @Test
    @LoginAs("access-nothing")
    void aUserWithoutAnyLandingPageIsToldAndMayLogOut(Page page)
    {
        Vaadin.gotoRoute(page, "");
        assertThat(page.locator("#noAccessMessage")).containsText("You are logged in as [access-nothing]");
        page.locator("#noAccessLogoutButton").click();
        assertThat(new org.ikasan.testharness.pages.LoginPage(page).form()).isVisible();
    }

    private static void check(Page page, String persona, List<String> allowed)
    {
        List<String> faults = new ArrayList<>();

        Vaadin.gotoRoute(page, "");
        for (View view : spec().views())
        {
            if (view.menuItem() == null)
            {
                continue;
            }
            boolean shown = Vaadin.isShown(page.locator("#" + view.menuItem()));
            boolean mayOpen = allowed.contains(view.route());
            if (shown != mayOpen)
            {
                faults.add("menu item " + view.menuItem() + (shown ? " is shown, but " + persona + " may not open '"
                    + view.route() + "'" : " is hidden, but " + persona + " may open '" + view.route() + "'"));
            }
        }

        for (View view : spec().views())
        {
            Vaadin.gotoRoute(page, view.route());
            boolean mayOpen = allowed.contains(view.route());
            try
            {
                if (mayOpen)
                {
                    assertThat(marker(page, view)).isVisible();
                }
                else
                {
                    assertThat(marker(page, view)).isHidden();
                }
            }
            catch (AssertionFailedError e)
            {
                faults.add("deep link '/" + view.route() + "' " + (mayOpen ? "did not open the view" : "opened the view, but "
                    + persona + " may not"));
            }
        }

        assertThat(faults).as("access faults for " + persona).isEmpty();
    }

    /** The view's marker, among visible elements only (a menu item may carry the same text as a heading). */
    private static Locator marker(Page page, View view)
    {
        Locator marker = view.marker().selector() != null ? page.locator(view.marker().selector())
            : page.getByText(view.marker().text(), new Page.GetByTextOptions().setExact(true));
        return marker.and(page.locator(":visible")).first();
    }
}
