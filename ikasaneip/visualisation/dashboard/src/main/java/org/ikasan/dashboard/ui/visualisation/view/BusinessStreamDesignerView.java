package org.ikasan.dashboard.ui.visualisation.view;

import org.ikasan.dashboard.business.stream.link.ConnectedFlows;
import org.ikasan.dashboard.business.stream.link.FlowLinkService;
import org.ikasan.dashboard.security.SecurityUtils;
import org.ikasan.dashboard.ui.util.DashboardContextNavigator;
import org.ikasan.dashboard.ui.util.SecurityConstants;
import org.ikasan.dashboard.ui.util.ComponentSecurityVisibility;
import com.vaadin.componentfactory.Tooltip;
import com.vaadin.componentfactory.TooltipAlignment;
import com.vaadin.componentfactory.TooltipPosition;
import com.vaadin.flow.component.ClickEvent;
import com.vaadin.flow.component.ComponentEventListener;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.dnd.DragSource;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Image;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.orderedlayout.FlexLayout;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.*;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.spring.annotation.UIScope;
import org.ikasan.dashboard.ui.general.component.NotificationHelper;
import org.ikasan.dashboard.ui.general.component.TooltipHelper;
import org.ikasan.dashboard.ui.layout.IkasanAppLayout;
import org.ikasan.dashboard.ui.visualisation.actions.BusinessStreamManageFunction;
import org.ikasan.dashboard.ui.visualisation.actions.BusinessStreamOpenFunction;
import org.ikasan.dashboard.ui.visualisation.actions.BusinessStreamSaveAsFunction;
import org.ikasan.dashboard.ui.visualisation.adapter.service.ConnectedFlowsCanvasAdapter;
import org.ikasan.dashboard.ui.visualisation.component.BusinessStreamIntegratedSystemUploadDialog;
import org.ikasan.dashboard.ui.visualisation.component.ConnectionDetailsDialog;
import org.ikasan.dashboard.ui.visualisation.component.FlowSelectDialog;
import org.ikasan.dashboard.ui.visualisation.component.MessageChannelNameDialog;
import org.ikasan.dashboard.ui.visualisation.util.BusinessStreamItemTypes;
import org.ikasan.designer.Designer;
import org.ikasan.designer.ItemPallet;
import org.ikasan.designer.event.CanvasItemDoubleClickEvent;
import org.ikasan.designer.event.CanvasItemDoubleClickEventListener;
import org.ikasan.designer.event.CanvasItemRightClickEvent;
import org.ikasan.designer.event.CanvasItemRightClickEventListener;
import org.ikasan.designer.function.SaveFunction;
import org.ikasan.designer.menu.LabelContextMenu;
import org.ikasan.designer.menu.LineContextMenu;
import org.ikasan.designer.menu.ShapeContextMenu;
import org.ikasan.designer.model.CanvasAdditions;
import org.ikasan.designer.model.Figure;
import org.ikasan.designer.pallet.*;
import org.ikasan.mongo.persistence.business.stream.metadata.model.BusinessStreamMetaDataImpl;
import org.ikasan.security.service.authentication.IkasanAuthentication;
import org.ikasan.spec.metadata.model.BusinessStreamMetaData;
import org.ikasan.spec.metadata.service.BusinessStreamMetaDataService;
import org.ikasan.spec.metadata.service.ModuleMetaDataService;
import org.ikasan.spec.module.ModuleType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import javax.annotation.security.PermitAll;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;


