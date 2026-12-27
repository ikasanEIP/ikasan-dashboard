package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ConfigurationMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Finds the flows connected to a flow by the queues, topics and file locations in the configuration of their modules.
 * The configuration is read afresh each time, so the result follows what the modules last sent the dashboard.
 */
@Service
public class FlowLinkService
{
    private static final Logger logger = LoggerFactory.getLogger(FlowLinkService.class);

    private final ModuleMetaDataService moduleMetaDataService;
    private final ConfigurationMetaDataService configurationMetaDataService;

    public FlowLinkService(@Qualifier("moduleMetadataService") ModuleMetaDataService moduleMetadataService,
                           @Qualifier("configurationMetadataService") ConfigurationMetaDataService configurationMetadataService)
    {
        this.moduleMetaDataService = moduleMetadataService;
        this.configurationMetaDataService = configurationMetadataService;
    }

    /**
     * Find the flows upstream and downstream of a flow.
     *
     * @param qualifiedFlowName the flow, as business streams name it: {@code <module>.<flow>}.
     * @param accessibleModule says whether the user may see a module. Flows of the others are left out, and links are not
     *                         followed through them.
     * @return the connected flows, or empty when no accessible integration module has the flow.
     */
    public Optional<ConnectedFlows> findConnectedFlows(String qualifiedFlowName, Predicate<String> accessibleModule)
    {
        List<ModuleMetaData> modules = this.moduleMetaDataService.findAll().stream()
            .filter(module -> module.getType() == null || module.getType() == ModuleType.INTEGRATION_MODULE)
            .toList();
        warnOfSharedConfigurations(modules);

        List<ModuleMetaData> accessibleModules = modules.stream()
            .filter(module -> accessibleModule.test(module.getName()))
            .toList();
        Map<String, ConfigurationMetaData> configurations = findConfigurations(accessibleModules);

        List<SimplifiedFlow> flows = accessibleModules.stream()
            .flatMap(module -> SimplifiedFlowReader.read(module, configurations).stream())
            .toList();

        return flows.stream()
            .filter(flow -> flow.qualifiedName().equals(qualifiedFlowName))
            .findFirst()
            .map(flow -> new FlowLinks(flows).connectedTo(flow));
    }

    private Map<String, ConfigurationMetaData> findConfigurations(List<ModuleMetaData> modules)
    {
        Set<String> configurationIds = new LinkedHashSet<>();
        modules.forEach(module -> configurationIds.addAll(SimplifiedFlowReader.configurationIds(module)));

        Map<String, ConfigurationMetaData> configurations = new HashMap<>();
        this.configurationMetaDataService.findByIdList(new ArrayList<>(configurationIds))
            .forEach(configuration -> configurations.put(configuration.getConfigurationId(), configuration));

        return configurations;
    }

    /**
     * The dashboard keeps one configuration for an id: when two modules use the same id, the last one to report replaces
     * the other's, and the other's flows are then linked by a configuration that is not theirs.
     */
    private void warnOfSharedConfigurations(List<ModuleMetaData> modules)
    {
        Map<String, String> moduleOfConfiguration = new HashMap<>();
        modules.forEach(module -> SimplifiedFlowReader.configurationIds(module).forEach(configurationId -> {
            String otherModule = moduleOfConfiguration.putIfAbsent(configurationId, module.getName());
            if(otherModule != null && !otherModule.equals(module.getName())) {
                logger.warn("Modules [{}] and [{}] both use the configuration id [{}], and only the configuration last received"
                    + " is stored: the links of one of them may be wrong", otherModule, module.getName(), configurationId);
            }
        }));
    }
}
