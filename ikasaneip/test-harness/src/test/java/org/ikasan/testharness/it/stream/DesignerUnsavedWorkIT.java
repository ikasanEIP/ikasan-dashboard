package org.ikasan.testharness.it.stream;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.WaitUntilState;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.DesignerPage;
import org.ikasan.testharness.pages.DesignerPage.Figure;
import org.ikasan.testharness.pages.LoginPage;
import org.ikasan.testharness.support.DesignerImages;
import org.ikasan.testharness.support.Timeouts;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The designer neither loses what a user drew nor replaces another stream with it: where Save saves to, what asks about
 * unsaved changes, and what is there again after a refresh, or after the login expired.
 */
@HarnessTest
@Tag("stream")
@Tag("mutating")
class DesignerUnsavedWorkIT
{
    private static final Duration WAIT = Timeouts.seconds(30);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String STREAMS = "Kept Work ";
    private static final String FIRST = STREAMS + "First";
    private static final String SECOND = STREAMS + "Second";

    @BeforeEach
    void removeStreams(HarnessSession session)
    {
        BusinessStreamIT.removeStreams(session, STREAMS);
    }

    @AfterAll
    static void removeStreamsOfTheLastTest(HarnessSession session)
    {
        BusinessStreamIT.removeStreams(session, STREAMS);
    }

    // ------------------------------------------------------------------------------------------------- where Save goes

    /** New, a drawing, then Open, which is cancelled: the drawing is a new stream, not the one that was open before. */
    @Test
    @Tag("smoke")
    void aNewDrawingIsNotSavedToTheStreamThatWasOpenBefore(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        Object first = payload(session, FIRST);

        designer.file("New");
        designer.addMessageChannel("another-channel");
        designer.file("Open");
        designer.answer(designer.unsavedChangesQuestion(), false);
        designer.file("Save");

        // it has no name yet, so Save asks for one
        Locator dialog = Vaadin.dialog(designer.page(), "Business Stream Management");
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Name"), SECOND);
        Vaadin.fillField(Vaadin.field(dialog, "Business Stream Description"), "Drawn after New");
        Vaadin.button(dialog, "Save").click();
        awaitChannels(session, SECOND, List.of("another-channel"));
        assertThat(payload(session, FIRST)).as("the stream that was open before").isEqualTo(first);
    }

    /** After Save as, closing the list of Open without a choice changes nothing: Save goes to the new stream. */
    @Test
    void afterSaveAsSaveGoesToTheNewStream(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        Object first = payload(session, FIRST);
        designer.open();
        designer.openSaved(FIRST);
        designer.awaitText("first-channel");
        designer.addMessageChannel("second-channel");
        designer.saveAs(SECOND, "A copy");
        awaitChannels(session, SECOND, List.of("first-channel", "second-channel"));

        designer.file("Open");
        Vaadin.closeDialog(designer.page(), Vaadin.dialog(designer.page(), "Business Streams"));
        designer.addMessageChannel("third-channel");
        designer.file("Save");

        awaitChannels(session, SECOND, List.of("first-channel", "second-channel", "third-channel"));
        assertThat(payload(session, FIRST)).as("the stream that was opened first").isEqualTo(first);
    }

    @Test
    void afterACancelledNewSaveGoesToTheOpenStream(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        designer.addMessageChannel("second-channel");

        designer.file("New");
        designer.answer(designer.unsavedChangesQuestion(), false);
        designer.file("Save");

        awaitChannels(session, FIRST, List.of("first-channel", "second-channel"));
        assertThat(designer.page().locator("vaadin-dialog[opened]")).hasCount(0);
    }

    // ------------------------------------------------------------------------------------------------- unsaved changes

