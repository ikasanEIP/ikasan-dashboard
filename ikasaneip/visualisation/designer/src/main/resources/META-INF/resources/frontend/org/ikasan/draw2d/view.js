/**
 * Adds copies to the canvas as one step, so that one undo takes all of them back.
 */
PasteCommand = draw2d.command.Command.extend({

    NAME: "org.ikasan.designer.PasteCommand",

    /**
     * @param canvas the canvas
     * @param elements what to add, as it is in a stored diagram: a connection is after the icons it connects
     */
    init: function(canvas, elements) {
        this._super("Paste");
        this.canvas = canvas;
        this.elements = elements;
        this.figures = [];
    },

    canExecute: function() {
        return this.elements.length > 0;
    },

    execute: function() {
        this.elements.forEach(element => {
            let figure = new draw2d.io.json.Reader().createFigureFromType(element.type);
            if(element.source) {
                figure.setSource(this.canvas.getFigure(element.source.node).getPort(element.source.port));
                figure.setTarget(this.canvas.getFigure(element.target.node).getPort(element.target.port));
            }
            figure.setPersistentAttributes(element);
            this.canvas.add(figure);
            this.figures.push(figure);
        });
        this.group();
    },

    redo: function() {
        this.figures.forEach(figure => {
            this.canvas.add(figure);
            if(figure instanceof draw2d.Connection) {
                figure.reconnect();
            }
        });
        this.group();
    },

    undo: function() {
        this.canvas.setCurrentSelection(null);
        this.eachMember((group, figure) => group.unassignFigure(figure));
        this.figures.slice().reverse().forEach(figure => this.canvas.remove(figure));
    },

    group: function() {
        this.eachMember((group, figure) => group.assignFigure(figure));
        this.figures.filter(figure => figure.NAME === 'draw2d.shape.basic.Image').forEach(icon => {
            icon.setKeepAspectRatio(true);
            // in front, so that it can be double clicked
            icon.toFront();
        });
        this.canvas.setCurrentSelection(new draw2d.util.ArrayList(this.figures
            .filter(figure => figure.getComposite() === null && !(figure instanceof draw2d.Connection))));
    },

    eachMember: function(action) {
        this.elements.forEach((element, i) => {
            if(element.composite) {
                action(this.canvas.getFigure(element.composite), this.figures[i]);
            }
        });
    }
});

