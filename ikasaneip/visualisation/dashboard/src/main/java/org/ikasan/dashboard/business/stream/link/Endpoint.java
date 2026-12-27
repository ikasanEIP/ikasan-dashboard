package org.ikasan.dashboard.business.stream.link;

import java.util.Objects;

/**
 * The place where one flow leaves data and another picks it up: a queue, a topic or a directory on a file server.
 * Two endpoints are the same place when they are equal.
 *
 * @param type what kind of place it is.
 * @param location where it is: the broker of a queue or topic, the server of a file location (with the user name when
 *                 the directory is relative to that user's home). Null when the configuration does not say.
 * @param name the queue, the topic or the directory.
 */
public record Endpoint(EndpointType type, String location, String name)
{
    public Endpoint
    {
        Objects.requireNonNull(type, "type cannot be null!");
        Objects.requireNonNull(name, "name cannot be null!");
    }

    /**
     * @return true when the configuration says which broker or server the endpoint is on.
     */
    public boolean isLocated()
    {
        return location != null;
    }

    /**
     * @return true when the other endpoint is of the same kind and name, wherever it is.
     */
    public boolean hasSameName(Endpoint other)
    {
        return type == other.type && name.equals(other.name);
    }
}