    /** Changes made on the canvas itself, with the mouse and the keyboard, count like those from the palette. */
    @Test
    void everyKindOfChangeIsAskedAboutBeforeItIsDropped(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("left");
        designer.addMessageChannel("right");
        String left = designer.channelFigureId("left");
        String right = designer.channelFigureId("right");
        designer.move(left, 150, 150);
        designer.move(right, 500, 300);
        String text = designer.addText();
        designer.move(text, 300, 420);
        designer.saveAs(FIRST, "Changed in many ways");
        Vaadin.expectNotification(designer.page(), "Business stream saved");

        Map<String, Consumer<DesignerPage>> changes = new LinkedHashMap<>();
        changes.put("moved with the mouse", d -> d.dragWithMouse(left, 60, 90));
        changes.put("moved with the keyboard", d -> {
            d.click(left);
            d.page().keyboard().press("ArrowRight");
        });
        changes.put("connected with the mouse", d -> d.connectWithMouse(left, right));
        changes.put("deleted with the keyboard", d -> {
            d.click(right);
            d.page().keyboard().press("Delete");
        });
        changes.put("edited the text", d -> d.editText(text, "Every night at ten"));

        for (Map.Entry<String, Consumer<DesignerPage>> change : changes.entrySet())
        {
            // nothing is asked while nothing is changed
            designer.file("New");
            assertThat(designer.figures()).as("the new canvas before: " + change.getKey()).isEmpty();
            designer.openSaved(FIRST);
            designer.awaitFigure(text);
            // a message would be in the way of the mouse
            assertThat(designer.page().locator("vaadin-notification-card")).hasCount(0);
            String before = drawing(designer);

            change.getValue().accept(designer);
            Vaadin.waitForVaadin(designer.page());
            String after = drawing(designer);
            assertThat(after).as(change.getKey()).isNotEqualTo(before);

            designer.file("New");
            designer.answer(designer.unsavedChangesQuestion(), false);
            designer.file("Open");
            designer.answer(designer.unsavedChangesQuestion(), false);
            chooseDashboardInTheMenu(designer);
            designer.answer(designer.unsavedChangesQuestion(), false);
            assertThat(designer.page()).hasURL(java.util.regex.Pattern.compile("/designer$"));
            assertThat(drawing(designer)).as("still there: " + change.getKey()).isEqualTo(after);
            designer.newCanvasWithoutSaving();
        }
    }

    /** A user who stayed once must still be able to leave. */
    @Test
    void theMenuAsksEachTimeAndLeavesOnceTheUserGoesOn(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("first-channel");
        for (int time = 1; time <= 2; time++)
        {
            chooseDashboardInTheMenu(designer);
            designer.answer(designer.unsavedChangesQuestion(), false);
            assertThat(designer.texts()).as("stayed " + time + " times").containsExactly("first-channel");
        }
        chooseDashboardInTheMenu(designer);
        designer.answer(designer.unsavedChangesQuestion(), true);
        assertThat(designer.page()).not().hasURL(java.util.regex.Pattern.compile("/designer$"));

        // what the user chose to drop does not come back
        designer.open();
        assertThat(designer.page().locator("vaadin-confirm-dialog[opened]")).hasCount(0);
        assertThat(designer.figures()).isEmpty();
    }

    @Test
    void aCancelledSaveAsIsNotASave(DesignerPage designer, HarnessSession session)
    {
        designer.open();
        designer.addMessageChannel("first-channel");
        designer.file("Save as");
        Vaadin.button(Vaadin.dialog(designer.page(), "Business Stream Management"), "Cancel").click();
        assertThat(designer.page().locator("vaadin-dialog[opened]")).hasCount(0);

        designer.file("New");
        designer.answer(designer.unsavedChangesQuestion(), false);
        assertThat(designer.texts()).containsExactly("first-channel");
        assertThat(BusinessStreamIT.stream(session, FIRST)).isEmpty();
    }

    // ------------------------------------------------------------------------------------------------- replacing a stream

    @Test
    void saveAsAsksBeforeItReplacesAnotherStream(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        Object first = payload(session, FIRST);
        designer.file("New");
        designer.addMessageChannel("another-channel");

        designer.saveAs(FIRST, "The same name");
        assertThat(designer.question("replaceBusinessStreamDialog")).containsText("\"" + FIRST + "\"");
        designer.answer(designer.question("replaceBusinessStreamDialog"), false);
        assertThat(payload(session, FIRST)).as("the stream with the name").isEqualTo(first);

        // the user can give another name, or go on
        Locator dialog = Vaadin.dialog(designer.page(), "Business Stream Management");
        Vaadin.button(dialog, "Save").click();
        designer.answer(designer.question("replaceBusinessStreamDialog"), true);
        awaitChannels(session, FIRST, List.of("another-channel"));
        assertThat(dialog).hasCount(0);
    }

