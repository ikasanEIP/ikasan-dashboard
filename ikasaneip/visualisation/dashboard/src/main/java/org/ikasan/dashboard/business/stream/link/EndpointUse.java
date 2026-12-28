package org.ikasan.dashboard.business.stream.link;

import java.util.Objects;

/**
 * How one component of a flow uses an endpoint, as far as it says whether two flows meet there.
 *
 * @param endpoint the endpoint. Its name is a regular expression when {@code namePattern} is true.
 * @param namePattern true when the component names its queues or topics by a pattern.
 * @param user who the component logs in to a file server as, or null when that is not known or there is no login.
 * @param fileName the name of the one file the component writes or takes, or null when it is not known or there are more.
 * @param filePattern the regular expression that the names of the files a consumer takes match, or null.
 * @param subdirectories true when a consumer takes files from the directories in its directory too.
 */
public record EndpointUse(Endpoint endpoint, boolean namePattern, String user, String fileName, String filePattern,
                          boolean subdirectories)
{
    public EndpointUse
    {
        Objects.requireNonNull(endpoint, "endpoint cannot be null!");
    }

    /**
     * The use of an endpoint about which there is nothing more to say.
     */
    public static EndpointUse of(Endpoint endpoint)
    {
        return new EndpointUse(endpoint, false, null, null, null, false);
    }
}
