package org.ikasan.testharness.it.stream;

import com.microsoft.playwright.Locator;
import org.ikasan.testharness.junit.HarnessSession;
import org.ikasan.testharness.junit.HarnessTest;
import org.ikasan.testharness.pages.DesignerPage;
import org.ikasan.testharness.pages.DesignerPage.ImageUpload;
import org.ikasan.testharness.support.DesignerImages;
import org.ikasan.testharness.support.Vaadin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static com.microsoft.playwright.assertions.PlaywrightAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * What a user can put on the canvas of the designer, and change there: message channels of any name, copies, shapes, and
 * integrated systems with an image of their own.
 */
@HarnessTest
@Tag("stream")
@Tag("mutating")
class DesignerItemsIT
{
    private static final String STREAMS = "Drawn Items ";
    private static final String STREAM = STREAMS + "Stream";
    private static final String NOT_AN_IMAGE = "This file cannot be used. Please choose an image of type PNG, JPG, GIF or BMP.";
    private static final String NO_IMAGE = "Please upload an image!";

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

    @Test
    void aMessageChannelCanHaveColonsInItsName(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("queue:orders.new");
        String channel = designer.channelFigureId("queue:orders.new");
        assertThat(channel).startsWith("MESSAGE_CHANNEL:queue:orders.new:");

        saveAndOpen(designer);

        designer.awaitFigure(channel);
        assertThat(designer.texts()).containsExactly("queue:orders.new");
    }

    /** Each menu has something to choose. */
    @Test
    void theMenuBarHasTheFileMenuOnly(DesignerPage designer)
    {
        designer.open();
        assertThat(designer.menus()).containsExactly("File");
    }

    // ------------------------------------------------------------------------------------------------- copies

    /** A copy can do what the original can: it is seen, moved, connected, stored and opened. */
    @Test
    @Tag("smoke")
    void aCopiedChannelIsAChannelLikeAnyOther(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("orders.new");
        String original = designer.channelFigureId("orders.new");
        designer.move(original, 200, 200);

        String copy = icon(designer.copyAndPaste(original));
        assertThat(copy).startsWith("MESSAGE_CHANNEL:orders.new:").isNotEqualTo(original);
        assertThat(designer.texts()).containsExactly("orders.new", "orders.new");
        assertThat(designer.bounds(copy)).as("near the original, and as big").isEqualTo(movedBy(20, designer.bounds(original)));
        // not its width, which the canvas measures again
        assertThat(designer.bounds(designer.labelFigureId(copy)).subList(0, 2)).as("the label, below the icon")
            .isEqualTo(movedBy(20, designer.bounds(designer.labelFigureId(original))).subList(0, 2));
        assertThat(look(designer, designer.labelFigureId(copy))).isEqualTo(look(designer, designer.labelFigureId(original)));
        assertThat(ports(designer, copy)).as("ports").isEqualTo(ports(designer, original)).hasSize(6);

        // each further copy is beside the last one
        String second = icon(designer.paste());
        assertThat(designer.bounds(second)).isEqualTo(movedBy(40, designer.bounds(original)));
        // one undo takes one copy back, all of it
        designer.press("Undo");
        designer.press("Undo");
        assertThat(designer.figures()).as("the icon, its label and their group").hasSize(3);
        designer.press("Redo");
        assertThat(designer.figures()).hasSize(6);

        List<Number> before = designer.bounds(designer.labelFigureId(copy));
        designer.dragWithMouse(copy, 300, 120);
        assertThat(designer.bounds(copy).getFirst().doubleValue()).as("moved with the mouse").isGreaterThan(450);
        assertThat(designer.bounds(designer.labelFigureId(copy))).as("the label goes with it").isNotEqualTo(before);
        assertThat(designer.bounds(original)).as("the original stays").startsWith(200d, 200d);
        designer.connectWithMouse(original, copy);
        assertThat(designer.connections()).containsExactly(List.of(original, copy));

        List<Number> moved = designer.bounds(copy);
        saveAndOpen(designer);
        designer.awaitFigure(copy);
        assertThat(designer.bounds(copy)).isEqualTo(moved);
        assertThat(designer.labelledConnections()).containsExactly("orders.new -> orders.new");
    }

