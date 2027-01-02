package irstudio.core.editor.map;

import irstudio.core.editor.map.ui.BottomToolBarUi;
import irstudio.core.editor.map.elevation.ElevationProfileController;
import irstudio.core.editor.map.elevation.ElevationProfileModel;
import irstudio.core.editor.map.elevation.ElevationProfileRenderer;
import irstudio.core.editor.map.elevation.ElevationWarningAnalyzer;
import irstudio.core.editor.map.elevation.ElevationWarningScreen;
import irstudio.core.editor.map.ui.GuideInspectorUi;
import irstudio.core.editor.map.math.GuideSnapEngine;
import irstudio.core.editor.map.tool.KeyHandleRotateController;
import irstudio.core.editor.map.render.MapDraw2D;
import irstudio.core.editor.map.math.MapGeometryCache;
import irstudio.core.editor.map.tool.MapKeyboardController;
import irstudio.core.editor.map.render.MeasureGuideRenderer;
import irstudio.core.editor.map.ui.MultiNodeInspectorUi;
import irstudio.core.editor.map.render.NodeSelectionRenderer;
import irstudio.core.editor.map.tool.PenToolController;
import irstudio.core.editor.map.ui.PresetsPopoverUi;
import irstudio.core.editor.map.tool.SelectToolController;
import irstudio.core.editor.map.ui.SingleNodeInspectorUi;
import irstudio.core.editor.map.render.SnapOverlayRenderer;
import irstudio.core.editor.map.tool.SwitchAndGuideToolController;
import irstudio.core.editor.map.render.TerrainGridRenderer;
import irstudio.core.editor.map.render.ToolHoverRenderer;
import irstudio.core.editor.map.ui.TopMenuBarUi;
import irstudio.core.editor.map.math.TrackCurveMath;
import irstudio.core.editor.map.render.TrackLayerRenderer;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.client.IClientAdapter;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IGuiWidget;
import irstudio.core.adapters.gui.IScreen;
import irstudio.core.adapters.gui.IScreenHost;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.rail.IRailAdapter;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiScale;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import irstudio.core.net.GraphCommitService;

import java.util.List;
import java.util.Objects;

/**
 * Interactive 2D top-down track CAD screen with Figma-style tool modes:
 * - [V] Select (free-form cursor): select/drag nodes, drag Bézier handles, weld endpoints
 * - [P] Pen (draw & connect): place/extend tracks, click any node to connect two isolated tracks
 * - [S] Switch / Split: click straight edges for switches, click curves to split smoothly
 */
public class TrackMapScreen implements IScreen {
    public enum ToolMode {
        SELECT,
        PEN,
        SWITCH,
        RULER,
        PROTRACTOR
    }

    public enum TopMenu {
        NONE,
        EDIT,
        VIEW,
        SNAP,
        TRACK
    }

    public enum PenMode {
        STRAIGHT("Line"),
        ARC("Arc"),
        CURVE("Curve"),
        S_CURVE("S-Curve");

        final String label;

        PenMode(String label) {
            this.label = label;
        }
    }

    public enum AngleMode {
        CENTER,
        EDGE_ARC
    }

    private final MapCamera camera;
    public static final int TOP_BAR_H = 26;
    private static final int BOTTOM_BAR_H = 26;
    private static final int RULER_SIZE = 12;
    private static final double[] GRID_STEPS = {1.0, 0.5, 4.0, 8.0, 16.0, 0.0};

    private static final int COLOR_BG = 0xFF1F262E;

    public ToolMode toolMode = ToolMode.SELECT;
    public PenMode penMode = PenMode.STRAIGHT;
    public AngleMode angleMode = AngleMode.CENTER;

    private enum ElevationMode {
        SURFACE, // Free-flowing: every new/dragged node follows local ground surface Y
        CHAIN,   // Starts at ground surface for new chains, keeps connected chains flat
        FIXED    // Fixated Y: locks a single elevation for ALL new/dragged nodes & presets
    }

    private ElevationMode elevationMode = ElevationMode.SURFACE;
    private double fixedTrackY = Double.NaN;
    private boolean showDimensions = true;
    private int gridStepIndex = 0;
    private double gridStep = GRID_STEPS[0];

    private TrackSnapEngine.HandleGuideSnap activeHandleSnap = null;
    private IVec3d activeHandleOrigin = null;
    private double activeHandleLen = 0.0;
    private boolean isPanning = false;
    private int panButton = -1;
    private boolean spaceHeld = false;
    private double panLastX;
    private double panLastZ;
    private double panStartMouseX;
    private double panStartMouseY;
    private boolean panMoved = false;

    private TrackEdge hoveredEdge = null;

    private double lastMouseX;
    private double lastMouseY;

    private String toastText = null;
    private long toastExpireMs = 0L;

    private final IMathAdapter math;
    private final IGuiAdapter gui;
    private final IClientAdapter client;
    private final IRailAdapter rail;
    private IScreenHost host;
    private IFont font;
    public int width;
    public int height;
    private final TrackGraphSession session;
    private final MeasureGuideStore guides;
    private final MapDraw2D draw2d;
    private final TrackCurveMath curveMath;
    private final MapGeometryCache geomCache;
    private final TrackSnapEngine trackSnap;
    private final GuideSnapEngine guideSnap;
    private final ElevationProfileModel profileModel = new ElevationProfileModel();
    private final ElevationProfileRenderer profileRenderer;
    private final ElevationProfileController profileController;
    private final TerrainGridRenderer terrainGridRenderer;
    private final TrackLayerRenderer trackLayerRenderer;
    private final MeasureGuideRenderer measureGuideRenderer;
    private final SnapOverlayRenderer snapOverlayRenderer;
    private final PresetsPopoverUi presetsUi;
    private final SingleNodeInspectorUi singleInspUi;
    private final MultiNodeInspectorUi multiInspUi;
    private final GuideInspectorUi guideInspUi;
    private final KeyHandleRotateController keyRotateController;
    private final NodeSelectionRenderer nodeSelectionRenderer;
    private final MapKeyboardController keyboardController;
    private final TopMenuBarUi topMenuBarUi;
    private final BottomToolBarUi bottomToolBarUi;
    public final SelectToolController selectTool;
    public final PenToolController penTool;
    public final SwitchAndGuideToolController guideTool;
    private final ToolHoverRenderer toolHoverRenderer;

