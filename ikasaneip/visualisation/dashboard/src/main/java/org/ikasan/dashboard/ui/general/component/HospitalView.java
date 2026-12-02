package org.ikasan.dashboard.ui.general.component;


import com.vaadin.componentfactory.Tooltip;
import com.vaadin.flow.component.*;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.BeforeEvent;
import com.vaadin.flow.router.HasUrlParameter;
import com.vaadin.flow.router.PreserveOnRefresh;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.spring.annotation.UIScope;
import org.ikasan.dashboard.ui.search.model.hospital.ExclusionEventActionImpl;
import org.ikasan.dashboard.security.SecurityUtils;
import org.ikasan.dashboard.ui.util.ComponentSecurityVisibility;
import org.ikasan.dashboard.ui.util.DashboardContextNavigator;
import org.ikasan.dashboard.ui.util.DateFormatter;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.ikasan.spec.hospital.model.ExclusionEventAction;
import org.ikasan.spec.hospital.service.HospitalAuditService;
import org.ikasan.spec.metadata.model.ModuleMetaData;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.client.ResubmissionService;
import org.ikasan.spec.search.model.IkasanDocumentSearchResults;
import org.ikasan.spec.search.model.IkasanESBDocument;
import org.ikasan.spec.search.service.ESBSearchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.SecurityContextHolder;

import java.io.ByteArrayInputStream;
import java.util.Optional;

@PreserveOnRefresh
@Route(value = "exclusion")
@UIScope
@org.springframework.stereotype.Component
public class HospitalView extends AbstractEntityView<IkasanESBDocument> implements HasUrlParameter<String>
{
    Logger logger = LoggerFactory.getLogger(HospitalView.class);

    private TextField moduleNameTf;
    private TextField flowNameTf;
    private TextField eventIdTf;
    private TextField errorUriTf;
    private TextField errorActionTf;
    private TextField dateTimeTf;

    private IkasanESBDocument errorOccurrence;
    private String exclusionPayload;

    private Button resubmitButton;
    private Button ignoreButton;

    private HospitalAuditService hospitalAuditService;

    private IkasanESBDocument ikasanESBDocument;

    private Button downloadButton;
    private Tooltip downloadButtonTooltip;

    private ResubmissionService resubmissionRestService;
    private ModuleMetaDataService moduleMetadataService;
    private ESBSearchService<IkasanESBDocument, IkasanDocumentSearchResults> esbSearchService;

    private String translatedEventActionMessage;

    private DateFormatter dateFormatter;

    public HospitalView(@Qualifier("hospitalEntityService") HospitalAuditService hospitalAuditService, ResubmissionService resubmissionRestService
        , @Qualifier("moduleMetadataService") ModuleMetaDataService moduleMetadataService, @Qualifier("esbSearchService") ESBSearchService esbSearchService, DateFormatter dateFormatter)
    {
        this.hospitalAuditService = hospitalAuditService;
        if(this.hospitalAuditService == null)
        {
            throw new IllegalArgumentException("hospitalAuditService cannot be null!");
        }
        this.resubmissionRestService = resubmissionRestService;
        if(this.resubmissionRestService == null)
        {
            throw new IllegalArgumentException("resubmissionRestService cannot be null!");
        }
        this.moduleMetadataService = moduleMetadataService;
        if(this.moduleMetadataService == null)
        {
            throw new IllegalArgumentException("moduleMetadataService cannot be null!");
        }
        this.esbSearchService = esbSearchService;
        if(this.esbSearchService == null)
        {
            throw new IllegalArgumentException("solrGeneralService cannot be null!");
        }
        this.dateFormatter = dateFormatter;
        if(this.dateFormatter == null)
        {
            throw new IllegalArgumentException("dateFormatter cannot be null!");
        }

        moduleNameTf = new TextField(getTranslation("text-field.module-name", UI.getCurrent().getLocale(), null));
        flowNameTf = new TextField(getTranslation("text-field.flow-name", UI.getCurrent().getLocale(), null));
        eventIdTf = new TextField(getTranslation("text-field.event-id", UI.getCurrent().getLocale(), null));
        errorUriTf = new TextField(getTranslation("text-field.error-uri", UI.getCurrent().getLocale(), null));
        dateTimeTf = new TextField(getTranslation("text-field.date-time", UI.getCurrent().getLocale(), null));
        errorActionTf = new TextField(getTranslation("text-field.error-action", UI.getCurrent().getLocale(), null));

        translatedEventActionMessage = getTranslation("message.resubmission-event-action"
            , UI.getCurrent().getLocale());
    }