    /** Two users have the same stream open. The second to save is asked, and does not lose what they drew. */
    @Test
    void aStreamThatSomeoneElseChangedIsNotReplacedWithoutAQuestion(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        try (BrowserContext other = session.newContext(session.authenticatedState()))
        {
            DesignerPage theirs = new DesignerPage(other.newPage());
            theirs.open();
            theirs.openSaved(FIRST);
            theirs.awaitText("first-channel");
            theirs.addMessageChannel("their-channel");
            theirs.file("Save");
            awaitChannels(session, FIRST, List.of("first-channel", "their-channel"));

            designer.addMessageChannel("my-channel");
            designer.file("Save");
            assertThat(designer.question("businessStreamChangedDialog")).containsText("\"" + FIRST + "\"");
            designer.answer(designer.question("businessStreamChangedDialog"), false);
            assertThat(channels(session, FIRST)).containsExactly("first-channel", "their-channel");
            designer.file("New");
            designer.answer(designer.unsavedChangesQuestion(), false);

            designer.file("Save");
            designer.answer(designer.question("businessStreamChangedDialog"), true);
            awaitChannels(session, FIRST, List.of("first-channel", "my-channel"));

            // what is stored now is the user's own, so the next save asks nothing
            designer.addMessageChannel("my-second-channel");
            designer.file("Save");
            awaitChannels(session, FIRST, List.of("first-channel", "my-channel", "my-second-channel"));
        }
    }

    @Test
    void aStreamThatWasDeletedIsSavedAgainOnlyAfterAQuestion(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        designer.deleteSaved(FIRST);
        assertThat(BusinessStreamIT.stream(session, FIRST)).isEmpty();

        designer.file("Save");
        assertThat(designer.question("businessStreamDeletedDialog")).containsText("\"" + FIRST + "\"");
        designer.answer(designer.question("businessStreamDeletedDialog"), false);
        assertThat(BusinessStreamIT.stream(session, FIRST)).as("the deleted stream, once Save is cancelled").isEmpty();

        designer.file("Save");
        designer.answer(designer.question("businessStreamDeletedDialog"), true);
        awaitChannels(session, FIRST, List.of("first-channel"));
    }

    // ------------------------------------------------------------------------------------------------- images and refreshes

    /** The image is there after a refresh, and for a user whose designer was open before the image was uploaded. */
    @Test
    void anUploadedImageIsShownAfterARefreshAndToOthers(DesignerPage designer, HarnessSession session) throws IOException
    {
        String file = "kept-work-vault.png";
        Path image = Files.createTempDirectory("harness").resolve(file);
        Files.copy(DesignerImages.directory().resolve("harness-warehouse.png"), image);
        try (BrowserContext other = session.newContext(session.authenticatedState()))
        {
            DesignerPage theirs = new DesignerPage(other.newPage());
            theirs.open();

            designer.open();
            designer.uploadSystemImage(image);
            String system = designer.addSystem(file);
            assertThat(designer.imageLoads(system)).as("once uploaded").isTrue();
            designer.refresh();
            designer.awaitFigure(system);
            assertThat(designer.imageLoads(system)).as("after a refresh, not saved").isTrue();
            designer.saveAs(FIRST, "With an image of its own");
            awaitStored(session, FIRST);

            theirs.openSaved(FIRST);
            theirs.awaitFigure(system);
            assertThat(theirs.imageLoads(system)).as("in a designer that was open before").isTrue();
            theirs.refresh();
            theirs.awaitFigure(system);
            assertThat(theirs.imageLoads(system)).as("there after a refresh").isTrue();
        }
        finally
        {
            Files.deleteIfExists(DesignerImages.directory().resolve(file));
            Files.deleteIfExists(image);
            Files.deleteIfExists(image.getParent());
        }
    }

    /** The second refresh comes while the first is still drawing what it kept. */
    @Test
    void aDrawingSurvivesTwoQuickRefreshes(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("first-channel");
        for (int wait : new int[] {0, 50, 150, 400})
        {
            designer.page().reload(new Page.ReloadOptions().setWaitUntil(WaitUntilState.COMMIT));
            designer.page().waitForTimeout(wait);
            designer.refresh();
            designer.awaitText("first-channel");
            assertThat(designer.texts()).as("refreshed again after " + wait + " ms").containsExactly("first-channel");
        }
        designer.file("New");
        designer.answer(designer.unsavedChangesQuestion(), false);
    }

    // ------------------------------------------------------------------------------------------------- an expired login

    @Test
    void aDrawingIsOfferedAgainOnceTheUserHasLoggedInAgain(DesignerPage designer, HarnessSession session)
    {
        drawAndSave(designer, FIRST, "first-channel");
        designer.addMessageChannel("second-channel");
        expireLogin(designer);
        logIn(designer, session);

        designer.open();
        assertThat(designer.question("keptDrawingDialog")).containsText("\"" + FIRST + "\"");
        designer.answer(designer.question("keptDrawingDialog"), true);
        designer.awaitText("second-channel");
        assertThat(designer.texts()).containsExactlyInAnyOrder("first-channel", "second-channel");

        // it is still the change of that stream, and still not saved
        designer.file("New");
        designer.answer(designer.unsavedChangesQuestion(), false);
        assertThat(channels(session, FIRST)).containsExactly("first-channel");
        designer.file("Save");
        awaitChannels(session, FIRST, List.of("first-channel", "second-channel"));
    }

