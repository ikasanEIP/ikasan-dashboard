package org.ikasan.dashboard.ui.layout;

import org.ikasan.dashboard.ui.util.DashboardContextNavigator;
import com.vaadin.flow.component.AttachEvent;
import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dependency.CssImport;
import com.vaadin.flow.component.dependency.JsModule;
import com.vaadin.flow.component.dependency.StyleSheet;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.theme.aura.Aura;
import com.vaadin.flow.theme.lumo.LumoUtility;
import org.ikasan.dashboard.ui.administration.view.*;
import org.ikasan.dashboard.ui.dashboard.view.DashboardView;
import org.ikasan.dashboard.ui.general.component.AboutIkasanDialog;
import org.ikasan.dashboard.ui.general.component.SessionDetailsDialog;
import org.ikasan.dashboard.ui.scheduler.view.SchedulerView;
import org.ikasan.dashboard.ui.search.view.SearchView;
import org.ikasan.dashboard.ui.util.ComponentSecurityVisibility;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.dashboard.ui.util.SystemEventConstants;
import org.ikasan.dashboard.ui.util.SystemEventLogger;
import org.ikasan.dashboard.ui.visualisation.view.BusinessStreamDesignerView;
import org.ikasan.dashboard.ui.visualisation.view.ModuleDesignerView;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;

public class IkasanAppLayout extends AppLayout {
    @Autowired
    private SystemEventLogger systemEventLogger;

    @Value("${banner.text.message:}")
    private String bannerTextMessage;

    @Value("${banner.border.colour:}")
    private String bannerBorderColour;

    @Value("${banner.border.weight:1}")
    private String bannerBorderWeight;

    @Value("${banner.text.color:#{T(org.ikasan.dashboard.ui.util.IkasanColours).IKASAN_ORANGE}}")
    private String bannerTextColor;

    @Value("${banner.background.color:}")
    private String bannerBackgroundColor;

    @Value("${is.ikasan.enterprise.scheduler.instance:true}")
    private boolean isIkasanEnterpriseSchedulerInstance;

    private SideNavItem adminMenuItem;
    private SideNavItem dashboardMenuItem;
    private SideNavItem searchMenuItem;
    private SideNavItem schedulerMenuItem;
    private SideNavItem supportMenuItem;
    private SideNavItem systemEventMenuItem;
    private SideNavItem userManagementMenuItem;
    private SideNavItem groupManagementMenuItem;
    private SideNavItem roleManagementMenuItem;
    private SideNavItem policyManagementMenuItem;
    private SideNavItem userDirectoryManagementMenuItem;
    private SideNavItem businessStreamDesignerMenuItem;
    private SideNavItem moduleDesignerMenuItem;
    private SideNavItem quartzSchedulerMenuItem;
    private SideNavItem sessionManagementMenuItem;
    private SideNavItem jobLockMenuItem;
    private  Button environmentButton;
    private HorizontalLayout bannerLayout = new HorizontalLayout();

    private Button swaggerUI;

    private boolean initialised = false;

    public IkasanAppLayout() {
        super();
    }

