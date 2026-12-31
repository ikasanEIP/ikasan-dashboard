package org.ikasan.dashboard.business.stream.link;

import java.util.List;

/**
 * Some of the business streams a search found.
 *
 * @param streams the streams asked for.
 * @param total how many there are in all.
 */
public record FoundStreams(List<FoundStream> streams, long total)
{
    /**
     * A business stream that a user is listed.
     *
     * @param name its name.
     * @param description its description.
     * @param foundIn what the text is in, or empty when the user did not search for one. What is of one kind and type is
     *                together, with the name that is most like the text first.
     */
    public record FoundStream(String name, String description, List<FoundIn> foundIn) {}
}
