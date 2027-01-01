package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.ConditionalOnBusinessStreams;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ConfigurationMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.event.Level;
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
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Finds the flows connected to a flow by the queues, topics, file locations and other endpoints in the configuration of
 * their modules, which the {@link EndpointRules} recognise.
 * <p>
 * Reading the configuration of every module takes much more time and memory than linking the flows, so it is not done for
 * each request. {@link #refresh} does it, and only what the configuration says about endpoints is kept, for all users. The
 * flows are linked for each request, from those the user may see. {@link FlowLinkRefreshConfiguration} says when it is read.
 */
@Service
@ConditionalOnBusinessStreams
public class FlowLinkService
{
    private static final Logger logger = LoggerFactory.getLogger(FlowLinkService.class);

    /** How many modules' configurations are in memory at a time. */
    static final int MODULES_AT_A_TIME = 25;

    private final ModuleMetaDataService moduleMetaDataService;
    private final ConfigurationMetaDataService configurationMetaDataService;
    private final EndpointRules endpointRules;
    private final SimplifiedFlowReader reader;

    /** Null until the flows are read for the first time. */
    private volatile Flows flows;
    private Set<SharedConfiguration> reportedSharedConfigurations = Set.of();

    /**
     * The flows of all modules.
     *
     * @param linked those of the integration modules, which are linked.
     * @param byName all of them by their qualified name, with those of the scheduler agents, whose endpoints are not read.
     *               Two modules can have a flow of the same qualified name, as the names can have dots in them.
     */
    private record Flows(List<SimplifiedFlow> linked, Map<String, List<SimplifiedFlow>> byName) {}

    /** A configuration id that two modules use. */
    private record SharedConfiguration(String configurationId, String module, String otherModule) {}

    public FlowLinkService(@Qualifier("moduleMetadataService") ModuleMetaDataService moduleMetadataService,
                           @Qualifier("configurationMetadataService") ConfigurationMetaDataService configurationMetadataService,
                           EndpointRules endpointRules)
    {
        this.moduleMetaDataService = moduleMetadataService;
        this.configurationMetaDataService = configurationMetadataService;
        this.endpointRules = endpointRules;
        this.reader = new SimplifiedFlowReader(endpointRules);
    }

    /**
     * Find the flows upstream and downstream of a flow, as the modules were configured at the last {@link #refresh}.
     *
     * @param qualifiedFlowName the flow, as business streams name it: {@code <module>.<flow>}.
     * @param accessibleModule says whether the user may see a module. Flows of the others are left out, and links are not
     *                         followed through them.
     * @return the connected flows, or empty when no accessible integration module has the flow.
     */
    public Optional<ConnectedFlows> findConnectedFlows(String qualifiedFlowName, Predicate<String> accessibleModule)
    {
        // linked for each user, as a link can name a broker that only the configuration of another module gives
        List<SimplifiedFlow> accessibleFlows = flows().linked().stream()
            .filter(flow -> accessibleModule.test(flow.moduleName()))
            .toList();

        return accessibleFlows.stream()
            .filter(flow -> flow.qualifiedName().equals(qualifiedFlowName))
            .findFirst()
            .map(flow -> new FlowLinks(accessibleFlows).connectedTo(flow));
    }

    /**
     * The flows of all modules by their qualified name, as last read. They are for all users: who asks has to leave out
     * those of the modules the user may not see.
     */
    Map<String, List<SimplifiedFlow>> flowsByName()
    {
        return flows().byName();
    }

    /** The flows as last read. They are read here when that has not been done, or has failed every time. */
    private Flows flows()
    {
        Flows current = this.flows;
        if(current != null) {
            return current;
        }
        synchronized(this) {
            if(this.flows == null) {
                refresh();
            }
            return this.flows;
        }
    }

    /**
     * Read the flows of all integration modules, with the endpoints their configuration names. When this fails, the flows
     * read before stay in use.
     */
    public synchronized void refresh()
    {
        long start = System.nanoTime();
        try {
            Map<Boolean, List<ModuleMetaData>> allModules = this.moduleMetaDataService.findAll().stream()
                .collect(Collectors.partitioningBy(module -> module.getType() == null || module.getType() == ModuleType.INTEGRATION_MODULE));
            List<ModuleMetaData> modules = allModules.get(true);
            warnOfSharedConfigurations(modules);

            List<SimplifiedFlow> read = new ArrayList<>();
            for(int i = 0; i < modules.size(); i += MODULES_AT_A_TIME) {
                List<ModuleMetaData> some = modules.subList(i, Math.min(modules.size(), i + MODULES_AT_A_TIME));
                Map<String, ConfigurationMetaData> configurations = findConfigurations(some);
                some.forEach(module -> read.addAll(reader.read(module, configurations)));
            }

            logger.atLevel(this.flows == null ? Level.INFO : Level.DEBUG).log("Read the endpoints of [{}] flows of [{}] modules in [{}] ms",
                read.size(), modules.size(), (System.nanoTime() - start) / 1_000_000);
            this.flows = new Flows(List.copyOf(read), Stream.concat(read.stream(), allModules.get(false).stream().flatMap(SimplifiedFlowReader::named))
                .collect(Collectors.groupingBy(SimplifiedFlow::qualifiedName)));
        }
        catch (RuntimeException e) {
            logger.error("Could not read the configuration of the modules to link their flows. {}", this.flows == null
                ? "It is tried again when a user asks for the links of a flow" : "The links stay as they were", e);
            throw e;
        }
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
     * the other's, and the other's flows are then linked by a configuration that is not theirs. This is said once, not at
     * each refresh.
     */
    private void warnOfSharedConfigurations(List<ModuleMetaData> modules)
    {
        Map<String, String> moduleOfConfiguration = new HashMap<>();
        Set<SharedConfiguration> shared = new LinkedHashSet<>();
        modules.forEach(module -> SimplifiedFlowReader.configurationIds(module).forEach(configurationId -> {
            String otherModule = moduleOfConfiguration.putIfAbsent(configurationId, module.getName());
            if(otherModule != null && !otherModule.equals(module.getName())) {
                shared.add(new SharedConfiguration(configurationId, otherModule, module.getName()));
            }
        }));

        shared.stream().filter(configuration -> !this.reportedSharedConfigurations.contains(configuration)).forEach(configuration ->
            logger.warn("Modules [{}] and [{}] both use the configuration id [{}], and only the configuration last received"
                + " is stored: the links of one of them may be wrong", configuration.module(), configuration.otherModule(), configuration.configurationId()));
        this.reportedSharedConfigurations = shared;
    }

    /**
     * @return how many mistakes the settings of the endpoint rules have.
     */
    public int ruleProblems()
    {
        return endpointRules.problems().size();
    }
}
