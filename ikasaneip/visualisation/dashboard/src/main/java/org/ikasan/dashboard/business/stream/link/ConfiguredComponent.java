package org.ikasan.dashboard.business.stream.link;

import org.ikasan.spec.metadata.model.ConfigurationMetaData;
import org.ikasan.spec.metadata.model.ConfigurationParameterMetaData;
import org.ikasan.spec.metadata.model.FlowElementMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * A consumer or producer as its module described it to the dashboard, with the properties of its configuration.
 * <p>
 * A property is named as in the configuration class, and an entry of a map as {@code property[key]}. A value the module
 * marks as masked, such as a password, is treated as if it was not there.
 *
 * @param module the module.
 * @param element the component.
 * @param configuration its configuration, or null when the dashboard has none.
 */
record ConfiguredComponent(ModuleMetaData module, FlowElementMetaData element, ConfigurationMetaData<?> configuration)
{
    private static final String MASKED = "MaskedStringImpl";

    /**
     * @return the component's class, without what Spring adds to the name of a proxy, or null.
     */
    String componentClass()
    {
        return withoutProxy(element.getImplementingClass());
    }

    /**
     * @return the class of its configuration, or null.
     */
    String configurationClass()
    {
        return configuration == null ? null : withoutProxy(configuration.getImplementingClass());
    }

    /**
     * @return the names of the properties of its configuration.
     */
    List<String> properties()
    {
        return parameters().stream().map(ConfigurationParameterMetaData::getName).filter(Objects::nonNull).sorted().toList();
    }

    /**
     * @return true when the configuration has the property, with a value or without.
     */
    boolean has(String property)
    {
        return parameters().stream().anyMatch(parameter -> property.equals(parameter.getName()));
    }

    /**
     * @return the property's value as text, or empty when it has none. Of a list, its values separated by commas.
     */
    Optional<String> text(String property)
    {
        List<String> values = texts(property);
        return values.isEmpty() ? Optional.empty() : Optional.of(String.join(",", values));
    }

    /**
     * @return the property's values: those of a list, or the one there is.
     */
    List<String> texts(String property)
    {
        Object value = value(property);
        Collection<?> values = value instanceof Collection<?> collection ? collection : value == null ? List.of() : List.of(value);

        return values.stream().filter(Objects::nonNull).map(item -> item.toString().trim()).filter(text -> !text.isEmpty()).toList();
    }

    private Object value(String property)
    {
        int bracket = property.endsWith("]") ? property.indexOf('[') : -1;
        String name = bracket < 0 ? property : property.substring(0, bracket);
        Object value = parameters().stream()
            .filter(parameter -> name.equals(parameter.getName()))
            .filter(parameter -> parameter.getImplementingClass() == null || !parameter.getImplementingClass().endsWith(MASKED))
            .map(ConfigurationParameterMetaData::getValue)
            .filter(Objects::nonNull)
            .findFirst().orElse(null);

        if(bracket < 0) {
            return value;
        }
        return value instanceof Map<?, ?> map ? map.get(property.substring(bracket + 1, property.length() - 1)) : null;
    }

    @SuppressWarnings("rawtypes")
    private List<ConfigurationParameterMetaData> parameters()
    {
        return configuration != null && configuration.getParameters() instanceof Collection<?> parameters
            ? parameters.stream().filter(ConfigurationParameterMetaData.class::isInstance).map(ConfigurationParameterMetaData.class::cast).toList()
            : List.of();
    }

    private static String withoutProxy(String className)
    {
        return className == null ? null : className.split("\\$\\$", 2)[0];
    }
}
