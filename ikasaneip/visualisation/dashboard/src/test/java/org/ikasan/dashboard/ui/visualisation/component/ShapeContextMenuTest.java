package org.ikasan.dashboard.ui.visualisation.component;

import com.github.mvysny.kaributesting.v10.MockVaadin;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.NumberField;
import org.ikasan.designer.Designer;
import org.ikasan.designer.menu.ShapeContextMenu;
import org.ikasan.designer.model.Figure;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mockito;

import java.util.List;

import static com.github.mvysny.kaributesting.v10.LocatorJ._find;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static com.github.mvysny.kaributesting.v10.LocatorJ._setValue;
import static org.junit.Assert.assertEquals;
import static org.mockito.Mockito.verify;

public class ShapeContextMenuTest {

    private final Designer designer = Mockito.mock(Designer.class);

    @Before
    public void setup() {
        MockVaadin.setup();
    }

    @After
    public void tearDown() {
        MockVaadin.tearDown();
    }

    private ShapeContextMenu open(String type, String attributes) {
        Figure figure = new Figure();
        figure.setType(type);
        figure.setAttributes(attributes);
        ShapeContextMenu menu = new ShapeContextMenu(this.designer, figure, 10, 10);
        menu.open();
        return menu;
    }

    private static List<Double> numbers(ShapeContextMenu menu) {
        return _find(menu, NumberField.class).stream().map(NumberField::getValue).toList();
    }

    @Test
    public void aRectangleHasCornersAndALine() {
        ShapeContextMenu menu = this.open("draw2d.shape.basic.Rectangle", "{\"radius\": 10, \"stroke\": 2}");

        assertEquals(List.of(10d, 2d), numbers(menu));
        _get(menu, Select.class);
    }

    /** The canvas gives no radius for a circle, which has no corners. */
    @Test
    public void aCircleHasALineOnly() {
        ShapeContextMenu menu = this.open("draw2d.shape.basic.Circle", "{\"stroke\": 1}");

        assertEquals(List.of(1d), numbers(menu));
        _get(menu, Select.class);
        _setValue(_get(menu, NumberField.class), 4d);
        verify(this.designer).setStroke(4);
    }
}
