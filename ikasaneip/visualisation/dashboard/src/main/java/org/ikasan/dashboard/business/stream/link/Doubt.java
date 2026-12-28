package org.ikasan.dashboard.business.stream.link;

/**
 * Why a link between a flow and an endpoint is only suggested.
 */
public enum Doubt
{
    /** The configuration names the queue or topic, but not its broker. */
    SERVER_NOT_NAMED,

    /** The two flows list several servers, and only some of them are the same. */
    SOME_SERVERS,

    /** The two flows log in as different users, who may not see the same files, or it is not known who logs in. */
    OTHER_USER,

    /** The consumer takes the files whose names match a pattern, and it is not known whether the producer's do. */
    FILE_NAMES,

    /** The producer writes to a directory inside the one the consumer reads. */
    SUBDIRECTORY,

    /** The consumer names its topics by a pattern. */
    NAME_PATTERN
}
