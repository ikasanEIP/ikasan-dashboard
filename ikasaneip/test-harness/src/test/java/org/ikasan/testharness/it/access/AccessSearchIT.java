package org.ikasan.testharness.it.access;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.junit.Scenarios;
import org.ikasan.testharness.pages.SearchPage;
import org.ikasan.testharness.pages.SearchPage.SearchInput;
import org.ikasan.testharness.support.Scenario;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * What users with narrower access than admin may search and do in the search view. One scenario per persona
 * ({@code data/personas.yaml}) in expectations/access/search.yaml:
 * <ul>
 *     <li>the entity types it may search (the type toggles) and the modules whose events it sees</li>
 *     <li>the exclusion and replay actions it may take: bulk resubmit/ignore/replay and the dialogs' buttons</li>
 * </ul>
 * Read-only: no action is taken, only whether it is offered. Searches cover the last day.
 */
@HarnessTest
@Tag("access")
// logging in as a persona writes its user and role to the store: run after the read-only classes (AdminGridsIT lists users)
@Tag("mutating")
@Tag("search")
@Tag(Scenarios.PORTABLE)
class AccessSearchIT
{
    /** The type toggles, in the order the search form shows them. */
    private static final Map<String, String> TOGGLES = new LinkedHashMap<>();

    static
    {
        TOGGLES.put("wiretap", "#wiretapCheckButton");
        TOGGLES.put("error", "#errorCheckButton");
        TOGGLES.put("exclusion", "#hospitalCheckButton");
        TOGGLES.put("replay", "#replayCheckButton");
    }

    private static final String RESUBMIT_ALL = "resubmit all selected events";
    private static final String IGNORE_ALL = "ignore all selected events";
    private static final String REPLAY_ALL = "replay all selected events";

    /**
     * What a search of one type (exclusions or replay events) offers.
     *
     * @param total   events found
     * @param actions whether the bulk actions, and the buttons of the dialog opened from {@code row}, are offered
     * @param row     text of a cell of the row to open
     * @param title   the title of the dialog it opens
     */
    record Actions(Integer total, Boolean actions, String row, String title) {}

    /**
     * @param types       the entity types the persona may search (wiretap, error, exclusion, replay), in that order
     * @param total       events found searching every type it may
     * @param onlyTypes   every row of that search is one of these types
     * @param onlyModules every row of that search is of one of these modules
     */
    record Expect(List<String> types, Integer total, List<String> onlyTypes, List<String> onlyModules, Actions exclusions,
                  Actions replays) {}

    static Stream<Scenario> personas()
    {
        return Scenarios.load("access/search", "access", "mutating", "search", Scenarios.PORTABLE);
    }

    @ParameterizedTest(name = "{0}", allowZeroInvocations = true)
    @MethodSource("personas")
    void aPersonaSearchesAndActionsWhatItMay(Scenario scenario, SearchPage search, Page page, BrowserContext context,
                                             HarnessSession session)
    {
        Assumptions.assumeTrue(scenario.skip() == null, scenario.skip());
        String persona = String.valueOf(scenario.input().getOrDefault("persona", scenario.name()));
        Expect expect = scenario.expect(Expect.class);
        session.loginAs(context, persona);

        search.open();
        if (expect.types() != null)
        {
            assertThat(TOGGLES.keySet().stream().filter(t -> Vaadin.isShown(page.locator(TOGGLES.get(t)))).toList())
                .as("entity types " + persona + " may search").containsExactlyElementsOf(expect.types());
        }
        if (expect.total() != null || expect.onlyTypes() != null || expect.onlyModules() != null)
        {
            search.search(everything());
            if (expect.total() != null)
            {
                assertThat(search.totalResults()).as("events " + persona + " finds").isEqualTo(expect.total());
            }
            if (expect.onlyTypes() != null)
            {
                assertThat(search.visibleEntityTypes()).as("types of the events found").containsOnlyElementsOf(expect.onlyTypes());
            }
            if (expect.onlyModules() != null)
            {
                assertThat(search.grid().rows()).extracting(r -> r.get("Module Name")).as("modules of the events found")
                    .containsOnlyElementsOf(expect.onlyModules());
            }
        }
        if (expect.exclusions() != null)
        {
            check(search, page, "exclusion", expect.exclusions(), List.of(RESUBMIT_ALL, IGNORE_ALL), List.of("Resubmit", "Ignore"));
        }
        if (expect.replays() != null)
        {
            check(search, page, "replay", expect.replays(), List.of(REPLAY_ALL), List.of("Replay"));
        }
    }

    private static void check(SearchPage search, Page page, String type, Actions expect, List<String> bulkButtons,
                              List<String> dialogButtons)
    {
        search.search(only(type));
        if (expect.total() != null)
        {
            assertThat(search.totalResults()).as(type + " events found").isEqualTo(expect.total());
        }
        if (expect.actions() == null)
        {
            return;
        }
        for (String bulk : bulkButtons)
        {
            assertThat(Vaadin.isShown(search.bulkButton(bulk))).as("'" + bulk + "' offered").isEqualTo(expect.actions());
        }
        if (expect.row() != null)
        {
            Locator dialog = search.openRow(expect.row(), expect.title());
            for (String button : dialogButtons)
            {
                assertThat(Vaadin.isShown(Vaadin.button(dialog, button))).as("the " + type + " dialog's " + button + " offered")
                    .isEqualTo(expect.actions());
            }
            Vaadin.closeDialog(page, dialog);
        }
    }

    /** The last day, every type the user may search (the form's defaults). */
    private static SearchInput everything()
    {
        long now = System.currentTimeMillis();
        return new SearchInput(now - Duration.ofDays(1).toMillis(), now + Duration.ofHours(1).toMillis(), null, "", null, null);
    }

    private static SearchInput only(String type)
    {
        long now = System.currentTimeMillis();
        return new SearchInput(now - Duration.ofDays(1).toMillis(), now + Duration.ofHours(1).toMillis(), List.of(type), "",
            null, Map.of());
    }
}