    /** What is connected is copied with its connection, with the keys too. What was copied does not follow later changes. */
    @Test
    void connectedItemsAreCopiedWithTheirConnection(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("left");
        designer.addMessageChannel("right");
        String left = designer.channelFigureId("left");
        String right = designer.channelFigureId("right");
        designer.move(left, 150, 150);
        designer.move(right, 450, 250);
        designer.connect(left, right);

        designer.click(left);
        designer.clickToo(right);
        designer.page().keyboard().press("ControlOrMeta+c");
        designer.move(left, 150, 400);
        List<String> copies = designer.addedBy(() -> designer.page().keyboard().press("ControlOrMeta+v"));

        String leftCopy = copies.stream().filter(id -> id.startsWith("MESSAGE_CHANNEL:left:")).findFirst().orElseThrow();
        String rightCopy = copies.stream().filter(id -> id.startsWith("MESSAGE_CHANNEL:right:")).findFirst().orElseThrow();
        assertThat(designer.bounds(leftCopy)).startsWith(170d, 170d);
        assertThat(designer.connections()).containsExactlyInAnyOrder(List.of(left, right), List.of(leftCopy, rightCopy));
        designer.press("Undo");
        assertThat(designer.connections()).containsExactly(List.of(left, right));
        designer.press("Redo");
        assertThat(designer.connections()).containsExactlyInAnyOrder(List.of(left, right), List.of(leftCopy, rightCopy));

        saveAndOpen(designer);
        designer.awaitFigure(leftCopy);
        assertThat(designer.connections()).containsExactlyInAnyOrder(List.of(left, right), List.of(leftCopy, rightCopy));
    }

    /** A text and the shapes keep their look when they are copied, and a copied text can still be edited. */
    @Test
    void textsAndShapesAreCopiedAsTheyLook(DesignerPage designer)
    {
        designer.open();
        int y = 120;
        for (String shape : List.of("rectangle", "triangle", "oval", "circle"))
        {
            String original = designer.addShape(shape);
            designer.move(original, 150, y);
            List<String> copies = designer.copyAndPaste(original);

            assertThat(copies).as(shape).hasSize(1);
            assertThat(designer.bounds(copies.getFirst())).as(shape).isEqualTo(movedBy(20, designer.bounds(original)));
            assertThat(look(designer, copies.getFirst())).as(shape).isEqualTo(look(designer, original));
            y += 250;
        }
        String text = designer.addText();
        designer.move(text, 500, 120);
        designer.editText(text, "Every night");
        String copy = designer.copyAndPaste(text).getFirst();
        designer.move(copy, 500, 300);
        designer.editText(copy, "Every morning");
        assertThat(designer.texts()).containsExactlyInAnyOrder("Every night", "Every morning");
    }

    /** The button deletes what the Delete key deletes: an icon with its label and connections. */
    @Test
    void theDeleteButtonRemovesAnIconWithItsLabel(DesignerPage designer)
    {
        designer.open();
        designer.addMessageChannel("left");
        designer.addMessageChannel("right");
        String left = designer.channelFigureId("left");
        String right = designer.channelFigureId("right");
        designer.move(left, 150, 150);
        designer.move(right, 450, 250);
        designer.connect(left, right);

        designer.click(left);
        designer.press("Delete");
        assertThat(designer.texts()).containsExactly("right");
        assertThat(designer.figures()).as("the icon, its label and their group").hasSize(3);
        assertThat(designer.connections()).isEmpty();

        designer.press("Undo");
        assertThat(designer.texts()).containsExactlyInAnyOrder("left", "right");
        assertThat(designer.connections()).containsExactly(List.of(left, right));
    }

    // ------------------------------------------------------------------------------------------------- shapes

    /** The shapes are added near the mouse, one like the other. */
    @Test
    void aTriangleIsAddedLikeARectangle(DesignerPage designer)
    {
        designer.open();
        designer.hover(400, 300);
        String rectangle = designer.addShape("rectangle");
        designer.hover(700, 300);
        String triangle = designer.addShape("triangle");

        List<Number> first = designer.bounds(rectangle);
        List<Number> second = designer.bounds(triangle);
        assertThat(second.subList(2, 4)).as("the size").isEqualTo(first.subList(2, 4));
        assertThat(second.get(0).doubleValue() - first.get(0).doubleValue()).as("as far to the right as the mouse").isBetween(290d, 310d);
        assertThat(second.get(1).doubleValue() - first.get(1).doubleValue()).isBetween(-10d, 10d);
        assertThat(designer.attributes(triangle).get("bgColor")).as("no fill").isEqualTo(designer.attributes(rectangle).get("bgColor"));

        saveAndOpen(designer);
        assertThat(designer.bounds(triangle)).isEqualTo(second);
    }

