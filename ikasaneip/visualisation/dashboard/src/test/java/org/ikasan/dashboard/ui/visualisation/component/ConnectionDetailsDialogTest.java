package org.ikasan.dashboard.ui.visualisation.component;

import com.github.mvysny.kaributesting.v10.GridKt;
import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Paragraph;
import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.Endpoint;
import org.ikasan.dashboard.business.stream.link.EndpointType;
import org.ikasan.dashboard.business.stream.link.EndpointUse;
import org.ikasan.dashboard.business.stream.link.SimplifiedFlow;
import org.ikasan.dashboard.business.stream.link.UnrecognisedComponent;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.github.mvysny.kaributesting.v10.LocatorJ._assertNone;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.junit.Assert.assertEquals;

/**
 * The connection details show a grid only when there is something for it, and say when the file with an organisation's own
 * rules has mistakes. The texts in the grids are tested with ConnectionDetailsAdapter.
 */
public class ConnectionDetailsDialogTest
{
    private static final EndpointUse ORDERS = EndpointUse.of(new Endpoint(EndpointType.QUEUE, "broker1:61616", "orders"));
    private static final UnrecognisedComponent FEED =
        new UnrecognisedComponent("Feed", "com.acme.FeedConsumer", "com.acme.FeedConfiguration", List.of("feed"), null, null);

    @Before
    public void setUp()
    {
        MockVaadin.setup();
    }

    @After
    public void tearDown()
    {
        MockVaadin.tearDown();
    }

    @Test
    public void bothGridsAreShown()
    {
        ConnectionDetailsDialog dialog = open(List.of(FEED), List.of(ORDERS), 0);

        assertEquals(1, GridKt._size(_get(dialog, Grid.class, spec -> spec.withId("connectionsGrid"))));
        assertEquals(1, GridKt._size(_get(dialog, Grid.class, spec -> spec.withId("unrecognisedComponentsGrid"))));
        _assertNone(dialog, Paragraph.class, spec -> spec.withId("endpointRuleProblems"));
    }

    @Test
    public void aGridWithNothingInItIsLeftOut()
    {
        _assertNone(open(List.of(), List.of(ORDERS), 0), Grid.class, spec -> spec.withId("unrecognisedComponentsGrid"));
        _assertNone(open(List.of(FEED), List.of(), 0), Grid.class, spec -> spec.withId("connectionsGrid"));
    }

    @Test
    public void mistakesInTheRulesAreMentioned()
    {
        _get(open(List.of(FEED), List.of(), 2), Paragraph.class, spec -> spec.withId("endpointRuleProblems"));
    }

    private static ConnectionDetailsDialog open(List<UnrecognisedComponent> unrecognised, List<EndpointUse> producesTo, int ruleProblems)
    {
        SimplifiedFlow flow = new SimplifiedFlow("sales", "Pass On", List.of(), producesTo, unrecognised);
        ConnectionDetailsDialog dialog = new ConnectionDetailsDialog(new ConnectedFlows(flow, Set.of(flow), List.of(), List.of(), Map.of()), ruleProblems);
        dialog.open();
        return dialog;
    }
}
