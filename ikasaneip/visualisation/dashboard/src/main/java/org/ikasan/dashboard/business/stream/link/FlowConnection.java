package org.ikasan.dashboard.business.stream.link;

import java.util.EnumSet;
import java.util.Set;

/**
 * Two flows that meet at an endpoint.
 *
 * @param producer the flow that leaves data there.
 * @param consumer the flow that picks it up, at the same endpoint.
 */
public record FlowConnection(FlowLink producer, FlowLink consumer)
{
    /**
     * @return where the flows meet.
     */
    public Endpoint endpoint()
    {
        return producer.endpoint();
    }

    /**
     * @return what keeps the connection from being certain, on either side. None when it is.
     */
    public Set<Doubt> doubts()
    {
        Set<Doubt> doubts = EnumSet.noneOf(Doubt.class);
        doubts.addAll(producer.doubts());
        doubts.addAll(consumer.doubts());
        return doubts;
    }
}
