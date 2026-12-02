package org.ikasan.testharness.it.general;

import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.LoginAs;
import org.ikasan.testharness.seed.Dataset;
import org.ikasan.testharness.seed.Seeder;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;

/**
 * Routes no other test reaches: the exclusion deep link ({@code exclusion/<id>}, HospitalView), unknown routes, and
 * the views with no menu item ({@code map}, {@code visualisation}, {@code csrf} - Swagger). Also who may follow an
 * exclusion link: the view shows the excluded event's payload, so a user who may not search exclusions must not be
 * shown it.
 */
@HarnessTest
@Tag("routing")
class RoutingIT
{
    private static final String EXCLUSION = "harness-module-a:exclusion:err-0003";
    private static final String NOT_FOUND = "That page could not be loaded.";

    /** Put the baseline exclusions back: ExclusionLifecycleIT replaces the ones it resubmits or ignores. */
    private static void restoreExclusions(HarnessSession session)
    {
        List<Map<String, Object>> exclusions = Dataset.load(session.config().seed().dataset(), session.clock()).documents()
            .stream().filter(d -> "exclusion".equals(d.get("type"))).toList();
        try (Seeder seeder = Seeder.create(session.config()))
        {
            seeder.load(exclusions);
        }
    }

    @Test
    @Tag("smoke")
    void exclusionLinkOpensTheExclusion(Page page, HarnessSession session)
    {
        restoreExclusions(session);
        Vaadin.gotoRoute(page, "exclusion/" + EXCLUSION);
        // the fields are read-only inputs (their text is a value); the payload is shown as text
        assertThat(page.getByText("ORDER-903").first()).isVisible();
        assertThat(page.getByText(NOT_FOUND)).hasCount(0);
    }

    @Test
    void unknownExclusionIsNotFound(Page page)
    {
        Vaadin.gotoRoute(page, "exclusion/harness-module-a:exclusion:no-such-error");
        assertThat(page.getByText(NOT_FOUND).first()).isVisible();
    }

    @Test
    void unknownRouteIsNotFound(Page page)
    {
        // The http status is 200, not 404: Vaadin answers every address with its application shell and resolves
        // the route afterwards, so the status RouteNotFoundView sets never reaches the browser.
        Vaadin.gotoRoute(page, "noSuchView");
        assertThat(page.getByText(NOT_FOUND).first()).isVisible();
        // the dashboard's own page, not Vaadin's bare "Could not navigate" text. It is not inside the dashboard's
        // layout: there is no menu and no way back from it.
        org.assertj.core.api.Assertions.assertThat(page.getByText("Could not navigate").count()).as("Vaadin's own not-found text").isZero();
    }

    /** Views without a menu item still open for an administrator, without an error. */
    @Test
    void viewsWithoutAMenuItemOpen(Page page)
    {
        // what each view shows: the map's canvas; the module graph's tools panel, by its Business Streams tab (the
        // grids behind the tabs only exist once their tab is chosen); the csrf view has no content
        java.util.Map<String, String> content = new java.util.LinkedHashMap<>();
        content.put("map", "#map-canvas");
        content.put("visualisation", "vaadin-tab:has-text('Business Streams')");
        content.put("csrf", null);
        for (java.util.Map.Entry<String, String> view : content.entrySet())
        {
            String route = view.getKey();
            Vaadin.gotoRoute(page, route);
            assertThat(page.locator("#logoutButton")).isVisible();
            assertThat(page).hasURL(java.util.regex.Pattern.compile(".*/" + route + "$"));
            org.assertj.core.api.Assertions.assertThat(page.getByText(NOT_FOUND).count()).as(route + ": not found").isZero();
            org.assertj.core.api.Assertions.assertThat(page.locator("vaadin-notification-card[theme~='error']").count())
                .as(route + ": error notifications").isZero();
            if (view.getValue() != null)
            {
                assertThat(page.locator(view.getValue()).first()).isAttached();
            }
        }
    }

    /**
     * A user who may not search exclusions (here: no search at all) is turned away from an exclusion link to their
     * landing page, as every other view does, rather than shown the excluded event.
     */
    @Test
    @Tag("access")
    @LoginAs("access-admin-reader")
    void exclusionLinkIsRefusedToUsersWhoMayNotSearchExclusions(Page page, HarnessSession session)
    {
        restoreExclusions(session);
        Vaadin.gotoRoute(page, "exclusion/" + EXCLUSION);
        assertThat(page.getByText("ORDER-903")).hasCount(0);
        // sent to their landing page, the dashboard
        assertThat(page.getByText("Flow Status").first()).isVisible();
    }

    /** A user who may search exclusions, but not of this module, is turned away too (search hides it from them). */
    @Test
    @Tag("access")
    @LoginAs("access-exclusions-no-modules")
    void exclusionLinkIsRefusedToUsersWhoMayNotSeeItsModule(Page page, HarnessSession session)
    {
        restoreExclusions(session);
        Vaadin.gotoRoute(page, "exclusion/" + EXCLUSION);
        assertThat(page.getByText("ORDER-903")).hasCount(0);
        // sent to their landing page, the dashboard
        assertThat(page.getByText("Flow Status").first()).isVisible();
    }

    /** ... and a user limited to that module may open it. */
    @Test
    @Tag("access")
    @LoginAs("access-exclusions-module-a")
    void exclusionLinkOpensForUsersOfItsModule(Page page, HarnessSession session)
    {
        restoreExclusions(session);
        Vaadin.gotoRoute(page, "exclusion/" + EXCLUSION);
        assertThat(page.getByText("ORDER-903").first()).isVisible();
    }
}
