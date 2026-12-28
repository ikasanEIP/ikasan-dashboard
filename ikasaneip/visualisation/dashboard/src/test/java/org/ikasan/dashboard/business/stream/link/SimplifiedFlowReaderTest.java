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
import java.util.LinkedHashMap;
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
    private static final SimplifiedFlowReader READER = new SimplifiedFlowReader(TestModules.rules(""));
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
                List.of(EndpointUse.of(new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders.in"))),
                List.of(EndpointUse.of(new Endpoint(EndpointType.TOPIC, "broker1:61616", "orders.out")),
                    new EndpointUse(new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/audit"), false, "audit", null, null, false)),
                List.of())),
            READER.read(module, configurations));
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

        List<SimplifiedFlow> flows = READER.read(module, configurations);

        Endpoint queue = new Endpoint(EndpointType.QUEUE, null, "sftp.private.jms.queue");
        assertEquals(List.of("Sftp To Jms Flow", "Jms To Sftp Flow"), flows.stream().map(SimplifiedFlow::flowName).toList());
        assertEquals(List.of(EndpointUse.of(queue)), flows.get(0).producesTo());
        assertEquals(List.of(EndpointUse.of(queue)), flows.get(1).consumesFrom());
        assertEquals(List.of(EndpointType.FILE_LOCATION), flows.get(1).producesTo().stream().map(use -> use.endpoint().type()).toList());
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
    public void aComponentWithoutARecognisedEndpointIsListedWithWhatARuleForItNeeds()
    {
        ModuleMetaData module = module("orders", "host1", flow("Intake", null, null, "missing", "other"));
        Map<String, ConfigurationMetaData> configurations = new HashMap<>();
        configurations.put("other", Store.MONGO.configuration("other", "com.acme.OtherConfiguration", Map.of("cronExpression", "0/5 * * * * ?")));

        assertEquals(List.of(new SimplifiedFlow("orders", "Intake", List.of(), List.of(), List.of(
                new UnrecognisedComponent("Consumer null", "com.sun.proxy.$Proxy154", null, List.of(), null, null),
                new UnrecognisedComponent("Producer null", "com.sun.proxy.$Proxy154", null, List.of(), null, null),
                new UnrecognisedComponent("Producer missing", "com.sun.proxy.$Proxy154", null, List.of(), null, null),
                new UnrecognisedComponent("Producer other", "com.sun.proxy.$Proxy154", "com.acme.OtherConfiguration", List.of("cronExpression"), null, null)))),
            READER.read(module, configurations));
        assertEquals(Set.of("missing", "other"), SimplifiedFlowReader.configurationIds(module));
    }

    @Test
    public void theFilesAConsumerTakesAreRead()
    {
        Map<String, Object> parameters = files("sourceDirectory", "files1", 22, "reader", "/out");
        parameters.put("filenamePattern", ".*\\.csv");
        parameters.put("isRecursive", true);

        assertEquals(List.of(new EndpointUse(new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/out"), false, "reader", null, ".*\\.csv", true)),
            consumer(parameters).consumesFrom());
    }

    /** Ikasan cannot write to a directory that is not given: it is a mistake in the configuration, not the home directory. */
    @Test
    public void aConfigurationWithoutADirectoryIsListedWithWhatIsMissing()
    {
        SimplifiedFlow flow = producer(files("outputDirectory", "files1", 22, "writer", ""));

        assertEquals(List.of(), flow.producesTo());
        assertEquals("sftp-producer", flow.unrecognised().getLast().rule());
        assertEquals("outputDirectory", flow.unrecognised().getLast().missing());
        assertEquals(List.of("outputDirectory", "password", "remoteHost", "remotePort", "username"), flow.unrecognised().getLast().properties());
    }

    @Test
    public void localFilesAreOnTheHostOfTheModule()
    {
        Endpoint in = new Endpoint(EndpointType.FILE_LOCATION, "host1", "/data/in");

        assertEquals(List.of(new EndpointUse(in, false, null, "orders.csv", null, false)),
            producer(parameters("filename", "/data/in/orders.csv", "tempFilename", null, "useTempFile", false)).producesTo());
        assertEquals(List.of(new EndpointUse(in, false, null, null, ".*\\.csv", false), new EndpointUse(in, false, null, null, ".*\\.xml", false)),
            consumer(parameters("filenames", List.of("/data/in/.*\\.csv", "/data/in/.*\\.xml"), "filePath", null, "directoryDepth", 1)).consumesFrom());
        assertEquals(List.of(new EndpointUse(in, false, null, null, ".*", true)),
            consumer(parameters("filenames", List.of(".*"), "filePath", "/data/in", "directoryDepth", 3, "dynamicFileName", false)).consumesFrom());
    }

    @Test
    public void theNamesOfFilesFromAnExpressionAreNotKnown()
    {
        assertEquals(List.of(new EndpointUse(new Endpoint(EndpointType.FILE_LOCATION, "host1", "/data/in"), false, null, null, null, false)),
            consumer(parameters("filenames", List.of("template"), "filePath", "/data/in", "directoryDepth", 1, "dynamicFileName", true)).consumesFrom());
        assertEquals(List.of(),
            consumer(parameters("filenames", List.of("/data/in/template"), "directoryDepth", 1, "dynamicFileName", true)).consumesFrom());
    }

    /** Where a relative path leads depends on the directory the module was started in. */
    @Test
    public void aRelativeLocalPathBelongsToTheModule()
    {
        assertEquals("host1 in orders", producer(parameters("filename", "out/orders.csv", "tempFilename", null)).producesTo().getFirst().endpoint().location());
        assertEquals(".", producer(parameters("filename", "orders.csv", "tempFilename", null)).producesTo().getFirst().endpoint().name());
    }

    @Test
    public void aKafkaTopicIsOnItsBootstrapServers()
    {
        assertEquals(List.of(EndpointUse.of(new Endpoint(EndpointType.of("kafka-topic"), "kafka1:9092,kafka2:9092", "orders"))),
            consumer(parameters("bootstrapServers", List.of("kafka2:9092", "Kafka1:9092"), "topicName", "orders")).consumesFrom());
    }

    @Test
    public void aPulsarTopicIsOnItsService()
    {
        String service = "pulsar://pulsar1:6650,pulsar2:6650";
        EndpointUse orders = EndpointUse.of(new Endpoint(EndpointType.PULSAR_TOPIC, "pulsar1:6650,pulsar2:6650", "orders"));

        assertEquals(List.of(orders), producer(parameters("serviceUrl", service, "topic", "orders")).producesTo());
        assertEquals(List.of(orders), producer(parameters("serviceUrl", service, "topic", "persistent://public/default/orders")).producesTo());
        assertEquals(List.of(orders), consumer(parameters("serviceUrl", service, "topicsPattern", null, "topics", List.of("orders"))).consumesFrom());
        assertEquals(List.of(new EndpointUse(new Endpoint(EndpointType.PULSAR_TOPIC, "pulsar1:6650,pulsar2:6650", "order.*"), true, null, null, null, false)),
            consumer(parameters("serviceUrl", service, "topicsPattern", "persistent://public/default/order.*")).consumesFrom());

        // what an ikasan module sends today: it leaves out properties that are arrays, as the consumer's topics are
        assertEquals("topics", consumer(parameters("serviceUrl", service, "topicsPattern", null)).unrecognised().getFirst().missing());
    }

    @Test
    public void aModuleWithoutFlowsIsRead()
    {
        ModuleMetaData module = module("orders", "host1");
        module.setFlows(null);

        assertEquals(List.of(), READER.read(module, Map.of()));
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
        List<EndpointUse> uses = consumer(parameters).consumesFrom();
        return uses.isEmpty() ? null : uses.getFirst().endpoint();
    }

    private static SimplifiedFlow consumer(Map<String, Object> parameters)
    {
        return READER.read(module("orders", "host1", flow("Intake", "in")),
            Map.of("in", Store.MONGO.configuration("in", parameters))).getFirst();
    }

    private static SimplifiedFlow producer(Map<String, Object> parameters)
    {
        return READER.read(module("orders", "host1", flow("Intake", null, "out")),
            Map.of("out", Store.MONGO.configuration("out", parameters))).getFirst();
    }

    private static Map<String, Object> parameters(Object... namesAndValues)
    {
        Map<String, Object> parameters = new LinkedHashMap<>();
        for(int i = 0; i < namesAndValues.length; i += 2) {
            parameters.put((String) namesAndValues[i], namesAndValues[i + 1]);
        }
        return parameters;
    }

    private static String load(String file) throws IOException
    {
        return IOUtils.resourceToString("/data/graph/" + file, StandardCharsets.UTF_8);
    }
}
