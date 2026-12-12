package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.spec.metadata.model.ModuleMetaData;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Module metadata as JSON, in the shape a running module describes itself (JsonModuleMetaDataProvider) and
 * PUT /rest/module/metadata reads. JsonModuleMetaDataProvider.describeModule needs a running module, so the designer
 * writes the metadata itself.
 */
public final class ModuleMetaDataJson
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private ModuleMetaDataJson()
    {
    }

    public static String toJson(ModuleMetaData moduleMetaData)
    {
        return JSON.writeValueAsString(moduleMetaData);
    }

    /** The JSON laid out for reading, as the export shows and downloads it. */
    public static String toPrettyJson(ModuleMetaData moduleMetaData)
    {
        return JSON.writerWithDefaultPrettyPrinter().writeValueAsString(moduleMetaData);
    }

    public static JsonNode toNode(ModuleMetaData moduleMetaData)
    {
        return JSON.valueToTree(moduleMetaData);
    }
}