    @Test
    void aDrawingThatIsDiscardedIsNotOfferedAgain(DesignerPage designer, HarnessSession session)
    {
        designer.open();
        designer.addMessageChannel("first-channel");
        expireLogin(designer);
        logIn(designer, session);

        designer.open();
        assertThat(designer.question("keptDrawingDialog")).containsText("new business stream");
        designer.answer(designer.question("keptDrawingDialog"), false);
        assertThat(designer.figures()).isEmpty();
        designer.addMessageChannel("another-channel");
        designer.newCanvasWithoutSaving();

        Vaadin.gotoRoute(designer.page(), "");
        designer.open();
        assertThat(designer.page().locator("vaadin-confirm-dialog[opened]")).hasCount(0);
        assertThat(designer.figures()).isEmpty();
    }

    /** The next user of the browser may not see every module. */
    @Test
    void aDrawingIsNotOfferedToAnotherUser(DesignerPage designer, HarnessSession session)
    {
        designer.open();
        designer.addMessageChannel("first-channel");
        expireLogin(designer);

        session.loginAs(designer.page().context(), "access-streams-pricing");
        designer.open();
        assertThat(designer.page().locator("vaadin-confirm-dialog[opened]")).hasCount(0);
        assertThat(designer.figures()).isEmpty();
        assertThat((Boolean) designer.page().evaluate("() => JSON.stringify(sessionStorage).includes('first-channel')"))
            .as("the drawing is still in the browser").isFalse();
    }

    // ------------------------------------------------------------------------------------------------- steps

    private static void drawAndSave(DesignerPage designer, String name, String channel)
    {
        designer.open();
        designer.addMessageChannel(channel);
        designer.saveAs(name, "To be kept");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
    }

    private static void chooseDashboardInTheMenu(DesignerPage designer)
    {
        // the menu slides away when the mouse leaves it: one that is on its way cannot be clicked
        assertThat(designer.page().locator("#dashboardMenuItem")).isHidden();
        Vaadin.openMenuItem(designer.page(), "dashboardMenuItem");
    }

    /** Refresh the page without the session, as it is once the login has expired: the user is asked to log in. */
    private static void expireLogin(DesignerPage designer)
    {
        designer.page().context().clearCookies();
        designer.page().reload();
        assertThat(designer.page().locator("#loginForm")).isVisible();
    }

    private static void logIn(DesignerPage designer, HarnessSession session)
    {
        new LoginPage(designer.page()).login(session.config().dashboard().username(), session.config().dashboard().password());
        designer.page().waitForURL(url -> !url.contains("/login"));
    }

    /** What is drawn and where. */
    private static String drawing(DesignerPage designer)
    {
        return designer.figures().stream().map((Figure f) -> f.id() + " " + f.text() + " " + designer.bounds(f.id())).sorted().toList()
            + " " + designer.connections();
    }

    private static Object payload(HarnessSession session, String name)
    {
        return BusinessStreamIT.stream(session, name).orElseThrow(() -> new AssertionError("no stored stream " + name)).get("payload");
    }

    /** The names of the message channels of a stored stream, in the order of the alphabet. */
    private static List<String> channels(HarnessSession session, String name)
    {
        return BusinessStreamIT.stream(session, name).map(stream -> JSON.readTree(String.valueOf(stream.get("payload"))).valueStream()
            .map(figure -> figure.path("id").asString("")).filter(id -> id.startsWith("MESSAGE_CHANNEL:"))
            .map(id -> id.split(":")[1]).sorted().toList()).orElse(List.of());
    }

    private static void awaitChannels(HarnessSession session, String name, List<String> channels)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!channels(session, name).equals(channels) && System.nanoTime() < deadline)
        {
            sleep();
        }
        assertThat(channels(session, name)).as("the message channels of the stored stream " + name).isEqualTo(channels);
    }

    private static void awaitStored(HarnessSession session, String name)
    {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (BusinessStreamIT.stream(session, name).isEmpty() && System.nanoTime() < deadline)
        {
            sleep();
        }
        assertThat(BusinessStreamIT.stream(session, name)).as("the stored stream " + name).isPresent();
    }

    private static void sleep()
    {
        try
        {
            Thread.sleep(200);
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}
