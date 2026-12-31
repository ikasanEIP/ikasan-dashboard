package org.ikasan.dashboard.business.stream.link;

import java.util.Set;

/**
 * A business stream reduced to the names a user can find it by. What is here is what the user who drew it wrote: the
 * endpoints of its flows are with the {@link SimplifiedFlow}s, and are not repeated.
 *
 * @param id the stream.
 * @param name its name.
 * @param description its description, or an empty text.
 * @param flows the flows on the drawing, as {@code <module>.<flow>}. A flow can be in several streams, and the dashboard
 *              need not know its module any more.
 * @param channels the queues, topics, directories and other places on the drawing. It does not say which of these they are.
 * @param systems the external systems, by the name of their image's file without its extension, as they have no other name.
 * @param texts the texts on the drawing that are not the caption of a flow or channel.
 */
record DrawnStream(String id, String name, String description, Set<String> flows, Set<String> channels, Set<String> systems,
                   Set<String> texts)
{
}