View = draw2d.Canvas.extend({

    leftMouseX:0,
    leftMouseY:0,
    rightMouseX:0,
    rightMouseY:0,

    // how far a copy is from what it was copied from
    pasteOffset:20,
    // the id of an icon of a business stream: what it is, its name and, after the last colon, a part no other icon has
    iconId:/^([A-Z_]+:.+:)[^:]+$/,

    init:function(app, id, readonly){
        let _this = this;

        this._super(id, 128000, 128000);
        this.copied = [];
        this.timesPasted = 0;
        this.grid =  new draw2d.policy.canvas.ShowGridEditPolicy(20);

        this.setScrollArea("#"+id);

        this.installEditPolicy( this.grid);
        this.installEditPolicy( new draw2d.policy.canvas.FadeoutDecorationPolicy());
        this.installEditPolicy( new draw2d.policy.canvas.SnapToGeometryEditPolicy());
        this.installEditPolicy( new draw2d.policy.canvas.SnapToCenterEditPolicy());
        this.installEditPolicy( new draw2d.policy.canvas.SnapToInBetweenEditPolicy());

        this.installEditPolicy(  new draw2d.policy.connection.DragConnectionCreatePolicy({
            createConnection: function() {
                let router = new draw2d.layout.connection.InteractiveManhattanConnectionRouter();
                let decorator = new draw2d.decoration.connection.ArrowDecorator();
                decorator.setBackgroundColor("#ffffff");

                let con =  new draw2d.Connection({
                    targetDecorator: decorator,
                    outlineColor:"#ffffff",
                    outlineStroke:1,
                    color:"#000000",
                    router: router,
                    stroke:2,
                    radius:5
                });
                return con;
            }
        }));

        let policy = new draw2d.policy.canvas.CanvasPolicy();
        policy.onClick = function(canvas, mouseX, mouseY) {
            console.log("Mouse click:" + mouseX + "," + mouseY);
            _this.setLeftMouseX(mouseX);
            _this.setLeftMouseY(mouseY);
        }

        policy.onRightMouseDown = function(canvas, mouseX, mouseY) {
            console.log("Right Mouse click:" + mouseX + "," + mouseY);
            _this.setRightMouseX(mouseX);
            _this.setRightMouseY(mouseY);
        }
        this.installEditPolicy(policy);

        if(readonly === false) {
            Mousetrap.bind(['left'], function (event) {
                var diff = _this.getZoom() < 0.5 ? 0.5 : 1;
                _this.moveSelection(-diff, 0);
                return false;
            });
            Mousetrap.bind(['up'], function (event) {
                var diff = _this.getZoom() < 0.5 ? 0.5 : 1;
                _this.moveSelection(0, -diff);
                return false;
            });
            Mousetrap.bind(['right'], function (event) {
                var diff = _this.getZoom() < 0.5 ? 0.5 : 1;
                _this.moveSelection(diff, 0);
                return false;
            });
            Mousetrap.bind(['down'], function (event) {
                var diff = _this.getZoom() < 0.5 ? 0.5 : 1;
                _this.moveSelection(0, diff);
                return false;
            });

            Mousetrap.bind(['ctrl+a', 'command+a'], $.proxy(function (event) {
                debugger;
                _this.getFigures().each((i, figure)=>{
                    figure.select(false);
                });

                return false;
            },this));


            Mousetrap.bind(['ctrl+c', 'command+c'], $.proxy(function (event) {
                this.copy();
                return false;
            }, this));

            Mousetrap.bind(['ctrl+v', 'command+v'], $.proxy(function (event) {
                this.paste()
                return false;
            }, this));

            Mousetrap.bind(['ctrl+z', 'command+z'], $.proxy(function (event) {
                this.getCommandStack().undo();
            }, this));

            Mousetrap.bind(['ctrl+y', 'command+y'], $.proxy(function (event) {
                this.getCommandStack().redo();
            }, this));
        }

        var zoom=new draw2d.policy.canvas.WheelZoomPolicy();
        this.installEditPolicy(zoom);

        var setZoom = $.proxy(function(newZoom, animate){
            var bb = this.getBoundingBox().getCenter();
            var c = $("#canvas");
            this.setZoom(newZoom);
            c.scrollTop((bb.y/newZoom- c.height()/2));
            c.scrollLeft((bb.x/newZoom- c.width()/2));
        },this);

        // Inject the ZoomIn Button and the callbacks
        //
        $("#canvas_zoom_in").on("click",function(){
            setZoom(_this.getZoom()*0.8,true);
        });

        // Inject the OneToOne Button
        //
        $("#canvas_zoom_normal").on("click",function(){
            setZoom(1.0, false);
        });

        // Inject the ZoomOut Button and the callback
        //
        $("#canvas_zoom_out").on("click",function(){
            setZoom(_this.getZoom()*1.2,true);
        });

        $('#canvas_config_grid').on('change', function (e) {
            if($(this).prop('checked')){
                _this.installEditPolicy( _this.grid);
            }
            else{
                _this.uninstallEditPolicy( _this.grid);
            }
        });

        $("#canvas_config_items").on("click",$.proxy(function(e){
            e.stopPropagation();
        },this));

        this.reset();

    },

    moveSelection:function(dx, dy) {
        let selection = this.getSelection();
        selection.each(function (i, f) {
            f.translate(dx, dy);
        });
        if(selection.getSize() > 0) {
            this.fireEvent("figure:keymove");
        }
    },

    /**
     * Puts a copy of what was copied on the canvas, each time a little further away.
     */
    paste:function() {
        if(this.copied.length === 0) {
            return;
        }

        let offset = ++this.timesPasted * this.pasteOffset;
        let ids = new Map(this.copied.map(element => {
            let icon = element.type === 'draw2d.shape.basic.Image' ? this.iconId.exec(element.id) : null;
            return [element.id, (icon === null ? "" : icon[1]) + draw2d.util.UUID.create()];
        }));
        let moved = points => points.map(point => ({x: point.x + offset, y: point.y + offset}));

        this.getCommandStack().execute(new PasteCommand(this, this.copied.map(element => {
            let copy = {...$.extend(true, {}, element), id: ids.get(element.id), x: element.x + offset, y: element.y + offset};
            if(element.composite) {
                copy.composite = ids.get(element.composite);
            }
            if(element.vertices) {
                copy.vertices = moved(element.vertices);
            }
            if(element.source) {
                copy.source.node = ids.get(element.source.node);
                copy.target.node = ids.get(element.target.node);
            }
            if(element.vertex) {
                copy.vertex = moved(element.vertex);
            }
            return copy;
        })));
    },

    /**
     * Keeps the selected figures as they are now, for paste: groups with what is in them, and the connections between the icons.
     * A job of a job plan is in its plan once, so it is not copied.
     */
    copy:function() {
        let figures = [];
        let withMembers = figure => figure instanceof draw2d.shape.composite.Group
            ? [...figure.getAssignedFigures().asArray().flatMap(withMembers), figure] : [figure];
        this.getSelection().each((i, selected) => {
            let all = withMembers(selected);
            if(all.every(figure => figure.NAME !== 'draw2d.shape.basic.Image' || this.iconId.test(figure.getId()))) {
                figures.push(...all.filter(figure => !(figure instanceof draw2d.shape.basic.Line)));
            }
        });
        let connections = this.getLines().asArray().filter(line => line instanceof draw2d.Connection
            && figures.includes(line.getSource().getParent()) && figures.includes(line.getTarget().getParent()));

        this.copied = [...figures, ...connections].map(figure => figure.getPersistentAttributes());
        // what is around the copied figures is not copied with them
        let ids = this.copied.map(element => element.id);
        this.copied.filter(element => !ids.includes(element.composite)).forEach(element => delete element.composite);
        this.timesPasted = 0;
    },

    /**
     * Deletes what the delete key deletes: groups with what is in them, and the connections of the icons, as one step.
     */
    delete:function() {
        new draw2d.policy.canvas.DefaultKeyboardPolicy().onKeyDown(this, 46, false, false);

        this.copied = [];
    },

    setCursor:function(cursor)
    {
        if(cursor!==null){
            this.html.css("cursor","url(assets/images/cursors/"+cursor+") 0 0, default");
        }
        else{
            this.html.css("cursor","default");
        }
    },


    /**
     * @method
     * Reset the view/canvas and starts with a clean and new document with default decorations
     *
     *
     */
    reset: function()
    {
        let _this = this;
        this.figures.each(function(i,f) {
            debugger;
            console.log("Deleting figure - " + f);
            let command = new draw2d.command.CommandDelete(f);
            _this.getCommandStack().execute(command);
        });
        this.clear();
    },

    setZoom:function(newZoom)
    {
        $("#canvas_zoom_normal").text((parseInt((1.0/newZoom)*100))+"%");
        this._super(newZoom);
    },

    getExtFigure: function(id){
        var figure = null;
        this.getExtFigures().each(function(i,e){
            if(e.id===id){
                figure=e;
                return false;
            }
        });
        return figure;
    },

    getExtFigures: function(){
        var figures = this.getFigures().clone();

        // the export rectangles are not part of the document itself. In this case we
        // filter them out
        //
        figures.grep(function(figure){
            return (typeof figure.isExtFigure  !=="undefined");
        });

        var lines = this.getLines().clone();
        lines.grep(function(line){
            return (typeof line.isExtFigure  !=="undefined");
        });

        figures.addAll(lines);

        return figures;
    },


    getBoundingBox: function(){
        var xCoords = [];
        var yCoords = [];
        this.getExtFigures().each(function(i,f){
            if(f instanceof shape_designer.figure.ExtPort){
                return;
            }
            var b = f.getBoundingBox();
            xCoords.push(b.x, b.x+b.w);
            yCoords.push(b.y, b.y+b.h);
        });
        var minX   = Math.min.apply(Math, xCoords);
        var minY   = Math.min.apply(Math, yCoords);
        var width  = Math.max(10,Math.max.apply(Math, xCoords)-minX);
        var height = Math.max(10,Math.max.apply(Math, yCoords)-minY);

        return new draw2d.geo.Rectangle(minX,minY,width,height);
    },

    add: function(figure, x,y){
        this._super(figure, x,y);
    },

    hideDecoration: function(){
        this.uninstallEditPolicy( this.grid);
        this.getFigures().each( function(index, figure){
            figure.unselect();
        });
    },

    showDecoration: function(){
        this.installEditPolicy( this.grid);
    },

    /**
     * @method
     * Return the width of the canvas
     *
     * @return {Number}
     **/
    getWidth: function()
    {
        return this.html.find("svg").width();
    },


    /**
     * @method
     * Return the height of the canvas.
     *
     * @return {Number}
     **/
    getHeight: function()
    {
        return this.html.find("svg").height();
    },

    centerDocument:function()
    {
        this.setZoom(1.0);
        // get the bounding box of the document and translate the complete document
        // into the center of the canvas. Scroll to the top left corner after them
        //
        var bb = this.getBoundingBox();

        var dx = (this.getWidth()/4)-(bb.x+bb.w/2);
        var dy = (this.getHeight()/4)-(bb.y+bb.h/2);

        this.getFigures().each(function(i,f){
            f.translate(dx,dy);
        });
        this.getLines().each(function(i,f){
            f.translate(dx,dy);
        });

        var center = bb.getCenter();
        var c = $("#canvas");
        c.scrollTop((center.y- c.height()/2));
        c.scrollLeft((center.x- c.width()/2));
    },

    getLeftMouseX: function()
    {
        return this.leftMouseX;
    },

    getLeftMouseY: function()
    {
        return this.leftMouseY;
    },

    getRightMouseX: function()
    {
        return this.rightMouseX;
    },

    getRightMouseY: function()
    {
        return this.rightMouseY;
    },

    setLeftMouseX: function(x)
    {
        this.leftMouseX = x;
    },

    setLeftMouseY: function(y)
    {
        this.leftMouseY = y;
    },

    setRightMouseX: function(x)
    {
        this.rightMouseX = x;
    },

    setRightMouseY: function(y)
    {
        this.rightMouseY = y;
    }

});