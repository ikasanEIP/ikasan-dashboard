package org.ikasan.dashboard.ui.visualisation.model.designer;

import java.util.Objects;
import java.util.UUID;

/**
 * One flow of a module design: its properties and its drawing, the draw2d JSON of its canvas. The module designer
 * shows one flow at a time.
 */
public class ModuleDesignFlow
{
    public static final String EMPTY_CANVAS = "[]";
    public static final String DEFAULT_STARTUP_TYPE = "AUTOMATIC";

    private String id;
    private String flowName;
    private String configurationId;
    private String flowStartupType = DEFAULT_STARTUP_TYPE;
    private String flowStartupComment;
    private String canvasJson = EMPTY_CANVAS;

    /** A new flow, with an id of its own and an empty drawing. */
    public static ModuleDesignFlow create(String flowName)
    {
        ModuleDesignFlow flow = new ModuleDesignFlow();
        flow.setId(UUID.randomUUID().toString());
        flow.setFlowName(flowName);
        return flow;
    }

    public String getId()
    {
        return id;
    }

    public void setId(String id)
    {
        this.id = id;
    }

    public String getFlowName()
    {
        return flowName;
    }

    public void setFlowName(String flowName)
    {
        this.flowName = flowName;
    }

    public String getConfigurationId()
    {
        return configurationId;
    }

    public void setConfigurationId(String configurationId)
    {
        this.configurationId = configurationId;
    }

    public String getFlowStartupType()
    {
        return flowStartupType;
    }

    public void setFlowStartupType(String flowStartupType)
    {
        this.flowStartupType = flowStartupType;
    }

    public String getFlowStartupComment()
    {
        return flowStartupComment;
    }

    public void setFlowStartupComment(String flowStartupComment)
    {
        this.flowStartupComment = flowStartupComment;
    }

    /** The flow's drawing, as draw2d JSON (an array); never null. */
    public String getCanvasJson()
    {
        return canvasJson;
    }

    public void setCanvasJson(String canvasJson)
    {
        this.canvasJson = canvasJson == null || canvasJson.isBlank() ? EMPTY_CANVAS : canvasJson;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (!(o instanceof ModuleDesignFlow that))
        {
            return false;
        }
        return Objects.equals(id, that.id) && Objects.equals(flowName, that.flowName)
            && Objects.equals(configurationId, that.configurationId) && Objects.equals(flowStartupType, that.flowStartupType)
            && Objects.equals(flowStartupComment, that.flowStartupComment) && Objects.equals(canvasJson, that.canvasJson);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(id, flowName, configurationId, flowStartupType, flowStartupComment, canvasJson);
    }

    @Override
    public String toString()
    {
        return "ModuleDesignFlow{" + "id='" + id + "', flowName='" + flowName + "'}";
    }
}
