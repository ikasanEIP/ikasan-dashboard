package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.FoundIn;
import org.ikasan.dashboard.business.stream.link.FoundIn.Kind;
import org.junit.Test;

import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class FoundInAdapterTest
{
    private final ResourceBundle texts = ResourceBundle.getBundle("ikasanapp", Locale.ENGLISH);
    private final FoundInAdapter adapter = new FoundInAdapter(texts::getString);

    @Test
    public void eachKindIsNamed()
    {
        assertText("Stream a", found(Kind.STREAM));
        assertText("Module a", found(Kind.MODULE));
        assertText("Flow a", found(Kind.FLOW));
        assertText("File a", found(Kind.FILE));
        assertText("Channel a", found(Kind.CHANNEL));
        assertText("System a", found(Kind.SYSTEM));
        assertText("Text a", found(Kind.TEXT));
        assertText("Queue a", place(EndpointType.QUEUE));
        assertText("Topic a", place(EndpointType.TOPIC));
        assertText("Directory a", place(EndpointType.FILE_LOCATION));
        assertText("Pulsar topic a", place(EndpointType.PULSAR_TOPIC));
    }

    @Test
    public void nothingIsNamedWhenNoTextWasSearched()
    {
        assertText("");
    }

    /** Many flows do not hide the queue, however many kinds there are. */
    @Test
    public void eachKindAndTypeHasALineWithItsFirstAndHowManyMoreThereAre()
    {
        assertText("Stream a\nModule a\nFlow b (+2)\nDirectory a\nQueue b (+1)\nTopic a\nFile 100%s\nText a",
            found(Kind.STREAM), found(Kind.MODULE), new FoundIn(Kind.FLOW, null, "b"), found(Kind.FLOW), new FoundIn(Kind.FLOW, null, "c"),
            place(EndpointType.FILE_LOCATION), new FoundIn(Kind.PLACE, EndpointType.QUEUE, "b"), place(EndpointType.QUEUE), place(EndpointType.TOPIC),
            new FoundIn(Kind.FILE, null, "100%s"), found(Kind.TEXT));
    }

    @Test
    public void howManyMoreThereAreIsTranslated()
    {
        ResourceBundle japanese = ResourceBundle.getBundle("ikasanapp", Locale.JAPANESE);

        assertEquals("フロー b（他 1 件）", new FoundInAdapter(japanese::getString)
            .toText(List.of(new FoundIn(Kind.FLOW, null, "b"), found(Kind.FLOW))));
    }

    private void assertText(String expected, FoundIn... foundIn)
    {
        assertEquals(expected, adapter.toText(List.of(foundIn)));
    }

    private static FoundIn found(Kind kind)
    {
        return new FoundIn(kind, null, "a");
    }

    private static FoundIn place(EndpointType type)
    {
        return new FoundIn(Kind.PLACE, type, "a");
    }
}
