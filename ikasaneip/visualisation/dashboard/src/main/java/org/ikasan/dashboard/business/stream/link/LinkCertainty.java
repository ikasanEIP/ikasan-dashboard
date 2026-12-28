package org.ikasan.dashboard.business.stream.link;

/**
 * How sure the dashboard is that data goes the way a link shows. A connection a user draws in the designer has no
 * certainty: it is the user's own.
 */
public enum LinkCertainty
{
    /** The configuration of both flows says it. */
    CONFIRMED,

    /** The configuration leaves room for doubt: see {@link Doubt}. */
    SUGGESTED
}
