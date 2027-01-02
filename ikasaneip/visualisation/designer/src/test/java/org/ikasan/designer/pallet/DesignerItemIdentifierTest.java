package org.ikasan.designer.pallet;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;

public class DesignerItemIdentifierTest {

    @Test
    public void anIdentifierIsReadAsItWasWritten() {
        for(String name : List.of("orders.new", "queue:orders.new", "a::b", ":orders", "orders:", "bs-orders.Order Intake")) {
            DesignerItemIdentifier identifier = DesignerItemIdentifier.getIdentifier(
                new DesignerItemIdentifier("MESSAGE_CHANNEL", name, "4b8a7f3e-1").toString());

            assertEquals("MESSAGE_CHANNEL", identifier.getType());
            assertEquals(name, identifier.getName());
            assertEquals("4b8a7f3e-1", identifier.getUuid());
        }
    }

    @Test
    public void otherTextsAreNotIdentifiers() {
        for(String text : List.of("", "4b8a7f3e-1", "FLOW:orders", "FLOW::4b8a7f3e-1", ":orders:4b8a7f3e-1", "FLOW:orders:", "::")) {
            assertThrows(text, IllegalArgumentException.class, () -> DesignerItemIdentifier.getIdentifier(text));
        }
    }
}
