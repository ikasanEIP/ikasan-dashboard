package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * What an organisation says about its servers, that the configuration of its modules does not: the names that mean the same
 * server, and the broker of modules that do not name theirs.
 */
final class ServerNames
{
    static final ServerNames NONE = new ServerNames(List.of(), List.of());

    private static final Pattern PORT = Pattern.compile(":\\d+$");

    /**
     * The broker of modules that do not name one.
     *
     * @param modules the modules. A {@code *} stands for any text.
     * @param broker the broker's URL.
     */
    record DefaultBroker(String modules, String broker)
    {
    }

    private final Map<String, String> canonicalNames = new HashMap<>();
    private final List<DefaultBroker> defaultBrokers;

    /**
     * @param sameServer groups of names of one server, each a host, or a host and port. The first of a group is the name used.
     * @param defaultBrokers the brokers of modules that do not name one. The first for a module is used.
     */
    ServerNames(List<List<String>> sameServer, List<DefaultBroker> defaultBrokers)
    {
        this.defaultBrokers = List.copyOf(defaultBrokers);
        sameServer.forEach(names -> names.forEach(name
            -> canonicalNames.putIfAbsent(name.trim().toLowerCase(Locale.ROOT), names.getFirst().trim().toLowerCase(Locale.ROOT))));
    }

    /**
     * @param location servers separated by commas, as {@link ServerLocation} writes them, or null.
     * @return the same servers, each by the one name used for it.
     */
    String canonical(String location)
    {
        if(location == null || canonicalNames.isEmpty()) {
            return location;
        }
        return String.join(",", new TreeSet<>(Arrays.stream(location.split(",")).map(this::canonicalServer).toList()));
    }

    /**
     * @return where the queues and topics of a module are that does not name their broker, or null when that is not said.
     */
    String defaultBroker(EndpointType type, ModuleMetaData module)
    {
        if(!type.equals(EndpointType.QUEUE) && !type.equals(EndpointType.TOPIC)) {
            return null;
        }
        Optional<DefaultBroker> broker = defaultBrokers.stream()
            .filter(candidate -> Pattern.matches(EndpointRule.wildcard(candidate.modules()), module.getName()))
            .findFirst();

        return broker.map(found -> canonical(ServerLocation.ofBroker(found.broker(), module.getName(), module.getHost()))).orElse(null);
    }

    private String canonicalServer(String server)
    {
        String name = canonicalNames.get(server);
        if(name != null) {
            return name;
        }
        String host = PORT.matcher(server).replaceFirst("");
        return canonicalNames.containsKey(host) ? canonicalNames.get(host) + server.substring(host.length()) : server;
    }
}
