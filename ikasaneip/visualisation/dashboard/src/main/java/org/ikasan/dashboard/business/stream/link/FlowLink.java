package org.ikasan.dashboard.business.stream.link;

import java.util.Set;

/**
 * One side of a connection: a flow and the endpoint where it meets another flow.
 *
 * @param flow the flow.
 * @param use the use of the endpoint the flow's configuration describes. Its endpoint can be less exact than the one of the
 *            link: without a broker, or a directory above it.
 * @param endpoint the endpoint.
 * @param direction whether the flow produces to the endpoint or consumes from it.
 * @param doubts what keeps the link from being certain. None when it is.
 */
public record FlowLink(SimplifiedFlow flow, EndpointUse use, Endpoint endpoint, Direction direction, Set<Doubt> doubts)
{
    public enum Direction { PRODUCES_TO, CONSUMES_FROM }

    public FlowLink
    {
        doubts = Set.copyOf(doubts);
    }

    /**
     * @return how sure the link is.
     */
    public LinkCertainty certainty()
    {
        return doubts.isEmpty() ? LinkCertainty.CONFIRMED : LinkCertainty.SUGGESTED;
    }
}
