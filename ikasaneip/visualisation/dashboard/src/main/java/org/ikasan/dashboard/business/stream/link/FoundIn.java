package org.ikasan.dashboard.business.stream.link;

/**
 * Something of a business stream that the text a user searched for is in.
 *
 * @param kind what it is.
 * @param type the type of the endpoint when it is a {@link Kind#PLACE}, otherwise null.
 * @param name its name. For a file it can be the pattern that says which files a flow takes.
 */
public record FoundIn(Kind kind, EndpointType type, String name)
{
    /** In the order in which they are shown. */
    public enum Kind
    {
        STREAM,
        MODULE,
        FLOW,
        /** A queue, topic, directory or other place in the configuration of a flow. */
        PLACE,
        FILE,
        /** A place that is only on the drawing, which does not say of what type it is. */
        CHANNEL,
        SYSTEM,
        TEXT
    }

    static FoundIn of(Kind kind, String name)
    {
        return new FoundIn(kind, null, name);
    }

    static FoundIn place(EndpointType type, String name)
    {
        return new FoundIn(Kind.PLACE, type, name);
    }
}
