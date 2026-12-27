package org.ikasan.dashboard.business.stream.link;

import org.ikasan.configuration.metadata.model.SolrConfigurationMetaData;
import org.ikasan.mongo.persistence.configuration.metadata.model.MongoConfigurationMetaData;
import org.ikasan.mongo.persistence.module.metadata.model.MongoFlowElementMetaDataImpl;
import org.ikasan.mongo.persistence.module.metadata.model.MongoFlowMetaDataImpl;
import org.ikasan.mongo.persistence.module.metadata.model.MongoModuleMetaDataImpl;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Module and configuration metadata as modules send it, for the tests of this package.
 */
final class TestModules
{
    /** The class each datastore reads a stored configuration into. */
    enum Store
    {
        MONGO(MongoConfigurationMetaData.class), SOLR(SolrConfigurationMetaData.class);

        private final Class<? extends ConfigurationMetaData> configurationClass;

        Store(Class<? extends ConfigurationMetaData> configurationClass)
        {
            this.configurationClass = configurationClass;
        }

        ConfigurationMetaData configuration(String json)
        {
            return JSON.readValue(json, configurationClass);
        }

        ConfigurationMetaData configuration(String id, Map<String, Object> parameters)
        {
            List<Map<String, Object>> list = new ArrayList<>();
            parameters.forEach((name, value) -> {
                Map<String, Object> parameter = new LinkedHashMap<>();
                parameter.put("name", name);
                parameter.put("value", value);
                list.add(parameter);
            });
            return configuration(JSON.writeValueAsString(Map.of("configurationId", id, "parameters", list)));
        }
    }

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private TestModules()
    {
    }

    static ModuleMetaData module(String name, String host, FlowMetaData... flows)
    {
        ModuleMetaData module = new MongoModuleMetaDataImpl();
        module.setName(name);
        module.setHost(host);
        module.setFlows(List.of(flows));
        return module;
    }

    static FlowMetaData flow(String name, String consumerConfigurationId, String... producerConfigurationIds)
    {
        List<FlowElementMetaData> elements = new ArrayList<>();
        FlowElementMetaData consumer = element("Consumer", consumerConfigurationId);
        elements.add(consumer);
        elements.add(element("Converter", null));
        for(String id : producerConfigurationIds) {
            elements.add(element("Producer", id));
        }

        FlowMetaData flow = new MongoFlowMetaDataImpl();
        flow.setName(name);
        flow.setConsumer(consumer);
        flow.setFlowElements(elements);
        return flow;
    }

    private static FlowElementMetaData element(String type, String configurationId)
    {
        FlowElementMetaData element = new MongoFlowElementMetaDataImpl();
        element.setComponentName(type + " " + configurationId);
        element.setComponentType("org.ikasan.spec.component." + (type.equals("Converter") ? "transformation." : "endpoint.") + type);
        element.setImplementingClass("com.sun.proxy.$Proxy154");
        element.setConfigurationId(configurationId);
        return element;
    }

    /** The parameters of a JMS consumer or producer. No provider URL when it is null. */
    static Map<String, Object> jms(String providerUrl, String destinationJndiName)
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("connectionFactoryJndiProperties", providerUrl == null ? Map.of()
            : Map.of("java.naming.provider.url", providerUrl, "java.naming.security.credentials", "a-secret"));
        parameters.put("connectionFactoryPassword", "a-secret");
        parameters.put("destinationJndiName", destinationJndiName);
        parameters.put("destinationJndiProperties", Map.of());
        parameters.put("pubSubDomain", false);
        return parameters;
    }

    /** The parameters of an SFTP or FTP consumer or producer. */
    static Map<String, Object> files(String directoryParameter, String host, Integer port, String username, String directory)
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        parameters.put("remoteHost", host);
        parameters.put("remotePort", port);
        parameters.put("username", username);
        parameters.put("password", "a-secret");
        parameters.put(directoryParameter, directory);
        return parameters;
    }
}
