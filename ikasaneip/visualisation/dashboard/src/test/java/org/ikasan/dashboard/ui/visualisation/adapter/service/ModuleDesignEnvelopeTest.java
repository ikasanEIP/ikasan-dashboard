package org.ikasan.dashboard.ui.visualisation.adapter.service;

import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignFlow;
import org.ikasan.dashboard.ui.visualisation.model.designer.ModuleDesignModel;
import org.junit.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

/** A module design is stored and read back whole: module properties, every flow with its drawing, the current flow. */
public class ModuleDesignEnvelopeTest
{
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static ModuleDesignModel twoFlows()
    {
        ModuleDesignModel model = new ModuleDesignModel();
        model.setModuleName("orders-module");
        model.setDescription("Takes orders in and sends them out");
        model.setVersion("1.0.0");

        ModuleDesignFlow intake = ModuleDesignFlow.create("Order Intake");
        intake.setConfigurationId("orderIntake");
        intake.setFlowStartupType("MANUAL");
        intake.setFlowStartupComment("started by hand after a release");
        intake.setCanvasJson("[{\"type\":\"draw2d.shape.basic.Rectangle\",\"id\":\"r1\",\"x\":10,\"y\":20}]");
        model.addFlow(intake);

        ModuleDesignFlow dispatch = ModuleDesignFlow.create("Order Dispatch");
        model.addFlow(dispatch);

        model.setCurrentFlowId(dispatch.getId());
        return model;
    }

    @Test
    public void a_design_reads_back_as_it_was_stored()
    {
        ModuleDesignModel model = twoFlows();

        assertEquals(model, ModuleDesignEnvelope.fromJson(ModuleDesignEnvelope.toJson(model)));
    }

    @Test
    public void the_stored_form_keeps_each_drawing_as_json_and_has_no_metadata_yet()
    {
        JsonNode stored = JSON.readTree(ModuleDesignEnvelope.toJson(twoFlows()));

        assertEquals(1, stored.get("formatVersion").asInt());
        assertEquals("orders-module", stored.get("module").get("moduleName").asString());
        assertEquals("INTEGRATION_MODULE", stored.get("module").get("moduleType").asString());
        assertEquals(2, stored.get("flows").size());
        JsonNode intake = stored.get("flows").get(0);
        assertEquals("Order Intake", intake.get("flowName").asString());
        assertTrue("the drawing is JSON, not a string", intake.get("canvas").isArray());
        assertEquals("r1", intake.get("canvas").get(0).get("id").asString());
        assertTrue(stored.get("flows").get(1).get("canvas").isEmpty());
        assertEquals(stored.get("flows").get(1).get("id").asString(), stored.get("currentFlowId").asString());
        assertTrue(stored.get("moduleMetaData").isNull());
        assertEquals(0, stored.get("problems").asInt());
    }

    @Test
    public void a_new_design_has_no_flow_and_no_current_flow()
    {
        ModuleDesignModel read = ModuleDesignEnvelope.fromJson(ModuleDesignEnvelope.toJson(new ModuleDesignModel()));

        assertTrue(read.getFlows().isEmpty());
        assertNull(read.currentFlow());
        assertEquals(ModuleDesignModel.DEFAULT_MODULE_TYPE, read.getModuleType());
    }

    @Test
    public void a_current_flow_the_design_does_not_hold_means_none()
    {
        String stored = ModuleDesignEnvelope.toJson(twoFlows()).replaceFirst("\"currentFlowId\":\"[^\"]+\"", "\"currentFlowId\":\"gone\"");

        assertNull(ModuleDesignEnvelope.fromJson(stored).currentFlow());
    }

    @Test
    public void a_payload_of_another_format_is_refused()
    {
        assertThrows(IllegalArgumentException.class, () -> ModuleDesignEnvelope.fromJson("{\"formatVersion\":2}"));
        assertThrows(IllegalArgumentException.class, () -> ModuleDesignEnvelope.fromJson("[]"));
    }

    @Test
    public void flow_names_are_unique_ignoring_case_and_surrounding_spaces()
    {
        ModuleDesignModel model = twoFlows();
        String intakeId = model.getFlows().get(0).getId();

        assertTrue(model.isFlowNameTaken(" order intake ", null));
        assertTrue(model.isFlowNameTaken("Order Dispatch", intakeId));
        assertEquals(false, model.isFlowNameTaken("Order Intake", intakeId));
        assertEquals(false, model.isFlowNameTaken("Order Returns", null));
    }

    @Test
    public void removing_the_current_flow_leaves_none_current()
    {
        ModuleDesignModel model = twoFlows();

        model.removeFlow(model.getCurrentFlowId());

        assertEquals(1, model.getFlows().size());
        assertNull(model.currentFlow());
    }
}