   private void init() {
        Image ikasan = new Image("frontend/images/ikasan-titling-transparent.png", "");
        ikasan.setHeight("30px");

        Button logout = new Button();
        logout.getElement().appendChild(VaadinIcon.SIGN_OUT.create().getElement());
        logout.getElement().setProperty("title", getTranslation("tooltip.log-out", getLocale()));
        logout.setId("logoutButton");

        logout.getElement().getStyle().set("position", "absolute");
        logout.getElement().getStyle().set("right", "20px");

        logout.addClickListener((ComponentEventListener<ClickEvent<Button>>) divClickEvent ->
        {
            IkasanAuthentication authentication = (IkasanAuthentication) SecurityContextHolder.getContext()
                .getAuthentication();

            this.systemEventLogger.logEvent(SystemEventConstants.DASHBOARD_LOGOUT_CONSTANTS
                , SystemEventConstants.DASHBOARD_LOGOUT_CONSTANTS, authentication.getName());
            SecurityContextHolder.getContext().setAuthentication(null);
            VaadinSession.getCurrent().close();
            UI.getCurrent().getPage().setLocation("/login");
        });

        this.swaggerUI = new Button();
        this.swaggerUI.getElement().appendChild(VaadinIcon.CODE.create().getElement());
        this.swaggerUI.getElement().setProperty("title", "Swagger UI");
        this.swaggerUI.addClickListener(event -> UI.getCurrent().getPage().open("/swagger-ui.html", "_blank"));

        this.swaggerUI.getElement().getStyle().set("position", "absolute");
        this.swaggerUI.getElement().getStyle().set("right", "70px");

        Button aboutButton = new Button();
        aboutButton.getElement().appendChild(VaadinIcon.INFO_CIRCLE_O.create().getElement());
        aboutButton.getElement().setProperty("title", getTranslation("tooltip.about", getLocale()));
        aboutButton.setId("aboutButton");
        aboutButton.addClickListener(buttonClickEvent -> {
            AboutIkasanDialog aboutIkasanDialog = new AboutIkasanDialog();
            aboutIkasanDialog.open();
        });
        aboutButton.getElement().getStyle().set("position", "absolute");
        aboutButton.getElement().getStyle().set("right", "120px");

        this.environmentButton = new Button(bannerTextMessage);
        this.environmentButton.setId("environmentButton");
        if(this.bannerBorderColour != null && !this.bannerBorderColour.isEmpty()) {
            this.environmentButton.getStyle().setBorder(this.bannerBorderWeight
                + "px solid " + this.bannerBorderColour);
        }
        this.environmentButton.getStyle().setColor(this.bannerTextColor);
        if(this.bannerBackgroundColor != null && !this.bannerBackgroundColor.isEmpty()) {
            this.environmentButton.getStyle().setBackground(this.bannerBackgroundColor);
        }
        this.environmentButton.addClickListener(buttonClickEvent -> {
            SessionDetailsDialog sessionDetailsDialog = new SessionDetailsDialog(VaadinSession.getCurrent());
            sessionDetailsDialog.open();
        });

        DrawerToggle drawerToggle = new DrawerToggle();
        drawerToggle.getElement().addEventListener("mouseover", domEvent -> super.setDrawerOpened(true));
        var header = new HorizontalLayout(drawerToggle, ikasan, environmentButton, aboutButton, swaggerUI, logout);

        header.setDefaultVerticalComponentAlignment(FlexComponent.Alignment.CENTER);
        header.setWidthFull();
        header.addClassNames(
            LumoUtility.Padding.Vertical.NONE,
            LumoUtility.Padding.Horizontal.MEDIUM);

        addToNavbar(header);
        SideNav sideNav = this.getSideNav();
        sideNav.getElement().addEventListener("mouseleave", domEvent -> super.setDrawerOpened(false));

       Image mrSquid = new Image("frontend/images/mr-squid-head.png", "");
       mrSquid.setHeight("50px");
       mrSquid.getElement().getStyle().set("margin-bottom", "20px");

       VerticalLayout sidebarContent = new VerticalLayout(mrSquid, sideNav);
       sidebarContent.setPadding(true);
       sidebarContent.setSpacing(true);
       sidebarContent.setAlignItems(FlexComponent.Alignment.CENTER);

        addToDrawer(sidebarContent);
        super.setDrawerOpened(false);
        super.getStyle().set("--vaadin-app-layout-drawer-overlay", "true");
    }

    private SideNav getSideNav() {
        SideNav sideNav = new SideNav();

        this.dashboardMenuItem = new SideNavItem(getTranslation("menu-item.dashboard", getLocale()), DashboardView.class, VaadinIcon.DASHBOARD.create());
        this.dashboardMenuItem.setId("dashboardMenuItem");
        this.dashboardMenuItem.getElement().getStyle().remove("padding");

        sideNav.addItem(this.dashboardMenuItem);

        this.searchMenuItem = new SideNavItem(getTranslation("menu-item.search", getLocale()), SearchView.class, VaadinIcon.SEARCH.create());
        this.searchMenuItem.setId("searchMenuItem");

        sideNav.addItem(this.searchMenuItem);

        this.schedulerMenuItem = new SideNavItem(getTranslation("menu-item.scheduler", getLocale()), SchedulerView.class, VaadinIcon.CLOCK.create());
        this.schedulerMenuItem.setId("schedulerMenuItem");

        sideNav.addItem(this.schedulerMenuItem);

        this.buildAdminSideNav();
        sideNav.addItem(this.adminMenuItem);
        return sideNav;
    }

