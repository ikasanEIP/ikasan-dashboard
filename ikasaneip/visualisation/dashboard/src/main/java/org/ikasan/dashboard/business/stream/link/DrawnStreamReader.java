package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.ui.visualisation.util.BusinessStreamItemTypes;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Reduces a stored business stream to a {@link DrawnStream}: the names on its drawing, without the rest of its JSON.
 */
final class DrawnStreamReader
{
    private static final Logger logger = LoggerFactory.getLogger(DrawnStreamReader.class);

    private static final String IMAGES_OF_THE_DASHBOARD = "frontend/images/";

    private final Set<String> flows = new LinkedHashSet<>();
    private final Set<String> channels = new LinkedHashSet<>();
    private final Set<String> systems = new LinkedHashSet<>();
    private final Set<String> texts = new LinkedHashSet<>();

    private DrawnStreamReader() {}

    /**
     * A stream whose JSON cannot be read has only its name.
     */
    static DrawnStream read(BusinessStreamMetaData<?> stream)
    {
        DrawnStreamReader reader = new DrawnStreamReader();
        try {
            reader.read(Objects.requireNonNullElse(stream.getJson(), "").strip());
        }
        catch(JSONException e) {
            logger.warn("The drawing of the business stream [{}] cannot be read, so the stream is found by its name only: {}",
                stream.getName(), e.getMessage());
        }

        return new DrawnStream(stream.getId(), Objects.requireNonNullElse(stream.getName(), ""),
            Objects.requireNonNullElse(stream.getDescription(), ""), Set.copyOf(reader.flows), Set.copyOf(reader.channels),
            Set.copyOf(reader.systems), Set.copyOf(reader.texts));
    }

    /** The designer stores a list of figures. Streams that were not made with it are an object that lists its parts. */
    private void read(String json)
    {
        if(json.startsWith("[")) {
            readFigures(new JSONArray(json));
        }
        else if(!json.isEmpty()) {
            readParts(new JSONObject(json));
        }
    }

    private void readFigures(JSONArray figures)
    {
        Map<String, String> captioned = new HashMap<>();
        Map<JSONObject, String> labels = new LinkedHashMap<>();

        for(int i = 0; i < figures.length(); i++) {
            JSONObject figure = figures.optJSONObject(i);
            if(figure == null) {
                continue;
            }
            String text = oneLine(figure.optString("text"));
            if(!text.isEmpty()) {
                labels.put(figure, text);
            }

            // an identifier is <type>:<name>:<uuid>, and the name of a flow can have colons in it
            String identifier = figure.optString("id");
            int first = identifier.indexOf(':');
            int last = identifier.lastIndexOf(':');
            if(first == last) {
                continue;
            }
            String type = identifier.substring(0, first);
            String name = identifier.substring(first + 1, last);
            if(type.equals(BusinessStreamItemTypes.INTEGRATED_SYSTEM.name())) {
                addSystem(figure.optString("path"));
            }
            else if(type.equals(BusinessStreamItemTypes.FLOW.name()) || type.equals(BusinessStreamItemTypes.MESSAGE_CHANNEL.name())) {
                (type.equals(BusinessStreamItemTypes.FLOW.name()) ? flows : channels).add(name);
                captioned.put(figure.optString("composite"), name);
            }
        }

        labels.forEach((figure, text) -> {
            if(!isCaption(text, captioned.get(figure.optString("composite")))) {
                texts.add(text);
            }
        });
    }

    /** The designer groups an icon with its caption: its name, followed by its kind when two have the same name. */
    private static boolean isCaption(String text, String name)
    {
        if(name == null || name.isEmpty()) {
            return false;
        }
        String plainText = plainName(text);
        String plainName = plainName(oneLine(name));
        return plainText.equals(plainName) || plainText.startsWith(plainName + " (");
    }

    private void readParts(JSONObject stream)
    {
        parts(stream, "flows").forEach(flow -> {
            if(!flow.optString("moduleName").isEmpty()) {
                flows.add(flow.optString("moduleName") + "." + flow.optString("flowName"));
            }
        });
        parts(stream, "destinations").forEach(destination -> addNamed(channels, destination));
        parts(stream, "integratedSystems").forEach(system -> addNamed(systems, system));
    }

    private static void addNamed(Set<String> names, JSONObject part)
    {
        String name = oneLine(part.optString("name"));
        if(!name.isEmpty()) {
            names.add(name);
        }
    }

    private static List<JSONObject> parts(JSONObject stream, String key)
    {
        JSONArray parts = stream.optJSONArray(key);
        return parts == null ? List.of() : parts.toList().stream()
            .filter(Map.class::isInstance)
            .map(part -> new JSONObject((Map<?, ?>) part))
            .toList();
    }

    /** The images that come with the dashboard say nothing about the system. */
    private void addSystem(String path)
    {
        if(path.contains(IMAGES_OF_THE_DASHBOARD)) {
            return;
        }
        String file = path.substring(path.lastIndexOf('/') + 1);
        try {
            // a plus is a plus in a path
            file = URLDecoder.decode(file.replace("+", "%2B"), StandardCharsets.UTF_8);
        }
        catch(IllegalArgumentException e) {
            // it has a percent sign of its own
        }
        String name = oneLine(file.contains(".") ? file.substring(0, file.lastIndexOf('.')) : file);
        if(!name.isEmpty()) {
            systems.add(name);
        }
    }

    /**
     * A name without colons, for comparing: the designer writes the name of a place without them in the identifier of its
     * icon, which has its parts between colons.
     */
    static String plainName(String name)
    {
        return name.replace(':', '_');
    }

    /**
     * Text without line breaks, and with one space where there are several.
     */
    static String oneLine(String text)
    {
        return text.strip().replaceAll("\\s+", " ");
    }
}
