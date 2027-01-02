package org.ikasan.designer.function;

import com.vaadin.flow.function.SerializableConsumer;
import org.ikasan.designer.model.StoredDiagram;

public interface SaveChangesFunction {

    /**
     * Save the changes of a diagram that was opened or saved before.
     *
     * @param diagram the diagram as it was opened or last saved.
     * @param json the diagram as it is now.
     * @param saved called once the changes are stored, and not when the user cancels or saving fails.
     */
    void save(StoredDiagram diagram, String json, SerializableConsumer<StoredDiagram> saved);
}
