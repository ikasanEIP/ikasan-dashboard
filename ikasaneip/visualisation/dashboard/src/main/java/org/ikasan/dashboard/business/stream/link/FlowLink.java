package org.ikasan.dashboard.business.stream.link;

/**
 * A flow's use of an endpoint.
 *
 * @param flow the flow.
 * @param endpoint the endpoint.
 * @param direction whether the flow produces to the endpoint or consumes from it.
 * @param certainty how sure it is.
 */
public record FlowLink(SimplifiedFlow flow, Endpoint endpoint, Direction direction, LinkCertainty certainty)
{
    public enum Direction { PRODUCES_TO, CONSUMES_FROM }
}
