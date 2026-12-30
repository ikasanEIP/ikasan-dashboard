package org.ikasan.dashboard.business.stream.link;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A flow with the flows upstream and downstream of it, and the endpoints between them.
 *
 * @param start the flow the search started from.
 * @param flows all the flows, the start included.
 * @param links the flows' use of the endpoints between them. Every endpoint here has a producing and a consuming flow.
 * @param connections the pairs of flows the links come from, which say why they are there.
 * @param endpoints what each flow the user may see uses, connected or not, by the flow's name. An endpoint on a diagram is
 *                  recognised by the flows it is connected to there.
 */
public record ConnectedFlows(SimplifiedFlow start, Set<SimplifiedFlow> flows, List<FlowLink> links, List<FlowConnection> connections,
                             Map<String, Set<FlowEndpoint>> endpoints)
{
    /**
     * @return true when no other flow, nor the flow itself, is on the other side of any of the flow's endpoints.
     */
    public boolean isEmpty()
    {
        return links.isEmpty();
    }
}
