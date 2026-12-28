package org.ikasan.dashboard.ui.visualisation.component;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.function.ValueProvider;
import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.ui.general.component.AbstractCloseableResizableDialog;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectionDetailsAdapter;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectionDetailsAdapter.Connection;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectionDetailsAdapter.Unrecognised;

import java.util.List;

/**
 * Shows why a flow is connected to others, and the consumers and producers whose queue, topic or file location the
 * dashboard does not recognise.
 */
public class ConnectionDetailsDialog extends AbstractCloseableResizableDialog
{
    private static final int MOST_ROWS_SHOWN_AT_ONCE = 50;

    /**
     * @param connectedFlows the flow and those connected to it.
     * @param ruleProblems how many mistakes the file with the organisation's own rules has.
     */
    public ConnectionDetailsDialog(ConnectedFlows connectedFlows, int ruleProblems)
    {
        this.setId("connectionDetailsDialog");
        this.setWidth("85vw");
        this.setHeight("75vh");
        super.title.setText(String.format(text("dialog-title.connection-details"), connectedFlows.start().qualifiedName()));

        ConnectionDetailsAdapter details = new ConnectionDetailsAdapter(this::text);
        List<Connection> connections = details.connections(connectedFlows);
        List<Unrecognised> unrecognised = details.unrecognised(connectedFlows);

        if(ruleProblems > 0) {
            Paragraph problems = new Paragraph(String.format(text("text.endpoint-rule-problems"), ruleProblems));
            problems.setId("endpointRuleProblems");
            super.content.add(problems);
        }
        if(!connections.isEmpty()) {
            super.content.add(new H4(text("label.connections")), this.connectionsGrid(connections));
        }
        if(!unrecognised.isEmpty()) {
            super.content.add(new H4(text("label.unrecognised-components")), new Paragraph(text("text.unrecognised-components")),
                this.unrecognisedGrid(unrecognised));
        }
    }

    private Component connectionsGrid(List<Connection> connections)
    {
        Grid<Connection> grid = this.grid("connectionsGrid", connections);
        this.addColumn(grid, "from", "label.link-from", Connection::from, 3);
        this.addColumn(grid, "through", "label.link-through", Connection::through, 4);
        this.addColumn(grid, "to", "label.link-to", Connection::to, 3);
        this.addColumn(grid, "certainty", "label.link-certainty", Connection::certainty, 1);
        this.addColumn(grid, "reason", "label.link-reason", Connection::reason, 6);
        return grid;
    }

    private Component unrecognisedGrid(List<Unrecognised> unrecognised)
    {
        Grid<Unrecognised> grid = this.grid("unrecognisedComponentsGrid", unrecognised);
        this.addColumn(grid, "flow", "label.flow", Unrecognised::flow, 3);
        this.addColumn(grid, "component", "label.component", Unrecognised::component, 2);
        this.addColumn(grid, "componentClass", "label.component-class", Unrecognised::componentClass, 4);
        this.addColumn(grid, "configurationClass", "label.configuration-class", Unrecognised::configurationClass, 4);
        this.addColumn(grid, "properties", "label.configuration-properties", Unrecognised::properties, 5);
        this.addColumn(grid, "reason", "label.link-reason", Unrecognised::reason, 3);
        return grid;
    }

    private <T> Grid<T> grid(String id, List<T> items)
    {
        Grid<T> grid = new Grid<>();
        grid.setId(id);
        grid.setItems(items);
        grid.setWidthFull();
        if(items.size() > MOST_ROWS_SHOWN_AT_ONCE) {
            grid.setHeight("60vh");
        }
        else {
            grid.setAllRowsVisible(true);
        }
        grid.addThemeVariants(GridVariant.LUMO_WRAP_CELL_CONTENT);
        return grid;
    }

    private <T> void addColumn(Grid<T> grid, String key, String header, ValueProvider<T, String> value, int width)
    {
        grid.addColumn(value).setKey(key).setHeader(text(header)).setFlexGrow(width).setWidth("80px").setResizable(true);
    }

    private String text(String key)
    {
        return getTranslation(key, UI.getCurrent().getLocale());
    }
}
