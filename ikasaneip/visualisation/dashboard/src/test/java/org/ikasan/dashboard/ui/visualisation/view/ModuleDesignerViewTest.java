package org.ikasan.dashboard.ui.visualisation.view;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.H4;
import com.vaadin.flow.component.html.Span;
import org.ikasan.dashboard.ui.UITest;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.junit.Test;
import org.mockito.Mockito;

import static com.github.mvysny.kaributesting.v10.LocatorJ._assertNone;
import static com.github.mvysny.kaributesting.v10.LocatorJ._get;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The module designer opens for the users who hold its authority (or ALL), and for no one else. */
public class ModuleDesignerViewTest extends UITest
{
    @Override
    public void setup_expectations()
    {
    }

    @Test
    public void the_view_opens_for_a_user_with_all()
    {
        UI.getCurrent().navigate("moduleDesigner");

        _get(ModuleDesignerView.class);
        assertEquals("Module Designer", _get(H4.class, spec -> spec.withId("moduleDesignerTitle")).getText());
        assertEquals("Design an Ikasan module one flow at a time, without writing code.",
            _get(Span.class, spec -> spec.withId("moduleDesignerDescription")).getText());
    }

    @Test
    public void the_view_opens_for_a_user_with_only_the_module_designer_authority()
    {
        Mockito.when(this.ikasanAuthentication.hasGrantedAuthority(SecurityConstants.ALL_AUTHORITY)).thenReturn(false);
        Mockito.when(this.ikasanAuthentication.hasGrantedAuthority(SecurityConstants.MODULE_DESIGNER_ADMIN)).thenReturn(true);

        UI.getCurrent().navigate("moduleDesigner");

        _get(ModuleDesignerView.class);
    }

    @Test
    public void the_view_turns_away_a_user_without_the_authority()
    {
        Mockito.when(this.ikasanAuthentication.hasGrantedAuthority(SecurityConstants.ALL_AUTHORITY)).thenReturn(false);

        UI.getCurrent().navigate("moduleDesigner");

        _assertNone(ModuleDesignerView.class);
    }
}
