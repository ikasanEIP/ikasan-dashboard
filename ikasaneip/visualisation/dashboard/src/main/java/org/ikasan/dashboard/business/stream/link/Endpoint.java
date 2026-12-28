package org.ikasan.dashboard.business.stream.link;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * The place where one flow leaves data and another picks it up: a queue, a topic, a directory on a file server, or a kind
 * of place that a rule describes. Two endpoints are the same place when they are equal.
 *
 * @param type what kind of place it is.
 * @param location where it is: the broker of a queue or topic, the server of a file location (with the user name when
 *                 the directory is relative to that user's home). Several servers are separated by commas.
 *                 {@link #ANYWHERE} when the name alone says which one it is, and null when the configuration does not say.
 * @param name the queue, the topic or the directory.
 */
public record Endpoint(EndpointType type, String location, String name)
{
    static final String ANYWHERE = "";
    static final String UNKNOWN_USER = "?";

    public Endpoint
    {
        Objects.requireNonNull(type, "type cannot be null!");
        Objects.requireNonNull(name, "name cannot be null!");
    }

    /**
     * @return true when it is known which broker or server the endpoint is on, or does not matter.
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
        return type.equals(other.type) && name.equals(other.name);
    }

    /**
     * @return true when both say where they are, and at least one server is the same.
     */
    public boolean sharesServer(Endpoint other)
    {
        return isLocated() && other.isLocated() && !Collections.disjoint(servers(), other.servers());
    }

    private List<String> servers()
    {
        return Arrays.asList(location.split(","));
    }
}
