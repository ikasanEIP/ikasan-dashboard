package org.ikasan.dashboard.ui.general.component;

import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.ErrorParameter;
import com.vaadin.flow.router.HasErrorParameter;
import com.vaadin.flow.router.NotFoundException;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Shown for a route the dashboard does not have (e.g. a mistyped link), in place of Vaadin's bare "Could not navigate
 * to ..." text: the same page as {@link PageNotFoundView}, answered with HTTP 404.
 */
public class RouteNotFoundView extends VerticalLayout implements HasErrorParameter<NotFoundException>
{
    @Override
    public int setErrorParameter(BeforeEnterEvent event, ErrorParameter<NotFoundException> parameter)
    {
        this.removeAll();

        Image image = new Image("/frontend/images/mr-squid-head.png", "");
        image.setHeight("400px");

        H3 label = new H3(getTranslation("error.page-not-found", event.getUI().getLocale()));

        this.setSizeFull();
        this.setSpacing(true);
        this.setMargin(true);
        this.add(image, label);
        this.setHorizontalComponentAlignment(Alignment.CENTER, image, label);

        return HttpServletResponse.SC_NOT_FOUND;
    }
}
