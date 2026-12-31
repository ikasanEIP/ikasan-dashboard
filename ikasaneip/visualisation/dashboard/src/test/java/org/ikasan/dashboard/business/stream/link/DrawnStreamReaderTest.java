package org.ikasan.dashboard.business.stream.link;

import org.ikasan.dashboard.business.stream.link.TestModules.Store;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.Set;

import static org.ikasan.dashboard.business.stream.link.TestStreams.captioned;
import static org.ikasan.dashboard.business.stream.link.TestStreams.channel;
import static org.ikasan.dashboard.business.stream.link.TestStreams.flowIcon;
import static org.ikasan.dashboard.business.stream.link.TestStreams.stream;
import static org.ikasan.dashboard.business.stream.link.TestStreams.system;
import static org.ikasan.dashboard.business.stream.link.TestStreams.text;
import static org.ikasan.dashboard.business.stream.link.TestStreams.withJson;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Which names are read from the JSON of a business stream.
 */
@RunWith(Parameterized.class)
public class DrawnStreamReaderTest
{
    private static final Set<String> NONE = Set.of();

    @Parameterized.Parameters(name = "{0}")
    public static Store[] stores()
    {
        return Store.values();
    }

    @Parameterized.Parameter
    public Store store;

    @Test
    public void theNamesAndTextsOnTheDrawingAreRead()
    {
        assertEquals(new DrawnStream("S", "S", "About S", Set.of("orders.Intake"), Set.of("orders.new"), Set.of("Ledger Two"), Set.of("Month end")),
            DrawnStreamReader.read(stream(store, "S", flowIcon("orders.Intake"), flowIcon("orders.Intake"), channel("orders.new"),
                system("VAADIN/dynamic/resource/0/0c1d/Ledger%20Two.png"), text("Month\n end"), text("  "))));
    }

    /** A colon in the name of a flow is kept: the module and flow are compared by their whole names. */
    @Test
    public void aNameEndsAtTheLastColon()
    {
        DrawnStream read = DrawnStreamReader.read(stream(store, "S", captioned("FLOW", "orders.At 10:30", "orders.At 10:30", "frontend/images/flow.png")));

        assertEquals(Set.of("orders.At 10:30"), read.flows());
        assertEquals(NONE, read.texts());
    }

    /** The caption of a place can have its kind, and its colons where the identifier has underscores. */
    @Test
    public void aCaptionIsNotATextOfItsOwn()
    {
        assertEquals(new DrawnStream("S", "S", "About S", NONE, Set.of("orders", "a__b", "renamed"), NONE, Set.of("orders of today")),
            DrawnStreamReader.read(stream(store, "S",
                captioned("MESSAGE_CHANNEL", "orders", "orders (queue)", "frontend/images/message-channel.png"),
                captioned("MESSAGE_CHANNEL", "a__b", "a::b", "frontend/images/message-channel.png"),
                captioned("MESSAGE_CHANNEL", "renamed", "orders of today", "frontend/images/message-channel.png"))));
    }

    @Test
    public void aSystemHasTheNameOfItsImageUnlessItComesWithTheDashboard()
    {
        assertEquals(Set.of("murex", "a+b", "100%", "v1.2"), DrawnStreamReader.read(stream(store, "S", system("VAADIN/dynamic/resource/0/0c1d/murex.png"),
            system("x/a+b.svg"), system("x/100%.png"), system("x/v1.2.png"), system("frontend/images/computer.png"), system(""))).systems());
    }

    /** A stream that was not made with the designer, for example one that an older version stored. */
    @Test
    public void anOlderStreamIsRead()
    {
        assertEquals(new DrawnStream("S", "S", "About S", Set.of("orders.Intake"), Set.of("orders.new"), Set.of("Ledger"), NONE),
            DrawnStreamReader.read(withJson(store, "S", """
                {"flows":[{"id":"1","moduleName":"orders","flowName":"Intake","x":1},{"id":"2"}],
                 "destinations":[{"id":"3","name":"orders.new"},{"id":"4","name":" "}],
                 "integratedSystems":[{"id":"5","name":"Ledger","image":"frontend/images/computer.png"}],
                 "edges":[{"id":"6","from":"1","to":"3"}]}""")));
    }

    @Test
    public void aStreamThatCannotBeReadHasOnlyItsName()
    {
        DrawnStream nameOnly = new DrawnStream("S", "S", "About S", NONE, NONE, NONE, NONE);
        for(String json : new String[]{null, "", " ", "[", "{", "not json", "[]", "{}", "[1,null,\"a\",{}]", "{\"flows\":1}"}) {
            assertEquals(nameOnly, DrawnStreamReader.read(withJson(store, "S", json)), String.valueOf(json));
        }
    }
}
