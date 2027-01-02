package org.ikasan.designer.model;

import java.io.Serializable;

/**
 * A drawing with changes that were not saved, which the browser kept when the page went away.
 *
 * @param canvas the name of the canvas it was on, which is the same one after a refresh of the page.
 * @param user the name of the user who drew it.
 * @param stored the diagram it is a change of, or null when it is new.
 * @param diagram the drawing as JSON.
 */
public record KeptDrawing(String canvas, String user, StoredDiagram stored, String diagram) implements Serializable {

    private static final String EMPTY_DIAGRAM = "[]";

    public boolean isEmpty() {
        return this.diagram == null || this.diagram.equals(EMPTY_DIAGRAM);
    }
}
