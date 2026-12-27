package org.ikasan.dashboard.business.stream.link;

import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Says where a broker or file server is, in a form in which two configurations that mean the same server are equal:
 * its host and port, in lower case, and nothing else. Options, credentials and the order of failover hosts are dropped.
 * <p>
 * A server that is local to a module ({@code localhost}) is the same server only for modules on the same host, and a
 * broker inside the module's own process ({@code vm://}) only for the module itself, so both are qualified with it.
 */
final class ServerLocation
{
    private static final Pattern SCHEME = Pattern.compile("^([a-z][a-z0-9+.-]*)://", Pattern.CASE_INSENSITIVE);
    /** What is put in front of a list of brokers, such as {@code failover:(} or {@code failover://(}. */
    private static final Pattern COMPOSITE = Pattern.compile("^[a-z]+:(?://)?(?=\\(|[a-z][a-z0-9+.-]*://)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOST_AND_PORT = Pattern.compile("^(\\[[0-9a-f:.%]+]|[^:\\s]+)(?::(\\d+))?$");
    private static final Pattern LOCAL_HOST = Pattern.compile("localhost|127(?:\\.\\d+){3}|\\[::1]|0\\.0\\.0\\.0");

    /** Lookups and discovery: such a URL says where to ask for the broker, not where the broker is. */
    private static final Set<String> NOT_THE_BROKER = Set.of("file", "ldap", "ldaps", "multicast");

    private ServerLocation()
    {
    }

    /**
     * Where the broker of a JNDI provider URL is.
     *
     * @param providerUrl the value of {@code java.naming.provider.url}.
     * @param moduleName the module configured with it.
     * @param moduleHost the host the module runs on, or null when it is not known.
     * @return the location, or null when the URL does not say.
     */
    static String ofBroker(String providerUrl, String moduleName, String moduleHost)
    {
        if(isBlank(providerUrl)) {
            return null;
        }

        // the options of the URL and, in a failover URL, of each host
        String url = providerUrl.trim().replaceAll("\\?[^,)]*", "");
        url = COMPOSITE.matcher(url).replaceFirst("").replaceAll("[()]", "");

        Set<String> servers = new TreeSet<>();
        for(String address : url.split("[,;]")) {
            if(!address.isBlank()) {
                String server = brokerAddress(address.trim(), moduleName, moduleHost);
                if(server == null) {
                    return null;
                }
                servers.add(server);
            }
        }

        return servers.isEmpty() ? null : String.join(",", servers);
    }

    /**
     * Where a file server is.
     *
     * @param host the server's host.
     * @param port the server's port, or null.
     * @param moduleName the module configured with it.
     * @param moduleHost the host the module runs on, or null when it is not known.
     * @return the location, or null when there is no host.
     */
    static String ofServer(String host, String port, String moduleName, String moduleHost)
    {
        return isBlank(host) ? null : qualify(host.trim().toLowerCase(Locale.ROOT), port, moduleName, moduleHost);
    }

    private static String brokerAddress(String address, String moduleName, String moduleHost)
    {
        Matcher schemeMatcher = SCHEME.matcher(address);
        String scheme = schemeMatcher.find() ? schemeMatcher.group(1).toLowerCase(Locale.ROOT) : "";
        String authority = address.substring(scheme.isEmpty() ? 0 : schemeMatcher.end()).split("/", 2)[0];

        if(scheme.equals("vm")) {
            return "vm://" + authority.toLowerCase(Locale.ROOT) + " in " + moduleName;
        }

        Matcher hostAndPort = HOST_AND_PORT.matcher(authority.substring(authority.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT));
        if(NOT_THE_BROKER.contains(scheme) || !hostAndPort.matches()) {
            return null;
        }

        return qualify(hostAndPort.group(1), hostAndPort.group(2), moduleName, moduleHost);
    }

    private static String qualify(String host, String port, String moduleName, String moduleHost)
    {
        String server = host;
        if(isLocal(host)) {
            if(isBlank(moduleHost)) {
                server = "localhost of " + moduleName;
            }
            else {
                String hostOfModule = moduleHost.trim().toLowerCase(Locale.ROOT);
                server = isLocal(hostOfModule) ? "localhost" : hostOfModule;
            }
        }

        return isBlank(port) ? server : server + ":" + port.trim();
    }

    private static boolean isLocal(String host)
    {
        return LOCAL_HOST.matcher(host).matches();
    }

    private static boolean isBlank(String value)
    {
        return value == null || value.isBlank();
    }
}
