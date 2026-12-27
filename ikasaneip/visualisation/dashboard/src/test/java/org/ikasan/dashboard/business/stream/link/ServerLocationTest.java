package org.ikasan.dashboard.business.stream.link;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

public class ServerLocationTest
{
    @Test
    public void aBrokerIsKnownByItsHostAndPortOnly()
    {
        for(String providerUrl : List.of(
            "tcp://broker1:61616",
            "TCP://Broker1:61616",
            "tcp://broker1:61616/",
            "tcp://user:password@broker1:61616",
            "ssl://broker1:61616",
            "failover:tcp://broker1:61616",
            "failover:(tcp://broker1:61616)?randomize=false",
            "tcp://broker1:61616?jms.prefetchPolicy.all=1&jms.clientIDPrefix=orders-intake",
            "tcp://broker1:61616?jms.clientID=orders-dispatch")) {
            assertEquals("broker1:61616", broker(providerUrl), providerUrl);
        }
    }

    @Test
    public void theOrderOfFailoverHostsDoesNotMatter()
    {
        for(String providerUrl : List.of(
            "failover:(tcp://broker1:61616,tcp://broker2:61616)",
            "failover:(tcp://broker2:61616,tcp://broker1:61616)?maxReconnectAttempts=5",
            "failover://(tcp://broker1:61616?soTimeout=1,tcp://broker2:61616?soTimeout=2)?randomize=false&jms.clientID=orders",
            "tcp://broker2:61616,tcp://broker1:61616",
            "tcp://(broker2:61616,broker1:61616)?ha=true")) {
            assertEquals("broker1:61616,broker2:61616", broker(providerUrl), providerUrl);
        }
    }

    @Test
    public void aUrlThatDoesNotSayWhereTheBrokerIsGivesNoLocation()
    {
        for(String providerUrl : Arrays.asList(null, "", " ", "tcp://", "file:/opt/jndi", "file:///opt/jndi",
            "ldap://directory:389/dc=jms", "discovery:(multicast://default)")) {
            assertNull(broker(providerUrl), providerUrl);
        }
    }

    @Test
    public void localhostIsTheHostOfTheModule()
    {
        for(String providerUrl : List.of("tcp://localhost:61616", "tcp://127.0.0.1:61616", "tcp://[::1]:61616", "tcp://LOCALHOST:61616")) {
            assertEquals("host1:61616", ServerLocation.ofBroker(providerUrl, "orders", "Host1"), providerUrl);
            assertEquals("localhost:61616", ServerLocation.ofBroker(providerUrl, "orders", "localhost"), providerUrl);
        }
    }

    @Test
    public void localhostOfAModuleWhoseHostIsNotKnownIsItsOwn()
    {
        assertEquals(ServerLocation.ofBroker("tcp://localhost:61616", "orders", null),
            ServerLocation.ofBroker("tcp://127.0.0.1:61616", "orders", " "));
        assertNotEquals(ServerLocation.ofBroker("tcp://localhost:61616", "orders", null),
            ServerLocation.ofBroker("tcp://localhost:61616", "billing", null));
    }

    @Test
    public void aBrokerInsideTheModuleIsItsOwnEvenOnTheSameHost()
    {
        assertEquals(ServerLocation.ofBroker("vm://embedded", "orders", "host1"),
            ServerLocation.ofBroker("vm://embedded?create=false", "orders", "host1"));
        assertNotEquals(ServerLocation.ofBroker("vm://embedded", "orders", "host1"),
            ServerLocation.ofBroker("vm://embedded", "billing", "host1"));
    }

    @Test
    public void aFileServerIsItsHostAndPort()
    {
        assertEquals("files1:22", ServerLocation.ofServer(" Files1 ", "22", "orders", "host1"));
        assertEquals("files1", ServerLocation.ofServer("files1", null, "orders", "host1"));
        assertEquals("host1:22", ServerLocation.ofServer("127.0.0.1", "22", "orders", "host1"));
        assertNull(ServerLocation.ofServer(null, "22", "orders", "host1"));
    }

    private static String broker(String providerUrl)
    {
        return ServerLocation.ofBroker(providerUrl, "orders", "host1");
    }
}
