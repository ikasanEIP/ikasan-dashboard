package org.ikasan.dashboard.business.stream.link;

/**
 * How sure the dashboard is that a flow uses an endpoint. A connection a user draws in the designer has no certainty:
 * it is the user's own.
 */
public enum LinkCertainty
{
    /** The configuration names both the queue or topic and its broker. */
    CONFIRMED,

    /**
     * The configuration leaves room for doubt: the broker of a queue or topic is not known, or the endpoint is a file
     * location, where the same directory does not prove that one flow reads what the other writes.
     */
    SUGGESTED
}