    public Component getEntityDetailsLayout()
    {
        Image hospitalImage = new Image("/frontend/images/hospital-service.png", "");
        hospitalImage.setHeight("70px");

        H3 hospitalLabel = new H3(getTranslation("label.hospital-event-details", UI.getCurrent().getLocale(), null));

        HorizontalLayout headerLayout = new HorizontalLayout();
        headerLayout.setSpacing(true);
        headerLayout.add(hospitalImage, hospitalLabel);

        FormLayout formLayout = new FormLayout();

        moduleNameTf.setReadOnly(true);
        formLayout.add(moduleNameTf);

        flowNameTf.setReadOnly(true);
        formLayout.add(flowNameTf);

        eventIdTf.setReadOnly(true);
        formLayout.add(eventIdTf);

        errorUriTf.setReadOnly(true);
        formLayout.add(errorUriTf);

        errorActionTf.setReadOnly(true);
        formLayout.add(errorActionTf);

        dateTimeTf.setReadOnly(true);
        formLayout.add(dateTimeTf);

        formLayout.setSizeFull();

        downloadButton = new TableButton(VaadinIcon.DOWNLOAD.create());
        downloadButtonTooltip = TooltipHelper.getTooltipForComponentTopLeft(downloadButton, getTranslation("tooltip.download-hospital-event", UI.getCurrent().getLocale()));

        Anchor downloadAnchor = new Anchor(DownloadHandler.fromInputStream(downloadEvent
            -> new DownloadResponse(new ByteArrayInputStream(super.aceEditor.getValue().getBytes())
            , "exclusion.txt",
            "text/plain", -1)), "");

        downloadAnchor.add(downloadButton);

        resubmitButton = new Button(getTranslation("button.resubmit", UI.getCurrent().getLocale()));
        resubmitButton.setId("hospitalViewResubmitButton");
        ignoreButton = new Button(getTranslation("button.ignore", UI.getCurrent().getLocale()));
        ignoreButton.setId("hospitalViewIgnoreButton");

        IkasanAuthentication authentication = (IkasanAuthentication) SecurityContextHolder.getContext().getAuthentication();

        resubmitButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent ->
        {
            final ExclusionEventAction exclusionEventAction = new ExclusionEventActionImpl();

            HospitalCommentsDialog commentsDialog = new HospitalCommentsDialog(exclusionEventAction, ExclusionEventAction.RESUBMIT);
            commentsDialog.open();

            commentsDialog.addOpenedChangeListener(dialogOpenedChangeEvent ->
            {
                if (!dialogOpenedChangeEvent.isOpened() && commentsDialog.isActioned())
                {
                    final UI current = UI.getCurrent();

                    ProgressIndicatorDialog progressIndicatorDialog = new ProgressIndicatorDialog(true);
                    progressIndicatorDialog.open(getTranslation("notification.re-submitting-hospital-event", UI.getCurrent().getLocale()), null);

                    ModuleMetaData moduleMetaData = this.moduleMetadataService.findById(ikasanESBDocument.getModuleName());
                    boolean result = this.resubmissionRestService.resubmit(moduleMetaData.getUrl(), ikasanESBDocument.getModuleName(),
                        ikasanESBDocument.getFlowName(), "resubmit", this.getErrorUri(ikasanESBDocument.getId()), authentication.getName());

                    if(!result)
                    {
                        current.access(() ->
                        {
                            progressIndicatorDialog.close();
                            NotificationHelper.showErrorNotification(getTranslation("error.exclusion-resubmission-error", UI.getCurrent().getLocale()));
                        });

                        return;
                    }

                    ExclusionEventAction eventAction = this.getExclusionEventAction(exclusionEventAction.getComment(), ExclusionEventAction.RESUBMIT,
                        this.ikasanESBDocument, authentication.getName());
                    this.hospitalAuditService.save(eventAction);

                    current.access(() ->
                    {
                        resubmitButton.setVisible(false);
                        ignoreButton.setVisible(false);
                        progressIndicatorDialog.close();
                        NotificationHelper.showUserNotification(getTranslation("notification.hospital-event-resubmit-success", UI.getCurrent().getLocale()));
                    });
                }
            });
        });