    public TrackMapScreen(IMathAdapter math, IGuiAdapter gui, IClientAdapter client, IRailAdapter rail) {
        this(math, gui, client, rail, TrackGraphSession.get(), MeasureGuideStore.get());
    }

    public TrackMapScreen(IMathAdapter math, IGuiAdapter gui, IClientAdapter client, IRailAdapter rail, TrackGraphSession session, MeasureGuideStore guides) {
        this.math = Objects.requireNonNull(math, "math");
        this.gui = Objects.requireNonNull(gui, "gui");
        this.client = Objects.requireNonNull(client, "client");
        this.rail = Objects.requireNonNull(rail, "rail");
        this.camera = new MapCamera(this.gui.getGameDirectory());
        this.session = Objects.requireNonNull(session, "session");
        this.guides = Objects.requireNonNull(guides, "guides");
        this.draw2d = new MapDraw2D(this.camera, this.math);
        this.curveMath = new TrackCurveMath(this.math);
        this.geomCache = new MapGeometryCache(this.math, this.curveMath);
        this.trackSnap = new TrackSnapEngine(this.math, this.gui, this.camera);
        this.guideSnap = new GuideSnapEngine(this.math, this.gui, this.camera, this.trackSnap);
        this.profileRenderer = new ElevationProfileRenderer(this.math, this.camera, this.geomCache, this.profileModel);
        this.profileController = new ElevationProfileController(this.profileModel, this.gui, this::showToast, this::sampleSurfaceTrackY);
        this.terrainGridRenderer = new TerrainGridRenderer(this.math, this.client, this.camera, this.draw2d);
        this.trackLayerRenderer = new TrackLayerRenderer(this.math, this.camera, this.draw2d, this.geomCache);
        this.measureGuideRenderer = new MeasureGuideRenderer(this.math, this.camera, this.draw2d);
        this.snapOverlayRenderer = new SnapOverlayRenderer(this.math, this.camera, this.draw2d, this.trackSnap);
        this.presetsUi = new PresetsPopoverUi(this);
        this.singleInspUi = new SingleNodeInspectorUi(this);
        this.multiInspUi = new MultiNodeInspectorUi(this);
        this.guideInspUi = new GuideInspectorUi(this);
        this.keyRotateController = new KeyHandleRotateController(this, this.math, this.camera, this.draw2d, this.trackSnap);
        this.nodeSelectionRenderer = new NodeSelectionRenderer(this.math, this.gui, this.camera, this.draw2d, this.snapOverlayRenderer);
        this.keyboardController = new MapKeyboardController(this);
        this.topMenuBarUi = new TopMenuBarUi(this);
        this.bottomToolBarUi = new BottomToolBarUi(this);
        this.selectTool = new SelectToolController(this, this.math, this.camera, this.trackSnap, this.nodeSelectionRenderer);
        this.penTool = new PenToolController(this, this.math, this.client, this.camera, this.guides, this.curveMath, this.trackSnap);
        this.guideTool = new SwitchAndGuideToolController(this, this.math, this.camera, this.guideSnap);
        this.toolHoverRenderer = new ToolHoverRenderer(this, this.math, this.camera, this.draw2d,
                this.curveMath, this.trackSnap, this.guideSnap, this.trackLayerRenderer);
        centerOnPlayer();
        MapRegionCache.get().markLoadedChunksForRefresh();
    }

    public void togglePresets() {
        setPresetsOpen(!presetsUi.isOpen());
    }

    public void closePresetsIfOpen() {
        if (presetsUi.isOpen()) {
            presetsUi.setOpen(false);
        }
    }

    public void clearPendingRulerStart() {
        guideTool.clearPendingRuler();
    }

    public void clearPendingProtractors() {
        guideTool.clearPendingProtractors();
    }

    public void toggleDimensions() {
        showDimensions = !showDimensions;
    }

    public void setLastMousePos(double x, double y) {
        this.lastMouseX = x;
        this.lastMouseY = y;
    }

    public void setSpaceHeld(boolean held) {
        this.spaceHeld = held;
    }

    public boolean isPenTool() {
        return toolMode == ToolMode.PEN;
    }

    public boolean isProtractorTool() {
        return toolMode == ToolMode.PROTRACTOR;
    }

    public void onKeyRotateStarted() {
        unfocusAllInputs();
        selectTool.clearHandleDrag();
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
    }

    public void onKeyRotateEnded() {
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        singleInspUi.invalidateY();
    }

    public void setActiveHandleFeedback(TrackSnapEngine.HandleGuideSnap snap, IVec3d origin, double len) {
        this.activeHandleSnap = snap;
        this.activeHandleOrigin = origin;
        this.activeHandleLen = len;
    }

    public void startPan(double mx, double my, int button) {
        this.isPanning = true;
        this.panButton = button;
        this.panMoved = false;
        this.panStartMouseX = mx;
        this.panStartMouseY = my;
        this.panLastX = mx;
        this.panLastZ = my;
    }

    public void startKeyRotate(TrackGraphSession session) {
        keyRotateController.start(session, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H, this.lastMouseX, this.lastMouseY);
    }

    public void handleEscape(TrackGraphSession session) {
        if (selectTool.cancelScaleDragIfActive(session)) {
            return;
        } else if (penTool.handleEscape()) {
            return;
        } else if (guideTool.handleEscape()) {
            return;
        } else if (selectTool.cancelBoxOrGroupDragIfActive(session)) {
            return;
        } else if (topMenuBarUi.openMenu() != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        } else if (presetsUi.isOpen()) {
            setPresetsOpen(false);
        } else if (session.getSelectedCount() > 0) {
            session.startNewChain();
        } else if (toolMode != ToolMode.SELECT) {
            setToolMode(ToolMode.SELECT);
        } else {
            this.onClose();
        }
    }

