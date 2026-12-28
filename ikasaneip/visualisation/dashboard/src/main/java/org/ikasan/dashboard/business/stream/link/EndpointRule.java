package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.FlowLink.Direction;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Recognises the endpoint of a kind of component: which components it applies to, and which properties of their
 * configuration say where they read or write. The settings of a rule have these names in kebab case, after
 * {@code business.stream.endpoint.rules.} and the rule's name.
 *
 * @param name what the rule recognises, for messages.
 * @param usedBy {@code consumer} or {@code producer}, or null for both.
 * @param configurationClass the class of the configuration is one of these. A {@code *} stands for any text.
 * @param componentClass the class of the component is one of these. A {@code *} stands for any text.
 * @param properties the configuration has all of these properties. One written {@code property=value} has that value, and one
 *                   written {@code property!=value} has another, or is not there.
 * @param type the kind of endpoint: {@code file}, {@code queue}, {@code topic}, or any other text for a kind of its own.
 * @param server the property with the server's host, and the one with its port.
 * @param serverUrl the property with the server's address or addresses. Of several properties, the first with a value counts.
 *                  A rule for files with neither this nor a server is for files on the module's own host. For a kind of
 *                  destination of its own, it says that the name is enough to know the place, wherever it is used.
 * @param destination the property with the name of the queue, topic or other place. It can hold a list of them.
 * @param destinationPattern the property with a regular expression for those names, for a consumer.
 * @param user the property with the name of the user who logs in to a file server.
 * @param directory the property with the directory.
 * @param fileName the property with the name of the file the component writes or takes. A directory in it counts when there
 *                 is no other.
 * @param filePattern the property with the regular expression or expressions for the files a consumer takes, likewise.
 * @param subdirectories the property that says that a consumer reads the directories below too: {@code true}, or a depth
 *                       above 1.
 */