    @Test
    void theMenuOfACircleChangesItsLine(DesignerPage designer)
    {
        designer.open();
        String circle = designer.addShape("circle");
        designer.rightClick(circle);

        Locator menu = Vaadin.dialog(designer.page(), "Line width");
        // a circle has no corners
        assertThat(menu).not().containsText("Corner radius");
        Vaadin.fillField(Vaadin.field(menu, "Line width"), "5");
        menu.locator("vaadin-select").click();
        designer.page().locator("vaadin-select-item img[alt='-']").click();
        Vaadin.waitForVaadin(designer.page());
        designer.closeMenu();

        assertThat(designer.attributes(circle)).containsEntry("stroke", 5).containsEntry("dasharray", "-");
        saveAndOpen(designer);
        assertThat(designer.attributes(circle)).containsEntry("stroke", 5).containsEntry("dasharray", "-");
    }

    // ------------------------------------------------------------------------------------------------- images

    /** A file that is no image the designer can show is refused with a message, and leaves nothing in the directory of the images. */
    @Test
    void onlyAnImageTheDesignerCanShowIsTaken(DesignerPage designer, @TempDir Path directory) throws IOException
    {
        List<String> before = images();
        Path svg = Files.writeString(directory.resolve("drawn-items.svg"),
            "<svg xmlns='http://www.w3.org/2000/svg' width='50' height='50'><rect width='50' height='50'/></svg>");
        Path text = Files.writeString(directory.resolve("drawn-items.txt"), "not an image");
        // the browser goes by the name of a file, the dashboard by what is in it
        Path renamed = Files.writeString(directory.resolve("drawn-items-renamed.png"), Files.readString(svg));
        Path image = Files.copy(DesignerImages.directory().resolve("harness-warehouse.png"), directory.resolve("drawn-items.png"));

        designer.open();
        ImageUpload upload = designer.openImageUpload();
        upload.save();
        Vaadin.expectNotification(designer.page(), NO_IMAGE);
        for (Path file : List.of(svg, text, renamed))
        {
            upload.choose(file);
            Vaadin.expectNotification(designer.page(), NOT_AN_IMAGE);
            assertThat(upload.dialog().locator("vaadin-upload-file")).hasCount(0);
            upload.save();
            Vaadin.expectNotification(designer.page(), NO_IMAGE);
        }
        assertThat(designer.page().locator("#integratedSystemUploadSaveButton")).isVisible();
        assertThat(images()).isEqualTo(before);

        // the same dialog takes an image
        try
        {
            upload.choose(image);
            assertThat(upload.dialog().locator("vaadin-upload-file[complete]").first()).isAttached();
            upload.save();
            assertThat(designer.page().locator("vaadin-dialog[opened]")).hasCount(0);
            assertThat(images()).hasSize(before.size() + 1).contains("drawn-items.png");
            assertThat(designer.imageLoads(designer.addSystem("drawn-items.png"))).isTrue();
        }
        finally
        {
            Files.deleteIfExists(DesignerImages.directory().resolve("drawn-items.png"));
        }
    }

    // ------------------------------------------------------------------------------------------------- steps

    private static void saveAndOpen(DesignerPage designer)
    {
        designer.saveAs(STREAM, "To be opened again");
        Vaadin.expectNotification(designer.page(), "Business stream saved");
        int figures = designer.figures().size();
        designer.file("New");
        assertThat(designer.figures()).isEmpty();
        designer.openSaved(STREAM);
        designer.awaitAnyFigure();
        assertThat(designer.figures()).hasSize(figures);
    }

    private static String icon(List<String> figures)
    {
        return figures.stream().filter(id -> id.contains(":")).findFirst().orElseThrow();
    }

    private static List<Number> movedBy(int offset, List<Number> bounds)
    {
        return Stream.concat(bounds.stream().limit(2).map(at -> at.doubleValue() + offset), bounds.stream().skip(2).map(Number::doubleValue))
            .map(Number.class::cast).toList();
    }

    /** The names of the ports of an icon, and where they are on it. */
    @SuppressWarnings("unchecked")
    private static List<String> ports(DesignerPage designer, String figureId)
    {
        return ((List<Map<String, Object>>) designer.attributes(figureId).get("ports")).stream()
            .map(port -> port.get("name") + " " + port.get("locator") + " " + port.get("width")).toList();
    }

    private static Map<String, Object> look(DesignerPage designer, String figureId)
    {
        Map<String, Object> look = new java.util.TreeMap<>(designer.attributes(figureId));
        look.keySet().retainAll(List.of("type", "bgColor", "color", "stroke", "dasharray", "radius", "fontSize", "fontFamily", "fontColor"));
        return look;
    }

    private static List<String> images() throws IOException
    {
        try (Stream<Path> files = Files.list(DesignerImages.directory()))
        {
            return files.map(file -> file.getFileName().toString()).sorted().toList();
        }
    }
}
