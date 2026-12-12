package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.adapter.service.ModuleDesignProblem.Code;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.module.ModuleType;
import org.ikasan.topology.metadata.model.ModuleMetaDataImpl;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A module design to the module's metadata: the module's properties and each flow, converted by
 * FlowCanvasToFlowMetaDataAdapter. The module needs a name and at least one flow, and no two flows may share a name.
 * Problems come in the order the design shows them: the module's, then each flow's in the flows' order. Nothing here
 * throws for a design that breaks a rule; the metadata is given only when there is no problem.
 */
public class ModuleDesignToModuleMetaDataAdapter
{
    private final FlowCanvasToFlowMetaDataAdapter flowAdapter = new FlowCanvasToFlowMetaDataAdapter();

    public ModuleDesignConversion convert(ModuleDesignModel design)
    {
        List<ModuleDesignProblem> problems = new ArrayList<>();
        if (design.getModuleName() == null || design.getModuleName().isBlank())
        {
            problems.add(ModuleDesignProblem.module(Code.MODULE_NAME_EMPTY));
        }
        if (design.getFlows().isEmpty())
        {
            problems.add(ModuleDesignProblem.module(Code.NO_FLOWS));
        }

        List<FlowMetaData> flows = new ArrayList<>();
        Set<String> flowNames = new HashSet<>();
        for (ModuleDesignFlow flow : design.getFlows())
        {
            if (flow.getFlowName() != null && !flow.getFlowName().isBlank()
                && !flowNames.add(flow.getFlowName().trim().toLowerCase(Locale.ROOT)))
            {
                problems.add(ModuleDesignProblem.flow(flow.getId(), flow.getFlowName(), Code.FLOW_NAME_TAKEN));
            }
            FlowCanvasToFlowMetaDataAdapter.FlowConversion conversion = flowAdapter.convert(flow);
            problems.addAll(conversion.problems());
            if (conversion.flowMetaData() != null)
            {
                flows.add(conversion.flowMetaData());
            }
        }

        if (!problems.isEmpty())
        {
            return new ModuleDesignConversion(null, problems);
        }
        ModuleMetaDataImpl module = new ModuleMetaDataImpl();
        module.setName(design.getModuleName().trim());
        module.setDescription(design.getDescription());
        module.setVersion(design.getVersion());
        module.setType(ModuleType.valueOf(design.getModuleType()));
        module.setFlows(flows);
        return new ModuleDesignConversion(module, problems);
    }
}
