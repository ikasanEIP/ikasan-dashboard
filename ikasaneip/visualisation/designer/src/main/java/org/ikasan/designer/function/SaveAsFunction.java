package org.ikasan.designer.function;

import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.designer.model.StoredDiagram;

public interface SaveAsFunction {

    /**
     * Ask the user for a name and save the diagram under it.
     *
     * @param json the diagram.
     * @param saved called once the diagram is stored, and not when the user cancels or saving fails.
     */
    void saveAs(String json, SerializableConsumer<StoredDiagram> saved);
}