    private void buildAdminSideNav() {
        this.adminMenuItem = new SideNavItem(getTranslation("menu-item.administration", getLocale()));
        this.adminMenuItem.setPrefixComponent(VaadinIcon.TOOLS.create());
        this.adminMenuItem.setId("adminMenuItem");

        this.supportMenuItem = new SideNavItem(getTranslation("menu-item.support", getLocale(), null)
            , AdministrationSupportView.class, VaadinIcon.WRENCH.create());
        this.supportMenuItem.setId("supportMenuItem");
        adminMenuItem.addItem(this.supportMenuItem);

        this.systemEventMenuItem = new SideNavItem(getTranslation("menu-item.administration-events", getLocale(), null)
            , AdministrationSearchView.class, VaadinIcon.CROSSHAIRS.create());
        this.systemEventMenuItem.setId("systemEventMenuItem");
        adminMenuItem.addItem(this.systemEventMenuItem);

        this.userManagementMenuItem = new SideNavItem(getTranslation("menu-item.users",
            getLocale(), null), UserManagementView.class, VaadinIcon.USERS.create());
        this.userManagementMenuItem.setId("userManagementMenuItem");
        adminMenuItem.addItem(this.userManagementMenuItem);

        this.groupManagementMenuItem = new SideNavItem(getTranslation("menu-item.groups",
            getLocale(), null), GroupManagementView.class, VaadinIcon.GROUP.create());
        this.groupManagementMenuItem.setId("groupManagementMenuItem");
        adminMenuItem.addItem(this.groupManagementMenuItem);

        this.roleManagementMenuItem = new SideNavItem(getTranslation("menu-item.roles",
            getLocale(), null), RoleManagementView.class, VaadinIcon.DOCTOR.create());
        this.roleManagementMenuItem.setId("roleManagementMenuItem");
        adminMenuItem.addItem(this.roleManagementMenuItem);

        this.policyManagementMenuItem = new SideNavItem(getTranslation("menu-item.policies",
            getLocale(), null), PolicyManagementView.class, VaadinIcon.SAFE.create());
        this.policyManagementMenuItem.setId("policyManagementMenuItem");
        adminMenuItem.addItem(this.policyManagementMenuItem);

        this.userDirectoryManagementMenuItem = new SideNavItem(getTranslation("menu-item.user-directories",
            getLocale(), null), UserDirectoriesView.class, VaadinIcon.COG.create());
        this.userDirectoryManagementMenuItem.setId("userDirectoryManagementMenuItem");
        adminMenuItem.addItem(this.userDirectoryManagementMenuItem);

        this.quartzSchedulerMenuItem = new SideNavItem(getTranslation("menu-item.quartz-scheduler",
            getLocale(), null), QuartzSchedulerView.class, VaadinIcon.CALENDAR_CLOCK.create());
        this.quartzSchedulerMenuItem.setId("quartzSchedulerViewMenuItem");
        adminMenuItem.addItem(this.quartzSchedulerMenuItem);

        this.sessionManagementMenuItem = new SideNavItem(getTranslation("menu-item.session-management",
            getLocale(), null), DashboardSessionsView.class, VaadinIcon.GLOBE_WIRE.create());
        this.sessionManagementMenuItem.setId("sessionManagementViewMenuItem");
        adminMenuItem.addItem(this.sessionManagementMenuItem);

        this.jobLockMenuItem = new SideNavItem(getTranslation("menu-item.job-lock-management",
            getLocale()), JobLockManagementView.class, VaadinIcon.LOCK.create());
        this.jobLockMenuItem.setId("jobLockMenuItem");
        adminMenuItem.addItem(this.jobLockMenuItem);

        this.businessStreamDesignerMenuItem = new SideNavItem(getTranslation("menu-item.designer",
            getLocale()), BusinessStreamDesignerView.class, VaadinIcon.PALETTE.create());
        this.businessStreamDesignerMenuItem.setId("businessStreamDesignerMenuItem");
        this.businessStreamDesignerMenuItem.getElement().getThemeList().remove("spacing-s");
        adminMenuItem.addItem(this.businessStreamDesignerMenuItem);

        this.moduleDesignerMenuItem = new SideNavItem(getTranslation("menu-item.module-designer",
            getLocale()), ModuleDesignerView.class, VaadinIcon.CONNECT.create());
        this.moduleDesignerMenuItem.setId("moduleDesignerMenuItem");
        this.moduleDesignerMenuItem.getElement().getThemeList().remove("spacing-s");
        adminMenuItem.addItem(this.moduleDesignerMenuItem);
    }

