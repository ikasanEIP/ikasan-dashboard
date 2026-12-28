package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.ikasan.dashboard.business.stream.link.TestModules.flow;
import static org.ikasan.dashboard.business.stream.link.TestModules.jms;
import static org.ikasan.dashboard.business.stream.link.TestModules.module;
import static org.ikasan.dashboard.business.stream.link.TestModules.rules;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class EndpointRulesTest
{
    private static final List<String> OF_THE_DASHBOARD = names(rules(""));

    private static final String ACME = """
        business.stream.endpoint.rules.acme-sftp-producer.used-by=producer
        business.stream.endpoint.rules.acme-sftp-producer.configuration-class=com.acme.*SftpDropConfiguration
        business.stream.endpoint.rules.acme-sftp-producer.type=file
        business.stream.endpoint.rules.acme-sftp-producer.server=sftpServer, sftpPort
        business.stream.endpoint.rules.acme-sftp-producer.user=sftpLogin
        business.stream.endpoint.rules.acme-sftp-producer.directory=dropFolder
        business.stream.endpoint.rules.acme-sftp-producer.file-name=targetFile

        business.stream.endpoint.rules.acmeSftpConsumer.usedBy=consumer
        business.stream.endpoint.rules.acmeSftpConsumer.configurationClass=com.acme.files.SftpPollConfiguration
        business.stream.endpoint.rules.acmeSftpConsumer.server=sftpServer
        business.stream.endpoint.rules.acmeSftpConsumer.user=sftpLogin
        business.stream.endpoint.rules.acmeSftpConsumer.directory=pollFolder
        business.stream.endpoint.rules.acmeSftpConsumer.filePattern=pollPattern

        business.stream.endpoint.rules.acme-fix-session.configuration-class=*FixConfiguration
        business.stream.endpoint.rules.acme-fix-session.type=FIX session
        business.stream.endpoint.rules.acme-fix-session.server[0]=host
        business.stream.endpoint.rules.acme-fix-session.server[1]=port
        business.stream.endpoint.rules.acme-fix-session.destination=targetCompanyId

        business.stream.endpoint.rules.acme-bucket.properties=bucketName, region
        business.stream.endpoint.rules.acme-bucket.type=bucket
        business.stream.endpoint.rules.acme-bucket.destination=bucketName
        """;

    /** The settings in the jar, which an installation starts from. */
    @Test
    public void theDashboardsOwnRulesHaveNoMistakes()
    {
        assertEquals(List.of(), rules("").problems());
        assertEquals(List.of("jms-topic", "jms-queue", "sftp-consumer", "sftp-producer", "local-file-consumer", "local-dynamic-file-consumer",
            "local-file-producer", "kafka", "pulsar-consumer", "pulsar-producer"), OF_THE_DASHBOARD);
    }

    @Test
    public void customComponentsAreLinkedByTheirRulesInMongo()
    {
        customComponentsAreLinkedByTheirRules(Store.MONGO);
    }

    @Test
    public void customComponentsAreLinkedByTheirRulesInSolr()
    {
        customComponentsAreLinkedByTheirRules(Store.SOLR);
    }

    private static void customComponentsAreLinkedByTheirRules(Store store)
    {
        EndpointRules rules = rules(ACME);
        assertEquals(List.of(), rules.problems());

        SimplifiedFlow drop = producer(rules, store, "com.acme.files.v2.SftpDropConfiguration",
            Map.of("sftpServer", "files1", "sftpPort", 22, "sftpLogin", "acme", "dropFolder", "/drop", "targetFile", "orders.csv"));
        SimplifiedFlow poll = consumer(rules, store, "com.acme.files.SftpPollConfiguration",
            Map.of("sftpServer", "files1:22", "sftpLogin", "acme", "pollFolder", "/drop/", "pollPattern", ".*\\.csv"));

        FlowConnection connection = new FlowLinks(List.of(drop, poll)).connectedTo(drop).connections().getFirst();
        assertEquals(new Endpoint(EndpointType.FILE_LOCATION, "files1:22", "/drop"), connection.endpoint());
        assertTrue(connection.doubts().isEmpty());
    }

    @Test
    public void aRuleCanBringAKindOfEndpointOfItsOwn()
    {
        Map<String, Object> parameters = Map.of("host", "FIX.acme.com", "port", 9876, "targetCompanyId", "TRADES");

        Endpoint session = consumer(rules(ACME), Store.MONGO, "com.acme.TradeFixConfiguration", parameters).consumesFrom().getFirst().endpoint();

        assertEquals(new Endpoint(EndpointType.of("fix-session"), "fix.acme.com:9876", "TRADES"), session);
        assertEquals("fix session", session.type().label());
    }

    /** The name of a bucket is the only one there is, so a rule need not say on which server it is. */
    @Test
    public void anEndpointWhoseNameIsEnoughNeedsNoServer()
    {
        Map<String, Object> bucket = Map.of("bucketName", "acme-orders", "region", "eu-west-1");
        SimplifiedFlow writer = producer(rules(ACME), Store.MONGO, "com.acme.UploadConfiguration", bucket);
        SimplifiedFlow reader = consumer(rules(ACME), Store.MONGO, "com.acme.DownloadConfiguration", bucket);

        assertTrue(new FlowLinks(List.of(writer, reader)).connectedTo(writer).connections().getFirst().doubts().isEmpty());
    }

    @Test
    public void aRuleOfTheOrganisationComesBeforeTheDashboards()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.rules.orders-over-jms.properties=destinationJndiName, realDestination
            business.stream.endpoint.rules.orders-over-jms.type=queue
            business.stream.endpoint.rules.orders-over-jms.server-url=brokerList, connectionFactoryJndiProperties[java.naming.provider.url]
            business.stream.endpoint.rules.orders-over-jms.destination=realDestination
            """);
        Map<String, Object> parameters = jms("tcp://broker1:61616", "lookup");
        parameters.put("realDestination", List.of("orders", "queue/invoices"));

        assertEquals(List.of(EndpointUse.of(new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders")),
                EndpointUse.of(new Endpoint(EndpointType.QUEUE, "broker1:61616", "invoices"))),
            consumer(rules, Store.MONGO, null, parameters).consumesFrom());

        // without a value for the rule's destination, the dashboard's rule is used
        parameters.put("realDestination", null);
        assertEquals("lookup", consumer(rules, Store.MONGO, null, parameters).consumesFrom().getFirst().endpoint().name());
    }

    /** The rules are tried in the order of the settings, those of an installation before those in the jar. */
    @Test
    public void theRulesAreTriedInTheOrderOfTheSettings()
    {
        List<String> own = List.of("acme-sftp-producer", "acmeSftpConsumer", "acme-fix-session", "acme-bucket");

        assertEquals(Stream.concat(own.stream(), OF_THE_DASHBOARD.stream()).toList(), names(rules(ACME)));
    }

    /** One setting is enough: the others of the rule stay. A topic is still a topic, though the changed rule comes first. */
    @Test
    public void anInstallationCanChangeARuleOfTheDashboard()
    {
        EndpointRules rules = rules("business.stream.endpoint.rules.jms-queue.server-url=brokerList");
        Map<String, Object> queue = jms("tcp://broker1:61616", "orders");
        queue.put("brokerList", "tcp://broker2:61616");
        Map<String, Object> topic = jms("tcp://broker1:61616", "prices");
        topic.put("pubSubDomain", true);

        assertEquals(List.of(), rules.problems());
        assertEquals(OF_THE_DASHBOARD.size(), rules.rules().size());
        assertEquals(new Endpoint(EndpointType.QUEUE, "broker2:61616", "orders"), consumer(rules, Store.MONGO, null, queue).consumesFrom().getFirst().endpoint());
        assertEquals(new Endpoint(EndpointType.TOPIC, "broker1:61616", "prices"), consumer(rules, Store.MONGO, null, topic).consumesFrom().getFirst().endpoint());
    }

    @Test
    public void aComponentIsRecognisedByItsClassWithoutWhatAProxyAddsToIt()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.rules.acme-feed.component-class=com.acme.OtherConsumer, com.acme.FeedConsumer
            business.stream.endpoint.rules.acme-feed.type=feed
            business.stream.endpoint.rules.acme-feed.destination=feed
            """);
        ModuleMetaData module = module("orders", "host1", flow("Intake", "in"));
        Map<String, ConfigurationMetaData> configurations =
            Map.of("in", Store.MONGO.configuration("in", Map.of("feed", "prices")));
        SimplifiedFlowReader reader = new SimplifiedFlowReader(rules);

        assertTrue(reader.read(module, configurations).getFirst().consumesFrom().isEmpty());
        module.getFlows().getFirst().getConsumer().setImplementingClass("com.acme.FeedConsumer$$SpringCGLIB$$0");
        assertEquals("prices", reader.read(module, configurations).getFirst().consumesFrom().getFirst().endpoint().name());
    }

    @Test
    public void theNamesOfOneServerAreTheSameServer()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.same-server.files=files1, files1.acme.com, 10.1.2.3
            business.stream.endpoint.same-server.pulsar=pulsar1:6650, pulsar1:6651
            """);

        assertEquals("files1:22", rules.serverNames().canonical("files1.acme.com:22"));
        assertEquals("files1:21", rules.serverNames().canonical("10.1.2.3:21"));
        assertEquals("files1", rules.serverNames().canonical("files1"));
        assertEquals("files2:22", rules.serverNames().canonical("files2:22"));
        assertEquals("files1:22,pulsar1:6650", rules.serverNames().canonical("pulsar1:6650,pulsar1:6651,10.1.2.3:22"));
        assertEquals("pulsar1:8080", rules.serverNames().canonical("pulsar1:8080"));
        assertEquals("files1.acme.com:22", rules("").serverNames().canonical("files1.acme.com:22"));
    }

    @Test
    public void aModuleThatDoesNotNameItsBrokerHasTheDefaultOne()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.same-server.esb=esb, broker1
            business.stream.endpoint.default-brokers.samples.modules=sample-*
            business.stream.endpoint.default-brokers.samples.broker=tcp://broker1:61616
            business.stream.endpoint.default-brokers.others.modules=*
            business.stream.endpoint.default-brokers.others.broker=failover:(tcp://b:1,tcp://a:1)
            """);

        assertEquals("esb:61616", brokerOf(rules, "sample-orders", jms(null, "orders")));
        assertEquals("a:1,b:1", brokerOf(rules, "orders", jms(null, "orders")));
        assertEquals("other:1", brokerOf(rules, "sample-orders", jms("tcp://other:1", "orders")));
    }

    @Test
    public void aMaskedValueIsNotUsed()
    {
        ModuleMetaData module = module("orders", "host1", flow("Intake", "in"));
        String json = """
            {"configurationId": "in", "implementingClass": "com.acme.TradeFixConfiguration", "parameters": [
              {"name": "host", "value": "fix", "implementingClass": "org.ikasan.configurationService.model.ConfigurationParameterStringImpl"},
              {"name": "targetCompanyId", "value": "a-secret",
               "implementingClass": "org.ikasan.configurationService.model.ConfigurationParameterMaskedStringImpl"}]}
            """;

        SimplifiedFlow flow = new SimplifiedFlowReader(rules(ACME)).read(module, Map.of("in", Store.MONGO.configuration(json))).getFirst();

        assertEquals("targetCompanyId", flow.unrecognised().getFirst().missing());
        assertFalse(flow.toString().contains("a-secret"));
    }

    /** The name of a place is on the diagram for everyone who sees the stream. */
    @Test
    public void theLoginInAnAddressIsNotUsed()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.rules.acme-web-service.properties=address
            business.stream.endpoint.rules.acme-web-service.type=web service
            business.stream.endpoint.rules.acme-web-service.destination=address
            """);

        assertEquals("https://api.acme.com/orders@eu", consumer(rules, Store.MONGO, null, Map.of("address", "https://acme:a-secret@api.acme.com/orders@eu"))
            .consumesFrom().getFirst().endpoint().name());
        assertEquals("https://api.acme.com/orders@eu", consumer(rules, Store.MONGO, null, Map.of("address", "https://api.acme.com/orders@eu"))
            .consumesFrom().getFirst().endpoint().name());
    }

    /** What is right is used, and the dashboard starts. */
    @Test
    public void aMistakeInTheSettingsIsReportedAndLeftOut()
    {
        EndpointRules rules = rules("""
            business.stream.endpoint.rules.good.properties=feed
            business.stream.endpoint.rules.good.type=feed
            business.stream.endpoint.rules.good.destination=feed
            business.stream.endpoint.rules.misspelt.properties=feed
            business.stream.endpoint.rules.misspelt.type=feed
            business.stream.endpoint.rules.misspelt.destinaton=feed
            business.stream.endpoint.rules.for-everything.type=feed
            business.stream.endpoint.rules.for-everything.destination=feed
            business.stream.endpoint.rules.no-place.properties=feed
            business.stream.endpoint.rules.no-place.type=feed
            business.stream.endpoint.rules.two-places.properties=feed
            business.stream.endpoint.rules.two-places.destination=feed
            business.stream.endpoint.rules.two-places.directory=folder
            business.stream.endpoint.rules.credential.properties=feed
            business.stream.endpoint.rules.credential.type=feed
            business.stream.endpoint.rules.credential.destination=ftpPassword
            business.stream.endpoint.rules.wrong-side.used-by=both
            business.stream.endpoint.rules.wrong-side.properties=feed
            business.stream.endpoint.rules.wrong-side.type=feed
            business.stream.endpoint.rules.wrong-side.destination=feed
            business.stream.endpoint.rules.just-text=some text
            business.stream.endpoint.rules.dotted.name.destination=feed
            business.stream.endpoint.same-server.one=files1
            business.stream.endpoint.default-brokers.no-broker.modules=*
            business.stream.endpoint.same-servers.files=files1, files2
            """);

        assertEquals(Stream.concat(Stream.of("good"), OF_THE_DASHBOARD.stream()).toList(), names(rules));
        String problems = String.join("\n", rules.problems());
        for(String expected : List.of("rules.misspelt: [destinaton] is not a setting", "rules.for-everything: it does not say which components",
            "rules.no-place: it must say where", "rules.two-places: it must say where", "rules.credential: [ftpPassword] cannot be used",
            "rules.wrong-side: used-by is [both]", "rules.just-text: it must have settings", "rules.dotted: [name.destination] is not a setting",
            "same-server.one: it must have two or more", "default-brokers.no-broker: it needs", "[business.stream.endpoint.same-servers] is not a setting")) {
            assertTrue(problems.contains(expected), expected + " in\n" + problems);
        }
        assertFalse(problems.contains("rules.good"));
        assertEquals(12, rules.problems().size(), problems);
    }

    private static List<String> names(EndpointRules rules)
    {
        return rules.rules().stream().map(EndpointRule::name).toList();
    }

    private static String brokerOf(EndpointRules rules, String module, Map<String, Object> parameters)
    {
        return new SimplifiedFlowReader(rules).read(module(module, "host1", flow("Intake", "in")),
            Map.of("in", Store.MONGO.configuration("in", parameters))).getFirst().consumesFrom().getFirst().endpoint().location();
    }

    private static SimplifiedFlow consumer(EndpointRules rules, Store store, String configurationClass, Map<String, Object> parameters)
    {
        return new SimplifiedFlowReader(rules).read(module("readers", "host1", flow("Read", "in")),
            Map.of("in", store.configuration("in", configurationClass, parameters))).getFirst();
    }

    private static SimplifiedFlow producer(EndpointRules rules, Store store, String configurationClass, Map<String, Object> parameters)
    {
        return new SimplifiedFlowReader(rules).read(module("writers", "host2", flow("Write", null, "out")),
            Map.of("out", store.configuration("out", configurationClass, parameters))).getFirst();
    }
}
