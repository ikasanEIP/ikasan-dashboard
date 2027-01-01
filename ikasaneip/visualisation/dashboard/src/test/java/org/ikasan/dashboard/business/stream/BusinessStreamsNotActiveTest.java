package org.ikasan.dashboard.business.stream;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.dashboard.DashboardWidget;
import com.vaadin.flow.component.sidenav.SideNavItem;
import org.apache.commons.io.IOUtils;
import org.ikasan.business.stream.metadata.model.BusinessStreamMetaDataImpl;
import org.ikasan.dashboard.business.stream.link.BusinessStreamSearchService;
import org.ikasan.dashboard.business.stream.link.EndpointRules;
import org.ikasan.dashboard.business.stream.link.FlowLinkRefreshConfiguration;
import org.ikasan.dashboard.business.stream.link.FlowLinkRefreshSchedulerService;
import org.ikasan.dashboard.business.stream.link.FlowLinkService;
import org.ikasan.dashboard.business.stream.link.SearchedBusinessStreamMetaDataService;
import org.ikasan.dashboard.notification.business.stream.BusinessStreamNotificationJob;
import org.ikasan.dashboard.notification.business.stream.model.BusinessStreamNotification;
import org.ikasan.dashboard.notification.business.stream.service.BusinessStreamNotificationSchedulerService;
import org.ikasan.dashboard.notification.business.stream.service.BusinessStreamNotificationService;
import org.ikasan.dashboard.notification.scheduler.service.SchedulerNotificationSchedulerService;
import org.ikasan.dashboard.ui.UITest;
import org.ikasan.dashboard.ui.dashboard.component.BusinessStreamWidget;
import org.ikasan.dashboard.ui.dashboard.component.ModuleWidget;
import org.ikasan.dashboard.ui.dashboard.component.StatusWidget;
import org.ikasan.dashboard.ui.dashboard.view.DashboardView;
import org.ikasan.dashboard.ui.visualisation.component.BusinessStreamFilteringGrid;
import org.ikasan.dashboard.ui.visualisation.component.ModuleFilteringGrid;
import org.ikasan.dashboard.ui.visualisation.component.ModuleVisualisation;
import org.ikasan.dashboard.ui.visualisation.view.BusinessStreamDesignerView;
import org.ikasan.dashboard.ui.visualisation.view.GraphVisualisation;
import org.ikasan.dashboard.ui.visualisation.view.ModuleVisualisationViewTest;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.ikasan.topology.metadata.JsonFlowMetaDataProvider;
import org.ikasan.topology.metadata.JsonModuleMetaDataProvider;
import org.junit.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static com.github.mvysny.kaributesting.v10.LocatorJ._find;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * A dashboard in which business streams are not active, as it is when it runs the scheduler and nothing else is said: it
 * does nothing for them and shows none. {@code BusinessStreamViewTest} looks for the same when they are active.
 */
@TestPropertySource(properties = "business.stream.enabled=")
public class BusinessStreamsNotActiveTest extends UITest
{
    @Autowired
    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;

    @Autowired
    private List<BusinessStreamNotification> notifications;

    @Override
    public void setup_expectations()
    {
    }

    /** No job, no model in memory and no search, and so nothing that reads the configuration of the modules. */
    @Test
    public void nothingIsThereThatReadsOrKeepsThem()
    {
        for(Class<?> bean : List.of(FlowLinkRefreshConfiguration.class, FlowLinkRefreshSchedulerService.class, FlowLinkService.class,
            BusinessStreamSearchService.class, SearchedBusinessStreamMetaDataService.class, EndpointRules.class)) {
            assertEquals(List.of(), List.of(this.ctx.getBeanNamesForType(bean)), bean.getName());
        }
    }

    /** The emails of the scheduler are. */
    @Test
    public void noEmailsAboutThemAreScheduledThoughTheyAreConfigured()
    {
        assertEquals(3, this.notifications.size());
        for(Class<?> bean : List.of(BusinessStreamNotificationSchedulerService.class, BusinessStreamNotificationService.class,
            BusinessStreamNotificationJob.class)) {
            assertEquals(List.of(), List.of(this.ctx.getBeanNamesForType(bean)), bean.getName());
        }
        assertEquals(1, this.ctx.getBeanNamesForType(SchedulerNotificationSchedulerService.class).length);
    }

    /** They are there again when business streams are switched on. */
    @Test
    public void theStoreCanStillBeUsed()
    {
        BusinessStreamMetaDataImpl stream = new BusinessStreamMetaDataImpl();
        stream.setId("Not active");
        stream.setName("Not active");
        stream.setDescription("description");
        stream.setJson("[]");

        this.businessStreamMetaDataService.save(stream);
        assertEquals("description", this.businessStreamMetaDataService.findById("Not active").getDescription());

        this.businessStreamMetaDataService.delete("Not active");
        assertNull(this.businessStreamMetaDataService.findById("Not active"));
    }

    @Test
    public void theLandingPageHasNoListOfThemAndTheOthersShareTheWidth()
    {
        UI.getCurrent().navigate("");

        assertEquals(List.of(), _find(BusinessStreamWidget.class));
        assertEquals(6, _get(ModuleWidget.class).getColspan());
        assertEquals(6, _get(StatusWidget.class).getColspan());
        assertEquals(4, _find(DashboardWidget.class).size());
    }

    @Test
    public void theMenuDoesNotOfferTheDesigner()
    {
        UI.getCurrent().navigate("");

        assertEquals(List.of(), _find(SideNavItem.class, spec -> spec.withId("businessStreamDesignerMenuItem")));
    }

    @Test
    public void theAddressOfTheDesignerLeadsToTheLandingPage()
    {
        UI.getCurrent().navigate("designer");

        assertNotNull(_get(DashboardView.class));
        assertEquals(List.of(), _find(BusinessStreamDesignerView.class));
    }

    @Test
    public void aLinkToAStreamLeadsToTheLandingPage()
    {
        UI.getCurrent().navigate("visualisationTab/BUSINESS_STREAM:orders");

        assertNotNull(_get(DashboardView.class));
        assertEquals(List.of(), _find(GraphVisualisation.class));
    }

    /** The scheduler has links to the flows of its agents. */
    @Test
    public void linksToModulesAndFlowsDrawThem() throws IOException
    {
        ModuleMetaData module = new JsonModuleMetaDataProvider(new JsonFlowMetaDataProvider())
            .deserialiseModule(IOUtils.resourceToString(ModuleVisualisationViewTest.MODULE_JSON, StandardCharsets.UTF_8));
        when(super.moduleMetadataService.findById("module name")).thenReturn(module);

        for(String link : List.of("MODULE:module name", "FLOW:module name.Simple Flow 1")) {
            UI.getCurrent().navigate("");
            assertEquals(List.of(), _find(ModuleVisualisation.class), link);

            UI.getCurrent().navigate("visualisationTab/" + link);

            assertEquals("module name", _get(ModuleVisualisation.class).getModule().getName(), link);
            assertEquals("Simple Flow 1", _get(ModuleVisualisation.class).getCurrentFlow().getName(), link);
            this.theToolsListTheModulesOnly();
        }
    }

    @Test
    public void theVisualisationListsTheModulesOnly()
    {
        UI.getCurrent().navigate("visualisation");

        this.theToolsListTheModulesOnly();
    }

    private void theToolsListTheModulesOnly()
    {
        assertTrue(_get(ModuleFilteringGrid.class).isVisible());
        assertEquals(List.of(), _find(BusinessStreamFilteringGrid.class));
    }
}
