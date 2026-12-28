package org.ikasan.dashboard.business.stream.link;

import java.util.Locale;
import java.util.Objects;

/**
 * What kind of place an {@link Endpoint} is. The rules that recognise endpoints name it, so a rule can bring a kind of its
 * own. Endpoints of different kinds are never the same place.
 *
 * @param name the kind, in capitals with underscores. It is part of what identifies an endpoint on a saved diagram, so the
 *             names of the constants here must not change.
 */
public record EndpointType(String name)
{
    public static final EndpointType QUEUE = new EndpointType("QUEUE");
    public static final EndpointType TOPIC = new EndpointType("TOPIC");
    public static final EndpointType PULSAR_TOPIC = new EndpointType("PULSAR_TOPIC");
    public static final EndpointType FILE_LOCATION = new EndpointType("FILE_LOCATION");

    public EndpointType
    {
        Objects.requireNonNull(name, "name cannot be null!");
    }

    /**
     * @param text the kind as a rule writes it, such as {@code queue}, {@code kafka-topic} or {@code FIX session}.
     * @return the type.
     */
    static EndpointType of(String text)
    {
        String name = text.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        return name.equals("FILE") ? FILE_LOCATION : new EndpointType(name);
    }

    /**
     * @return the kind as text for the user: {@code queue}, {@code kafka topic}.
     */
    public String label()
    {
        return this.equals(FILE_LOCATION) ? "directory" : name.toLowerCase(Locale.ROOT).replace('_', ' ');
    }

    @Override
    public String toString()
    {
        return name;
    }
}
