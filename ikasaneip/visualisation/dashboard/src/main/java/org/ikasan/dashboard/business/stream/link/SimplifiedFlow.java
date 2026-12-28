package org.ikasan.dashboard.business.stream.link;

import java.util.List;
import java.util.Objects;

/**
 * A flow reduced to what connects it to other flows: where it consumes from and where it produces to.
 *
 * @param moduleName the module the flow belongs to.
 * @param flowName the flow.
 * @param consumesFrom what the flow's consumer uses: usually one endpoint, several when it reads several topics.
 * @param producesTo what the flow's producers use.
 * @param unrecognised the consumer and producers whose endpoint is not recognised.
 */
public record SimplifiedFlow(String moduleName, String flowName, List<EndpointUse> consumesFrom, List<EndpointUse> producesTo,
                             List<UnrecognisedComponent> unrecognised)
{
    public SimplifiedFlow
    {
        Objects.requireNonNull(moduleName, "moduleName cannot be null!");
        Objects.requireNonNull(flowName, "flowName cannot be null!");
        consumesFrom = consumesFrom.stream().distinct().toList();
        producesTo = producesTo.stream().distinct().toList();
        unrecognised = List.copyOf(unrecognised);
    }

    /**
     * @return the flow's name as business streams write it: {@code <module>.<flow>}.
     */
    public String qualifiedName()
    {
        return moduleName + "." + flowName;
    }
}
