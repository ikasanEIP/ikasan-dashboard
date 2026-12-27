package org.ikasan.designer.model;

import java.util.List;

/**
 * Icons and connections to add to a diagram in one step, which one undo takes back.
 *
 * @param moveX how far everything already on the diagram moves to the right first, to make room.
 * @param moveY how far everything already on the diagram moves down first, to make room.
 * @param icons the icons to add.
 * @param links the connections to add, between icons added here or already on the diagram.
 */
public record CanvasAdditions(double moveX, double moveY, List<Icon> icons, List<Link> links)
{
    /**
     * @param identifier the icon's identifier on the diagram.
     * @param image the path of its image.
     * @param label the text under it.
     * @param x its left side, after the move.
     * @param y its top, after the move.
     * @param width its width.
     * @param height its height.
     */
    public record Icon(String identifier, String image, String label, double x, double y, double width, double height) {}

    /**
     * @param source the identifier of the icon the connection starts at.
     * @param target the identifier of the icon it points to.
     * @param suggested true to draw it dashed, for the user to accept or remove.
     */
    public record Link(String source, String target, boolean suggested) {}
}
