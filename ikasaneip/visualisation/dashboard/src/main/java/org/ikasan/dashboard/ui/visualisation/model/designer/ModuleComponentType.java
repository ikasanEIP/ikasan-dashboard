package org.ikasan.dashboard.ui.visualisation.model.designer;

import org.ikasan.dashboard.ui.visualisation.model.flow.Broker;
import org.ikasan.dashboard.ui.visualisation.model.flow.EventDrivenConsumer;
import org.ikasan.dashboard.ui.visualisation.model.flow.Filter;
import org.ikasan.dashboard.ui.visualisation.model.flow.MessageConverter;
import org.ikasan.dashboard.ui.visualisation.model.flow.MessageProducer;
import org.ikasan.dashboard.ui.visualisation.model.flow.MessageTranslator;
import org.ikasan.dashboard.ui.visualisation.model.flow.RecipientListRouter;
import org.ikasan.dashboard.ui.visualisation.model.flow.SingleRecipientRouter;
import org.ikasan.dashboard.ui.visualisation.model.flow.Splitter;

import java.util.Arrays;
import java.util.Optional;

/**
 * The generic component types the module designer's palette offers, each with the Ikasan component interface it
 * stands for (a flow element's componentType), its image (the one the module view draws it with) and its ports: a
 * consumer only sends, a producer only receives, every other component does both. Routers name their routes.
 */
public enum ModuleComponentType
{
    CONSUMER("org.ikasan.spec.component.endpoint.Consumer", EventDrivenConsumer.IMAGE, false, true),
    CONVERTER("org.ikasan.spec.component.transformation.Converter", MessageConverter.IMAGE, true, true),
    TRANSLATOR("org.ikasan.spec.component.transformation.Translator", MessageTranslator.IMAGE, true, true),
    BROKER("org.ikasan.spec.component.endpoint.Broker", Broker.IMAGE, true, true),
    FILTER("org.ikasan.spec.component.filter.Filter", Filter.IMAGE, true, true),
    SPLITTER("org.ikasan.spec.component.splitting.Splitter", Splitter.IMAGE, true, true),
    SINGLE_RECIPIENT_ROUTER("org.ikasan.spec.component.routing.SingleRecipientRouter", SingleRecipientRouter.IMAGE, true, true),
    MULTI_RECIPIENT_ROUTER("org.ikasan.spec.component.routing.MultiRecipientRouter", RecipientListRouter.IMAGE, true, true),
    PRODUCER("org.ikasan.spec.component.endpoint.Producer", MessageProducer.IMAGE, true, false);

    /** The start of every component figure's id: MODULE_COMPONENT:&lt;type&gt;:&lt;uuid&gt;. */
    public static final String FIGURE_ID_PREFIX = "MODULE_COMPONENT";

    private final String componentType;
    private final String image;
    private final boolean receives;
    private final boolean sends;

    ModuleComponentType(String componentType, String image, boolean receives, boolean sends)
    {
        this.componentType = componentType;
        this.image = image;
        this.receives = receives;
        this.sends = sends;
    }

    /** The Ikasan component interface's name, as a flow element's componentType. */
    public String getComponentType()
    {
        return componentType;
    }

    public String getImage()
    {
        return image;
    }

    /** Whether it has an input port: everything but a consumer. */
    public boolean receives()
    {
        return receives;
    }

    /** Whether it has an output port: everything but a producer. */
    public boolean sends()
    {
        return sends;
    }

    public boolean isRouter()
    {
        return this == SINGLE_RECIPIENT_ROUTER || this == MULTI_RECIPIENT_ROUTER;
    }

    /** The translation key of its name, e.g. label.module-designer.component.CONSUMER. */
    public String labelKey()
    {
        return "label.module-designer.component." + name();
    }

    /** The type a component figure's id names, if it is one. */
    public static Optional<ModuleComponentType> ofFigureId(String figureId)
    {
        if (figureId == null || !figureId.startsWith(FIGURE_ID_PREFIX + ":"))
        {
            return Optional.empty();
        }
        String[] parts = figureId.split(":");
        return parts.length < 3 ? Optional.empty()
            : Arrays.stream(values()).filter(type -> type.name().equals(parts[1])).findFirst();
    }

    public static Optional<ModuleComponentType> ofComponentType(String componentType)
    {
        return Arrays.stream(values()).filter(type -> type.componentType.equals(componentType)).findFirst();
    }
}