        ignoreButton.addClickListener((ComponentEventListener<ClickEvent<Button>>) buttonClickEvent ->
        {

            ExclusionEventActionImpl exclusionEventAction = new ExclusionEventActionImpl();

            HospitalCommentsDialog commentsDialog = new HospitalCommentsDialog(exclusionEventAction, ExclusionEventAction.IGNORED);
            commentsDialog.open();

            commentsDialog.addOpenedChangeListener(dialogOpenedChangeEvent ->
            {
                if (!dialogOpenedChangeEvent.isOpened() && commentsDialog.isActioned())
                {
                    final UI current = UI.getCurrent();

                    ProgressIndicatorDialog progressIndicatorDialog = new ProgressIndicatorDialog(true);
                    progressIndicatorDialog.open(getTranslation("notification.ignoring-hospital-event", UI.getCurrent().getLocale()), null);

                    ModuleMetaData moduleMetaData = this.moduleMetadataService.findById(ikasanESBDocument.getModuleName());
                    boolean result = this.resubmissionRestService.resubmit(moduleMetaData.getUrl(), ikasanESBDocument.getModuleName(),
                        ikasanESBDocument.getFlowName(), "ignore", this.getErrorUri(ikasanESBDocument.getId()), authentication.getName());

                    if(!result)
                    {
                        current.access(() ->
                        {
                            progressIndicatorDialog.close();
                            NotificationHelper.showErrorNotification(getTranslation("error.exclusion-ignore-error", UI.getCurrent().getLocale()));
                        });

                        return;
                    }

                    ExclusionEventAction eventAction = this.getExclusionEventAction(exclusionEventAction.getComment(), ExclusionEventAction.IGNORED,
                        this.ikasanESBDocument, authentication.getName());

                    this.hospitalAuditService.save(eventAction);

                    current.access(() ->
                    {
                        progressIndicatorDialog.close();
                        resubmitButton.setVisible(false);
                        ignoreButton.setVisible(false);
                        NotificationHelper.showUserNotification(getTranslation("notification.hospital-event-ignore-success", UI.getCurrent().getLocale()));
                    });
                }
            });
        });

        HorizontalLayout buttonLayout = new HorizontalLayout();
        buttonLayout.add(resubmitButton, ignoreButton);

        ComponentSecurityVisibility.applySecurity(buttonLayout
            , SecurityConstants.EXCLUSION_ADMIN
            , SecurityConstants.EXCLUSION_WRITE
            , SecurityConstants.EXCLUSION_ALL_MODULES_WRITE
            , SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN
            , SecurityConstants.ALL_AUTHORITY);

        VerticalLayout layout = new VerticalLayout();
        layout.add(headerLayout, formLayout, downloadAnchor, buttonLayout, downloadButtonTooltip);
        layout.setHorizontalComponentAlignment(FlexComponent.Alignment.END, downloadAnchor);
        layout.setHorizontalComponentAlignment(FlexComponent.Alignment.CENTER, buttonLayout);

        Tab exclusionTab = new Tab(getTranslation("tab-label.exclusion", UI.getCurrent().getLocale()));
        Tab errorTab = new Tab(getTranslation("tab-label.error", UI.getCurrent().getLocale()));
        Tabs tabs = new Tabs(exclusionTab, errorTab);

        tabs.addSelectedChangeListener(event ->
        {
            if(tabs.getSelectedTab().equals(exclusionTab))
            {
                super.aceEditor.setValue(Optional.ofNullable(formatXml(this.exclusionPayload)).orElse(getTranslation("placeholder.not-content", UI.getCurrent().getLocale())));
            }
            else
            {
                super.aceEditor.setValue(Optional.ofNullable(formatXml(this.errorOccurrence.getErrorDetail())).orElse(getTranslation("placeholder.not-content", UI.getCurrent().getLocale())));
            }
        });

        aceEditor.setHeight("48vh");

        layout.add(tabs);
        layout.setHorizontalComponentAlignment(FlexComponent.Alignment.START, tabs);

