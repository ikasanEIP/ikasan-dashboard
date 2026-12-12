package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.adapter.service.FlowMetaDataToFlowCanvasAdapter.FlowImport;
import org.ikasan.dashboard.ui.visualisation.adapter.service.FlowMetaDataToFlowCanvasAdapter.LeftOut;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import org.ikasan.spec.metadata.model.FlowMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;

import java.util.ArrayList;
import java.util.List;

/**
 * A deployed integration module to a new module design, as a starting point: its properties, and each flow drawn by
 * FlowMetaDataToFlowCanvasAdapter. The first flow is the current one. Nothing of the module is changed.
 */
public class ModuleMetaDataToModuleDesignAdapter
{
    /** The design made from a module, and what of the module it does not hold. */
    public record ModuleDesignImport(ModuleDesignModel design, List<LeftOut> leftOut)
    {
        public ModuleDesignImport
        {
            leftOut = List.copyOf(leftOut);
        }
    }

    private final FlowMetaDataToFlowCanvasAdapter flowAdapter = new FlowMetaDataToFlowCanvasAdapter();

    public ModuleDesignImport convert(ModuleMetaData module)
    {
        ModuleDesignModel design = new ModuleDesignModel();
        design.setModuleName(module.getName());
        design.setDescription(module.getDescription());
        design.setVersion(module.getVersion());

        List<LeftOut> leftOut = new ArrayList<>();
        for (FlowMetaData flowMetaData : module.getFlows() == null ? List.<FlowMetaData>of() : module.getFlows())
        {
            FlowImport flow = flowAdapter.convert(flowMetaData);
            design.addFlow(flow.flow());
            leftOut.addAll(flow.leftOut());
        }
        design.setCurrentFlowId(design.getFlows().isEmpty() ? null : design.getFlows().get(0).getId());
        return new ModuleDesignImport(design, leftOut);
    }
}