    @Override
    public String getTitle() {
        return "IR Track Studio — 2D Map";
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    @Override
    public void resize(int width, int height) {
        if (this.host != null) {
            this.host.resize(width, height);
        }
    }

    public IGuiAdapter gui() {
        return gui;
    }

    public IRailAdapter rail() {
        return rail;
    }

    public <T extends IGuiWidget> T addUiWidget(T widget) {
        return host.addRenderableWidget(widget);
    }

    public MapCamera camera() {
        return camera;
    }

    public double gridStep() {
        return gridStep;
    }

    public void setSelectTool() {
        setToolMode(ToolMode.SELECT);
    }

    public void onPresetsToggled(boolean open) {
        if (open && topMenuBarUi.openMenu() != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        bottomToolBarUi.setPresetsButtonOpen(open);
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    public void onFixedYEdited(double clamped) {
        if (elevationMode == ElevationMode.FIXED) {
            fixedTrackY = clamped;
            topMenuBarUi.setElevationLabel(elevationModeLabel());
        }
    }

    public void invalidateSingleInspectorY() {
        singleInspUi.invalidateY();
    }

    public void invalidateMultiInspectorY() {
        multiInspUi.invalidateY();
    }

    @Override
    public void removed() {
        this.spaceHeld = false;
        this.isPanning = false;
        this.panButton = -1;
        penTool.resetDrawingState();
        MapRegionCache.get().flushDirtyToDisk();
    }

    private String viewRotLabel() {
        return camera.orientationLabel();
    }

    public void centerOnPlayer() {
        if (client.hasPlayer()) {
            camera.setCenter(client.getPlayerX(), client.getPlayerZ());
        }
    }

    public IVec3d screenDeltaToWorld(double screenDx, double screenDz) {
        switch (camera.quarterTurns()) {
            case 1: return math.vec3d(-screenDz, 0.0, screenDx);
            case 2: return math.vec3d(-screenDx, 0.0, -screenDz);
            case 3: return math.vec3d(screenDz, 0.0, -screenDx);
            default: return math.vec3d(screenDx, 0.0, screenDz);
        }
    }

    public void resetPendingGuidePlacement() {
        guideTool.resetPendingPlacement();
    }

    private boolean isAngleBarVisible() {
        return toolMode == ToolMode.PROTRACTOR && !presetsUi.isOpen();
    }

    public void setAngleMode(AngleMode mode) {
        this.angleMode = mode;
        resetPendingGuidePlacement();
        syncAngleModeWidgets();
        showToast(mode == AngleMode.EDGE_ARC
                ? "Angle: Edge Arc (click Edge → pull Center → sweep Arc)"
                : "Angle: Center (click Center → Base → Ray)");
    }

    private void syncAngleModeWidgets() {
        bottomToolBarUi.syncAngleModeWidgets(isAngleBarVisible(), angleMode);
    }

    private boolean isPenBarVisible() {
        return toolMode == ToolMode.PEN && !presetsUi.isOpen();
    }

    public void setPenMode(PenMode mode) {
        this.penMode = mode;
        penTool.resetDrawingState();
        syncPenModeWidgets();
        String hint;
        switch (mode) {
            case STRAIGHT: hint = "Pen: Line (straight — Alt for free angle)"; break;
            case ARC: hint = "Pen: Arc (circular arc — press R to rotate start yaw)"; break;
            case CURVE: hint = "Pen: Curve (click & drag to pull Bézier handle)"; break;
            case S_CURVE: hint = "Pen: S-Curve (parallel offset transition)"; break;
            default: hint = ""; break;
        }
        showToast(hint);
    }

    public void cyclePenMode() {
        PenMode[] vals = PenMode.values();
        setPenMode(vals[(penMode.ordinal() + 1) % vals.length]);
    }

    public void togglePenSingleStructure() {
        penTool.toggleSingleStructure();
    }

    public void syncPenModeWidgets() {
        bottomToolBarUi.syncPenModeWidgets(isPenBarVisible(), penMode, penTool.penSingleStructure);
    }

    public void setToolMode(ToolMode mode) {
        this.toolMode = mode;
        if (keyRotateController.isActive()) {
            keyRotateController.confirm(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);
        }
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        this.hoveredEdge = null;
        this.profileModel.cancelDrag();
        this.profileModel.profDragUndoPushed = false;
        this.profileModel.profDragSnappedGround = false;
        selectTool.resetAll();
        resetPendingGuidePlacement();
        penTool.resetDrawingState();
        if (mode != ToolMode.PEN) {
            penTool.clearStartCustomHandleLen();
        }
        updateToolLabels();
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    public void showToast(String msg) {
        this.toastText = msg;
        this.toastExpireMs = System.currentTimeMillis() + 2500L;
    }

    public void copySelectionWithToast() {
        int n = TrackGraphSession.get().copySelected();
        if (n > 0) {
            showToast("Copied " + n + " node(s) — Ctrl+V to paste");
        } else {
            showToast("Select nodes first to copy");
        }
    }

    public void pasteClipboardAt(boolean atCursor) {
        TrackGraphSession session = TrackGraphSession.get();
        double tx;
        double tz;
        if (atCursor && lastMouseY >= TOP_BAR_H && lastMouseY < this.height - BOTTOM_BAR_H) {
            tx = screenToWorldX(lastMouseX, lastMouseY);
            tz = screenToWorldZ(lastMouseX, lastMouseY);
        } else {
            tx = camera.centerX();
            tz = camera.centerZ();
        }
        double ty = resolvePlacementY(snap(tx), snap(tz), session);
        TrackGraphSession.PasteResult res = session.pasteAt(math.vec3d(tx, ty, tz), gridStep);
        if (res.nodesPasted() > 0) {
            setToolMode(ToolMode.SELECT);
            showToast("Pasted " + res.nodesPasted() + " node(s), " + res.edgesPasted() + " edge(s)"
                    + (res.edgeLimitHit() ? " [edge limit!]" : ""));
        } else {
            showToast("Clipboard empty — press Ctrl+C first");
        }
    }

    public void duplicateSelectionWithToast() {
        TrackGraphSession session = TrackGraphSession.get();
        IVec3d off = screenDeltaToWorld(4.0, 0.0);
        TrackGraphSession.PasteResult res = session.duplicateSelected(off.x(), off.z());
        if (res.nodesPasted() > 0) {
            setToolMode(ToolMode.SELECT);
            showToast("Duplicated " + res.nodesPasted() + " node(s), " + res.edgesPasted() + " edge(s)"
                    + (res.edgeLimitHit() ? " [edge limit!]" : ""));
        } else {
            showToast("Select nodes first to duplicate");
        }
    }

    private void updateToolLabels() {
        bottomToolBarUi.updateToolLabels(toolMode);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        // Disable MC 1.21.1's Gaussian blur and dark wash so the map stays razor-sharp.
    }

    private void setPresetsOpen(boolean open) {
        presetsUi.setOpen(open);
    }

    private void setOpenTopMenu(TopMenu menu) {
        topMenuBarUi.setOpenMenu(menu, this.width, TOP_BAR_H);
    }

    private void toggleTopMenu(TopMenu menu) {
        topMenuBarUi.toggleMenu(menu, this.width, TOP_BAR_H);
    }

    @Override
    public void init(IScreenHost host, int width, int height) {
        this.host = host;
        this.font = host.font();
        StudioGuiScale.applyForScreen(host);
        this.width = host.width();
        this.height = host.height();
        camera.setViewport(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);

        topMenuBarUi.initTopBar(this.width, this.font);
        bottomToolBarUi.init(this.width, this.height, BOTTOM_BAR_H, this.font, presetsUi.isOpen());
        syncPenModeWidgets();
        syncAngleModeWidgets();
        updateToolLabels();

        presetsUi.init(this.width, this.height, BOTTOM_BAR_H, 18, this.font);
        singleInspUi.init(TOP_BAR_H, RULER_SIZE, this.font);
        multiInspUi.init(this.width, TOP_BAR_H, RULER_SIZE, this.font);
        guideInspUi.init(this.width, this.height, BOTTOM_BAR_H, this.font);
        topMenuBarUi.initDropdowns(this.width, TOP_BAR_H);
    }

    public void cycleMapViewMode() {
        MapRegionCache.MapViewMode next = MapRegionCache.get().cycleViewMode();
        topMenuBarUi.setMapModeLabel("Map: " + next.label);
        String hint;
        switch (next) {
            case TOPO: hint = "Map: Topo (Hillshade + 5m/10m Contours + Water Depth)"; break;
            case CUT_FILL: hint = "Map: Cut/Fill Heatmap (vs Track Y)"; break;
            case FLAT: hint = "Map: Flat Satellite"; break;
            default: hint = ""; break;
        }
        showToast(hint);
    }

    private int resolveReferenceTrackY(TrackGraphSession session) {
        if (elevationMode == ElevationMode.FIXED) {
            return (int) Math.floor(getEffectiveFixedY());
        }
        TrackNode sel = session.getNode(session.getSelectedNodeId());
        if (sel != null) {
            return (int) Math.floor(sel.pos.y());
        }
        for (TrackNode n : session.getNodes()) {
            return (int) Math.floor(n.pos.y());
        }
        return (int) Math.floor(sampleSurfaceTrackY(camera.centerX(), camera.centerZ()));
    }

    public void cycleGridStep() {
        gridStepIndex = (gridStepIndex + 1) % GRID_STEPS.length;
        gridStep = GRID_STEPS[gridStepIndex];
        topMenuBarUi.setGridLabel(gridLabel());
        showToast("Snap " + gridLabel());
    }

    private double sampleSurfaceTrackY(double wx, double wz) {
        double fallback = client.hasPlayer() ? client.getPlayerY() : 64.0;
        return MapRegionCache.get().getTrackY((int) Math.floor(wx), (int) Math.floor(wz), fallback);
    }

    private double getEffectiveFixedY() {
        return Double.isFinite(fixedTrackY) ? fixedTrackY : sampleSurfaceTrackY(camera.centerX(), camera.centerZ());
    }

    public String elevationModeLabel() {
        switch (elevationMode) {
            case SURFACE: return "Elevation: Surface";
            case CHAIN: return "Elevation: Chain";
            case FIXED: return String.format("Elevation: Fix %.0f", getEffectiveFixedY());
            default: return "";
        }
    }

    private String shortElevationSummary() {
        switch (elevationMode) {
            case SURFACE: return "Y:Surf";
            case CHAIN: return "Y:Chain";
            case FIXED: return String.format("Y:%.0f", getEffectiveFixedY());
            default: return "";
        }
    }

    public String gradeLabel() {
        switch (TrackGraphSession.get().getGradeMode()) {
            case OFF: return "Grading: OFF";
            case SLOPE_1_1: return "Grading: 1:1";
            case SLOPE_1_2: return "Grading: 1:2";
            default: return "Grading: OFF";
        }
    }

    public String uiScaleMenuLabel() {
        if (StudioGuiScale.getMode() == 0) {
            return "GUI Scale: Auto";
        }
        return "GUI Scale: " + StudioGuiScale.resolveEffectiveScale() + "x";
    }

    public void cycleStudioGuiScale() {
        double oldScale = gui.getGuiScale();
        StudioGuiScale.cycleMode();
        int newScale = StudioGuiScale.applyToWindow();
        if (oldScale > 0.0 && newScale > 0) {
            camera.scaleZoom(oldScale / newScale);
        }
        this.resize(gui.getGuiScaledWidth(), gui.getGuiScaledHeight());
        showToast(StudioGuiScale.toastLabel());
    }

    public void cycleElevationMode() {
        TrackGraphSession session = TrackGraphSession.get();
        switch (elevationMode) {
            case SURFACE:
                elevationMode = ElevationMode.CHAIN;
                break;
            case CHAIN: {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                if (sel != null) {
                    fixedTrackY = sel.pos.y();
                } else if (!Double.isFinite(fixedTrackY)) {
                    fixedTrackY = sampleSurfaceTrackY(camera.centerX(), camera.centerZ());
                }
                elevationMode = ElevationMode.FIXED;
                break;
            }
            case FIXED:
                elevationMode = ElevationMode.SURFACE;
                break;
        }
        topMenuBarUi.setElevationLabel(elevationModeLabel());
        String hint;
        switch (elevationMode) {
            case SURFACE: hint = "Elevation: Surface (free-flowing terrain height)"; break;
            case CHAIN: hint = "Elevation: Chain (new chains start on surface, stay flat)"; break;
            case FIXED: hint = String.format("Elevation: Fixed at Y %.1f (Shift+Lock levels all)", getEffectiveFixedY()); break;
            default: hint = ""; break;
        }
        showToast(hint);
    }

    public void lockFixedYAt(double targetY, boolean alsoLevelAll) {
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        fixedTrackY = clamped;
        elevationMode = ElevationMode.FIXED;
        if (alsoLevelAll) {
            TrackGraphSession.get().setAllNodesY(clamped);
            singleInspUi.invalidateY();
            multiInspUi.invalidateY();
        }
        topMenuBarUi.setElevationLabel(elevationModeLabel());
        showToast(alsoLevelAll
                ? String.format("Locked & leveled all nodes to Y %.1f", clamped)
                : String.format("Locked elevation at Y %.1f", clamped));
    }

    public void snapSelectedToGround() {
        TrackGraphSession session = TrackGraphSession.get();
        boolean ok = session.snapSelectedNodesToGround(this::sampleSurfaceTrackY);
        if (ok) {
            singleInspUi.invalidateY();
            multiInspUi.invalidateY();
            TrackNode sel = session.getNode(session.getSelectedNodeId());
            if (sel != null && session.getSelectedCount() == 1) {
                showToast(String.format("Snapped to surface Y: %.1f", sel.pos.y()));
            } else {
                showToast("Snapped selection to surface Y");
            }
        }
    }

    public void snapAllToSurface() {
        boolean ok = TrackGraphSession.get().snapAllNodesToGround(this::sampleSurfaceTrackY);
        if (ok) {
            singleInspUi.invalidateY();
            multiInspUi.invalidateY();
            showToast("Snapped all nodes to terrain surface");
        }
    }

    private void unfocusAllInputs() {
        singleInspUi.unfocus();
        multiInspUi.unfocus();
        presetsUi.unfocus();
        guideInspUi.unfocus();
    }

    private boolean topMenuOverlapsLeftInspector() {
        return topMenuBarUi.overlapsLeftInspector(singleInspUi.rightEdge());
    }

    private boolean isGuideCardVisible(TrackGraphSession session) {
        return guideInspUi.isVisible(presetsUi.isOpen());
    }

    public void syncInspectorWidgets(TrackGraphSession session) {
        boolean multi = session.hasMultiSelection();
        TrackNode sel = session.getNode(session.getSelectedNodeId());
        boolean single = !multi && sel != null && !topMenuOverlapsLeftInspector();
        singleInspUi.sync(session, sel, single);
        guideInspUi.sync(isGuideCardVisible(session));
        multiInspUi.sync(session, multi);
    }

    public String dimsLabel() {
        return showDimensions ? "Dimensions: ON" : "Dimensions: OFF";
    }

    public double resolvePresetY(double cx, double cz) {
        if (elevationMode == ElevationMode.FIXED) {
            return getEffectiveFixedY();
        }
        return sampleSurfaceTrackY(cx, cz);
    }

    public String gridLabel() {
        if (gridStep <= 0.0) {
            return "Grid: OFF";
        }
        if (gridStep == 0.5) {
            return "Grid: 0.5m";
        }
        return String.format("Grid: %.0fm", gridStep);
    }

    public void fitViewToGraph() {
        TrackGraphSession session = TrackGraphSession.get();
        double gauge = session.getBaseSettings().gauge().value();
        double[] bounds = geomCache.computeGraphBounds(session, gauge);
        if (bounds == null) {
            centerOnPlayer();
            camera.setPixelsPerBlock(10.0);
            showToast("Centered on player");
            return;
        }
        camera.fitBounds(bounds[0], bounds[1], bounds[2], bounds[3]);
        double spanX = Math.max(0.0, bounds[1] - bounds[0]);
        double spanZ = Math.max(0.0, bounds[3] - bounds[2]);
        if (spanX < 1.0 && spanZ < 1.0) {
            showToast("Centered on graph");
            return;
        }
        showToast(String.format("Fit view (%.0f×%.0fm)", spanX, spanZ));
    }

    @Override
    public void render(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        this.lastMouseX = mouseX;
        this.lastMouseY = mouseY;
        gg.fill(0, 0, this.width, this.height, COLOR_BG);

        int mapTop = TOP_BAR_H;
        int mapBottom = this.height - BOTTOM_BAR_H;

        gg.enableScissor(0, mapTop, this.width, mapBottom);

        // Compute world bounds across all 4 rotated viewport corners first (for streaming & culling)
        double c1x = screenToWorldX(0, mapTop);
        double c1z = screenToWorldZ(0, mapTop);
        double c2x = screenToWorldX(this.width, mapTop);
        double c2z = screenToWorldZ(this.width, mapTop);
        double c3x = screenToWorldX(0, mapBottom);
        double c3z = screenToWorldZ(0, mapBottom);
        double c4x = screenToWorldX(this.width, mapBottom);
        double c4z = screenToWorldZ(this.width, mapBottom);

        double viewMinX = Math.min(Math.min(c1x, c2x), Math.min(c3x, c4x));
        double viewMaxX = Math.max(Math.max(c1x, c2x), Math.max(c3x, c4x));
        double viewMinZ = Math.min(Math.min(c1z, c2z), Math.min(c3z, c4z));
        double viewMaxZ = Math.max(Math.max(c1z, c2z), Math.max(c3z, c4z));
        double cullPad = Math.max(4.0, 24.0 / camera.pixelsPerBlock());

        // 1. Streamed 256×256 region-tile GPU quads (nearest-neighbor crisp blocks)
        TrackGraphSession session = TrackGraphSession.get();
        int refTrackY = resolveReferenceTrackY(session);
        MapRegionCache regionCache = MapRegionCache.get();
        terrainGridRenderer.drawTerrainTiles(gg, regionCache, refTrackY, viewMinX, viewMaxX, viewMinZ, viewMaxZ);

        // 2. Adaptive grid lines (O(screen) instead of O(world blocks))
        terrainGridRenderer.drawAdaptiveGrid(gg, this.width, mapTop, mapBottom, viewMinX, viewMaxX, viewMinZ, viewMaxZ);

        // 2b. Update E-key handle rotation BEFORE ensureGeometryCache so curves rebuild on the exact same frame
        keyRotateController.update(session, mouseX, mouseY, isPanning, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);

        // 3. Draw cached edges with viewport AABB culling & 4-tier zoom LOD
        double gauge = session.getBaseSettings().gauge().value();
        double gaugeScale = session.getBaseSettings().gauge().scale();
        geomCache.ensure(session, gauge);

        boolean isMultiEarly = session.hasMultiSelection();
        TrackNode inspNodeEarly = isMultiEarly ? null : session.getNode(session.getSelectedNodeId());
        boolean overOverlayEarly = bottomToolBarUi.isPointInsidePenBar(mouseX, mouseY, isPenBarVisible())
                || bottomToolBarUi.isPointInsideAngleBar(mouseX, mouseY, isAngleBarVisible())
                || presetsUi.isPointInside(mouseX, mouseY)
                || topMenuBarUi.isPointInsideMenu(mouseX, mouseY)
                || (inspNodeEarly != null && !topMenuOverlapsLeftInspector() && singleInspUi.isPointInside(mouseX, mouseY))
                || guideInspUi.isPointInside(mouseX, mouseY, presetsUi.isOpen())
                || (isMultiEarly && multiInspUi.isPointInside(mouseX, mouseY))
                || profileModel.isPointInside(mouseX, mouseY);

        hoveredEdge = null;
        if (toolMode == ToolMode.SELECT && !isPanning && !spaceHeld
                && !selectTool.isInteracting() && !keyRotateController.isActive()
                && mouseY >= mapTop && mouseY < mapBottom && !overOverlayEarly) {
            double hWX = screenToWorldX(mouseX, mouseY);
            double hWZ = screenToWorldZ(mouseX, mouseY);
            IVec3d hRaw = math.vec3d(hWX, resolvePlacementY(snap(hWX), snap(hWZ), session), hWZ);
            double hPick = Math.max(1.0, 12.0 / camera.pixelsPerBlock());
            if (session.findNearestHandle(hRaw, hPick) == null && session.findNearestNode(hRaw, hPick) == null) {
                hoveredEdge = session.findNearestEdge(hRaw, hPick);
            }
        }

        double cullMinX = viewMinX - cullPad;
        double cullMaxX = viewMaxX + cullPad;
        double cullMinZ = viewMinZ - cullPad;
        double cullMaxZ = viewMaxZ + cullPad;
        trackLayerRenderer.drawEdgesAndDimensions(
                gg, this.font, session, hoveredEdge,
                cullMinX, cullMaxX, cullMinZ, cullMaxZ,
                gauge, gaugeScale, this.width, mapTop, mapBottom, showDimensions
        );

        nodeSelectionRenderer.drawBezierHandles(gg, session);
        keyRotateController.renderDial(gg, this.font, session, activeHandleSnap);
        if (selectTool.draggingHandle != null || keyRotateController.isActive() || (penTool.penDraggingCurve && penTool.penCurveDragged)) {
            nodeSelectionRenderer.drawHandleSightRay(gg, this.font, activeHandleSnap, activeHandleOrigin, activeHandleLen);
        }
        // 6. Mode-specific hover cues
        trackSnap.clearGuides();
        double rawWX = screenToWorldX(mouseX, mouseY);
        double rawWZ = screenToWorldZ(mouseX, mouseY);
        double baseY = resolvePlacementY(snap(rawWX), snap(rawWZ), session);
        TrackNode penAnchor = (toolMode == ToolMode.PEN) ? session.getNode(session.getSelectedNodeId()) : null;
        int penExclude = (penAnchor != null) ? penAnchor.id : -1;
        boolean recordHoverGuides = (toolMode == ToolMode.PEN && selectTool.draggingNodeId == null && selectTool.draggingHandle == null);
        IVec3d hoverWorld = trackSnap.applySnaps(session, rawWX, rawWZ, baseY, penExclude, penAnchor, recordHoverGuides, gridStep);
        double hoverWX = hoverWorld.x();
        double hoverWZ = hoverWorld.z();
        IVec3d rawWorld = math.vec3d(rawWX, baseY, rawWZ);

        boolean isMulti = session.hasMultiSelection();
        TrackNode inspNode = isMulti ? null : session.getNode(session.getSelectedNodeId());
        boolean overDock = bottomToolBarUi.isPointInsidePenBar(mouseX, mouseY, isPenBarVisible())
                || bottomToolBarUi.isPointInsideAngleBar(mouseX, mouseY, isAngleBarVisible())
                || presetsUi.isPointInside(mouseX, mouseY)
                || topMenuBarUi.isPointInsideMenu(mouseX, mouseY)
                || (inspNode != null && !topMenuOverlapsLeftInspector() && singleInspUi.isPointInside(mouseX, mouseY))
                || guideInspUi.isPointInside(mouseX, mouseY, presetsUi.isOpen())
                || (isMulti && multiInspUi.isPointInside(mouseX, mouseY))
                || profileModel.isPointInside(mouseX, mouseY);

        boolean canHover = (mouseY >= mapTop && mouseY < mapBottom && !isPanning && !keyRotateController.isActive() && !overDock);
        ToolHoverRenderer.HoverResult hover = toolHoverRenderer.renderHoverCues(
                gg, this.font, session, this.width, mapTop, mapBottom,
                rawWX, rawWZ, baseY, hoverWorld, rawWorld,
                gauge, gaugeScale, showDimensions, canHover, gridStep
        );
        List<IVec3d> activeProfilePts = hover.activeProfilePts();
        IVec3d guidePreviewWorld = hover.guidePreviewWorld();
        GuideSnapEngine.ProtractorArmSnap guidePreviewArm = hover.guidePreviewArm();
        GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview = hover.edgeCenterPreview();

        // 6b. Figma-style endpoint alignment guides (X / Z magnetic snap) + guide snap badges
        if (!isPanning && !overDock) {
            snapOverlayRenderer.drawSnapGuides(gg, this.font, viewMinX, viewMaxX, viewMinZ, viewMaxZ);
        }

        // 6c. Placeable Scales & Protractors (rendered persistently across edits/builds)
        measureGuideRenderer.drawPlacedGuides(
                gg, this.font, guidePreviewWorld, guidePreviewArm, edgeCenterPreview,
                mouseY >= mapTop && mouseY < mapBottom && !overDock,
                toolMode == ToolMode.RULER, toolMode == ToolMode.PROTRACTOR, angleMode == AngleMode.EDGE_ARC,
                guideTool.pendingRulerStart, guideTool.pendingEdgeArcStart, guideTool.pendingEdgeArcTrackYaw, guideTool.pendingEdgeArcRefCenter,
                guideTool.pendingProtCenter, guideTool.pendingProtRadius, guideTool.pendingProtBaseYaw
        );

        nodeSelectionRenderer.drawNodesAndSelection(
                gg, this.font, session,
                cullMinX, cullMaxX, cullMinZ, cullMaxZ,
                showDimensions, isMulti, toolMode == ToolMode.SELECT, overDock,
                mouseX, mouseY,
                selectTool.isBoxSelecting, selectTool.boxStartX, selectTool.boxStartY, selectTool.boxCurrX, selectTool.boxCurrY,
                selectTool.draggingScaleCorner, selectTool.scaleLastFactor, selectTool.scaleCenterWorld, selectTool.scaleCornerAnchorWorld,
                selectTool.isGroupDragging, selectTool.groupDragLastDelta
        );
        // 7b. Visual origin-conflict markers (Voxel Tycoon style, viewport-culled)
        trackLayerRenderer.drawConflictMarkers(gg, this.font, session, cullMinX, cullMaxX, cullMinZ, cullMaxZ);

        // 8. Player marker + rulers + compass edge badges + dynamic scale bar
        terrainGridRenderer.drawPlayerMarker(gg, this.font);
        if (showDimensions) {
            terrainGridRenderer.drawRulers(gg, this.font, this.width, mapTop, mapBottom, RULER_SIZE,
                    viewMinX, viewMaxX, viewMinZ, viewMaxZ, hoverWX, hoverWZ, session);
        }
        terrainGridRenderer.drawCompass(gg, this.font, this.width, mapTop, mapBottom, showDimensions, RULER_SIZE);
        if (showDimensions && regionCache.getViewMode() == MapRegionCache.MapViewMode.CUT_FILL) {
            terrainGridRenderer.drawCutFillLegend(gg, this.font, this.width, mapBottom, refTrackY,
                    isGuideCardVisible(TrackGraphSession.get()), guideInspUi.topY());
        }
        profileRenderer.buildAndDraw(gg, this.font, this.width, mapTop, mapBottom, mouseX, mouseY, session, activeProfilePts, regionCache, hoveredEdge, showDimensions, RULER_SIZE);

        gg.disableScissor();

        topMenuBarUi.syncDropdownState(session);
        syncInspectorWidgets(session);
        topMenuBarUi.renderTopBar(gg, this.font, this.width, TOP_BAR_H, viewRotLabel(), gridLabel(), shortElevationSummary());
        bottomToolBarUi.renderBottomBar(gg, this.font, this.width, this.height, BOTTOM_BAR_H,
                showDimensions, gauge, terrainGridRenderer, isPenBarVisible(), isAngleBarVisible());

        // Floating presets popover
        presetsUi.renderCard(gg, this.font);

        // Full-Structure (multi-selection) inspector card — top-right (sectioned Presets style)
        if (isMulti) {
            multiInspUi.renderCard(gg, this.font, session);
        } else if (inspNode != null && !topMenuOverlapsLeftInspector()) {
            singleInspUi.renderCard(gg, this.font, session, inspNode);
        }

        // Selected Guide inspector card — bottom-right (sectioned Presets style)
        if (isGuideCardVisible(session)) {
            guideInspUi.renderCard(gg, this.font);
        }

        // Minimal top-center pill shown ONLY for conflicts, warnings, or active toasts
        String bannerText = null;
        int bannerColor = 0xFF66FFAA;
        if (keyRotateController.isActive()) {
            bannerText = "ROTATE HANDLE · Move: aim · Alt: freeform · Scroll: len · RMB: pan · Click/E: apply · Esc: cancel";
            bannerColor = 0xFFFFDD66;
        } else if (session.getEdgeCount() > 0 && session.hasOriginConflict()) {
            bannerText = "CONFLICT: [ORIGIN OVERLAP] — nudge node 1 block!";
            bannerColor = 0xFFFF6666;
        } else if (!session.getOverloadedSwitchNodes().isEmpty()) {
            bannerText = "WARN: [3-WAY LIMIT] IR supports max 2 routes per switch port!";
            bannerColor = 0xFFFFB84D;
        } else if (toastText != null && System.currentTimeMillis() < toastExpireMs) {
            bannerText = toastText;
            bannerColor = 0xFF66FFAA;
        }
        if (bannerText != null) {
            int bw = this.font.width(bannerText);
            int bx0 = (this.width - bw) / 2 - 6;
            int by0 = TOP_BAR_H + (showDimensions ? RULER_SIZE + 6 : 6);
            gg.fill(bx0, by0, bx0 + bw + 12, by0 + 14, 0xDD10141A);
            gg.fill(bx0, by0, bx0 + bw + 12, by0 + 1, bannerColor);
            gg.fill(bx0, by0 + 13, bx0 + bw + 12, by0 + 14, bannerColor);
            gg.drawString(this.font, bannerText, bx0 + 6, by0 + 3, bannerColor, false);
        }

        topMenuBarUi.renderDropdownPanel(gg, this.font);

        host.renderWidgets(gg, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (keyRotateController.handleMouseClick(mx, my, button, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H)) {
            return true;
        }
        TrackGraphSession curSession = TrackGraphSession.get();
        boolean curMulti = curSession.hasMultiSelection();
        TrackNode selForBounds = curMulti ? null : curSession.getNode(curSession.getSelectedNodeId());
        boolean overInsp = (selForBounds != null && !topMenuOverlapsLeftInspector() && singleInspUi.isPointInside(mx, my))
                || guideInspUi.isPointInside(mx, my, presetsUi.isOpen())
                || (curMulti && multiInspUi.isPointInside(mx, my));
        boolean overPop = presetsUi.isPointInside(mx, my);
        boolean overTopMenu = topMenuBarUi.isPointInsideMenu(mx, my);
        if (!overInsp && !overPop && !overTopMenu) {
            unfocusAllInputs();
        }
        if (my < TOP_BAR_H
                || my >= this.height - BOTTOM_BAR_H
                || bottomToolBarUi.isPointInsidePenBar(mx, my, isPenBarVisible())
                || bottomToolBarUi.isPointInsideAngleBar(mx, my, isAngleBarVisible())
                || overPop
                || overTopMenu
                || overInsp) {
            return host.superMouseClicked(mx, my, button);
        }
        if (topMenuBarUi.openMenu() != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        if (presetsUi.isOpen()) {
            setPresetsOpen(false);
        }
        if (profileModel.isPointInside(mx, my)) {
            unfocusAllInputs();
            return profileController.handleClick(mx, my, button);
        }

        TrackGraphSession session = TrackGraphSession.get();
        double rawWX = screenToWorldX(mx, my);
        double rawWZ = screenToWorldZ(mx, my);
        double y = resolvePlacementY(snap(rawWX), snap(rawWZ), session);
        IVec3d rawWorld = math.vec3d(rawWX, y, rawWZ);
        double pickRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());

        if (button == 1 || button == 2 || (button == 0 && spaceHeld)) {
            isPanning = true;
            panButton = button;
            panMoved = false;
            panStartMouseX = mx;
            panStartMouseY = my;
            panLastX = mx;
            panLastZ = my;
            return true;
        }

        if (button == 0) {
            switch (toolMode) {
                case SELECT: return selectTool.handleLeftClick(session, guideTool, mx, my, rawWX, rawWZ, y, rawWorld, pickRadius);
                case PEN: return penTool.handleLeftClick(session, selectTool, rawWX, rawWZ, y, rawWorld, pickRadius);
                case SWITCH: return guideTool.handleSwitchClick(session, rawWorld, pickRadius);
                case RULER: return guideTool.handleRulerClick(session, rawWX, rawWZ, y);
                case PROTRACTOR: return guideTool.handleProtractorClick(session, rawWX, rawWZ, y);
                default: break;
            }
        }

        return host.superMouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (profileController.handleDrag(my, button)) {
            return true;
        }
        if (button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            if (penTool.handleLeftDrag(mx, my)) {
                return true;
            }
            if (guideTool.handleGuideDrag(session, mx, my)) {
                return true;
            }
            if (selectTool.handleLeftDrag(session, mx, my)) {
                return true;
            }
        }
        if (isPanning && button == panButton) {
            double moveX = mx - panLastX;
            double moveY = my - panLastZ;
            panLastX = mx;
            panLastZ = my;
            if (Math.abs(mx - panStartMouseX) > 3 || Math.abs(my - panStartMouseY) > 3) {
                panMoved = true;
            }
            IVec3d wDelta = screenDeltaToWorld(-moveX / camera.pixelsPerBlock(), -moveY / camera.pixelsPerBlock());
            camera.setCenter(
                    camera.centerX() + wDelta.x(),
                    camera.centerZ() + wDelta.z()
            );
            return true;
        }
        return host.superMouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (profileController.handleRelease(button)) {
            return true;
        }
        if (button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            if (penTool.handleLeftRelease(session)) {
                return true;
            }
            if (guideTool.handleGuideRelease()) {
                return true;
            }
            if (selectTool.handleLeftRelease(session)) {
                return true;
            }
        }
        if (isPanning && button == panButton) {
            int releasedBtn = panButton;
            isPanning = false;
            panButton = -1;
            if (keyRotateController.isActive()) {
                keyRotateController.syncLastMouse(mx, my);
                return true;
            }
            if (releasedBtn == 1 && !panMoved) {
                TrackGraphSession session = TrackGraphSession.get();
                if (toolMode == ToolMode.PEN) {
                    penTool.handleRightClick(session);
                } else if (toolMode == ToolMode.RULER || toolMode == ToolMode.PROTRACTOR) {
                    resetPendingGuidePlacement();
                } else {
                    selectTool.handleRightClickOnMap(session, mx, my);
                }
            }
            return true;
        }
        return host.superMouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
        if (keyRotateController.handleScroll(scrollY)) {
            return true;
        }
        if (profileController.handleScroll(mx, my, scrollY)) {
            return true;
        }
        camera.zoomAt(mx, my, scrollY);
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyboardController.keyReleased(keyCode)) {
            return true;
        }
        return host.superKeyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Boolean handled = singleInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : host.superKeyPressed(keyCode, scanCode, modifiers);
        }
        handled = multiInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : host.superKeyPressed(keyCode, scanCode, modifiers);
        }
        handled = presetsUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : host.superKeyPressed(keyCode, scanCode, modifiers);
        }
        handled = guideInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : host.superKeyPressed(keyCode, scanCode, modifiers);
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (keyRotateController.handleKeyPressed(keyCode, session, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H)) {
            return true;
        }
        if (keyboardController.keyPressed(keyCode, session)) {
            return true;
        }
        return host.superKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return host != null && host.superCharTyped(codePoint, modifiers);
    }

    public void straightenSelectedWithToast() {
        TrackGraphSession.StraightenResult res = TrackGraphSession.get().straightenSelectedPath();
        showToast(res.message());
    }

    public void commitAndClose() {
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getEdgeCount() == 0 || session.isCommitInFlight()) {
            return;
        }
        if (session.hasOriginConflict()) {
            client.sendPlayerMessage("[Track Studio] Cannot build: two edges share the same origin block.");
            return;
        }
        ElevationWarningScreen.Info warn = ElevationWarningAnalyzer.analyze(session, geomCache);
        if (warn != null) {
            gui.setScreen(new ElevationWarningScreen(this, warn));
            return;
        }
        executeCommitAndClose();
    }

