package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.FoundIn;

import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Puts into words, for the user who searched the business streams, what of a stream the text is in.
 */
public class FoundInAdapter
{
    static final int MOST_SHOWN = 3;

    private final UnaryOperator<String> translation;

    /**
     * @param translation gives the text of a key of the translation files.
     */
    public FoundInAdapter(UnaryOperator<String> translation)
    {
        this.translation = translation;
    }

    /**
     * @return a line for each of the first few, and one that says how many more there are.
     */
    public String toText(List<FoundIn> foundIn)
    {
        List<String> lines = new ArrayList<>(foundIn.stream().limit(MOST_SHOWN).map(this::line).toList());
        if(foundIn.size() > MOST_SHOWN) {
            lines.add(text("text.found-in-more", foundIn.size() - MOST_SHOWN));
        }
        return String.join("\n", lines);
    }

    private String line(FoundIn found)
    {
        return switch(found.kind()) {
            case STREAM -> text("text.found-in-stream", found.name());
            case MODULE -> text("text.found-in-module", found.name());
            case FLOW -> text("text.found-in-flow", found.name());
            case PLACE -> place(found.type(), found.name());
            case FILE -> text("text.found-in-file", found.name());
            case CHANNEL -> text("text.found-in-channel", found.name());
            case SYSTEM -> text("text.found-in-system", found.name());
            case TEXT -> text("text.found-in-text", found.name());
        };
    }

    /** A type that a rule of the organisation brings has the name the rule gives it. */
    private String place(EndpointType type, String name)
    {
        if(type.equals(EndpointType.QUEUE)) {
            return text("text.found-in-queue", name);
        }
        if(type.equals(EndpointType.TOPIC)) {
            return text("text.found-in-topic", name);
        }
        if(type.equals(EndpointType.FILE_LOCATION)) {
            return text("text.found-in-directory", name);
        }
        String label = type.label();
        return text("text.endpoint", label.substring(0, 1).toUpperCase() + label.substring(1), name);
    }

    private String text(String key, Object... values)
    {
        return String.format(translation.apply(key), values);
    }
}