    @Override
    public void onAttach(AttachEvent attachEvent) {
        super.onAttach(attachEvent);

        if(!initialised) {
            this.init();

            this.environmentButton.setText(this.bannerTextMessage);

            this.dashboardMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.DASHBOARD_READ, SecurityConstants.DASHBOARD_WRITE,
                SecurityConstants.DASHBOARD_ADMIN));

            // the same authorities SearchView lets in
            this.searchMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.SEARCH_ADMIN, SecurityConstants.SEARCH_READ, SecurityConstants.SEARCH_WRITE,
                SecurityConstants.SCHEDULER_WRITE, SecurityConstants.ALL_AUTHORITY));

            this.schedulerMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY
                , SecurityConstants.SCHEDULER_ADMIN, SecurityConstants.SCHEDULER_READ, SecurityConstants.SCHEDULER_WRITE
                , SecurityConstants.SCHEDULER_ALL_READ, SecurityConstants.SCHEDULER_ALL_WRITE, SecurityConstants.SCHEDULER_ALL_ADMIN)
                && isIkasanEnterpriseSchedulerInstance);

            // Each menu item is offered exactly to the users its view lets in (see the views' beforeEnter checks).
            this.supportMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.SYSTEM_EVENT_ADMIN, SecurityConstants.SYSTEM_EVENT_READ,
                SecurityConstants.SYSTEM_EVENT_WRITE));

            this.systemEventMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.SYSTEM_EVENT_ADMIN, SecurityConstants.SYSTEM_EVENT_READ,
                SecurityConstants.SYSTEM_EVENT_WRITE));

            this.userManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.USER_ADMINISTRATION_ADMIN, SecurityConstants.USER_ADMINISTRATION_WRITE,
                SecurityConstants.USER_ADMINISTRATION_READ));

            this.groupManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.GROUP_ADMINISTRATION_ADMIN, SecurityConstants.GROUP_ADMINISTRATION_WRITE,
                SecurityConstants.GROUP_ADMINISTRATION_READ));

            this.roleManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.ROLE_ADMINISTRATION_ADMIN, SecurityConstants.ROLE_ADMINISTRATION_READ,
                SecurityConstants.ROLE_ADMINISTRATION_WRITE));

            this.policyManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.POLICY_ADMINISTRATION_ADMIN, SecurityConstants.POLICY_ADMINISTRATION_READ,
                SecurityConstants.POLICY_ADMINISTRATION_WRITE));

            this.userDirectoryManagementMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY
                , SecurityConstants.USER_DIRECTORY_ADMIN, SecurityConstants.USER_DIRECTORY_WRITE, SecurityConstants.USER_DIRECTORY_READ));

            this.quartzSchedulerMenuItem.setVisible(hasSchedulerViewAuthority());

            this.sessionManagementMenuItem.setVisible(hasSchedulerViewAuthority());

            this.jobLockMenuItem.setVisible(hasSchedulerViewAuthority() && isIkasanEnterpriseSchedulerInstance);

            this.swaggerUI.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY));

            this.businessStreamDesignerMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY
                , SecurityConstants.BUSINESS_STREAM_ADMIN));

            // the same authorities ModuleDesignerView checks on entry
            this.moduleDesignerMenuItem.setVisible(ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY
                , SecurityConstants.MODULE_DESIGNER_ADMIN));

            this.initialised = true;
        }
    }

    /**
     * The authorities the Quartz scheduler, session management and job lock views accept (their beforeEnter checks):
     * any scheduler authority, or ALL.
     */
    private static boolean hasSchedulerViewAuthority()
    {
        return DashboardContextNavigator.hasSchedulerAuthority();
    }
}
