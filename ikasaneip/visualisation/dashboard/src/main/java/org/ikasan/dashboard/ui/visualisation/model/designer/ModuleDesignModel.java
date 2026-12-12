package org.ikasan.dashboard.ui.visualisation.model.designer;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The module design open in the module designer: the module's properties, its flows in order, each with its own
 * drawing, and which flow is on the canvas. Nothing here is drawn except the current flow's components.
 */
public class ModuleDesignModel
{
    public static final String DEFAULT_MODULE_TYPE = "INTEGRATION_MODULE";

    private String moduleName;
    private String description;
    private String version;
    private String moduleType = DEFAULT_MODULE_TYPE;
    private final List<ModuleDesignFlow> flows = new ArrayList<>();
    private String currentFlowId;

    public String getModuleName()
    {
        return moduleName;
    }

    public void setModuleName(String moduleName)
    {
        this.moduleName = moduleName;
    }

    public String getDescription()
    {
        return description;
    }

    public void setDescription(String description)
    {
        this.description = description;
    }

    public String getVersion()
    {
        return version;
    }

    public void setVersion(String version)
    {
        this.version = version;
    }

    public String getModuleType()
    {
        return moduleType;
    }

    public void setModuleType(String moduleType)
    {
        this.moduleType = moduleType;
    }

    /** The flows, in the order they were added; a copy. */
    public List<ModuleDesignFlow> getFlows()
    {
        return List.copyOf(flows);
    }

    /** Add a flow at the end. It does not become the current flow. */
    public void addFlow(ModuleDesignFlow flow)
    {
        flows.add(flow);
    }

    /** Remove the flow with this id; if it was the current flow, there is none until another is chosen. */
    public void removeFlow(String id)
    {
        flows.removeIf(flow -> flow.getId().equals(id));
        if (Objects.equals(currentFlowId, id))
        {
            currentFlowId = null;
        }
    }

    public ModuleDesignFlow flow(String id)
    {
        return flows.stream().filter(flow -> flow.getId().equals(id)).findFirst().orElse(null);
    }

    public String getCurrentFlowId()
    {
        return currentFlowId;
    }

    /** Make the flow with this id the current one (null for none); an id the design does not hold means none. */
    public void setCurrentFlowId(String currentFlowId)
    {
        this.currentFlowId = currentFlowId != null && flow(currentFlowId) != null ? currentFlowId : null;
    }

    /** The flow on the canvas, or null when there is none. */
    public ModuleDesignFlow currentFlow()
    {
        return currentFlowId == null ? null : flow(currentFlowId);
    }

    /** Whether another flow than the one with {@code exceptId} (null: any flow) already has this name, ignoring case and spaces around it. */
    public boolean isFlowNameTaken(String flowName, String exceptId)
    {
        String wanted = flowName == null ? "" : flowName.trim();
        return flows.stream().anyMatch(flow -> !flow.getId().equals(exceptId) && flow.getFlowName() != null
            && flow.getFlowName().trim().equalsIgnoreCase(wanted));
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;
        }
        if (!(o instanceof ModuleDesignModel that))
        {
            return false;
        }
        return Objects.equals(moduleName, that.moduleName) && Objects.equals(description, that.description)
            && Objects.equals(version, that.version) && Objects.equals(moduleType, that.moduleType)
            && Objects.equals(flows, that.flows) && Objects.equals(currentFlowId, that.currentFlowId);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(moduleName, description, version, moduleType, flows, currentFlowId);
    }
}
