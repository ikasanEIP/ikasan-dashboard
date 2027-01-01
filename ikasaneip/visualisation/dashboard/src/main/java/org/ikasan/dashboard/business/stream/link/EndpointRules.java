package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.ConditionalOnBusinessStreams;
import org.ikasan.dashboard.business.stream.link.ServerNames.DefaultBroker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.bind.BindHandler;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.UnboundConfigurationPropertiesException;
import org.springframework.boot.context.properties.bind.handler.NoUnboundElementsBindHandler;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.core.convert.ConverterNotFoundException;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The rules that recognise the endpoints of consumers and producers. They are settings of the dashboard, each with a name of
 * its own: the {@code application.properties} in the jar has those for the components of Ikasan, and an organisation adds
 * those for its own components to the {@code application.properties} of its installation. As that file is read over the one in
 * the jar, its rules are tried first, and one with the name of a rule in the jar changes that rule.
 * <p>
 * The settings are read once, when the dashboard starts. A mistake does not keep it from starting, since the scheduler and
 * everything else do not need them. What is wrong is left out, logged as an error and kept in {@link #problems()}.
 */
@Component
@ConditionalOnBusinessStreams
public class EndpointRules
{
    private static final Logger logger = LoggerFactory.getLogger(EndpointRules.class);

    private static final String PREFIX = "business.stream.endpoint";
    private static final String RULES = PREFIX + ".rules";
    private static final String SAME_SERVER = PREFIX + ".same-server";
    private static final String DEFAULT_BROKERS = PREFIX + ".default-brokers";

    private final List<EndpointRule> rules = new ArrayList<>();
    private final List<String> problems = new ArrayList<>();
    private final ServerNames serverNames;

    public EndpointRules(Environment environment)
    {
        Binder binder = Binder.get(environment);
        unknownSettings(binder);

        for(String name : names(binder, RULES)) {
            bind(binder, RULES, name, Bindable.of(EndpointRule.class)).map(rule -> rule.withName(name)).ifPresent(this::addRule);
        }

        List<List<String>> sameServer = new ArrayList<>();
        for(String name : names(binder, SAME_SERVER)) {
            bind(binder, SAME_SERVER, name, Bindable.listOf(String.class)).ifPresent(servers -> addSameServer(name, servers, sameServer));
        }

        List<DefaultBroker> defaultBrokers = new ArrayList<>();
        for(String name : names(binder, DEFAULT_BROKERS)) {
            bind(binder, DEFAULT_BROKERS, name, Bindable.of(DefaultBroker.class)).ifPresent(broker -> addDefaultBroker(name, broker, defaultBrokers));
        }
        this.serverNames = new ServerNames(sameServer, defaultBrokers);

        problems.forEach(problem -> logger.error("Endpoint rules of business streams: {}", problem));
        logger.info("Endpoint rules of business streams: {}", rules.stream().map(EndpointRule::name).collect(Collectors.joining(", ")));
    }

    /**
     * @return the rules, in the order they are tried.
     */
    List<EndpointRule> rules()
    {
        return rules;
    }

    ServerNames serverNames()
    {
        return serverNames;
    }

    /**
     * @return what is wrong in the settings. Empty when there is nothing.
     */
    public List<String> problems()
    {
        return List.copyOf(problems);
    }

    /** A misspelt group of settings would be of no effect without a word. */
    private void unknownSettings(Binder binder)
    {
        names(binder, PREFIX).stream()
            .filter(name -> !Set.of(RULES, SAME_SERVER, DEFAULT_BROKERS).contains(PREFIX + "." + name))
            .forEach(name -> problems.add("[" + PREFIX + "." + name + "] is not a setting"));
    }

    /** The names under a prefix, in the order of the settings. */
    private static Set<String> names(Binder binder, String prefix)
    {
        return binder.bind(prefix, Bindable.mapOf(String.class, Object.class)).map(Map::keySet).orElse(Set.of());
    }

    /** Read the settings with a name. None is returned, and the problem noted, when they are not as they must be. */
    private <T> Optional<T> bind(Binder binder, String prefix, String name, Bindable<T> type)
    {
        String setting = prefix + "." + name;
        try {
            BindHandler noOthers = new NoUnboundElementsBindHandler(BindHandler.DEFAULT);
            return Optional.ofNullable(binder.bind(ConfigurationPropertyName.adapt(setting, '.'), type, noOthers).orElse(null));
        }
        catch(Exception e) {
            problems.add(setting + ": " + reason(e, setting));
            return Optional.empty();
        }
    }

    private void addRule(EndpointRule rule)
    {
        List<String> wrong = rule.problems();
        wrong.forEach(problem -> problems.add(RULES + "." + rule.name() + ": " + problem));
        if(wrong.isEmpty()) {
            rules.add(rule);
        }
    }

    private void addSameServer(String name, List<String> servers, List<List<String>> to)
    {
        if(servers.size() > 1 && servers.stream().noneMatch(String::isBlank)) {
            to.add(servers);
        }
        else {
            problems.add(SAME_SERVER + "." + name + ": it must have two or more names of one server, separated by commas");
        }
    }

    private void addDefaultBroker(String name, DefaultBroker broker, List<DefaultBroker> to)
    {
        if(broker.modules() == null || broker.modules().isBlank() || ServerLocation.ofBroker(broker.broker(), "module", "host") == null) {
            problems.add(DEFAULT_BROKERS + "." + name + ": it needs modules, and a broker with a host and port");
        }
        else {
            to.add(broker);
        }
    }

    private static String reason(Exception e, String setting)
    {
        Throwable cause = e;
        while(cause.getCause() != null && !(cause instanceof UnboundConfigurationPropertiesException)) {
            cause = cause.getCause();
        }
        if(cause instanceof UnboundConfigurationPropertiesException unbound) {
            return unbound.getUnboundProperties().stream()
                .map(property -> "[" + property.getName().toString().substring(setting.length() + 1) + "] is not a setting")
                .collect(Collectors.joining(", "));
        }
        if(cause instanceof ConverterNotFoundException) {
            return "it must have settings under its name, not a value";
        }
        return String.valueOf(cause.getMessage()).lines().findFirst().orElse("");
    }
}