@Route(value = "designer", layout = IkasanAppLayout.class)
@UIScope
@PageTitle("Ikasan - Designer")
@Component
@PermitAll
@PreserveOnRefresh
public class BusinessStreamDesignerView extends VerticalLayout implements BeforeEnterObserver, CanvasItemRightClickEventListener
    , CanvasItemDoubleClickEventListener, BeforeLeaveObserver, SaveFunction
{
    Logger logger = LoggerFactory.getLogger(BusinessStreamDesignerView.class);

    private boolean initialised = false;

    private Designer businessStreamDesigner;

    private FlexLayout integratedSystemPalette;

    @Autowired
    private ModuleMetaDataService moduleMetadataService;

    @Autowired
    private BusinessStreamMetaDataService<BusinessStreamMetaData> businessStreamMetaDataService;

    @Autowired
    private FlowLinkService flowLinkService;

    @Value(value = "${integrated.systems.image.path}")
    private String integratedSystemsImagePath;

    private ArrayList<Image> integratedSystems;

    private Dialog contextMenu;

    private String contextMenuFigure;

    /**
     * Constructor
     */
    public BusinessStreamDesignerView()
    {
        this.setMargin(false);
        this.setSpacing(false);

        this.getElement().getThemeList().remove("padding");

        this.setHeight("100%");
        this.setWidth("100%");
    }

    private void init()
    {
        this.integratedSystemPalette = this.createIntegratedSystemsPalette();

        businessStreamDesigner = new Designer(new BusinessStreamOpenFunction(this.businessStreamMetaDataService, this.moduleMetadataService, this.integratedSystems)
            ,this, new BusinessStreamSaveAsFunction(this.businessStreamMetaDataService),
            new BusinessStreamManageFunction(this.businessStreamMetaDataService, this.moduleMetadataService), this.integratedSystemsImagePath);

        businessStreamDesigner.addCanvasItemRightClickEventListener(this);
        businessStreamDesigner.addCanvasItemDoubleClickEventListener(this);
        businessStreamDesigner.setSizeFull();
        businessStreamDesigner.addItemPallet(new ItemPallet(getTranslation("label.general", UI.getCurrent().getLocale()), this.createGeneralPalette()));
        businessStreamDesigner.addItemPallet(new ItemPallet(getTranslation("label.integrated-systems", UI.getCurrent().getLocale()), this.integratedSystemPalette));
        businessStreamDesigner.addItemPallet(new ItemPallet(getTranslation("label.shapes", UI.getCurrent().getLocale()), this.createShapesPalette()));


        this.add(businessStreamDesigner);
    }

    private com.vaadin.flow.component.Component createGeneralPalette(){
        DesignerPalletImageItem flowImage = new DesignerPalletIconImageItem("frontend/images/flow.png", designerPalletItem -> {
            FlowSelectDialog dialog = new FlowSelectDialog(this.moduleMetadataService, ModuleType.INTEGRATION_MODULE);

            dialog.open();

            dialog.addOpenedChangeListener(dialogOpenedChangeEvent -> {
                if(!dialogOpenedChangeEvent.isOpened() && dialog.getFlow() != null) {
                    designerPalletItem.setIdentifier(new DesignerItemIdentifier(BusinessStreamItemTypes.FLOW.name(),
                        dialog.getFlow().getModuleName() + "." + dialog.getFlow().getFlowName(), UUID.randomUUID().toString()));

                    this.businessStreamDesigner.addItemToCanvas(designerPalletItem);

                    businessStreamDesigner.addLabelToItem(designerPalletItem
                        , dialog.getFlow().getModuleName() + "." + dialog.getFlow().getFlowName());

                }
            });

        }, 95, 63);
        flowImage.setWidth("30px");
        flowImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                flowImage.executeCanvasAddAction();
            }
        });
        DragSource.create(flowImage);

        Tooltip tooltip = TooltipHelper.getTooltip(flowImage,getTranslation("tooltip.ikasan-flow", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);

        DesignerPalletImageItem scheduledAgentImage = new DesignerPalletIconImageItem("frontend/images/scheduler-agent.png", designerPalletItem -> {
            FlowSelectDialog dialog = new FlowSelectDialog(this.moduleMetadataService, ModuleType.SCHEDULER_AGENT);

            dialog.open();

            dialog.addOpenedChangeListener(dialogOpenedChangeEvent -> {
                if(!dialogOpenedChangeEvent.isOpened() && dialog.getFlow() != null) {
                    designerPalletItem.setIdentifier(new DesignerItemIdentifier(BusinessStreamItemTypes.FLOW.name(),
                        dialog.getFlow().getModuleName() + "." + dialog.getFlow().getFlowName(), UUID.randomUUID().toString()));

                    this.businessStreamDesigner.addItemToCanvas(designerPalletItem);

                    businessStreamDesigner.addLabelToItem(designerPalletItem
                        , dialog.getFlow().getModuleName() + "." + dialog.getFlow().getFlowName());
                }
            });

        }, 95, 63);
        scheduledAgentImage.setWidth("30px");
        scheduledAgentImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                scheduledAgentImage.executeCanvasAddAction();
            }
        });
        DragSource.create(scheduledAgentImage);

        Tooltip scheduledAgentTooltip = TooltipHelper.getTooltip(scheduledAgentImage, getTranslation("tooltip.scheduler-agent", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);

        DesignerPalletImageItem channelImage = new DesignerPalletIconImageItem("frontend/images/message-channel.png", designerPalletItem -> {
            MessageChannelNameDialog messageChannelNameDialog =  new MessageChannelNameDialog();
            messageChannelNameDialog.open();

            messageChannelNameDialog.addOpenedChangeListener(dialogOpenedChangeEvent -> {
                if(!dialogOpenedChangeEvent.isOpened() && messageChannelNameDialog.isOkPressed()) {
                    designerPalletItem.setIdentifier(new DesignerItemIdentifier(BusinessStreamItemTypes.MESSAGE_CHANNEL.name(),
                        messageChannelNameDialog.getMessageChannelName(), UUID.randomUUID().toString()));

                    this.businessStreamDesigner.addItemToCanvas(designerPalletItem);

                    businessStreamDesigner.addLabelToItem(designerPalletItem, messageChannelNameDialog.getMessageChannelName());
                }
            });

        }, 95, 63);
        channelImage.setWidth("30px");
        channelImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                channelImage.executeCanvasAddAction();
            }
        });
        DragSource.create(channelImage);

        Tooltip channelImageTooltip = TooltipHelper.getTooltip(channelImage, getTranslation("tooltip.message-channel", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);


        DesignerPalletImageItem labelImage = new DesignerPalletLabelImageItem("frontend/images/text.png", designerPalletItem   -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(DesignerPalletItemType.LABEL.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 95, 63);
        labelImage.setWidth("20px");
        DragSource.create(labelImage);
        labelImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                labelImage.executeCanvasAddAction();
            }
        });

        Tooltip labelImageTooltip = TooltipHelper.getTooltip(labelImage, getTranslation("tooltip.text", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);

        HorizontalLayout layout = new HorizontalLayout();
        layout.add(flowImage, scheduledAgentImage, channelImage, labelImage);

        layout.add(tooltip, scheduledAgentTooltip, channelImageTooltip, labelImageTooltip);

        return layout;
    }

    private FlexLayout createIntegratedSystemsPalette() {
        DesignerPalletImageItem computerImage = new DesignerPalletIconImageItem("frontend/images/computer.png", designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(BusinessStreamItemTypes.INTEGRATED_SYSTEM.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 62, 62);

        computerImage.setWidth("35px");
        computerImage.setHeight("35px");
        computerImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                // as dragging it does: the add action gives the item its identifier before adding it
                computerImage.executeCanvasAddAction();
            }
        });
        DragSource.create(computerImage);
        computerImage.getElement().getStyle().set("margin-right", "15px");
        computerImage.getElement().getStyle().set("margin-bottom", "15px");

        FlexLayout layout = new FlexLayout();
        layout.add(computerImage);
        layout.setFlexWrap(FlexLayout.FlexWrap.WRAP);
        layout.setAlignContent(FlexLayout.ContentAlignment.START);

        try {
            this.integratedSystems = this.getIntegratedSystems();
            this.integratedSystems.forEach(item -> {
                if(item instanceof DesignerPalletImageItem) {
                    this.addItemToLayout((DesignerPalletImageItem) item, layout);
                }
            });
        }
        catch (IOException e) {
            logger.error("Could not get integrated systems", e);
            this.integratedSystems = new ArrayList<>();
        }

        DesignerPalletButtonItem palletIconItem = new DesignerPalletButtonItem(VaadinIcon.PLUS.create(), designerPalletItem -> {
        }, "35px", "35px");

        palletIconItem.getComponent().addClickListener((ComponentEventListener<ClickEvent<Button>>) imageClickEvent -> {
            BusinessStreamIntegratedSystemUploadDialog uploadDialog
                = new BusinessStreamIntegratedSystemUploadDialog(this.integratedSystemsImagePath);
            uploadDialog.open();

            uploadDialog.addOpenedChangeListener(dialogOpenedChangeEvent -> {
                if(!dialogOpenedChangeEvent.isOpened()) {
                    if(uploadDialog.isUploaded()) {
                        this.addItemToLayout(this.getImageItem(uploadDialog.getFilePath(), BusinessStreamItemTypes.INTEGRATED_SYSTEM.name())
                            , this.integratedSystemPalette);
                    }
                }
            });
        });
        palletIconItem.getComponent().getElement().getStyle().set("margin-right", "15px");
        palletIconItem.getComponent().getElement().getStyle().set("margin-bottom", "15px");
        layout.add(palletIconItem.getComponent());

        return layout;
    }

    private void addItemToLayout(DesignerPalletImageItem item, FlexLayout layout) {
        item.getComponent().setWidth("35px");
        item.getComponent().addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                item.executeCanvasAddAction();
            }
        });
        DragSource.create(item.getComponent());
        item.getComponent().getElement().getStyle().set("margin-right", "15px");
        item.getComponent().getElement().getStyle().set("margin-bottom", "15px");

        com.vaadin.flow.component.Component component = layout.getComponentAt(layout.getComponentCount()-1);
        layout.remove(component);
        layout.add(new Div(item.getComponent()));
        layout.add(component);
    }

    private com.vaadin.flow.component.Component createShapesPalette(){

        DesignerPalletImageItem rectangleImage = new DesignerPalletRectangleImageItem("frontend/images/rectangle.png", designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(DesignerPalletItemType.RECTANGLE.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 100, 100);
        rectangleImage.setWidth("30px");
        Tooltip rectangleImageTooltip = TooltipHelper.getTooltip(rectangleImage, getTranslation("tooltip.rectangle", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);
        DragSource.create(rectangleImage);
        rectangleImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                rectangleImage.executeCanvasAddAction();
            }
        });

        DesignerPalletImageItem triangleImage = new DesignerPalletTriangleImageItem("frontend/images/triangle.png", designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(DesignerPalletItemType.TRIANGLE.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 100, 100);
        triangleImage.setWidth("30px");
        Tooltip triangleImageTooltip = TooltipHelper.getTooltip(triangleImage, getTranslation("tooltip.triangle", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);
        DragSource.create(triangleImage);
        triangleImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                triangleImage.executeCanvasAddAction();
            }
        });

        DesignerPalletImageItem ovalImage = new DesignerPalletOvalImageItem("frontend/images/oval.png", designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(DesignerPalletItemType.OVAL.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 200, 100);
        ovalImage.setWidth("30px");
        Tooltip ovalImageTooltip = TooltipHelper.getTooltip(ovalImage, getTranslation("tooltip.oval", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);
        DragSource.create(ovalImage);
        ovalImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                ovalImage.executeCanvasAddAction();
            }
        });

        DesignerPalletImageItem circleImage = new DesignerPalletCircleImageItem("frontend/images/circle.png", designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(DesignerPalletItemType.CIRCLE.name(),
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, 200, 200);
        circleImage.setWidth("30px");
        Tooltip circleImageTooltip = TooltipHelper.getTooltip(circleImage, getTranslation("tooltip.circle", UI.getCurrent().getLocale())
            , TooltipPosition.BOTTOM, TooltipAlignment.BOTTOM);
        DragSource.create(circleImage);
        circleImage.addClickListener((ComponentEventListener<ClickEvent<Image>>) imageClickEvent -> {
            if(imageClickEvent.getClickCount() == 2) {
                circleImage.executeCanvasAddAction();
            }
        });


        HorizontalLayout layout = new HorizontalLayout();
        layout.add(rectangleImage, rectangleImageTooltip, triangleImage, triangleImageTooltip, ovalImage, ovalImageTooltip, circleImage, circleImageTooltip);

        return layout;
    }

    private ArrayList<Image> getIntegratedSystems() throws IOException {
        ArrayList<Image> images = new ArrayList<>();

        // without the images directory there are no integrated system images, but the designer still works
        Path directory = Paths.get(this.integratedSystemsImagePath);
        if(!Files.isDirectory(directory)) {
            logger.warn("The integrated systems image directory [{}] (integrated.systems.image.path) does not exist:"
                + " the designer offers no integrated system images", this.integratedSystemsImagePath);
            return images;
        }

        try(java.util.stream.Stream<Path> files = Files.list(directory)) {
            files.forEach(file -> {
                DesignerPalletImageItem item = getImageItem(file, BusinessStreamItemTypes.INTEGRATED_SYSTEM.name());
                if(item != null) {
                    images.add(item);
                }
            });
        }

        return images;
    }

    private DesignerPalletImageItem getImageItem(Path file, String type) {
        int width = 0;
        int height = 0;

        try {
            FileInputStream fileInputStream = new FileInputStream(file.toFile());
            BufferedImage bimg = ImageIO.read(fileInputStream);
            if(bimg == null) {
                return null;
            }
            width = bimg.getWidth();
            height = bimg.getHeight();

            if(width > 100) {
                int multiple = width / 100;

                height = height / multiple;
                width = width / multiple;
            }

            fileInputStream.close();
        }
        catch (IOException e) {
            logger.error("Could not read image [{}]", file, e);
        }

        // a diagram knows the image by the name of its file, which must be in its address: the rest of it is another on each page
        String fileName = file.getFileName().toString();
        DownloadHandler downloadHandler = DownloadHandler.fromInputStream(downloadEvent
            -> new DownloadResponse(new FileInputStream(file.toFile()), fileName, "text/plain", -1), fileName);

        DesignerPalletImageItem palletIconItem = new DesignerPalletIconImageItem(downloadHandler, designerPalletItem -> {
            designerPalletItem.setIdentifier(new DesignerItemIdentifier(type,
                DesignerItemIdentifier.NOT_APPLICABLE, UUID.randomUUID().toString()));
            this.businessStreamDesigner.addItemToCanvas(designerPalletItem);
        }, width, height);

        return palletIconItem;
    }

    @Override
    public void save(String id, String name, String description, String payload) {
        try {
            BusinessStreamMetaData businessStreamMetaData = new BusinessStreamMetaDataImpl();
            businessStreamMetaData.setName(name);
            businessStreamMetaData.setDescription(description);
            businessStreamMetaData.setId(id);
            businessStreamMetaData.setJson(payload);

            this.businessStreamMetaDataService.save(businessStreamMetaData);
        }
        catch (Exception e) {
            logger.error(String.format("An error has occurred saving business stream[%s]",name), e);
            NotificationHelper.showUserNotification(getTranslation("notification.error-saving-business-stream", UI.getCurrent().getLocale()));
            return;
        }

        NotificationHelper.showUserNotification(getTranslation("notification.business-stream-saved", UI.getCurrent().getLocale()));
    }


    @Override
    public void beforeEnter(BeforeEnterEvent beforeEnterEvent)
    {
        // the designer is for the users the menu offers it to
        if(!ComponentSecurityVisibility.hasAuthorisation(SecurityConstants.ALL_AUTHORITY, SecurityConstants.BUSINESS_STREAM_ADMIN)) {
            DashboardContextNavigator.navigateToLandingPage(beforeEnterEvent);
            return;
        }

        if(!initialised)
        {
            this.init();
            initialised = true;
        }

        this.businessStreamDesigner.restore();
    }

    @Override
    public void beforeLeave(BeforeLeaveEvent beforeLeaveEvent) {
    }


    @Override
    public void rightClickEvent(CanvasItemRightClickEvent canvasItemRightClickEvent) {
        Figure figure = canvasItemRightClickEvent.getFigure();

        // The canvas reports a right-click twice when what was clicked is selected: first the figure under the mouse, then
        // the selection, which is the group when the figure is in one. It is one menu for the user.
        if(this.contextMenu != null && this.contextMenu.isOpened()) {
            if(figure.getIdentifier().equals(this.contextMenuFigure)) {
                return;
            }
            if(ConnectedFlowsCanvasAdapter.flowName(this.contextMenuFigure).isPresent() && figure.getMembers().contains(this.contextMenuFigure)) {
                this.contextMenu.add(new ShapeContextMenu(this.businessStreamDesigner, figure, 0, 0).getChildren().toList());
                this.contextMenuFigure = figure.getIdentifier();
                return;
            }
            this.contextMenu.close();
        }

        this.createContextMenu(figure, canvasItemRightClickEvent.getClickLocationX(), canvasItemRightClickEvent.getClickLocationY())
            .ifPresent(menu -> {
                this.contextMenu = menu;
                this.contextMenuFigure = figure.getIdentifier();
                menu.open();
            });
    }

    /**
     * Create the menu for a figure, or none when there is nothing to choose for it.
     */
    private Optional<Dialog> createContextMenu(Figure figure, int x, int y) {
        if(figure.getType().equals("draw2d.Connection")) {
            return Optional.of(new LineContextMenu(this.businessStreamDesigner, figure, x, y));
        }
        if(figure.getType().equals("draw2d.shape.basic.NativeLabel")) {
            return Optional.of(new LabelContextMenu(this.businessStreamDesigner, figure, x, y));
        }

        Optional<String> flow = this.getFlowIdentifier(figure);
        Dialog menu;
        if(!figure.getType().equals("draw2d.shape.basic.Image")) {
            menu = new ShapeContextMenu(this.businessStreamDesigner, figure, x, y);
        }
        else if(flow.isPresent()) {
            menu = new Dialog();
            menu.setWidth("200px");
            menu.setLeft(x + "px");
            menu.setTop(y + "px");
        }
        else {
            return Optional.empty();
        }

        flow.ifPresent(identifier -> {
            menu.addComponentAtIndex(0, this.createAddConnectedFlowsButton(identifier, menu));
            menu.addComponentAtIndex(1, this.createConnectionDetailsButton(identifier, menu));
        });

        return Optional.of(menu);
    }

    /**
     * Get the identifier of the flow a figure stands for: the figure itself, or the one in its group, as a flow and its
     * label are grouped.
     */
    private Optional<String> getFlowIdentifier(Figure figure) {
        List<String> flows = Stream.concat(Stream.of(figure.getIdentifier()), figure.getMembers().stream())
            .filter(identifier -> ConnectedFlowsCanvasAdapter.flowName(identifier).isPresent())
            .toList();

        // of a group of several flows the user made, it is not clear which one is meant
        return flows.size() == 1 ? Optional.of(flows.get(0)) : Optional.empty();
    }

    private Button createAddConnectedFlowsButton(String flowIdentifier, Dialog menu) {
        Button button = new Button(getTranslation("button.add-connected-flows", UI.getCurrent().getLocale()), event -> {
            menu.close();
            this.addConnectedFlows(flowIdentifier);
        });
        button.setId("addConnectedFlowsButton");
        button.setWidthFull();

        return button;
    }

    private Button createConnectionDetailsButton(String flowIdentifier, Dialog menu) {
        Button button = new Button(getTranslation("button.connection-details", UI.getCurrent().getLocale()), event -> {
            menu.close();
            this.showConnectionDetails(flowIdentifier);
        });
        button.setId("connectionDetailsButton");
        button.setWidthFull();

        // the details have values of the components' configuration in them, so they are for those who may see it elsewhere
        ComponentSecurityVisibility.applySecurity(button, SecurityConstants.ALL_AUTHORITY, SecurityConstants.PLATFORM_CONFIGURATION_ADMIN,
            SecurityConstants.PLATFORM_CONFIGURATION_WRITE, SecurityConstants.PLATFORM_CONFIGURATION_READ);

        return button;
    }

    /**
     * Show why a flow is connected to others, as the modules are configured, whatever is on the canvas.
     */
    private void showConnectionDetails(String flowIdentifier) {
        String flowName = ConnectedFlowsCanvasAdapter.flowName(flowIdentifier).orElseThrow();
        try {
            this.flowLinkService.findConnectedFlows(flowName, this.accessibleModules()).ifPresentOrElse(
                connectedFlows -> new ConnectionDetailsDialog(connectedFlows, this.flowLinkService.ruleProblems()).open(),
                () -> NotificationHelper.showUserNotification(getTranslation("notification.no-connected-flows", UI.getCurrent().getLocale())));
        }
        catch (Exception e) {
            this.reportConnectedFlowsError(flowName, e);
        }
    }

    /**
     * Add the flows upstream and downstream of a flow on the canvas, with the queues, topics and file locations between
     * them.
     */
    private void addConnectedFlows(String flowIdentifier) {
        String flowName = ConnectedFlowsCanvasAdapter.flowName(flowIdentifier).orElseThrow();
        try {
            Optional<ConnectedFlows> connectedFlows = this.flowLinkService.findConnectedFlows(flowName, this.accessibleModules())
                .filter(found -> !found.isEmpty());
            if(connectedFlows.isEmpty()) {
                NotificationHelper.showUserNotification(getTranslation("notification.no-connected-flows", UI.getCurrent().getLocale()));
                return;
            }

            this.businessStreamDesigner.readJson(diagram -> this.addToCanvas(connectedFlows.get(), flowIdentifier, diagram));
        }
        catch (Exception e) {
            this.reportConnectedFlowsError(flowName, e);
        }
    }

    private void addToCanvas(ConnectedFlows connectedFlows, String flowIdentifier, String diagram) {
        try {
            CanvasAdditions additions = ConnectedFlowsCanvasAdapter.toAdditions(connectedFlows, flowIdentifier, diagram);
            if(additions.icons().isEmpty() && additions.links().isEmpty()) {
                NotificationHelper.showUserNotification(getTranslation("notification.connected-flows-on-diagram", UI.getCurrent().getLocale()));
                return;
            }

            this.businessStreamDesigner.addConnectedItems(additions);

            long flows = additions.icons().stream()
                .filter(icon -> ConnectedFlowsCanvasAdapter.flowName(icon.identifier()).isPresent())
                .count();
            String message = String.format(getTranslation("notification.connected-flows-added", UI.getCurrent().getLocale())
                , flows, additions.links().size());
            if(additions.links().stream().anyMatch(CanvasAdditions.Link::suggested)) {
                message += " " + getTranslation("notification.suggested-links-added", UI.getCurrent().getLocale());
            }
            NotificationHelper.showUserNotification(message);
        }
        catch (Exception e) {
            this.reportConnectedFlowsError(connectedFlows.start().qualifiedName(), e);
        }
    }

    private void reportConnectedFlowsError(String flowName, Exception e) {
        logger.error("Could not add the flows connected to [{}]", flowName, e);
        NotificationHelper.showErrorNotification(getTranslation("error.could-not-add-connected-flows", UI.getCurrent().getLocale()));
    }

    /**
     * The modules the user may see, by the rule the flow picker has.
     */
    private Predicate<String> accessibleModules() {
        IkasanAuthentication authentication = (IkasanAuthentication) SecurityContextHolder.getContext().getAuthentication();
        if(authentication.hasGrantedAuthority(SecurityConstants.ALL_AUTHORITY)) {
            return module -> true;
        }

        Set<String> accessible = Set.copyOf(SecurityUtils.getAccessibleModules(authentication));
        return accessible::contains;
    }

    @Override
    public void doubleClickEvent(CanvasItemDoubleClickEvent canvasItemDoubleClickEvent) {

    }
}

