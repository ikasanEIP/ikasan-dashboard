package org.ikasan.designer.function;

import com.vaadin.flow.function.SerializableBiConsumer;
import org.ikasan.designer.model.StoredDiagram;

public interface OpenFunction {

    /**
     * Let the user choose a stored diagram.
     *
     * @param opened called with the diagram and its JSON once the user has chosen one, and not when they choose none.
     */
    void open(SerializableBiConsumer<StoredDiagram, String> opened);
}
