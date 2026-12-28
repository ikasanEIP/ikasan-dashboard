package org.ikasan.dashboard.business.stream.link;

import java.util.List;

/**
 * A consumer or producer whose endpoint the dashboard cannot tell, with what is needed to write a rule for it. The values
 * of its configuration are not here.
 *
 * @param name the component.
 * @param componentClass its class, or null when the module does not say.
 * @param configurationClass the class of its configuration, or null when the dashboard has no configuration for it.
 * @param properties the names of the properties of its configuration.
 * @param rule the rule that applies to it but found no endpoint, or null when none applies.
 * @param missing the property in which that rule found no value.
 */
public record UnrecognisedComponent(String name, String componentClass, String configurationClass, List<String> properties,
                                    String rule, String missing)
{
}
