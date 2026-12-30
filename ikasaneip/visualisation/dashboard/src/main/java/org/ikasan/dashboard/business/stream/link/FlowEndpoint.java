package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;

/**
 * An endpoint as one flow uses it.
 *
 * @param endpoint the endpoint.
 * @param direction whether the flow produces to it or consumes from it.
 */
public record FlowEndpoint(Endpoint endpoint, Direction direction)
{
}
