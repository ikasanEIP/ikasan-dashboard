package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ConfigurationParameterMetaData;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reduces the flows of a module to {@link SimplifiedFlow}s, from the metadata the module sent the dashboard.
 * <p>
 * An endpoint is recognised by the names of the configuration's parameters rather than by the class of the component or
 * of its configuration: the class can be a proxy or a customer's own. Only the parameters that say where the endpoint is
 * are read. Passwords and other credentials are not.
 */
final class SimplifiedFlowReader
{
    private static final String PRODUCER = "org.ikasan.spec.component.endpoint.Producer";
    private static final String PROVIDER_URL = "java.naming.provider.url";

    /** The leading parts of a JNDI name that say how to look the destination up, and are not part of its name. */
    private static final Set<String> LOOKUP_PREFIXES = Set.of("", "java:", "java:jboss", "java:comp", "jboss", "exported",
        "env", "jms", "queue", "dynamicQueues");
    private static final Set<String> TOPIC_PREFIXES = Set.of("topic", "dynamicTopics");

    private SimplifiedFlowReader()
    {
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
     * @param configurations configurations by their id. One that is missing leaves its component without an endpoint.
     * @return the module's flows.
     */
    static List<SimplifiedFlow> read(ModuleMetaData module, Map<String, ConfigurationMetaData> configurations)
    {
        return flowsOf(module).stream().map(flow -> {
            Endpoint consumesFrom = flow.getConsumer() == null ? null
                : endpoint(module, configurations.get(flow.getConsumer().getConfigurationId()), "sourceDirectory");

            Set<Endpoint> producesTo = new LinkedHashSet<>();
            producersOf(flow).forEach(producer
                -> producesTo.add(endpoint(module, configurations.get(producer.getConfigurationId()), "outputDirectory")));
            producesTo.remove(null);

            return new SimplifiedFlow(module.getName(), flow.getName(), consumesFrom, producesTo);
        }).toList();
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

    private static Endpoint endpoint(ModuleMetaData module, ConfigurationMetaData<?> configuration, String directoryParameter)
    {
        if(configuration == null) {
            return null;
        }

        String destination = text(configuration, "destinationJndiName");
        if(destination != null) {
            return destination(module, configuration, destination);
        }

        String directory = text(configuration, directoryParameter);
        String host = text(configuration, "remoteHost");
        return directory == null || host == null ? null : fileLocation(module, configuration, host, directory);
    }

    private static Endpoint destination(ModuleMetaData module, ConfigurationMetaData<?> configuration, String jndiName)
    {
        // options may follow the name of an ActiveMQ destination
        String[] parts = jndiName.split("\\?", 2)[0].split("/");
        boolean topic = Boolean.parseBoolean(text(configuration, "pubSubDomain"));

        int first = 0;
        while(first < parts.length - 1 && (LOOKUP_PREFIXES.contains(parts[first]) || TOPIC_PREFIXES.contains(parts[first]))) {
            topic = topic || TOPIC_PREFIXES.contains(parts[first]);
            first++;
        }
        String name = String.join("/", Arrays.copyOfRange(parts, first, parts.length));

        String providerUrl = providerUrl(configuration, "connectionFactoryJndiProperties");
        if(providerUrl == null) {
            providerUrl = providerUrl(configuration, "destinationJndiProperties");
        }

        return name.isBlank() ? null : new Endpoint(topic ? EndpointType.TOPIC : EndpointType.QUEUE,
            ServerLocation.ofBroker(providerUrl, module.getName(), module.getHost()), name);
    }

    private static Endpoint fileLocation(ModuleMetaData module, ConfigurationMetaData<?> configuration, String host, String directory)
    {
        String path = directory.replace('\\', '/').replaceAll("/{2,}", "/").replaceAll("(?<=.)/$", "").replaceFirst("^\\./(?=.)", "");
        String server = ServerLocation.ofServer(host, text(configuration, "remotePort"), module.getName(), module.getHost());

        // a relative directory is in the home directory of the user who logs in
        String location = path.startsWith("/") ? server : Objects.requireNonNullElse(text(configuration, "username"), "?") + "@" + server;

        return new Endpoint(EndpointType.FILE_LOCATION, location, path);
    }

    private static String providerUrl(ConfigurationMetaData<?> configuration, String jndiProperties)
    {
        return value(configuration, jndiProperties) instanceof Map<?, ?> properties ? text(properties.get(PROVIDER_URL)) : null;
    }

    private static String text(ConfigurationMetaData<?> configuration, String parameter)
    {
        return text(value(configuration, parameter));
    }

    /** The value as text, or null when there is none. */
    private static String text(Object value)
    {
        return value == null || value.toString().isBlank() ? null : value.toString().trim();
    }

    private static Object value(ConfigurationMetaData<?> configuration, String name)
    {
        if(configuration.getParameters() instanceof Collection<?> parameters) {
            for(Object parameter : parameters) {
                if(parameter instanceof ConfigurationParameterMetaData<?> metaData && name.equals(metaData.getName())) {
                    return metaData.getValue();
                }
            }
        }
        return null;
    }
}
