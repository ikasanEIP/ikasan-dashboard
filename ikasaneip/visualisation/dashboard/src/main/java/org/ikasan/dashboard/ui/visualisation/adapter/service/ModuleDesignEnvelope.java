package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

/**
 * A module design as it is stored (the payload of a moduleDesign record): the module's properties, each flow with
 * its drawing kept as JSON (not as a string inside JSON), the current flow, and, from Phase 6, the module metadata
 * generated from it and how many problems it has.
 * <pre>
 * { "formatVersion": 1,
 *   "module": { "moduleName", "description", "version", "moduleType" },
 *   "flows": [ { "id", "flowName", "configurationId", "flowStartupType", "flowStartupComment", "canvas": [] } ],
 *   "currentFlowId", "moduleMetaData": null, "problems": 0 }
 * </pre>
 */
public final class ModuleDesignEnvelope
{
    public static final int FORMAT_VERSION = 1;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private ModuleDesignEnvelope()
    {
    }

    /** The design, without its module metadata (as if not yet converted). */
    public static String toJson(ModuleDesignModel model)
    {
        return toJson(model, null);
    }

    /**
     * The design, with what it converts to: the module metadata when it has no problem, and how many problems it has.
     */
    public static String toJson(ModuleDesignModel model, ModuleDesignConversion conversion)
    {
        ObjectNode envelope = NODES.objectNode();
        envelope.put("formatVersion", FORMAT_VERSION);

        ObjectNode module = envelope.putObject("module");
        module.put("moduleName", model.getModuleName());
        module.put("description", model.getDescription());
        module.put("version", model.getVersion());
        module.put("moduleType", model.getModuleType());

        ArrayNode flows = envelope.putArray("flows");
        for (ModuleDesignFlow flow : model.getFlows())
        {
            ObjectNode node = flows.addObject();
            node.put("id", flow.getId());
            node.put("flowName", flow.getFlowName());
            node.put("configurationId", flow.getConfigurationId());
            node.put("flowStartupType", flow.getFlowStartupType());
            node.put("flowStartupComment", flow.getFlowStartupComment());
            node.set("canvas", JSON.readTree(flow.getCanvasJson()));
        }

        envelope.put("currentFlowId", model.getCurrentFlowId());
        if (conversion != null && conversion.moduleMetaData() != null)
        {
            envelope.set("moduleMetaData", ModuleMetaDataJson.toNode(conversion.moduleMetaData()));
        }
        else
        {
            envelope.putNull("moduleMetaData");
        }
        envelope.put("problems", conversion == null ? 0 : conversion.problems().size());
        return JSON.writeValueAsString(envelope);
    }

    /**
     * The design a stored payload holds.
     *
     * @throws IllegalArgumentException if the payload is not a design this version can read
     */
    public static ModuleDesignModel fromJson(String json)
    {
        JsonNode envelope = JSON.readTree(json);
        int formatVersion = envelope.path("formatVersion").asInt(0);
        if (formatVersion != FORMAT_VERSION)
        {
            throw new IllegalArgumentException("not a module design of format version " + FORMAT_VERSION + ": " + formatVersion);
        }

        ModuleDesignModel model = new ModuleDesignModel();
        JsonNode module = envelope.path("module");
        model.setModuleName(text(module, "moduleName"));
        model.setDescription(text(module, "description"));
        model.setVersion(text(module, "version"));
        String moduleType = text(module, "moduleType");
        model.setModuleType(moduleType == null ? ModuleDesignModel.DEFAULT_MODULE_TYPE : moduleType);

        for (JsonNode node : envelope.path("flows"))
        {
            ModuleDesignFlow flow = new ModuleDesignFlow();
            flow.setId(text(node, "id"));
            flow.setFlowName(text(node, "flowName"));
            flow.setConfigurationId(text(node, "configurationId"));
            String startupType = text(node, "flowStartupType");
            flow.setFlowStartupType(startupType == null ? ModuleDesignFlow.DEFAULT_STARTUP_TYPE : startupType);
            flow.setFlowStartupComment(text(node, "flowStartupComment"));
            JsonNode canvas = node.get("canvas");
            flow.setCanvasJson(canvas == null || canvas.isNull() ? null : JSON.writeValueAsString(canvas));
            model.addFlow(flow);
        }

        model.setCurrentFlowId(text(envelope, "currentFlowId"));
        return model;
    }

    private static String text(JsonNode node, String field)
    {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? null : value.asString();
    }
}
