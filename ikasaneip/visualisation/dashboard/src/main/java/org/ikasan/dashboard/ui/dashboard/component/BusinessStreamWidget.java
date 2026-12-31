package org.ikasan.dashboard.ui.dashboard.component;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.Unit;
import com.vaadin.flow.component.dashboard.DashboardWidget;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.provider.DataProvider;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.data.renderer.LitRenderer;
import com.vaadin.flow.router.RouteConfiguration;
import org.ikasan.dashboard.business.stream.link.BusinessStreamSearchService;
import org.ikasan.dashboard.business.stream.link.FoundStreams;
import org.ikasan.dashboard.business.stream.link.FoundStreams.FoundStream;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.ikasan.dashboard.ui.visualisation.adapter.service.FoundInAdapter;
import org.ikasan.dashboard.ui.visualisation.util.BusinessStreamAccess;
import org.ikasan.dashboard.ui.visualisation.util.VisualisationType;
import org.ikasan.dashboard.ui.visualisation.view.GraphVisualisationDeepLinkView;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;

/**
 * The business streams the user may see, which one text field searches by the names of what is in them.
 */
public class BusinessStreamWidget extends DashboardWidget {

    private static final Logger logger = LoggerFactory.getLogger(BusinessStreamWidget.class);

    private final BusinessStreamSearchService searchService;
    private final ModuleMetaDataService moduleMetaDataService;
    private final Grid<FoundStream> grid = new Grid<>();
    private final TextField textField = new TextField();

    public BusinessStreamWidget(BusinessStreamSearchService searchService, ModuleMetaDataService moduleMetaDataService) {
        this.searchService = searchService;
        this.moduleMetaDataService = moduleMetaDataService;
        createGrid();

        Icon icon = VaadinIcon.SEARCH.create();
        icon.setSize("12pt");

        textField.setId("businessStreamSearchField");
        textField.setPrefixComponent(icon);
        textField.setPlaceholder(text("placeholder.search-business-streams"));
        textField.setErrorMessage(text("error.business-stream-search-too-short").formatted(BusinessStreamSearchService.SHORTEST_TEXT));
        textField.setManualValidation(true);
        textField.setWidth("60%");
        textField.getStyle().set("margin-left", "auto");

        HorizontalLayout layout = new HorizontalLayout();
        layout.setMargin(true);
        layout.setWidth("100%");
        layout.add(new H4(text("header.business-streams")), textField);

        super.setHeaderContent(layout);
        super.setContent(grid);
    }

    private void createGrid() {
        grid.setId("businessStreamSearchGrid");
        grid.setWidthFull();
        grid.setHeight(45, Unit.VH);

        grid.addColumn(LitRenderer.<FoundStream>of("<div style='white-space:normal'>${item.name}</div>")
            .withProperty("name", FoundStream::name))
            .setHeader(text("table-header.business-stream-name"))
            .setKey("name")
            .setFlexGrow(16);
        grid.addColumn(LitRenderer.<FoundStream>of("<div style='white-space:normal'>${item.description}</div>")
            .withProperty("description", FoundStream::description))
            .setHeader(text("table-header.business-stream-description"))
            .setKey("description")
            .setFlexGrow(32);

        FoundInAdapter foundInAdapter = new FoundInAdapter(this::text);
        Grid.Column<FoundStream> foundIn = grid.addColumn(LitRenderer.<FoundStream>of(
            "<div style='white-space:pre-line;overflow-wrap:anywhere'>${item.foundIn}</div>")
            .withProperty("foundIn", stream -> foundInAdapter.toText(stream.foundIn())))
            .setHeader(text("table-header.business-stream-found-in"))
            .setKey("foundIn")
            .setFlexGrow(32);
        foundIn.setVisible(false);

        grid.addColumn(new ComponentRenderer<>(stream -> {
            String route = RouteConfiguration.forSessionScope()
                .getUrl(GraphVisualisationDeepLinkView.class, VisualisationType.BUSINESS_STREAM.name() + ":" + stream.name());
            Anchor link = new Anchor(route, text("label.view"));
            link.setTarget("_blank");
            link.getStyle().set("color", "blue");

            return new HorizontalLayout(link);
        })).setWidth("60px");

        grid.setDataProvider(DataProvider.fromCallbacks(
            query -> find(query.getOffset(), query.getLimit()).streams().stream(),
            query -> (int) find(0, 0).total()));

        textField.addValueChangeListener(event -> {
            boolean searched = BusinessStreamSearchService.isSearched(event.getValue());
            textField.setInvalid(!searched && !event.getValue().isBlank());
            foundIn.setVisible(searched);
            grid.getDataProvider().refreshAll();
        });
    }

    private FoundStreams find(int offset, int limit) {
        try {
            IkasanAuthentication authentication = (IkasanAuthentication) SecurityContextHolder.getContext().getAuthentication();
            return searchService.find(textField.getValue(), BusinessStreamAccess.of(authentication, moduleMetaDataService), offset, limit);
        }
        catch (Exception e) {
            logger.error("Error retrieving business streams", e);
            NotificationHelper.showErrorNotification(text("error.solr-unavailable"));
            return new FoundStreams(List.of(), 0);
        }
    }

    private String text(String key) {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
