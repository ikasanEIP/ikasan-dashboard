package org.ikasan.dashboard.business.stream.link;

import java.util.Objects;
import java.util.Set;

/**
 * A flow reduced to what connects it to other flows: where it consumes from and where it produces to. A component whose
 * endpoint is not recognised is left out, so a flow may have no endpoint at all.
 *
 * @param moduleName the module the flow belongs to.
 * @param flowName the flow.
 * @param consumesFrom the endpoint of the flow's consumer, or null when it is not recognised.
 * @param producesTo the endpoints of the flow's producers.
 */
public record SimplifiedFlow(String moduleName, String flowName, Endpoint consumesFrom, Set<Endpoint> producesTo)
{
    public SimplifiedFlow
    {
        Objects.requireNonNull(moduleName, "moduleName cannot be null!");
        Objects.requireNonNull(flowName, "flowName cannot be null!");
        producesTo = Set.copyOf(producesTo);
    }

    /**
     * @return the flow's name as business streams write it: {@code <module>.<flow>}.
     */
    public String qualifiedName()
    {
        return moduleName + "." + flowName;
    }
}
