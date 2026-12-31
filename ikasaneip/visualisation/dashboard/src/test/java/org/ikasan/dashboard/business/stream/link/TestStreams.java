package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.json.JSONObject;

import java.util.UUID;

/**
 * Business streams as the designer stores them, for the tests of this package.
 */
final class TestStreams
{
    private TestStreams()
    {
    }

    /** A stream with the class that a datastore reads it into. Its id is its name, as the designer saves it. */
    static BusinessStreamMetaData<?> stream(Store store, String name, String... figures)
    {
        return withJson(store, name, "[" + String.join(",", figures) + "]");
    }

    static BusinessStreamMetaData<?> withJson(Store store, String name, String json)
    {
        BusinessStreamMetaData<?> stream = switch(store) {
            case MONGO -> new org.ikasan.mongo.persistence.business.stream.metadata.model.BusinessStreamMetaDataImpl();
            case SOLR -> new org.ikasan.business.stream.metadata.model.BusinessStreamMetaDataImpl();
        };
        stream.setId(name);
        stream.setName(name);
        stream.setDescription("About " + name);
        stream.setJson(json);
        return stream;
    }

    /** A flow with its caption, which the designer groups. */
    static String flowIcon(String name)
    {
        return captioned("FLOW", name, name, "frontend/images/flow.png");
    }

    static String channel(String name)
    {
        return captioned("MESSAGE_CHANNEL", name, name, "frontend/images/message-channel.png");
    }

    static String captioned(String type, String name, String caption, String image)
    {
        String group = UUID.randomUUID().toString();
        return new JSONObject().put("type", "draw2d.shape.composite.Group").put("id", group).put("bgColor", "rgba(0,0,0,0)")
            + "," + label(caption).put("composite", group)
            + "," + image(type + ":" + name + ":" + UUID.randomUUID(), image).put("composite", group);
    }

    /** The icon of an external system has no name. */
    static String system(String image)
    {
        return image("INTEGRATED_SYSTEM:NOT_APPLICABLE:" + UUID.randomUUID(), image).toString();
    }

    static String text(String text)
    {
        return label(text).toString();
    }

    private static JSONObject image(String id, String path)
    {
        return new JSONObject().put("type", "draw2d.shape.basic.Image").put("id", id).put("path", path).put("width", 95);
    }

    private static JSONObject label(String text)
    {
        return new JSONObject().put("type", "draw2d.shape.basic.Label").put("id", UUID.randomUUID().toString()).put("text", text);
    }
}
