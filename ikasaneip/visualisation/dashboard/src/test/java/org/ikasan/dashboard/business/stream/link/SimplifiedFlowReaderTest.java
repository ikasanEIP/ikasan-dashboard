package org.ikasan.dashboard.business.stream.link;

import org.apache.commons.io.IOUtils;
import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.topology.metadata.JsonFlowMetaDataProvider;
import org.ikasan.topology.metadata.JsonModuleMetaDataProvider;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.ikasan.dashboard.business.stream.link.TestModules.files;
import static org.ikasan.dashboard.business.stream.link.TestModules.flow;
import static org.ikasan.dashboard.business.stream.link.TestModules.jms;
import static org.ikasan.dashboard.business.stream.link.TestModules.module;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class SimplifiedFlowReaderTest
{
    private static final String BROKER = "tcp://broker1:61616?jms.clientIDPrefix=orders";

    @Test
    public void aFlowIsReducedToItsConsumerAndItsProducersFromMongo()
    {
        aFlowIsReducedToItsConsumerAndItsProducers(Store.MONGO);
    }

    @Test
    public void aFlowIsReducedToItsConsumerAndItsProducersFromSolr()
    {
        aFlowIsReducedToItsConsumerAndItsProducers(Store.SOLR);
    }

    private static void aFlowIsReducedToItsConsumerAndItsProducers(Store store)
    {
        ModuleMetaData module = module("orders", "host1", flow("Intake", "in", "out", "audit"));
        Map<String, ConfigurationMetaData> configurations = Map.of(
            "in", store.configuration("in", jms(BROKER, "dynamicQueues/orders.in")),
            "out", store.configuration("out", jms(BROKER, "dynamicTopics/orders.out")),
            "audit", store.configuration("audit", files("outputDirectory", "files1", 22, "audit", "/audit")));

        assertEquals(Set.of("in", "out", "audit"), SimplifiedFlowReader.configurationIds(module));
        assertEquals(List.of(new SimplifiedFlow("orders", "Intake",
                new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders.in"),
                Set.of(new Endpoint(EndpointType.TOPIC, "broker1:61616", "orders.out"),
                    new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/audit")))),
            SimplifiedFlowReader.read(module, configurations));
    }

    @Test
    public void theSampleModuleIsReadFromMongo() throws IOException
    {
        theSampleModuleIsRead(Store.MONGO);
    }

    @Test
    public void theSampleModuleIsReadFromSolr() throws IOException
    {
        theSampleModuleIsRead(Store.SOLR);
    }

    /** The configurations a sample module of ikasan sent, whose JNDI properties are empty. */
    private static void theSampleModuleIsRead(Store store) throws IOException
    {
        ModuleMetaData module = new JsonModuleMetaDataProvider(new JsonFlowMetaDataProvider())
            .deserialiseModule(load("sample-sftp-module.json"));
        Map<String, ConfigurationMetaData> configurations = new HashMap<>();
        for(String file : List.of("sftpJmsProducerConfiguration.json", "sftpJmsConsumerConfiguration.json", "sftpProducerConfiguration.json")) {
            ConfigurationMetaData configuration = store.configuration(load(file));
            configurations.put(configuration.getConfigurationId(), configuration);
        }

        List<SimplifiedFlow> flows = SimplifiedFlowReader.read(module, configurations);

        Endpoint queue = new Endpoint(EndpointType.QUEUE, null, "sftp.private.jms.queue");
        assertEquals(List.of("Sftp To Jms Flow", "Jms To Sftp Flow"), flows.stream().map(SimplifiedFlow::flowName).toList());
        assertEquals(Set.of(queue), flows.get(0).producesTo());
        assertEquals(queue, flows.get(1).consumesFrom());
        assertEquals(List.of(EndpointType.FILE_LOCATION), flows.get(1).producesTo().stream().map(Endpoint::type).toList());
    }

    @Test
    public void aDestinationIsNamedWithoutItsLookupPrefix()
    {
        Map<String, String> queues = Map.of(
            "orders", "orders",
            "dynamicQueues/orders", "orders",
            "dynamicQueues/orders?consumer.x=1", "orders",
            "queue/orders", "orders",
            "/jms/queue/orders", "orders",
            "java:/jms/queue/orders", "orders",
            "java:jboss/exported/jms/queue/orders", "orders",
            "jms.queue.orders", "jms.queue.orders",
            "europe/orders", "europe/orders");
        queues.forEach((jndiName, name) -> assertEquals(new Endpoint(EndpointType.QUEUE, "broker1:61616", name),
            consumerEndpoint(jms(BROKER, jndiName)), jndiName));

        Map<String, String> topics = Map.of(
            "dynamicTopics/orders", "orders",
            "/jms/topic/orders", "orders",
            "java:jboss/exported/jms/topic/orders", "orders",
            "topic/orders", "orders");
        topics.forEach((jndiName, name) -> assertEquals(new Endpoint(EndpointType.TOPIC, "broker1:61616", name),
            consumerEndpoint(jms(BROKER, jndiName)), jndiName));
    }

    @Test
    public void thePublishSubscribeDomainIsATopic()
    {
        Map<String, Object> parameters = jms(BROKER, "orders");
        parameters.put("pubSubDomain", true);

        assertEquals(new Endpoint(EndpointType.TOPIC, "broker1:61616", "orders"), consumerEndpoint(parameters));
    }

    @Test
    public void theBrokerIsTakenFromTheDestinationWhenTheConnectionFactoryDoesNotSay()
    {
        Map<String, Object> parameters = jms(null, "orders");
        parameters.put("destinationJndiProperties", Map.of("java.naming.provider.url", BROKER));
        assertEquals("broker1:61616", consumerEndpoint(parameters).location());

        parameters.put("connectionFactoryJndiProperties", Map.of("java.naming.provider.url", "tcp://broker2:61616"));
        assertEquals("broker2:61616", consumerEndpoint(parameters).location());
    }

    @Test
    public void aDestinationWithoutAProviderUrlHasNoLocation()
    {
        assertFalse(consumerEndpoint(jms(null, "orders")).isLocated());
    }

    @Test
    public void aFileLocationIsItsServerAndDirectory()
    {
        Endpoint location = new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/out/orders");

        assertEquals(location, consumerEndpoint(files("sourceDirectory", "files1", 22, "reader", "/out/orders")));
        assertEquals(location, consumerEndpoint(files("sourceDirectory", "FILES1", 22, "other", "/out//orders/")));
        assertNotEquals(location, consumerEndpoint(files("sourceDirectory", "files1", 21, "reader", "/out/orders")));
        assertNotEquals(location, consumerEndpoint(files("sourceDirectory", "files2", 22, "reader", "/out/orders")));
    }

    @Test
    public void aRelativeDirectoryBelongsToTheUser()
    {
        Endpoint location = consumerEndpoint(files("sourceDirectory", "files1", 22, "reader", "out"));

        assertEquals(location, consumerEndpoint(files("sourceDirectory", "files1", 22, "reader", "./out/")));
        assertNotEquals(location, consumerEndpoint(files("sourceDirectory", "files1", 22, "other", "out")));
    }

    @Test
    public void aConsumerReadsItsSourceDirectoryAndNotAnOutputDirectory()
    {
        assertNull(consumerEndpoint(files("outputDirectory", "files1", 22, "reader", "/out")));
    }

    @Test
    public void aComponentWithoutARecognisedEndpointIsLeftOut()
    {
        ModuleMetaData module = module("orders", "host1", flow("Intake", null, null, "missing", "other"));
        Map<String, ConfigurationMetaData> configurations = new HashMap<>();
        configurations.put("other", Store.MONGO.configuration("other", Map.of("cronExpression", "0/5 * * * * ?")));

        assertEquals(List.of(new SimplifiedFlow("orders", "Intake", null, Set.of())), SimplifiedFlowReader.read(module, configurations));
        assertEquals(Set.of("missing", "other"), SimplifiedFlowReader.configurationIds(module));
    }

    @Test
    public void aModuleWithoutFlowsIsRead()
    {
        ModuleMetaData module = module("orders", "host1");
        module.setFlows(null);

        assertEquals(List.of(), SimplifiedFlowReader.read(module, Map.of()));
        assertEquals(Set.of(), SimplifiedFlowReader.configurationIds(module));
    }

    @Test
    public void credentialsAreNotCopied()
    {
        Map<String, Object> queue = jms("tcp://admin:a-secret@broker1:61616?jms.password=a-secret", "orders");
        Map<String, Object> directory = files("sourceDirectory", "files1", 22, "reader", "out");

        assertFalse(consumerEndpoint(queue).toString().contains("secret"));
        assertFalse(consumerEndpoint(queue).toString().contains("admin"));
        assertFalse(consumerEndpoint(directory).toString().contains("secret"));
    }

    private static Endpoint consumerEndpoint(Map<String, Object> parameters)
    {
        return SimplifiedFlowReader.read(module("orders", "host1", flow("Intake", "in")),
            Map.of("in", Store.MONGO.configuration("in", parameters))).getFirst().consumesFrom();
    }

    private static String load(String file) throws IOException
    {
        return IOUtils.resourceToString("/data/graph/" + file, StandardCharsets.UTF_8);
    }
}