record EndpointRule(String name, String usedBy, List<String> configurationClass, List<String> componentClass, List<String> properties,
                    String type, List<String> server, List<String> serverUrl, String destination, String destinationPattern,
                    String user, String directory, String fileName, String filePattern, String subdirectories)
{
    private static final Pattern CREDENTIAL = Pattern.compile("password|passphrase|secret|credential|private-?key", Pattern.CASE_INSENSITIVE);

    /** The leading parts of a JNDI name that say how to look the destination up, and are not part of its name. */
    private static final Set<String> LOOKUP_PREFIXES = Set.of("", "java:", "java:jboss", "java:comp", "jboss", "exported",
        "env", "jms", "queue", "dynamicQueues");
    private static final Set<String> TOPIC_PREFIXES = Set.of("topic", "dynamicTopics");

    /** The user name and password in a URL. */
    private static final Pattern LOGIN_IN_URL = Pattern.compile("(?<=://)[^/@]*@");

    /** What Pulsar takes a topic to be in when only its name is given. */
    private static final Pattern PULSAR_DEFAULTS = Pattern.compile("^(?:persistent://)?(?:public/default/)?");

    EndpointRule
    {
        configurationClass = orEmpty(configurationClass);
        componentClass = orEmpty(componentClass);
        properties = orEmpty(properties);
        server = orEmpty(server);
        serverUrl = orEmpty(serverUrl);
    }

    /** The name of a rule is part of the names of its settings, not one of them. */
    EndpointRule withName(String name)
    {
        return new EndpointRule(name, usedBy, configurationClass, componentClass, properties, type, server, serverUrl, destination,
            destinationPattern, user, directory, fileName, filePattern, subdirectories);
    }

    /**
     * What a rule found in the configuration of a component.
     *
     * @param uses the endpoints, or none.
     * @param missing when there are none, the property without a value because of which there are none.
     */
    record Result(List<EndpointUse> uses, String missing)
    {
    }

    /**
     * @return what is wrong with the rule, in words for whoever wrote it. Empty when it can be used.
     */
    List<String> problems()
    {
        List<String> problems = new ArrayList<>();
        if(usedBy != null && !usedBy.equals("consumer") && !usedBy.equals("producer")) {
            problems.add("used-by is [" + usedBy + "] and must be consumer or producer");
        }
        if(configurationClass.isEmpty() && componentClass.isEmpty() && properties.isEmpty()) {
            problems.add("it does not say which components it is for: give configuration-class, component-class or properties");
        }

        boolean files = Stream.of(directory, fileName, filePattern).anyMatch(Objects::nonNull);
        boolean destinations = Stream.of(destination, destinationPattern).anyMatch(Objects::nonNull);
        if(files == destinations) {
            problems.add("it must say where the endpoint is, with either a destination or destination-pattern, or a directory, file-name or file-pattern");
        }
        if(files && type != null && !EndpointType.of(type).equals(EndpointType.FILE_LOCATION)) {
            problems.add("type is [" + type + "] and must be file for a rule with a directory, file-name or file-pattern");
        }
        if(destinations && (isBlank(type) || EndpointType.of(type).equals(EndpointType.FILE_LOCATION))) {
            problems.add("a rule with a destination needs a type other than file, such as queue or topic");
        }
        if(!files && Stream.of(user, subdirectories).anyMatch(Objects::nonNull)) {
            problems.add("user and subdirectories are only for files");
        }
        if(server.size() > 2) {
            problems.add("server has the property with the host, and the one with the port, and no more");
        }
        if(!server.isEmpty() && !serverUrl.isEmpty()) {
            problems.add("it has both server and server-url");
        }

        Stream.of(server.stream(), serverUrl.stream(), Stream.of(destination, destinationPattern, user, directory, fileName, filePattern, subdirectories))
            .flatMap(property -> property)
            .filter(Objects::nonNull)
            .filter(property -> isBlank(property) || CREDENTIAL.matcher(property).find())
            .forEach(property -> problems.add("[" + property + "] cannot be used: it is empty or the name of a credential"));
        return problems;
    }

    /**
     * @return true when the rule is for this component.
     */
    boolean appliesTo(ConfiguredComponent component, Direction direction)
    {
        return (usedBy == null || usedBy.equals(direction == Direction.CONSUMES_FROM ? "consumer" : "producer"))
            && (configurationClass.isEmpty() || configurationClass.stream().anyMatch(pattern -> matches(pattern, component.configurationClass())))
            && (componentClass.isEmpty() || componentClass.stream().anyMatch(pattern -> matches(pattern, component.componentClass())))
            && properties.stream().allMatch(property -> hasProperty(component, property));
    }

    /**
     * Read the endpoints of a component the rule applies to.
     */
    Result read(ConfiguredComponent component, Direction direction, ServerNames serverNames)
    {
        return destination != null || destinationPattern != null ? readDestinations(component, serverNames)
            : readFiles(component, direction, serverNames);
    }

    private Result readDestinations(ConfiguredComponent component, ServerNames serverNames)
    {
        EndpointType kind = EndpointType.of(type);
        boolean nameIsEnough = server.isEmpty() && serverUrl.isEmpty() && !kind.equals(EndpointType.QUEUE) && !kind.equals(EndpointType.TOPIC);
        String location = nameIsEnough ? Endpoint.ANYWHERE : serverNames.canonical(location(component));

        List<EndpointUse> uses = new ArrayList<>();
        texts(component, destination).forEach(text -> uses.add(destination(component, serverNames, location, text, false)));
        texts(component, destinationPattern).forEach(text -> uses.add(destination(component, serverNames, location, text, true)));
        uses.removeIf(use -> use.endpoint().name().isBlank());

        return new Result(uses, uses.isEmpty() ? destination != null ? destination : destinationPattern : null);
    }

    private EndpointUse destination(ConfiguredComponent component, ServerNames serverNames, String location, String text, boolean pattern)
    {
        EndpointType kind = EndpointType.of(type);
        String destinationName = LOGIN_IN_URL.matcher(text).replaceFirst("");
        if(kind.equals(EndpointType.PULSAR_TOPIC)) {
            destinationName = PULSAR_DEFAULTS.matcher(destinationName).replaceFirst("");
        }
        else if(!pattern && (kind.equals(EndpointType.QUEUE) || kind.equals(EndpointType.TOPIC))) {
            // options may follow the name of an ActiveMQ destination
            String[] parts = destinationName.split("\\?", 2)[0].split("/");
            int first = 0;
            while(first < parts.length - 1 && (LOOKUP_PREFIXES.contains(parts[first]) || TOPIC_PREFIXES.contains(parts[first]))) {
                kind = TOPIC_PREFIXES.contains(parts[first]) ? EndpointType.TOPIC : kind;
                first++;
            }
            destinationName = String.join("/", Arrays.copyOfRange(parts, first, parts.length));
        }

        String where = location != null ? location : serverNames.defaultBroker(kind, component.module());
        return new EndpointUse(new Endpoint(kind, where, destinationName), pattern, null, null, null, false);
    }

    private Result readFiles(ConfiguredComponent component, Direction direction, ServerNames serverNames)
    {
        // a rule without a server is for the files of the module's own host
        boolean local = server.isEmpty() && serverUrl.isEmpty();
        String location = serverNames.canonical(local
            ? ServerLocation.ofServer("localhost", null, component.module().getName(), component.module().getHost()) : location(component));
        if(location == null) {
            return new Result(List.of(), Stream.concat(server.stream(), serverUrl.stream()).findFirst().orElseThrow());
        }

        String login = user == null ? null : component.text(user).orElse(null);
        boolean below = subdirectories != null && component.text(subdirectories).filter(EndpointRule::isTrueOrDeep).isPresent();
        String directoryProperty = directory == null ? null : component.text(directory).orElse(null);
        boolean byPattern = direction == Direction.CONSUMES_FROM && filePattern != null;
        String fileProperty = byPattern ? filePattern : fileName;
        List<String> files = texts(component, fileProperty);

        List<EndpointUse> uses = new ArrayList<>();
        for(String file : files.isEmpty() ? Arrays.asList((String) null) : files) {
            String path = directoryProperty;
            String lastPart = file;
            if(path == null && file != null) {
                // a backslash in a pattern is part of the regular expression
                String unixFile = byPattern ? file : file.replace('\\', '/');
                int slash = unixFile.lastIndexOf('/');
                path = slash > 0 ? unixFile.substring(0, slash) : slash == 0 ? "/" : local ? "." : null;
                lastPart = unixFile.substring(slash + 1);
            }
            if(path == null) {
                return new Result(List.of(), directory != null ? directory : fileProperty != null ? fileProperty : filePattern);
            }
            uses.add(new EndpointUse(fileLocation(component, location, local, login, path), false, login,
                byPattern ? null : lastPart, byPattern ? lastPart : null, below));
        }
        return new Result(uses, null);
    }

    private static Endpoint fileLocation(ConfiguredComponent component, String server, boolean local, String login, String directory)
    {
        String path = directory.replace('\\', '/').replaceAll("/{2,}", "/").replaceAll("(?<=.)/$", "").replaceFirst("^\\./(?=.)", "");
        if(path.startsWith("/") || path.matches("[A-Za-z]:(/.*)?")) {
            return new Endpoint(EndpointType.FILE_LOCATION, server, path);
        }

        // a relative directory is in the home directory of the user who logs in, or in the one the module was started in
        String location = local ? server + " in " + component.module().getName() : Objects.requireNonNullElse(login, Endpoint.UNKNOWN_USER) + "@" + server;
        return new Endpoint(EndpointType.FILE_LOCATION, location, path);
    }

    /** Where the server is, or null when the configuration does not say. */
    private String location(ConfiguredComponent component)
    {
        String moduleName = component.module().getName();
        String moduleHost = component.module().getHost();
        if(!server.isEmpty()) {
            String port = server.size() < 2 ? null : component.text(server.get(1)).orElse(null);
            return ServerLocation.ofServer(component.text(server.get(0)).orElse(null), port, moduleName, moduleHost);
        }

        return serverUrl.stream()
            .map(property -> component.text(property).orElse(null))
            .filter(Objects::nonNull)
            .findFirst()
            .map(url -> ServerLocation.ofBroker(url, moduleName, moduleHost))
            .orElse(null);
    }

    private static List<String> texts(ConfiguredComponent component, String property)
    {
        return property == null ? List.of() : component.texts(property);
    }

    private static boolean hasProperty(ConfiguredComponent component, String condition)
    {
        String[] parts = condition.split("!?=", 2);
        String property = parts[0].trim();
        if(parts.length == 1) {
            return component.has(property);
        }
        boolean hasValue = component.text(property).filter(parts[1].trim()::equalsIgnoreCase).isPresent();
        return condition.contains("!=") != hasValue;
    }

    private static boolean matches(String pattern, String className)
    {
        return className != null && Pattern.matches(wildcard(pattern), className);
    }

    /**
     * The regular expression for a name in which {@code *} stands for any text.
     */
    static String wildcard(String pattern)
    {
        return Arrays.stream(pattern.trim().split("\\*", -1)).map(Pattern::quote).collect(Collectors.joining(".*"));
    }

    private static boolean isTrueOrDeep(String value)
    {
        return value.equalsIgnoreCase("true") || (value.matches("\\d{1,9}") && Integer.parseInt(value) > 1);
    }

    /**
     * Whether text matches a pattern taken from a configuration, or empty when the pattern is not a regular expression.
     */
    static Optional<Boolean> matchesExpression(String expression, String text)
    {
        try {
            return Optional.of(Pattern.matches(expression, text));
        }
        catch(PatternSyntaxException e) {
            return Optional.empty();
        }
    }

    private static boolean isBlank(String text)
    {
        return text == null || text.isBlank();
    }

    private static List<String> orEmpty(List<String> list)
    {
        return list == null ? List.of() : list.stream().filter(Objects::nonNull).toList();
    }
}