        return layout;
    }

    @Override
    public void populate(IkasanESBDocument ikasanSolrDocument)
    {
        this.ikasanESBDocument = ikasanSolrDocument;
        this.moduleNameTf.setValue(Optional.ofNullable(ikasanSolrDocument.getModuleName()).orElse(""));
        this.flowNameTf.setValue(Optional.ofNullable(ikasanSolrDocument.getFlowName()).orElse(""));
        this.eventIdTf.setValue(Optional.ofNullable(ikasanSolrDocument.getEventId()).orElse(""));
        this.errorUriTf.setValue(Optional.ofNullable(this.getErrorUri(ikasanSolrDocument.getId())).orElse(""));
        this.dateTimeTf.setValue(this.dateFormatter.getFormattedDate(ikasanSolrDocument.getTimestamp()));

        this.errorOccurrence = this.esbSearchService
            .findByErrorUri("error", this.getErrorUri(ikasanSolrDocument.getId()));
        this.exclusionPayload = ikasanSolrDocument.getEvent();

        if(errorOccurrence != null) {
            this.errorActionTf.setValue(Optional.ofNullable(this.errorOccurrence.getErrorAction()).orElse(""));
        }

        ComponentSecurityVisibility.applySecurity(resubmitButton
            , SecurityConstants.EXCLUSION_WRITE
            , SecurityConstants.EXCLUSION_ADMIN
            , SecurityConstants.EXCLUSION_ALL_MODULES_WRITE
            , SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN
            , SecurityConstants.ALL_AUTHORITY);
        ComponentSecurityVisibility.applySecurity(ignoreButton
            , SecurityConstants.EXCLUSION_WRITE
            , SecurityConstants.EXCLUSION_ADMIN
            , SecurityConstants.EXCLUSION_ALL_MODULES_WRITE
            , SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN
            , SecurityConstants.ALL_AUTHORITY);

        super.open(ikasanSolrDocument.getEvent());
    }

    /**
     * Helper method to get an initialised exclusion event action.
     *
     * @param comment
     * @param action
     * @param document
     * @param user
     * @return
     */
    protected ExclusionEventAction getExclusionEventAction(String comment, String action, IkasanESBDocument document, String user)
    {
        ExclusionEventAction exclusionEventAction = new ExclusionEventActionImpl();
        exclusionEventAction.setComment(comment);
        exclusionEventAction.setActionedBy(user);
        exclusionEventAction.setAction(String.format(translatedEventActionMessage, comment, action, user
            , this.dateFormatter.getFormattedDate(System.currentTimeMillis()), errorOccurrence.getEvent()));

        // the error uri is in fact the id of excluded events
        exclusionEventAction.setErrorUri(document.getId());
        exclusionEventAction.setModuleName(document.getModuleName());
        exclusionEventAction.setFlowName(document.getFlowName());
        exclusionEventAction.setTimestamp(document.getTimestamp());
        exclusionEventAction.setEvent(document.getEvent());

        return exclusionEventAction;
    }

    @Override
    protected void onAttach(AttachEvent attachEvent)
    {
        super.onAttach(attachEvent);
        if(this.downloadButtonTooltip != null) {
            this.downloadButtonTooltip.attachToComponent(downloadButton);
        }
    }

    @Override
    public void setParameter(BeforeEvent beforeEvent, String parameter) {
        logger.info(parameter);

        // the link shows the excluded event, payload included: only to users who may search exclusions
        if(!mayViewExclusions()) {
            DashboardContextNavigator.navigateToLandingPage(beforeEvent);
            return;
        }

        IkasanESBDocument solrDocument = this.esbSearchService.findById("exclusion", parameter);

        if(solrDocument == null) {
            beforeEvent.rerouteTo("pageNotFound");
            return;
        }

        // ... and of that module (search only returns the modules a user may see)
        if(!mayViewModule(solrDocument.getModuleName())) {
            DashboardContextNavigator.navigateToLandingPage(beforeEvent);
            return;
        }

        this.populate(solrDocument);
    }

    /** The authorities that open Search (SearchView) and that offer exclusions in it (SearchForm). */
    private static boolean mayViewExclusions() {
        return ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.SEARCH_ADMIN, SecurityConstants.SEARCH_READ,
                SecurityConstants.SEARCH_WRITE, SecurityConstants.SCHEDULER_WRITE, SecurityConstants.ALL_AUTHORITY)
            && ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.EXCLUSION_READ, SecurityConstants.EXCLUSION_WRITE,
                SecurityConstants.EXCLUSION_ADMIN, SecurityConstants.EXCLUSION_ALL_MODULES_READ,
                SecurityConstants.EXCLUSION_ALL_MODULES_WRITE, SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN,
                SecurityConstants.ALL_AUTHORITY);
    }

    private static boolean mayViewModule(String moduleName) {
        IkasanAuthentication authentication = (IkasanAuthentication) SecurityContextHolder.getContext().getAuthentication();
        if(authentication == null) {
            return false;
        }
        if(authentication.hasGrantedAuthority(SecurityConstants.ALL_AUTHORITY)
            || authentication.hasGrantedAuthority(SecurityConstants.EXCLUSION_ALL_MODULES_READ)
            || authentication.hasGrantedAuthority(SecurityConstants.EXCLUSION_ALL_MODULES_WRITE)
            || authentication.hasGrantedAuthority(SecurityConstants.EXCLUSION_ALL_MODULES_ADMIN)) {
            return true;
        }
        return moduleName != null && SecurityUtils.getAccessibleModules(authentication).contains(moduleName);
    }

    private String getErrorUri(String id){
        if(id.contains(":")) {
            id = id.substring(id.lastIndexOf(":") + 1);
        }
        return id;
    }
}