    @Override
    public void onClose() {
        if (keyRotateController.isActive()) {
            keyRotateController.confirm(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);
        }
        keyRotateController.resetCursorOnClose();
        StudioGuiScale.restoreVanillaScale();
        if (host != null) {
            host.close();
        }
    }

    public void executeCommitAndClose() {
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getEdgeCount() == 0 || session.isCommitInFlight()) {
            StudioGuiScale.restoreVanillaScale();
            gui.setScreen(null);
            return;
        }
        List<CompiledPiece> pieces = session.getCompiledPieces();
        if (!pieces.isEmpty()) {
            session.setLastBlockedOrigin(null);
            session.setCommitInFlight(true);
            GraphCommitService.sendAll(pieces, session.getGradeMode());
            StudioGuiScale.restoreVanillaScale();
            gui.setScreen(null);
        }
    }

    public void levelAllAndReturn(double targetY) {
        TrackGraphSession.get().setAllNodesY(targetY);
        singleInspUi.invalidateY();
        multiInspUi.invalidateY();
        showToast(String.format("Leveled all nodes to Y %.1f — review & Build", targetY));
        gui.setScreen(this);
    }

    public double resolvePlacementY(double wx, double wz, TrackGraphSession session) {
        switch (elevationMode) {
            case FIXED:
                return getEffectiveFixedY();
            case CHAIN: {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                return (sel != null) ? sel.pos.y() : sampleSurfaceTrackY(wx, wz);
            }
            case SURFACE:
            default:
                return sampleSurfaceTrackY(wx, wz);
        }
    }

    public double resolveNodeDragY(TrackNode node, double rawWX, double rawWZ) {
        switch (elevationMode) {
            case FIXED: return getEffectiveFixedY();
            case CHAIN: return node.pos.y();
            case SURFACE:
            default: return sampleSurfaceTrackY(rawWX, rawWZ);
        }
    }

    public double snap(double value) {
        return TrackSnapEngine.snap(value, gridStep);
    }

    private double screenToWorldX(double sx, double sy) { return camera.screenToWorldX(sx, sy); }
    private double screenToWorldZ(double sx, double sy) { return camera.screenToWorldZ(sx, sy); }

}
