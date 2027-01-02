package org.ikasan.designer.model;

import java.io.Serializable;

/**
 * A diagram in the store that is on the canvas: the one Save saves to.
 *
 * @param version tells what was stored when the diagram was opened or last saved from what is stored later.
 */
public record StoredDiagram(String id, String name, String description, String version) implements Serializable {
}
