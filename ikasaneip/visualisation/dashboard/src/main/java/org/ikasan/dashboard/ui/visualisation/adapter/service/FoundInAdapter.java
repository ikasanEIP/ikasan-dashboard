package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.FoundIn;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

/**
 * Puts into words, for the user who searched the business streams, what of a stream the text is in.
 */
public class FoundInAdapter
{
    private final UnaryOperator<String> translation;

    /**
     * @param translation gives the text of a key of the translation files.
     */
    public FoundInAdapter(UnaryOperator<String> translation)
    {
        this.translation = translation;
    }

    /**
     * @return a line for each kind and type, so that many of one do not hide another. It has the first of them, and says how
     *         many more there are.
     */
    public String toText(List<FoundIn> foundIn)
    {
        return foundIn.stream()
            .collect(Collectors.groupingBy(found -> new Line(found.kind(), found.type()), LinkedHashMap::new, Collectors.toList()))
            .values().stream().map(this::line).collect(Collectors.joining("\n"));
    }

    private record Line(FoundIn.Kind kind, EndpointType type) {}

    private String line(List<FoundIn> ofOneType)
    {
        String first = first(ofOneType.getFirst());
        return ofOneType.size() == 1 ? first : text("text.found-in-more", first, ofOneType.size() - 1);
    }

    private String first(FoundIn found)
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
