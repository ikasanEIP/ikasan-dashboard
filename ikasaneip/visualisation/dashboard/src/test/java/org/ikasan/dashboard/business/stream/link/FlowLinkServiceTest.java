package org.ikasan.dashboard.business.stream.link;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ConfigurationMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.ikasan.dashboard.business.stream.link.TestModules.flow;
import static org.ikasan.dashboard.business.stream.link.TestModules.jms;
import static org.ikasan.dashboard.business.stream.link.TestModules.module;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class FlowLinkServiceTest
{
    private final ModuleMetaDataService modules = Mockito.mock(ModuleMetaDataService.class);
    private final ConfigurationMetaDataService configurations = Mockito.mock(ConfigurationMetaDataService.class);
    private final Map<String, ConfigurationMetaData> stored = new HashMap<>();
    private final FlowLinkService service = new FlowLinkService(modules, configurations, TestModules.rules(""));
    private final Logger logger = (Logger) LoggerFactory.getLogger(FlowLinkService.class);
    private final ListAppender<ILoggingEvent> log = new ListAppender<>();

    @Before
    public void setUp()
    {
        Mockito.when(configurations.findByIdList(Mockito.anyList())).thenAnswer(call -> call.<List<String>>getArgument(0).stream()
            .map(stored::get).filter(Objects::nonNull).toList());
        // the tests' logging configuration leaves warnings out
        logger.setLevel(Level.WARN);
        log.start();
        logger.addAppender(log);
    }

    @After
    public void tearDown()
    {
        logger.detachAppender(log);
        logger.setLevel(null);
    }

    @Test
    public void flowsOfDifferentModulesAreLinkedByTheirConfigurationInMongo()
    {
        flowsOfDifferentModulesAreLinkedByTheirConfiguration(Store.MONGO);
    }

    @Test
    public void flowsOfDifferentModulesAreLinkedByTheirConfigurationInSolr()
    {
        flowsOfDifferentModulesAreLinkedByTheirConfiguration(Store.SOLR);
    }

    /** Each module's provider URL has its own client id, as ikasan writes them. */
    private void flowsOfDifferentModulesAreLinkedByTheirConfiguration(Store store)
    {
        store(store, "orders-out", "tcp://broker1:61616?jms.clientIDPrefix=orders-out", "dynamicQueues/orders");
        store(store, "billing-in", "tcp://broker1:61616?jms.clientIDPrefix=billing-in", "dynamicQueues/orders");
        store(store, "archive-in", "tcp://broker2:61616?jms.clientIDPrefix=archive-in", "dynamicQueues/orders");
        given(module("orders", "host1", flow("Intake", null, "orders-out")),
            module("billing", "host2", flow("Invoice", "billing-in")),
            module("archive", "host3", flow("Store", "archive-in")));

        ConnectedFlows connected = service.findConnectedFlows("orders.Intake", module -> true).orElseThrow();

        assertEquals("orders.Intake", connected.start().qualifiedName());
        assertEquals(Set.of("orders.Intake", "billing.Invoice"), names(connected));
        assertTrue(connected.links().stream().allMatch(link -> link.certainty() == LinkCertainty.CONFIRMED));
        assertTrue(log.list.isEmpty(), "no warning");
    }

    @Test
    public void flowsOfModulesTheUserMayNotSeeAreLeftOutAndNotFollowed()
    {
        store(Store.MONGO, "first-out", "tcp://b:1", "one");
        store(Store.MONGO, "hidden-in", "tcp://b:1", "one");
        store(Store.MONGO, "hidden-out", "tcp://b:1", "two");
        store(Store.MONGO, "last-in", "tcp://b:1", "two");
        given(module("first", "h", flow("A", null, "first-out")),
            module("hidden", "h", flow("B", "hidden-in", "hidden-out")),
            module("last", "h", flow("C", "last-in")));

        assertEquals(Set.of("first.A", "hidden.B", "last.C"), names(service.findConnectedFlows("first.A", module -> true).orElseThrow()));
        assertTrue(service.findConnectedFlows("first.A", module -> !module.equals("hidden")).orElseThrow().isEmpty());
        assertTrue(service.findConnectedFlows("hidden.B", module -> !module.equals("hidden")).isEmpty());
        assertEquals(Set.of("first.A", "last.C"),
            service.findConnectedFlows("first.A", module -> !module.equals("hidden")).orElseThrow().endpoints().keySet());
    }

    /** The flows are read for all users together, so what a hidden module alone knows must not show in another's links. */
    @Test
    public void aBrokerThatOnlyAHiddenModuleNamesIsNotShown()
    {
        store(Store.MONGO, "first-out", null, "one");
        store(Store.MONGO, "second-in", null, "one");
        store(Store.MONGO, "hidden-in", "tcp://hidden-broker:1", "one");
        given(module("first", "h", flow("A", null, "first-out")),
            module("second", "h", flow("B", "second-in")),
            module("hidden", "h", flow("C", "hidden-in")));

        assertEquals(Set.of("hidden-broker:1"), locations(service.findConnectedFlows("first.A", module -> true).orElseThrow()));
        assertEquals(Set.of("none"), locations(service.findConnectedFlows("first.A", module -> !module.equals("hidden")).orElseThrow()));
    }

    @Test
    public void theConfigurationIsReadOnceForAllRequestsUntilItIsRefreshed()
    {
        store(Store.MONGO, "orders-out", "tcp://b:1", "one");
        store(Store.MONGO, "billing-in", "tcp://b:1", "one");
        given(module("orders", "h", flow("Intake", null, "orders-out")), module("billing", "h", flow("Invoice", "billing-in")));

        service.refresh();
        assertEquals(Set.of("orders.Intake", "billing.Invoice"), names(service.findConnectedFlows("orders.Intake", module -> true).orElseThrow()));
        store(Store.MONGO, "billing-in", "tcp://b:1", "another");
        assertEquals(Set.of("orders.Intake", "billing.Invoice"), names(service.findConnectedFlows("orders.Intake", module -> true).orElseThrow()));
        Mockito.verify(modules, Mockito.times(1)).findAll();
        Mockito.verify(configurations, Mockito.times(1)).findByIdList(Mockito.anyList());

        service.refresh();
        assertTrue(service.findConnectedFlows("orders.Intake", module -> true).orElseThrow().isEmpty());
    }

    @Test
    public void theLinksStayAsTheyWereWhenTheConfigurationCannotBeRead()
    {
        store(Store.MONGO, "orders-out", "tcp://b:1", "one");
        store(Store.MONGO, "billing-in", "tcp://b:1", "one");
        ModuleMetaData[] both = {module("orders", "h", flow("Intake", null, "orders-out")), module("billing", "h", flow("Invoice", "billing-in"))};

        // not read yet: whoever asks is told, and the next one who asks has it read again
        Mockito.when(modules.findAll()).thenThrow(new IllegalStateException("no datastore"));
        assertThrows(IllegalStateException.class, () -> service.findConnectedFlows("orders.Intake", module -> true));
        given(both);
        assertEquals(2, service.findConnectedFlows("orders.Intake", module -> true).orElseThrow().flows().size());

        Mockito.when(modules.findAll()).thenThrow(new IllegalStateException("no datastore"));
        assertThrows(IllegalStateException.class, service::refresh);
        assertEquals(2, service.findConnectedFlows("orders.Intake", module -> true).orElseThrow().flows().size());
        assertEquals(List.of(Level.ERROR, Level.ERROR), log.list.stream().map(ILoggingEvent::getLevel).toList());
    }

    /** The configurations of thousands of flows are too much to have in memory together. */
    @Test
    public void theConfigurationsOfManyModulesAreReadInParts()
    {
        int count = 2 * FlowLinkService.MODULES_AT_A_TIME + 1;
        ModuleMetaData[] chain = IntStream.range(0, count).mapToObj(i -> {
            store(Store.MONGO, "in-" + i, "tcp://b:1", "queue-" + i);
            store(Store.MONGO, "out-" + i, "tcp://b:1", "queue-" + (i + 1));
            return module("m" + i, "h", flow("F", "in-" + i, "out-" + i));
        }).toArray(ModuleMetaData[]::new);
        given(chain);

        assertEquals(count, service.findConnectedFlows("m30.F", module -> true).orElseThrow().flows().size());
        Mockito.verify(configurations, Mockito.times(2)).findByIdList(Mockito.argThat(ids -> ids.size() == 2 * FlowLinkService.MODULES_AT_A_TIME));
        Mockito.verify(configurations, Mockito.times(1)).findByIdList(List.of("in-" + (count - 1), "out-" + (count - 1)));
        Mockito.verifyNoMoreInteractions(configurations);
    }

    @Test
    public void aFlowThatNoIntegrationModuleHasIsNotFound()
    {
        ModuleMetaData agent = module("agent", "h", flow("Job", null));
        agent.setType(ModuleType.SCHEDULER_AGENT);
        given(agent, module("orders", "h", flow("Intake", null)));

        assertTrue(service.findConnectedFlows("agent.Job", module -> true).isEmpty());
        assertTrue(service.findConnectedFlows("orders.Gone", module -> true).isEmpty());
        assertTrue(service.findConnectedFlows("orders.Intake", module -> true).orElseThrow().isEmpty());
    }

    @Test
    public void twoModulesWithTheSameConfigurationIdAreReported()
    {
        store(Store.MONGO, "jmsConsumer", "tcp://b:1", "one");
        given(module("orders", "h", flow("Intake", "jmsConsumer"), flow("Second Intake", "jmsConsumer")),
            module("billing", "h", flow("Invoice", "jmsConsumer")));

        service.findConnectedFlows("orders.Intake", module -> true);

        assertEquals(1, log.list.size());
        assertEquals(List.of("orders", "billing", "jmsConsumer"), List.of(log.list.getFirst().getArgumentArray()));

        // once, not every few minutes
        service.refresh();
        assertEquals(1, log.list.size());
        given(module("orders", "h", flow("Intake", "jmsConsumer")), module("archive", "h", flow("Store", "jmsConsumer")));
        service.refresh();
        assertEquals(2, log.list.size());
        assertEquals(List.of("orders", "archive", "jmsConsumer"), List.of(log.list.getLast().getArgumentArray()));
    }

    private void given(ModuleMetaData... metaData)
    {
        Mockito.doReturn(List.of(metaData)).when(modules).findAll();
    }

    private void store(Store store, String id, String providerUrl, String destination)
    {
        stored.put(id, store.configuration(id, jms(providerUrl, destination)));
    }

    /** The brokers in the links, "none" for one that is not known. */
    private static Set<String> locations(ConnectedFlows connected)
    {
        return connected.links().stream().map(link -> Objects.requireNonNullElse(link.endpoint().location(), "none")).collect(Collectors.toSet());
    }

    private static Set<String> names(ConnectedFlows connected)
    {
        return connected.flows().stream().map(SimplifiedFlow::qualifiedName).collect(Collectors.toSet());
    }
}
