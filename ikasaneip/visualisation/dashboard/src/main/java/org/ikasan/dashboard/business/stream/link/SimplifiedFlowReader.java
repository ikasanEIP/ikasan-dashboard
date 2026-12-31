package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Reduces the flows of a module to {@link SimplifiedFlow}s, from the metadata the module sent the dashboard. What a
 * component reads from or writes to is recognised by the {@link EndpointRules}: only the properties they name are read.
 */
final class SimplifiedFlowReader
{
    private static final String PRODUCER = "org.ikasan.spec.component.endpoint.Producer";

    private final EndpointRules rules;

    SimplifiedFlowReader(EndpointRules rules)
    {
        this.rules = rules;
    }

    /**
     * The configurations {@link #read} needs for the flows of a module: those of its consumers and producers.
     */
    static Set<String> configurationIds(ModuleMetaData module)
    {
        Set<String> configurationIds = new LinkedHashSet<>();
        flowsOf(module).forEach(flow -> {
            if(flow.getConsumer() != null) {
                configurationIds.add(flow.getConsumer().getConfigurationId());
            }
            producersOf(flow).forEach(producer -> configurationIds.add(producer.getConfigurationId()));
        });
        configurationIds.removeIf(id -> id == null || id.isBlank());

        return configurationIds;
    }

    /**
     * @param module the module.
     * @param configurations configurations by their id. A component whose configuration is missing is not recognised.
     * @return the module's flows.
     */
    List<SimplifiedFlow> read(ModuleMetaData module, Map<String, ConfigurationMetaData> configurations)
    {
        return flowsOf(module).stream().map(flow -> {
            List<EndpointUse> consumesFrom = new ArrayList<>();
            List<EndpointUse> producesTo = new ArrayList<>();
            List<UnrecognisedComponent> unrecognised = new ArrayList<>();

            if(flow.getConsumer() != null) {
                read(module, flow.getConsumer(), configurations, Direction.CONSUMES_FROM, consumesFrom, unrecognised);
            }
            producersOf(flow).forEach(producer -> read(module, producer, configurations, Direction.PRODUCES_TO, producesTo, unrecognised));

            return new SimplifiedFlow(module.getName(), flow.getName(), consumesFrom, producesTo, unrecognised);
        }).toList();
    }

    /**
     * The flows of a module by name only, for a module whose flows are not linked.
     */
    static Stream<SimplifiedFlow> named(ModuleMetaData module)
    {
        return flowsOf(module).stream().map(flow -> new SimplifiedFlow(module.getName(), flow.getName(), List.of(), List.of(), List.of()));
    }

    private void read(ModuleMetaData module, FlowElementMetaData element, Map<String, ConfigurationMetaData> configurations,
                      Direction direction, List<EndpointUse> uses, List<UnrecognisedComponent> unrecognised)
    {
        String configurationId = element.getConfigurationId();
        ConfiguredComponent component = new ConfiguredComponent(module, element, configurationId == null ? null : configurations.get(configurationId));

        String rule = null;
        String missing = null;
        for(EndpointRule candidate : rules.rules()) {
            if(candidate.appliesTo(component, direction)) {
                EndpointRule.Result result = candidate.read(component, direction, rules.serverNames());
                if(!result.uses().isEmpty()) {
                    uses.addAll(result.uses());
                    return;
                }
                if(rule == null) {
                    rule = candidate.name();
                    missing = result.missing();
                }
            }
        }

        unrecognised.add(new UnrecognisedComponent(element.getComponentName(), component.componentClass(), component.configurationClass(),
            component.properties(), rule, missing));
    }

    private static Collection<FlowMetaData> flowsOf(ModuleMetaData module)
    {
        return module.getFlows() == null ? List.of() : module.getFlows();
    }

    private static List<FlowElementMetaData> producersOf(FlowMetaData flow)
    {
        return flow.getFlowElements() == null ? List.of() : flow.getFlowElements().stream()
            .filter(Objects::nonNull)
            .filter(element -> PRODUCER.equals(element.getComponentType()))
            .toList();
    }
}
