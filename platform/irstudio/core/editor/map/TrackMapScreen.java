package irstudio.core.editor.map;

import cam72cam.mod.MinecraftClient;
import cam72cam.mod.text.PlayerMessage;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.editor.StudioGuiScale;
import irstudio.core.editor.TrackSettingsScreen;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import irstudio.core.net.CommitGraphPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Set;

/**
 * Interactive 2D top-down track CAD screen with Figma-style tool modes:
 * - [V] Select (free-form cursor): select/drag nodes, drag Bézier handles, weld endpoints
 * - [P] Pen (draw & connect): place/extend tracks, click any node to connect two isolated tracks
 * - [S] Switch / Split: click straight edges for switches, click curves to split smoothly
 */
public class TrackMapScreen extends Screen {
    enum ToolMode {
        SELECT,
        PEN,
        SWITCH,
        RULER,
        PROTRACTOR
    }

    enum TopMenu {
        NONE,
        EDIT,
        VIEW,
        SNAP,
        TRACK
    }

    enum PenMode {
        STRAIGHT("Line"),
        ARC("Arc"),
        CURVE("Curve"),
        S_CURVE("S-Curve");

        final String label;

        PenMode(String label) {
            this.label = label;
        }
    }

    enum AngleMode {
        CENTER,
        EDGE_ARC
    }

    private final MapCamera camera = new MapCamera(Minecraft.getInstance().gameDirectory);
    static final int TOP_BAR_H = 26;
    private static final int BOTTOM_BAR_H = 26;
    private static final int RULER_SIZE = 12;
    private static final double[] GRID_STEPS = {1.0, 0.5, 4.0, 8.0, 16.0, 0.0};

    private static final int COLOR_BG = 0xFF1F262E;

    private static final int COLOR_RUBBER_BAND = 0xDDFFE066;

    private static final int COLOR_NODE_SELECTED = 0xFF1AD9FF;
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;

    ToolMode toolMode = ToolMode.SELECT;
    PenMode penMode = PenMode.STRAIGHT;

    IVec3d penArcEndPos = null;
    boolean penDraggingCurve = false;
    boolean penDragIsNewStart = false;
    IVec3d penCurveTargetPos = null;
    float penCurveDragYaw = 0f;
    double penCurveDragHandleLen = 0.0;
    boolean penCurveDragged = false;
    double penStartCustomHandleLen = 0.0;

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

    Integer draggingNodeId = null;
    private boolean draggingNodeWasSelected = false;
    private boolean draggingNodeMoved = false;
    private boolean draggingNodeUndoPushed = false;
    private double nodeDragStartMouseX = 0.0;
    private double nodeDragStartMouseY = 0.0;

    TrackGraphSession.HandleHit draggingHandle = null;
    private TrackSnapEngine.HandleGuideSnap activeHandleSnap = null;
    private IVec3d activeHandleOrigin = null;
    private double activeHandleLen = 0.0;
    TrackNode weldTarget = null;
    private boolean isPanning = false;
    private int panButton = -1;
    private boolean spaceHeld = false;
    private double panLastX;
    private double panLastZ;
    private double panStartMouseX;
    private double panStartMouseY;
    private boolean panMoved = false;

    boolean isBoxSelecting = false;
    private double boxStartX;
    private double boxStartY;
    private double boxCurrX;
    private double boxCurrY;
    private boolean boxAdditive = false;

    boolean isGroupDragging = false;
    private IVec3d groupDragOriginWorld = null;
    private IVec3d groupDragLastDelta = null;
    private int groupDragClickedNodeId = -1;
    private TrackEdge groupDragClickedEdge = null;
    private boolean groupDragFromEmptyBox = false;
    private Map<Integer, IVec3d> groupDragOrigPositions = null;
    private boolean groupDragMoved = false;
    private boolean groupDragUndoPushed = false;
    private boolean groupDragHadMulti = false;
    private double groupDragStartMouseX = 0.0;
    private double groupDragStartMouseY = 0.0;

    private int lastClickedNodeId = -1;
    private long lastClickTimeMs = 0L;
    private int lastClickedEdgeId = -1;
    private long lastEdgeClickTimeMs = 0L;

    private int draggingScaleCorner = -1;
    private Map<Integer, IVec3d> scaleOrigPositions = null;
    private Map<Integer, double[]> scaleOrigHandles = null;
    private IVec3d scaleCornerAnchorWorld = null;
    private IVec3d scaleCenterWorld = null;
    private IVec3d scaleStartMouseWorld = null;
    private double scaleLastFactor = 1.0;
    private boolean scaleUndoPushed = false;
    private TrackEdge hoveredEdge = null;

    IVec3d pendingRulerStart = null;
    AngleMode angleMode = AngleMode.CENTER;
    IVec3d pendingEdgeArcStart = null;
    Float pendingEdgeArcTrackYaw = null;
    IVec3d pendingEdgeArcRefCenter = null;
    IVec3d pendingProtCenter = null;
    Double pendingProtRadius = null;
    Float pendingProtBaseYaw = null;
    MeasureGuideStore.HandleHit draggingGuide = null;
    private IVec3d guideDragLastWorld = null;

    private double lastMouseX;
    private double lastMouseY;

    private String toastText = null;
    private long toastExpireMs = 0L;

    private boolean penSingleStructure = true;

    private final IMathAdapter math;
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
    private final ToolHoverRenderer toolHoverRenderer;

    public TrackMapScreen(IMathAdapter math) {
        this(math, TrackGraphSession.get(), MeasureGuideStore.get());
    }

    public TrackMapScreen(IMathAdapter math, TrackGraphSession session, MeasureGuideStore guides) {
        super(Component.literal("IR Track Studio — 2D Map"));
        this.math = Objects.requireNonNull(math, "math");
        this.session = Objects.requireNonNull(session, "session");
        this.guides = Objects.requireNonNull(guides, "guides");
        this.draw2d = new MapDraw2D(this.camera, this.math);
        this.curveMath = new TrackCurveMath(this.math);
        this.geomCache = new MapGeometryCache(this.math, this.curveMath);
        this.trackSnap = new TrackSnapEngine(this.math, this.camera);
        this.guideSnap = new GuideSnapEngine(this.math, this.camera, this.trackSnap);
        this.profileRenderer = new ElevationProfileRenderer(this.math, this.camera, this.geomCache, this.profileModel);
        this.profileController = new ElevationProfileController(this.profileModel, this::showToast, this::sampleSurfaceTrackY);
        this.terrainGridRenderer = new TerrainGridRenderer(this.math, this.camera, this.draw2d);
        this.trackLayerRenderer = new TrackLayerRenderer(this.math, this.camera, this.draw2d, this.geomCache);
        this.measureGuideRenderer = new MeasureGuideRenderer(this.math, this.camera, this.draw2d);
        this.snapOverlayRenderer = new SnapOverlayRenderer(this.math, this.camera, this.draw2d, this.trackSnap);
        this.presetsUi = new PresetsPopoverUi(this);
        this.singleInspUi = new SingleNodeInspectorUi(this);
        this.multiInspUi = new MultiNodeInspectorUi(this);
        this.guideInspUi = new GuideInspectorUi(this);
        this.keyRotateController = new KeyHandleRotateController(this, this.math, this.camera, this.draw2d, this.trackSnap);
        this.nodeSelectionRenderer = new NodeSelectionRenderer(this.math, this.camera, this.draw2d, this.snapOverlayRenderer);
        this.keyboardController = new MapKeyboardController(this);
        this.topMenuBarUi = new TopMenuBarUi(this);
        this.bottomToolBarUi = new BottomToolBarUi(this);
        this.toolHoverRenderer = new ToolHoverRenderer(this, this.math, this.camera, this.draw2d,
                this.curveMath, this.trackSnap, this.guideSnap, this.trackLayerRenderer);
        this.groupDragLastDelta = this.math.vec3dZero();
        centerOnPlayer();
        MapRegionCache.get().markLoadedChunksForRefresh();
    }

    void togglePresets() {
        setPresetsOpen(!presetsUi.isOpen());
    }

    void closePresetsIfOpen() {
        if (presetsUi.isOpen()) {
            presetsUi.setOpen(false);
        }
    }

    void clearPendingRulerStart() {
        pendingRulerStart = null;
    }

    void clearPendingProtractors() {
        pendingEdgeArcStart = null;
        pendingEdgeArcTrackYaw = null;
        pendingEdgeArcRefCenter = null;
        pendingProtCenter = null;
        pendingProtRadius = null;
        pendingProtBaseYaw = null;
    }

    void toggleDimensions() {
        showDimensions = !showDimensions;
    }

    void setLastMousePos(double x, double y) {
        this.lastMouseX = x;
        this.lastMouseY = y;
    }

    void setSpaceHeld(boolean held) {
        this.spaceHeld = held;
    }

    boolean isPenTool() {
        return toolMode == ToolMode.PEN;
    }

    boolean isProtractorTool() {
        return toolMode == ToolMode.PROTRACTOR;
    }

    void onKeyRotateStarted() {
        unfocusAllInputs();
        this.draggingHandle = null;
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
    }

    void onKeyRotateEnded() {
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        singleInspUi.invalidateY();
    }

    void setActiveHandleFeedback(TrackSnapEngine.HandleGuideSnap snap, IVec3d origin, double len) {
        this.activeHandleSnap = snap;
        this.activeHandleOrigin = origin;
        this.activeHandleLen = len;
    }

    void startPan(double mx, double my, int button) {
        this.isPanning = true;
        this.panButton = button;
        this.panMoved = false;
        this.panStartMouseX = mx;
        this.panStartMouseY = my;
        this.panLastX = mx;
        this.panLastZ = my;
    }

    void startKeyRotate(TrackGraphSession session) {
        keyRotateController.start(session, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H, this.lastMouseX, this.lastMouseY);
    }

    void handleEscape(TrackGraphSession session) {
        if (draggingScaleCorner != -1) {
            if (scaleOrigPositions != null && scaleCenterWorld != null) {
                session.scaleNodesFromSnapshot(scaleOrigPositions, scaleOrigHandles, scaleCenterWorld, 1.0);
            }
            resetScaleDragState();
        } else if (penArcEndPos != null || penDraggingCurve) {
            resetPenDrawingState();
        } else if (pendingRulerStart != null || pendingEdgeArcStart != null || pendingProtCenter != null) {
            resetPendingGuidePlacement();
        } else if (isBoxSelecting) {
            isBoxSelecting = false;
        } else if (isGroupDragging) {
            if (groupDragOrigPositions != null) {
                session.moveNodesFromSnapshot(groupDragOrigPositions, math.vec3dZero());
            }
            resetGroupDragState();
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

    <T extends GuiEventListener & Renderable & NarratableEntry> T addUiWidget(T widget) {
        return addRenderableWidget(widget);
    }

    MapCamera camera() {
        return camera;
    }

    double gridStep() {
        return gridStep;
    }

    void setSelectTool() {
        setToolMode(ToolMode.SELECT);
    }

    void onPresetsToggled(boolean open) {
        if (open && topMenuBarUi.openMenu() != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        bottomToolBarUi.setPresetsButtonOpen(open);
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    void onFixedYEdited(double clamped) {
        if (elevationMode == ElevationMode.FIXED) {
            fixedTrackY = clamped;
            topMenuBarUi.setElevationLabel(elevationModeLabel());
        }
    }

    void invalidateSingleInspectorY() {
        singleInspUi.invalidateY();
    }

    void invalidateMultiInspectorY() {
        multiInspUi.invalidateY();
    }

    @Override
    public void removed() {
        super.removed();
        this.spaceHeld = false;
        this.isPanning = false;
        this.panButton = -1;
        resetPenDrawingState();
        MapRegionCache.get().flushDirtyToDisk();
    }

    private String viewRotLabel() {
        return camera.orientationLabel();
    }

    void centerOnPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            camera.setCenter(mc.player.getX(), mc.player.getZ());
        }
    }

    private void resetGroupDragState() {
        this.isGroupDragging = false;
        this.groupDragOrigPositions = null;
        this.groupDragOriginWorld = null;
        this.groupDragLastDelta = math.vec3dZero();
        this.groupDragClickedNodeId = -1;
        this.groupDragClickedEdge = null;
        this.groupDragFromEmptyBox = false;
        this.groupDragMoved = false;
        this.groupDragUndoPushed = false;
        this.groupDragHadMulti = false;
    }

    IVec3d screenDeltaToWorld(double screenDx, double screenDz) {
        return switch (camera.quarterTurns()) {
            case 1 -> math.vec3d(-screenDz, 0.0, screenDx);
            case 2 -> math.vec3d(-screenDx, 0.0, -screenDz);
            case 3 -> math.vec3d(screenDz, 0.0, -screenDx);
            default -> math.vec3d(screenDx, 0.0, screenDz);
        };
    }

    private void resetScaleDragState() {
        this.draggingScaleCorner = -1;
        this.scaleOrigPositions = null;
        this.scaleOrigHandles = null;
        this.scaleCornerAnchorWorld = null;
        this.scaleCenterWorld = null;
        this.scaleStartMouseWorld = null;
        this.scaleLastFactor = 1.0;
        this.scaleUndoPushed = false;
    }

    void resetPendingGuidePlacement() {
        this.pendingRulerStart = null;
        this.pendingEdgeArcStart = null;
        this.pendingEdgeArcTrackYaw = null;
        this.pendingEdgeArcRefCenter = null;
        this.pendingProtCenter = null;
        this.pendingProtRadius = null;
        this.pendingProtBaseYaw = null;
        this.draggingGuide = null;
        this.guideDragLastWorld = null;
    }

    private boolean isAngleBarVisible() {
        return toolMode == ToolMode.PROTRACTOR && !presetsUi.isOpen();
    }

    void setAngleMode(AngleMode mode) {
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

    private void resetPenDrawingState() {
        this.penArcEndPos = null;
        this.penDraggingCurve = false;
        this.penDragIsNewStart = false;
        this.penCurveTargetPos = null;
        this.penCurveDragHandleLen = 0.0;
        this.penCurveDragged = false;
    }

    private boolean isPenBarVisible() {
        return toolMode == ToolMode.PEN && !presetsUi.isOpen();
    }

    void setPenMode(PenMode mode) {
        this.penMode = mode;
        resetPenDrawingState();
        syncPenModeWidgets();
        String hint = switch (mode) {
            case STRAIGHT -> "Pen: Line (straight — Alt for free angle)";
            case ARC -> "Pen: Arc (circular arc — press R to rotate start yaw)";
            case CURVE -> "Pen: Curve (click & drag to pull Bézier handle)";
            case S_CURVE -> "Pen: S-Curve (parallel offset transition)";
        };
        showToast(hint);
    }

    void cyclePenMode() {
        PenMode[] vals = PenMode.values();
        setPenMode(vals[(penMode.ordinal() + 1) % vals.length]);
    }

    void togglePenSingleStructure() {
        penSingleStructure = !penSingleStructure;
        syncPenModeWidgets();
        showToast(penSingleStructure
                ? "Pen: Single Structure (selects structure in Select mode)"
                : "Pen: Continuous Chain");
    }

    private static Set<Integer> captureNodeIds(TrackGraphSession session) {
        Set<Integer> ids = new HashSet<>();
        for (TrackNode n : session.getNodes()) {
            ids.add(n.id);
        }
        return ids;
    }

    private static List<Integer> collectCreatedStructureIds(TrackGraphSession session, int anchorId, Set<Integer> beforeIds) {
        List<Integer> ids = new ArrayList<>();
        if (session.getNode(anchorId) != null) {
            ids.add(anchorId);
        }
        for (TrackNode n : session.getNodes()) {
            if (!beforeIds.contains(n.id) && n.id != anchorId) {
                ids.add(n.id);
            }
        }
        return ids;
    }

    private void finishSinglePenStructure(List<Integer> structureNodeIds) {
        this.penStartCustomHandleLen = 0.0;
        resetPenDrawingState();
        TrackGraphSession session = TrackGraphSession.get();
        if (structureNodeIds != null && !structureNodeIds.isEmpty()) {
            session.setSelectedNodeIds(structureNodeIds);
        } else {
            session.startNewChain();
        }
        setToolMode(ToolMode.SELECT);
        showToast("Structure selected — Select mode");
    }

    private void syncPenModeWidgets() {
        bottomToolBarUi.syncPenModeWidgets(isPenBarVisible(), penMode, penSingleStructure);
    }

    void setToolMode(ToolMode mode) {
        this.toolMode = mode;
        if (keyRotateController.isActive()) {
            keyRotateController.confirm(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);
        }
        this.draggingHandle = null;
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        this.draggingNodeId = null;
        this.weldTarget = null;
        this.isBoxSelecting = false;
        this.hoveredEdge = null;
        this.profileModel.cancelDrag();
        this.profileModel.profDragUndoPushed = false;
        this.profileModel.profDragSnappedGround = false;
        resetGroupDragState();
        resetScaleDragState();
        resetPendingGuidePlacement();
        resetPenDrawingState();
        if (mode != ToolMode.PEN) {
            this.penStartCustomHandleLen = 0.0;
        }
        updateToolLabels();
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    void showToast(String msg) {
        this.toastText = msg;
        this.toastExpireMs = System.currentTimeMillis() + 2500L;
    }

    void copySelectionWithToast() {
        int n = TrackGraphSession.get().copySelected();
        if (n > 0) {
            showToast("Copied " + n + " node(s) — Ctrl+V to paste");
        } else {
            showToast("Select nodes first to copy");
        }
    }

    void pasteClipboardAt(boolean atCursor) {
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

    void duplicateSelectionWithToast() {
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
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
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
    protected void init() {
        super.init();
        camera.setViewport(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);
        StudioGuiScale.applyForScreen(this);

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

    void cycleMapViewMode() {
        MapRegionCache.MapViewMode next = MapRegionCache.get().cycleViewMode();
        topMenuBarUi.setMapModeLabel("Map: " + next.label);
        String hint = switch (next) {
            case TOPO -> "Map: Topo (Hillshade + 5m/10m Contours + Water Depth)";
            case CUT_FILL -> "Map: Cut/Fill Heatmap (vs Track Y)";
            case FLAT -> "Map: Flat Satellite";
        };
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

    void cycleGridStep() {
        gridStepIndex = (gridStepIndex + 1) % GRID_STEPS.length;
        gridStep = GRID_STEPS[gridStepIndex];
        topMenuBarUi.setGridLabel(gridLabel());
        showToast("Snap " + gridLabel());
    }

    private double sampleSurfaceTrackY(double wx, double wz) {
        double fallback = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getY() : 64.0;
        return MapRegionCache.get().getTrackY((int) Math.floor(wx), (int) Math.floor(wz), fallback);
    }

    private double getEffectiveFixedY() {
        return Double.isFinite(fixedTrackY) ? fixedTrackY : sampleSurfaceTrackY(camera.centerX(), camera.centerZ());
    }

    String elevationModeLabel() {
        return switch (elevationMode) {
            case SURFACE -> "Elevation: Surface";
            case CHAIN -> "Elevation: Chain";
            case FIXED -> String.format("Elevation: Fix %.0f", getEffectiveFixedY());
        };
    }

    private String shortElevationSummary() {
        return switch (elevationMode) {
            case SURFACE -> "Y:Surf";
            case CHAIN -> "Y:Chain";
            case FIXED -> String.format("Y:%.0f", getEffectiveFixedY());
        };
    }

    String gradeLabel() {
        return switch (TrackGraphSession.get().getGradeMode()) {
            case OFF -> "Grading: OFF";
            case SLOPE_1_1 -> "Grading: 1:1";
            case SLOPE_1_2 -> "Grading: 1:2";
        };
    }

    String uiScaleMenuLabel() {
        if (StudioGuiScale.getMode() == 0) {
            return "GUI Scale: Auto";
        }
        return "GUI Scale: " + StudioGuiScale.resolveEffectiveScale(Minecraft.getInstance()) + "x";
    }

    void cycleStudioGuiScale() {
        Minecraft mc = Minecraft.getInstance();
        double oldScale = mc.getWindow().getGuiScale();
        StudioGuiScale.cycleMode(mc);
        int newScale = StudioGuiScale.applyToWindow(mc);
        if (oldScale > 0.0 && newScale > 0) {
            camera.scaleZoom(oldScale / newScale);
        }
        this.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        showToast(StudioGuiScale.toastLabel(mc));
    }

    void cycleElevationMode() {
        TrackGraphSession session = TrackGraphSession.get();
        elevationMode = switch (elevationMode) {
            case SURFACE -> ElevationMode.CHAIN;
            case CHAIN -> {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                if (sel != null) {
                    fixedTrackY = sel.pos.y();
                } else if (!Double.isFinite(fixedTrackY)) {
                    fixedTrackY = sampleSurfaceTrackY(camera.centerX(), camera.centerZ());
                }
                yield ElevationMode.FIXED;
            }
            case FIXED -> ElevationMode.SURFACE;
        };
        topMenuBarUi.setElevationLabel(elevationModeLabel());
        String hint = switch (elevationMode) {
            case SURFACE -> "Elevation: Surface (free-flowing terrain height)";
            case CHAIN -> "Elevation: Chain (new chains start on surface, stay flat)";
            case FIXED -> String.format("Elevation: Fixed at Y %.1f (Shift+Lock levels all)", getEffectiveFixedY());
        };
        showToast(hint);
    }

    void lockFixedYAt(double targetY, boolean alsoLevelAll) {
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

    void snapSelectedToGround() {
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

    void snapAllToSurface() {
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

    void syncInspectorWidgets(TrackGraphSession session) {
        boolean multi = session.hasMultiSelection();
        TrackNode sel = session.getNode(session.getSelectedNodeId());
        boolean single = !multi && sel != null && !topMenuOverlapsLeftInspector();
        singleInspUi.sync(session, sel, single);
        guideInspUi.sync(isGuideCardVisible(session));
        multiInspUi.sync(session, multi);
    }

    String dimsLabel() {
        return showDimensions ? "Dimensions: ON" : "Dimensions: OFF";
    }

    double resolvePresetY(double cx, double cz) {
        if (elevationMode == ElevationMode.FIXED) {
            return getEffectiveFixedY();
        }
        return sampleSurfaceTrackY(cx, cz);
    }

    String gridLabel() {
        if (gridStep <= 0.0) {
            return "Grid: OFF";
        }
        if (gridStep == 0.5) {
            return "Grid: 0.5m";
        }
        return String.format("Grid: %.0fm", gridStep);
    }

    void fitViewToGraph() {
        TrackGraphSession session = TrackGraphSession.get();
        double gauge = session.getBaseSettings().gauge.value();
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
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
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
        double gauge = session.getBaseSettings().gauge.value();
        double gaugeScale = session.getBaseSettings().gauge.scale();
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
        if (toolMode == ToolMode.SELECT && !isPanning && !spaceHeld && !isBoxSelecting
                && !isGroupDragging && !keyRotateController.isActive() && draggingNodeId == null && draggingHandle == null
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
        if (draggingHandle != null || keyRotateController.isActive() || (penDraggingCurve && penCurveDragged)) {
            nodeSelectionRenderer.drawHandleSightRay(gg, this.font, activeHandleSnap, activeHandleOrigin, activeHandleLen);
        }
        // 6. Mode-specific hover cues
        trackSnap.clearGuides();
        double rawWX = screenToWorldX(mouseX, mouseY);
        double rawWZ = screenToWorldZ(mouseX, mouseY);
        double baseY = resolvePlacementY(snap(rawWX), snap(rawWZ), session);
        TrackNode penAnchor = (toolMode == ToolMode.PEN) ? session.getNode(session.getSelectedNodeId()) : null;
        int penExclude = (penAnchor != null) ? penAnchor.id : -1;
        boolean recordHoverGuides = (toolMode == ToolMode.PEN && draggingNodeId == null && draggingHandle == null);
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
                pendingRulerStart, pendingEdgeArcStart, pendingEdgeArcTrackYaw, pendingEdgeArcRefCenter,
                pendingProtCenter, pendingProtRadius, pendingProtBaseYaw
        );

        nodeSelectionRenderer.drawNodesAndSelection(
                gg, this.font, session,
                cullMinX, cullMaxX, cullMinZ, cullMaxZ,
                showDimensions, isMulti, toolMode == ToolMode.SELECT, overDock,
                mouseX, mouseY,
                isBoxSelecting, boxStartX, boxStartY, boxCurrX, boxCurrY,
                draggingScaleCorner, scaleLastFactor, scaleCenterWorld, scaleCornerAnchorWorld,
                isGroupDragging, groupDragLastDelta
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

        super.render(gg, mouseX, mouseY, partialTick);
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
            return super.mouseClicked(mx, my, button);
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
            if (toolMode == ToolMode.SELECT) {
                if (session.hasMultiSelection() && nodeSelectionRenderer.hasSelBoxBounds) {
                    int corner = nodeSelectionRenderer.hitTestScaleCorner(mx, my, toolMode == ToolMode.SELECT);
                    if (corner >= 0) {
                        draggingScaleCorner = corner;
                        scaleOrigPositions = session.captureSelectedPositions();
                        scaleOrigHandles = session.captureSelectedInternalHandles();
                        double sxSum = 0.0, szSum = 0.0;
                        int scnt = 0;
                        for (IVec3d p : scaleOrigPositions.values()) {
                            sxSum += p.x();
                            szSum += p.z();
                            scnt++;
                        }
                        scaleCenterWorld = scnt > 0 ? math.vec3d(sxSum / scnt, y, szSum / scnt) : rawWorld;
                        double oppSX = (corner == 0 || corner == 2) ? nodeSelectionRenderer.selRawMaxSX : nodeSelectionRenderer.selRawMinSX;
                        double oppSY = (corner == 0 || corner == 1) ? nodeSelectionRenderer.selRawMaxSY : nodeSelectionRenderer.selRawMinSY;
                        scaleCornerAnchorWorld = math.vec3d(screenToWorldX(oppSX, oppSY), y, screenToWorldZ(oppSX, oppSY));
                        scaleStartMouseWorld = rawWorld;
                        scaleLastFactor = 1.0;
                        scaleUndoPushed = false;
                        return true;
                    }
                }
                TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
                if (nearHandle != null) {
                    MeasureGuideStore.get().clearSelection();
                    session.pushUndoSnapshot();
                    draggingHandle = nearHandle;
                    return true;
                }
                TrackNode near = session.findNearestNode(rawWorld, pickRadius);
                if (near != null) {
                    MeasureGuideStore.get().clearSelection();
                    if (Screen.hasShiftDown()) {
                        session.toggleNodeSelection(near.id);
                        return true;
                    }
                    long now = System.currentTimeMillis();
                    if (near.id == lastClickedNodeId && now - lastClickTimeMs < 350L) {
                        int cnt = session.selectConnectedComponent(near.id);
                        showToast("Selected connected block (" + cnt + " nodes)");
                        lastClickedNodeId = -1;
                        return true;
                    }
                    lastClickedNodeId = near.id;
                    lastClickTimeMs = now;
                    if (session.isNodeSelected(near.id) && session.hasMultiSelection()) {
                        isGroupDragging = true;
                        groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
                        groupDragStartMouseX = mx;
                        groupDragStartMouseY = my;
                        groupDragLastDelta = math.vec3dZero();
                        groupDragOrigPositions = session.captureSelectedPositions();
                        groupDragMoved = false;
                        groupDragUndoPushed = false;
                        groupDragHadMulti = true;
                        groupDragClickedNodeId = near.id;
                        groupDragClickedEdge = null;
                        groupDragFromEmptyBox = false;
                        return true;
                    }
                    draggingNodeWasSelected = (session.getSelectedNodeId() != null && session.getSelectedNodeId() == near.id);
                    draggingNodeMoved = false;
                    draggingNodeUndoPushed = false;
                    nodeDragStartMouseX = mx;
                    nodeDragStartMouseY = my;
                    session.grabNode(near.id);
                    draggingNodeId = near.id;
                    weldTarget = null;
                    return true;
                }
                TrackEdge nearEdge = session.findNearestEdge(rawWorld, pickRadius);
                if (nearEdge != null) {
                    MeasureGuideStore.get().clearSelection();
                    if (Screen.hasShiftDown()) {
                        if (session.isNodeSelected(nearEdge.nodeAId) && session.isNodeSelected(nearEdge.nodeBId)) {
                            session.toggleNodeSelection(nearEdge.nodeAId);
                            session.toggleNodeSelection(nearEdge.nodeBId);
                        } else {
                            session.addSelectedNodeIds(List.of(nearEdge.nodeAId, nearEdge.nodeBId));
                        }
                        return true;
                    }
                    long now = System.currentTimeMillis();
                    if (nearEdge.id == lastClickedEdgeId && now - lastEdgeClickTimeMs < 350L) {
                        int cnt = session.selectConnectedComponent(nearEdge.nodeAId);
                        showToast("Selected connected block (" + cnt + " nodes)");
                        lastClickedEdgeId = -1;
                        return true;
                    }
                    lastClickedEdgeId = nearEdge.id;
                    lastEdgeClickTimeMs = now;
                    boolean alreadyInMulti = session.hasMultiSelection()
                            && session.isNodeSelected(nearEdge.nodeAId)
                            && session.isNodeSelected(nearEdge.nodeBId);
                    if (!alreadyInMulti) {
                        session.setSelectedNodeIds(List.of(nearEdge.nodeAId, nearEdge.nodeBId));
                    }
                    isGroupDragging = true;
                    groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
                    groupDragStartMouseX = mx;
                    groupDragStartMouseY = my;
                    groupDragLastDelta = math.vec3dZero();
                    groupDragOrigPositions = session.captureSelectedPositions();
                    groupDragMoved = false;
                    groupDragUndoPushed = false;
                    groupDragHadMulti = alreadyInMulti;
                    groupDragClickedNodeId = -1;
                    groupDragClickedEdge = nearEdge;
                    groupDragFromEmptyBox = false;
                    return true;
                }
                if (session.hasMultiSelection() && nodeSelectionRenderer.hasSelBoxBounds && !Screen.hasShiftDown()
                        && mx >= nodeSelectionRenderer.selBoxX0 && mx <= nodeSelectionRenderer.selBoxX1 && my >= nodeSelectionRenderer.selBoxY0 && my <= nodeSelectionRenderer.selBoxY1) {
                    isGroupDragging = true;
                    groupDragOriginWorld = math.vec3d(rawWX, 0.0, rawWZ);
                    groupDragStartMouseX = mx;
                    groupDragStartMouseY = my;
                    groupDragLastDelta = math.vec3dZero();
                    groupDragOrigPositions = session.captureSelectedPositions();
                    groupDragMoved = false;
                    groupDragUndoPushed = false;
                    groupDragHadMulti = true;
                    groupDragClickedNodeId = -1;
                    groupDragClickedEdge = null;
                    groupDragFromEmptyBox = true;
                    return true;
                }
                MeasureGuideStore.HandleHit guideHit = MeasureGuideStore.get().findHandleHit(rawWorld, pickRadius);
                if (guideHit != null) {
                    session.startNewChain();
                    if (guideHit.kind() == MeasureGuideStore.HandleKind.RULER_A
                            || guideHit.kind() == MeasureGuideStore.HandleKind.RULER_B
                            || guideHit.kind() == MeasureGuideStore.HandleKind.RULER_BODY) {
                        MeasureGuideStore.get().selectRuler(guideHit.id());
                    } else {
                        MeasureGuideStore.get().selectProtractor(guideHit.id());
                    }
                    draggingGuide = guideHit;
                    guideDragLastWorld = rawWorld;
                    return true;
                }
                MeasureGuideStore.get().clearSelection();
                isBoxSelecting = true;
                boxStartX = mx;
                boxStartY = my;
                boxCurrX = mx;
                boxCurrY = my;
                boxAdditive = Screen.hasShiftDown();
                return true;
            }

            if (toolMode == ToolMode.PEN) {
                TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
                if (nearHandle != null) {
                    session.pushUndoSnapshot();
                    draggingHandle = nearHandle;
                    return true;
                }
                if (penMode == PenMode.ARC && penArcEndPos != null) {
                    TrackNode sel = session.getNode(session.getSelectedNodeId());
                    boolean placed = false;
                    List<Integer> placedIds = null;
                    if (sel != null) {
                        Set<Integer> beforeIds = captureNodeIds(session);
                        IVec3d snappedBulge = trackSnap.applySnaps(session, rawWX, rawWZ, y, sel.id, null, gridStep);
                        TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(math, sel.pos, snappedBulge, penArcEndPos);
                        if (sol != null) {
                            if (session.addThreePointArc(penArcEndPos, sol)) {
                                placed = true;
                                placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                                showToast(String.format("Placed arc R%.0fm (%.0f°)%s",
                                        sol.radius(), sol.sweepDeg(), sol.needsSplit() ? " [2 segments]" : ""));
                            } else {
                                showToast("Edge limit reached — could not place arc");
                            }
                        } else {
                            int beforeE = session.getEdgeCount();
                            session.addStraightSegment(penArcEndPos, sel.yaw);
                            placed = (session.getEdgeCount() > beforeE);
                            if (placed) {
                                placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                            }
                            showToast("Collinear — placed straight segment");
                        }
                    }
                    penArcEndPos = null;
                    penStartCustomHandleLen = 0.0;
                    if (placed && penSingleStructure) {
                        finishSinglePenStructure(placedIds);
                    }
                    return true;
                }
                TrackNode near = session.findNearestNode(rawWorld, pickRadius);
                if (near != null) {
                    penArcEndPos = null;
                    penStartCustomHandleLen = 0.0;
                    if (session.getSelectedNodeId() != null && session.getSelectedNodeId() == near.id) {
                        session.startNewChain();
                    } else if (session.getSelectedNodeId() != null) {
                        int startId = session.getSelectedNodeId();
                        int beforeE = session.getEdgeCount();
                        session.connectNodes(startId, near.id);
                        if (penSingleStructure && session.getEdgeCount() > beforeE) {
                            finishSinglePenStructure(List.of(startId, near.id));
                        }
                    } else {
                        session.setSelectedNodeId(near.id);
                    }
                    return true;
                }
                TrackNode penAnchor = session.getNode(session.getSelectedNodeId());
                IVec3d snappedPos = trackSnap.applySnaps(session, rawWX, rawWZ, y, penAnchor != null ? penAnchor.id : -1, penAnchor, gridStep);
                float defaultYaw = Minecraft.getInstance().player != null
                        ? TrackNode.normalizeYaw(-Minecraft.getInstance().player.getYRot())
                        : 0f;

                switch (penMode) {
                    case STRAIGHT -> {
                        int beforeE = session.getEdgeCount();
                        Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                        IVec3d target = (penAnchor != null)
                                ? computeStraightTarget(penAnchor, rawWX, rawWZ, y, session)
                                : snappedPos;
                        session.addStraightSegment(target, defaultYaw);
                        penStartCustomHandleLen = 0.0;
                        if (penSingleStructure && penAnchor != null && session.getEdgeCount() > beforeE) {
                            finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                        }
                    }
                    case ARC -> {
                        if (penAnchor == null) {
                            float startYaw = TrackCurveMath.inferGuideStartYaw(guides, snappedPos, defaultYaw);
                            session.addStartNode(snappedPos, startYaw, true);
                            penStartCustomHandleLen = 0.0;
                        } else {
                            Set<Integer> beforeIds = penSingleStructure ? captureNodeIds(session) : null;
                            boolean ok = session.addTangentArcNode(snappedPos);
                            if (!ok) {
                                showToast("Arc sweep too sharp — click closer or split into 2 arcs");
                            }
                            penStartCustomHandleLen = 0.0;
                            if (ok && penSingleStructure) {
                                finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                            }
                        }
                    }
                    case CURVE -> {
                        penDraggingCurve = true;
                        penDragIsNewStart = (penAnchor == null);
                        penCurveTargetPos = snappedPos;
                        penCurveDragged = false;
                        penCurveDragHandleLen = 0.0;
                        penCurveDragYaw = (penAnchor != null)
                                ? math.toYaw(snappedPos.subtract(penAnchor.pos))
                                : defaultYaw;
                    }
                    case S_CURVE -> {
                        int beforeE = session.getEdgeCount();
                        Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                        if (penAnchor == null) {
                            session.addStartNode(snappedPos, defaultYaw, false);
                        } else if (penAnchor.pos.distanceTo(snappedPos) >= 1.5) {
                            TrackCurveMath.SCurveParams sp = curveMath.computeSCurveParams(penAnchor, snappedPos, session);
                            if (penAnchor.kind != TrackNode.NodeKind.SWITCH_ROOT
                                    && !penAnchor.yawManuallySet
                                    && session.countEdgesForNode(penAnchor.id) == 0) {
                                penAnchor.yaw = sp.depYaw();
                                penAnchor.yawManuallySet = true;
                            }
                            session.addCustomCurveNode(snappedPos, sp.depYaw(), sp.handleLen(), sp.handleLen(), true);
                        }
                        penStartCustomHandleLen = 0.0;
                        if (penSingleStructure && penAnchor != null && session.getEdgeCount() > beforeE) {
                            finishSinglePenStructure(collectCreatedStructureIds(session, penAnchor.id, beforeIds));
                        }
                    }
                }
                return true;
            }

            if (toolMode == ToolMode.SWITCH) {
                TrackNode near = session.findNearestNode(rawWorld, pickRadius * 0.8);
                if (near != null) {
                    if (near.kind != TrackNode.NodeKind.SWITCH_ROOT && session.countEdgesForNode(near.id) >= 2) {
                        session.setSelectedNodeId(near.id);
                        session.promoteSelectedNodeToSwitch();
                    } else if (session.getSelectedNodeId() != null && session.getSelectedNodeId() == near.id) {
                        session.startNewChain();
                    } else {
                        session.setSelectedNodeId(near.id);
                    }
                    return true;
                }
                double switchPick = Math.max(1.2, 12.0 / camera.pixelsPerBlock());
                TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, switchPick);
                if (edgeHit != null) {
                    session.createSwitchOnEdge(edgeHit);
                    return true;
                }
                TrackGraphSession.CurveHit curveHit = session.findNearestCurveEdge(rawWorld, switchPick);
                if (curveHit != null) {
                    session.splitCurveEdge(curveHit);
                    return true;
                }
                session.startNewChain();
                return true;
            }

            if (toolMode == ToolMode.RULER) {
                TrackNode anchor = pendingRulerStart != null ? new TrackNode(-1, pendingRulerStart, 0f, TrackNode.NodeKind.ENDPOINT) : null;
                IVec3d pt = guideSnap.snapGuidePoint(session, rawWX, rawWZ, y, anchor, null, false, gridStep);
                if (pendingRulerStart == null) {
                    pendingRulerStart = pt;
                    showToast("Scale start set — click end point");
                } else {
                    if (pt.distanceTo(pendingRulerStart) >= 0.5) {
                        MeasureGuideStore.MeasureRuler r = MeasureGuideStore.get().addRuler(pendingRulerStart, pt);
                        showToast(String.format("Placed %.1fm scale", r.lengthXZ()));
                    }
                    pendingRulerStart = null;
                }
                return true;
            }

            if (toolMode == ToolMode.PROTRACTOR) {
                if (angleMode == AngleMode.EDGE_ARC) {
                    if (pendingEdgeArcStart == null && pendingProtCenter == null) {
                        IVec3d snapped = guideSnap.snapGuidePoint(session, rawWX, rawWZ, y, null, null, false, gridStep);
                        TrackNode nearNode = session.findNearestNode(snapped, 0.25);
                        pendingEdgeArcStart = snapped;
                        if (nearNode != null) {
                            pendingEdgeArcTrackYaw = nearNode.yaw;
                            pendingEdgeArcRefCenter = null;
                            showToast("Arc edge anchored (tangent locked) — pull center");
                        } else {
                            MeasureGuideStore.RimSnap rim = MeasureGuideStore.get().findNearestProtractorRim(snapped, 0.35, null);
                            if (rim != null) {
                                pendingEdgeArcTrackYaw = rim.tangentYaw();
                                pendingEdgeArcRefCenter = rim.center();
                                showToast("Arc edge locked to circle surface — pull center along diameter");
                            } else {
                                pendingEdgeArcTrackYaw = null;
                                pendingEdgeArcRefCenter = null;
                                showToast("Arc edge set — pull center for radius");
                            }
                        }
                    } else if (pendingProtCenter == null) {
                        GuideSnapEngine.EdgeArcCenterPreview cp = guideSnap.computeEdgeArcCenter(session, pendingEdgeArcStart, pendingEdgeArcTrackYaw, rawWX, rawWZ, false, gridStep);
                        pendingProtCenter = cp.center();
                        pendingProtRadius = cp.radius();
                        pendingProtBaseYaw = cp.baseYaw();
                        showToast(String.format("Center set (R %.1fm) — click to sweep arc", cp.radius()));
                    } else {
                        GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
                        MeasureGuideStore.MeasureProtractor p = MeasureGuideStore.get().addProtractor(
                                pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, arm.yaw(), true);
                        showToast(String.format("Placed arc R%.1fm · Δ%.1f° · L%.1fm", p.radius, p.absSweepDeg(), p.arcLength()));
                        pendingEdgeArcStart = null;
                        pendingEdgeArcTrackYaw = null;
                        pendingEdgeArcRefCenter = null;
                        pendingProtCenter = null;
                        pendingProtRadius = null;
                        pendingProtBaseYaw = null;
                    }
                } else {
                    if (pendingProtCenter == null) {
                        pendingProtCenter = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, y, null, false, gridStep);
                        pendingProtRadius = null;
                        pendingProtBaseYaw = null;
                        showToast("Protractor center set — click base arm");
                    } else if (pendingProtRadius == null) {
                        GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, null, null, false);
                        pendingProtRadius = arm.radius();
                        pendingProtBaseYaw = arm.yaw();
                        showToast("Base arm set — click measured ray");
                    } else {
                        GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
                        MeasureGuideStore.MeasureProtractor p = MeasureGuideStore.get().addProtractor(pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, arm.yaw());
                        showToast(String.format("Placed protractor Δ%.1f°", p.absSweepDeg()));
                        pendingProtCenter = null;
                        pendingProtRadius = null;
                        pendingProtBaseYaw = null;
                    }
                }
                return true;
            }
        }

        return super.mouseClicked(mx, my, button);
    }

    IVec3d computeStraightTarget(TrackNode sel, double rawWX, double rawWZ, double baseY, TrackGraphSession session) {
        boolean lockAxis = !Screen.hasAltDown()
                && (sel.kind == TrackNode.NodeKind.SWITCH_ROOT || sel.yawManuallySet || session.countEdgesForNode(sel.id) > 0);
        if (lockAxis) {
            IVec3d fwd = math.fromYaw(1.0, sel.yaw);
            double proj = (rawWX - sel.pos.x()) * fwd.x() + (rawWZ - sel.pos.z()) * fwd.z();
            double step = gridStep > 0.0 ? gridStep : 0.5;
            double snappedProj = Math.round(proj / step) * step;
            return math.vec3d(sel.pos.x() + fwd.x() * snappedProj, baseY, sel.pos.z() + fwd.z() * snappedProj);
        }
        return trackSnap.applySnaps(session, rawWX, rawWZ, baseY, sel.id, sel, gridStep);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (profileController.handleDrag(my, button)) {
            return true;
        }
        if (penDraggingCurve && penCurveTargetPos != null && button == 0) {
            double rawWX = screenToWorldX(mx, my);
            double rawWZ = screenToWorldZ(mx, my);
            double ddx = rawWX - penCurveTargetPos.x();
            double ddz = rawWZ - penCurveTargetPos.z();
            double dist = Math.hypot(ddx, ddz);
            if (dist >= Math.max(0.8, 6.0 / camera.pixelsPerBlock())) {
                penCurveDragged = true;
                TrackSnapEngine.HandleGuideSnap hSnap = trackSnap.snapHandleBearing(penCurveTargetPos.x(), penCurveTargetPos.z(), rawWX, rawWZ);
                float yaw = hSnap != null ? hSnap.yaw() : TrackNode.normalizeYaw(math.toYaw(math.vec3d(ddx, 0.0, ddz)));
                penCurveDragYaw = TrackNode.normalizeYaw(yaw);
                penCurveDragHandleLen = Math.max(1.5, Math.min(200.0, dist));
                activeHandleSnap = hSnap;
                activeHandleOrigin = penCurveTargetPos;
                activeHandleLen = penCurveDragHandleLen;
            }
            return true;
        }
        if (draggingScaleCorner != -1 && button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            IVec3d currWorld = math.vec3d(screenToWorldX(mx, my), scaleCenterWorld.y(), screenToWorldZ(mx, my));
            IVec3d anchor = Screen.hasAltDown() ? scaleCenterWorld : scaleCornerAnchorWorld;
            double ox = scaleStartMouseWorld.x() - anchor.x();
            double oz = scaleStartMouseWorld.z() - anchor.z();
            double origDist = Math.hypot(ox, oz);
            if (origDist < 0.25) {
                anchor = scaleCenterWorld;
                ox = scaleStartMouseWorld.x() - anchor.x();
                oz = scaleStartMouseWorld.z() - anchor.z();
                origDist = Math.max(0.5, Math.hypot(ox, oz));
            }
            double cx = currWorld.x() - anchor.x();
            double cz = currWorld.z() - anchor.z();
            double currDist = Math.hypot(cx, cz);
            double dot = ox * cx + oz * cz;
            double factor = (dot <= 0.0) ? 0.2 : (currDist / origDist);
            if (Screen.hasShiftDown()) {
                factor = Math.round(factor * 10.0) / 10.0;
            }
            if (!scaleUndoPushed) {
                session.pushUndoSnapshot();
                scaleUndoPushed = true;
            }
            scaleLastFactor = session.scaleNodesFromSnapshot(scaleOrigPositions, scaleOrigHandles, anchor, factor);
            return true;
        }
        if (draggingGuide != null && button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            double rawWX = screenToWorldX(mx, my);
            double rawWZ = screenToWorldZ(mx, my);
            double y = guideDragLastWorld != null ? guideDragLastWorld.y() : 64.0;
            MeasureGuideStore store = MeasureGuideStore.get();
            switch (draggingGuide.kind()) {
                case RULER_A -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockA) {
                        r.a = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.a.y(), new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false, gridStep);
                    }
                }
                case RULER_B -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockB) {
                        r.b = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.b.y(), new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false, gridStep);
                    }
                }
                case RULER_BODY -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockA && !r.lockB && guideDragLastWorld != null) {
                        double ddx = rawWX - guideDragLastWorld.x();
                        double ddz = rawWZ - guideDragLastWorld.z();
                        r.a = r.a.add(ddx, 0.0, ddz);
                        r.b = r.b.add(ddx, 0.0, ddz);
                    }
                }
                case PROTRACTOR_CENTER -> {
                    MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                    if (p != null) {
                        if (p.lockBase && p.lockRay) {
                            // Both endpoints/arms locked — center cannot move
                        } else if (p.lockBase && !p.lockRay) {
                            IVec3d pinned = p.baseTip();
                            if (!Screen.hasAltDown()) {
                                IVec3d nDir = math.fromYaw(1.0, TrackNode.normalizeYaw(p.baseYaw + 180f));
                                double proj = (rawWX - pinned.x()) * nDir.x() + (rawWZ - pinned.z()) * nDir.z();
                                double newR = Math.max(3.0, proj);
                                if (gridStep > 0.0) {
                                    newR = Math.max(3.0, Math.round(newR / gridStep) * gridStep);
                                }
                                p.setRadius(newR);
                            } else {
                                double newR = Math.max(3.0, Math.min(500.0, Math.hypot(rawWX - pinned.x(), rawWZ - pinned.z())));
                                float newBaseYaw = TrackNode.normalizeYaw(math.toYaw(pinned.subtract(math.vec3d(rawWX, pinned.y(), rawWZ))));
                                p.baseYaw = newBaseYaw;
                                p.radius = newR;
                                p.center = pinned.subtract(math.fromYaw(p.radius, p.baseYaw));
                            }
                        } else if (p.lockRay && !p.lockBase) {
                            IVec3d pinned = p.rayTip();
                            if (!Screen.hasAltDown()) {
                                IVec3d nDir = math.fromYaw(1.0, TrackNode.normalizeYaw(p.rayYaw + 180f));
                                double proj = (rawWX - pinned.x()) * nDir.x() + (rawWZ - pinned.z()) * nDir.z();
                                double newR = Math.max(3.0, proj);
                                if (gridStep > 0.0) {
                                    newR = Math.max(3.0, Math.round(newR / gridStep) * gridStep);
                                }
                                p.setRadius(newR);
                            } else {
                                double newR = Math.max(3.0, Math.min(500.0, Math.hypot(rawWX - pinned.x(), rawWZ - pinned.z())));
                                float newRayYaw = TrackNode.normalizeYaw(math.toYaw(pinned.subtract(math.vec3d(rawWX, pinned.y(), rawWZ))));
                                p.rayYaw = newRayYaw;
                                p.radius = newR;
                                p.center = pinned.subtract(math.fromYaw(p.radius, p.rayYaw));
                            }
                        } else {
                            p.center = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, p.center.y(), draggingGuide, false, gridStep);
                        }
                    }
                }
                case PROTRACTOR_BASE -> {
                    MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                    if (p != null && !p.lockBase) {
                        GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, null, draggingGuide, false);
                        p.baseYaw = arm.yaw();
                        p.radius = Math.max(3.0, arm.radius());
                    }
                }
                case PROTRACTOR_RAY -> {
                    MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                    if (p != null && !p.lockRay) {
                        GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, draggingGuide, false);
                        p.rayYaw = arm.yaw();
                        p.radius = Math.max(3.0, arm.radius());
                    }
                }
            }
            guideDragLastWorld = math.vec3d(rawWX, y, rawWZ);
            return true;
        }
        if (isBoxSelecting && button == 0) {
            boxCurrX = mx;
            boxCurrY = my;
            return true;
        }
        if (isGroupDragging && button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            if (!groupDragMoved) {
                if (Math.hypot(mx - groupDragStartMouseX, my - groupDragStartMouseY) < 3.5) {
                    return true;
                }
                groupDragMoved = true;
                if (!groupDragUndoPushed) {
                    session.pushUndoSnapshot();
                    groupDragUndoPushed = true;
                }
            }
            if (groupDragOriginWorld != null && groupDragOrigPositions != null) {
                double rawWX = screenToWorldX(mx, my);
                double rawWZ = screenToWorldZ(mx, my);
                double step = (Screen.hasAltDown() || gridStep <= 0.0) ? 0.25 : gridStep;
                double deltaX = Math.round((rawWX - groupDragOriginWorld.x()) / step) * step;
                double deltaZ = Math.round((rawWZ - groupDragOriginWorld.z()) / step) * step;
                groupDragLastDelta = math.vec3d(deltaX, 0.0, deltaZ);
                session.moveNodesFromSnapshot(groupDragOrigPositions, groupDragLastDelta);
            }
            return true;
        }
        if (draggingHandle != null && button == 0) {
            double wx = screenToWorldX(mx, my);
            double wz = screenToWorldZ(mx, my);
            TrackGraphSession session = TrackGraphSession.get();
            TrackNode anchor = session.getNode(draggingHandle.isStart() ? draggingHandle.edge().nodeAId : draggingHandle.edge().nodeBId);
            if (anchor != null && anchor.kind != TrackNode.NodeKind.SWITCH_ROOT) {
                double dist = Math.hypot(wx - anchor.pos.x(), wz - anchor.pos.z());
                TrackSnapEngine.HandleGuideSnap hSnap = dist > 0.25 ? trackSnap.snapHandleBearing(anchor.pos.x(), anchor.pos.z(), wx, wz) : null;
                activeHandleSnap = hSnap;
                activeHandleOrigin = anchor.pos;
                activeHandleLen = dist;
                if (hSnap != null) {
                    IVec3d tip = anchor.pos.add(math.fromYaw(dist, hSnap.yaw()));
                    session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), math.vec3d(tip.x(), draggingHandle.handlePos().y(), tip.z()));
                    return true;
                }
            } else {
                activeHandleSnap = null;
            }
            session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), math.vec3d(wx, draggingHandle.handlePos().y(), wz));
            return true;
        }
        if (draggingNodeId != null && button == 0) {
            TrackGraphSession session = TrackGraphSession.get();
            if (!draggingNodeMoved) {
                if (Math.hypot(mx - nodeDragStartMouseX, my - nodeDragStartMouseY) < 3.5) {
                    return true;
                }
                draggingNodeMoved = true;
                if (!draggingNodeUndoPushed) {
                    session.pushUndoSnapshot();
                    draggingNodeUndoPushed = true;
                }
            }
            TrackNode node = session.getNode(draggingNodeId);
            if (node != null) {
                double rawWX = screenToWorldX(mx, my);
                double rawWZ = screenToWorldZ(mx, my);
                double y = switch (elevationMode) {
                    case FIXED -> getEffectiveFixedY();
                    case CHAIN -> node.pos.y();
                    case SURFACE -> sampleSurfaceTrackY(rawWX, rawWZ);
                };

                double weldRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());
                weldTarget = session.findNearestNodeExcluding(math.vec3d(rawWX, y, rawWZ), weldRadius, draggingNodeId);
                if (weldTarget != null) {
                    session.moveGrabbedNode(weldTarget.pos);
                } else {
                    IVec3d snapped = trackSnap.applySnaps(session, rawWX, rawWZ, y, draggingNodeId, null, gridStep);
                    session.moveGrabbedNode(snapped);
                }
            }
            return true;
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
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (profileController.handleRelease(button)) {
            return true;
        }
        if (button == 0 && penDraggingCurve) {
            TrackGraphSession session = TrackGraphSession.get();
            boolean edgeAdded = false;
            List<Integer> placedIds = null;
            if (penCurveTargetPos != null) {
                if (penDragIsNewStart) {
                    session.addStartNode(penCurveTargetPos, penCurveDragYaw, penCurveDragged);
                    penStartCustomHandleLen = penCurveDragged ? penCurveDragHandleLen : 0.0;
                } else {
                    TrackNode sel = session.getNode(session.getSelectedNodeId());
                    if (sel != null) {
                        int beforeE = session.getEdgeCount();
                        Set<Integer> beforeIds = penSingleStructure ? captureNodeIds(session) : null;
                        float finalEndYaw = penCurveDragged ? penCurveDragYaw : math.toYaw(penCurveTargetPos.subtract(sel.pos));
                        double hA = penStartCustomHandleLen;
                        double hB = penCurveDragged ? penCurveDragHandleLen : 0.0;
                        session.addCustomCurveNode(penCurveTargetPos, finalEndYaw, hA, hB, penCurveDragged);
                        edgeAdded = (session.getEdgeCount() > beforeE);
                        if (edgeAdded && penSingleStructure) {
                            placedIds = collectCreatedStructureIds(session, sel.id, beforeIds);
                        }
                        penStartCustomHandleLen = penCurveDragged ? penCurveDragHandleLen : 0.0;
                    }
                }
            }
            if (edgeAdded && penSingleStructure) {
                finishSinglePenStructure(placedIds);
            } else {
                resetPenDrawingState();
            }
            activeHandleSnap = null;
            activeHandleOrigin = null;
            activeHandleLen = 0.0;
            return true;
        }
        if (button == 0 && draggingScaleCorner != -1) {
            if (scaleUndoPushed) {
                showToast(String.format("Scaled selection ×%.2f", scaleLastFactor));
            }
            resetScaleDragState();
            return true;
        }
        if (button == 0 && draggingGuide != null) {
            draggingGuide = null;
            guideDragLastWorld = null;
            return true;
        }
        if (button == 0 && isBoxSelecting) {
            isBoxSelecting = false;
            TrackGraphSession session = TrackGraphSession.get();
            if (Math.hypot(boxCurrX - boxStartX, boxCurrY - boxStartY) < 4.0) {
                if (!boxAdditive) {
                    session.startNewChain();
                }
            } else {
                double minSX = Math.min(boxStartX, boxCurrX);
                double maxSX = Math.max(boxStartX, boxCurrX);
                double minSY = Math.min(boxStartY, boxCurrY);
                double maxSY = Math.max(boxStartY, boxCurrY);
                List<Integer> hits = new ArrayList<>();
                for (TrackNode n : session.getNodes()) {
                    double sx = worldToScreenX(n.pos.x(), n.pos.z());
                    double sy = worldToScreenY(n.pos.x(), n.pos.z());
                    if (sx >= minSX && sx <= maxSX && sy >= minSY && sy <= maxSY) {
                        hits.add(n.id);
                    }
                }
                if (boxAdditive) {
                    session.addSelectedNodeIds(hits);
                } else {
                    session.setSelectedNodeIds(hits);
                }
                if (!hits.isEmpty()) {
                    showToast("Selected " + session.getSelectedCount() + " node(s)");
                }
            }
            return true;
        }
        if (button == 0 && isGroupDragging) {
            TrackGraphSession session = TrackGraphSession.get();
            if (!groupDragMoved) {
                if (groupDragClickedNodeId != -1 && groupDragHadMulti) {
                    session.setSelectedNodeId(groupDragClickedNodeId);
                } else if (groupDragClickedEdge != null && groupDragHadMulti) {
                    session.setSelectedNodeIds(List.of(groupDragClickedEdge.nodeAId, groupDragClickedEdge.nodeBId));
                } else if (groupDragFromEmptyBox) {
                    session.startNewChain();
                }
            }
            resetGroupDragState();
            return true;
        }
        if (button == 0 && draggingHandle != null) {
            draggingHandle = null;
            activeHandleSnap = null;
            activeHandleOrigin = null;
            activeHandleLen = 0.0;
            return true;
        }
        if (button == 0 && draggingNodeId != null) {
            TrackGraphSession session = TrackGraphSession.get();
            if (weldTarget != null) {
                session.mergeNodes(draggingNodeId, weldTarget.id);
                weldTarget = null;
            } else {
                session.dropGrabbedNode();
                if (draggingNodeWasSelected && !draggingNodeMoved) {
                    session.startNewChain();
                }
            }
            draggingNodeId = null;
            draggingNodeWasSelected = false;
            draggingNodeMoved = false;
            draggingNodeUndoPushed = false;
            return true;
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
                    if (penArcEndPos != null || penDraggingCurve) {
                        resetPenDrawingState();
                    } else {
                        penStartCustomHandleLen = 0.0;
                        session.startNewChain();
                    }
                } else if (toolMode == ToolMode.RULER || toolMode == ToolMode.PROTRACTOR) {
                    resetPendingGuidePlacement();
                } else {
                    double rawWX = screenToWorldX(mx, my);
                    double rawWZ = screenToWorldZ(mx, my);
                    double y = resolvePlacementY(rawWX, rawWZ, session);
                    double pickRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());
                    TrackNode near = session.findNearestNode(math.vec3d(rawWX, y, rawWZ), pickRadius);
                    if (near != null) {
                        session.setSelectedNodeId(near.id);
                        if (Screen.hasShiftDown()) {
                            session.deleteSelectedNode();
                        }
                    } else {
                        MeasureGuideStore.HandleHit gh = MeasureGuideStore.get().findHandleHit(math.vec3d(rawWX, y, rawWZ), pickRadius);
                        if (gh != null) {
                            if (gh.kind() == MeasureGuideStore.HandleKind.RULER_A
                                    || gh.kind() == MeasureGuideStore.HandleKind.RULER_B
                                    || gh.kind() == MeasureGuideStore.HandleKind.RULER_BODY) {
                                if (MeasureGuideStore.get().removeRuler(gh.id())) {
                                    showToast("Removed scale guide #" + gh.id());
                                }
                            } else {
                                if (MeasureGuideStore.get().removeProtractor(gh.id())) {
                                    showToast("Removed angle guide #" + gh.id());
                                }
                            }
                        } else {
                            session.startNewChain();
                        }
                    }
                }
            }
            return true;
        }
        return super.mouseReleased(mx, my, button);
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
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        Boolean handled = singleInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : super.keyPressed(keyCode, scanCode, modifiers);
        }
        handled = multiInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : super.keyPressed(keyCode, scanCode, modifiers);
        }
        handled = presetsUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : super.keyPressed(keyCode, scanCode, modifiers);
        }
        handled = guideInspUi.handleFocusedKey(keyCode);
        if (handled != null) {
            return handled ? true : super.keyPressed(keyCode, scanCode, modifiers);
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (keyRotateController.handleKeyPressed(keyCode, session, this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H)) {
            return true;
        }
        if (keyboardController.keyPressed(keyCode, session)) {
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    void straightenSelectedWithToast() {
        TrackGraphSession.StraightenResult res = TrackGraphSession.get().straightenSelectedPath();
        showToast(res.message());
    }

    void commitAndClose() {
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getEdgeCount() == 0 || session.isCommitInFlight()) {
            return;
        }
        if (session.hasOriginConflict()) {
            var p = MinecraftClient.getPlayer();
            if (p != null) {
                p.sendMessage(PlayerMessage.direct("[Track Studio] Cannot build: two edges share the same origin block."));
            }
            return;
        }
        ElevationWarningScreen.Info warn = ElevationWarningAnalyzer.analyze(session, geomCache);
        if (warn != null) {
            Minecraft.getInstance().setScreen(new ElevationWarningScreen(this, warn));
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
        StudioGuiScale.restoreVanillaScale(Minecraft.getInstance());
        super.onClose();
    }

    void executeCommitAndClose() {
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getEdgeCount() == 0 || session.isCommitInFlight()) {
            StudioGuiScale.restoreVanillaScale(Minecraft.getInstance());
            Minecraft.getInstance().setScreen(null);
            return;
        }
        List<CompiledPiece> pieces = session.getCompiledPieces();
        if (!pieces.isEmpty()) {
            session.setLastBlockedOrigin(null);
            session.setCommitInFlight(true);
            CommitGraphPacket.sendAll(pieces, session.getGradeMode());
            StudioGuiScale.restoreVanillaScale(Minecraft.getInstance());
            Minecraft.getInstance().setScreen(null);
        }
    }

    void levelAllAndReturn(double targetY) {
        TrackGraphSession.get().setAllNodesY(targetY);
        singleInspUi.invalidateY();
        multiInspUi.invalidateY();
        showToast(String.format("Leveled all nodes to Y %.1f — review & Build", targetY));
        Minecraft.getInstance().setScreen(this);
    }

    private double resolvePlacementY(double wx, double wz, TrackGraphSession session) {
        return switch (elevationMode) {
            case FIXED -> getEffectiveFixedY();
            case CHAIN -> {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                yield (sel != null) ? sel.pos.y() : sampleSurfaceTrackY(wx, wz);
            }
            case SURFACE -> sampleSurfaceTrackY(wx, wz);
        };
    }

    double snap(double value) {
        return TrackSnapEngine.snap(value, gridStep);
    }

    private double worldToScreenX(double wx, double wz) { return camera.worldToScreenX(wx, wz); }
    private double worldToScreenY(double wx, double wz) { return camera.worldToScreenY(wx, wz); }
    private double screenToWorldX(double sx, double sy) { return camera.screenToWorldX(sx, sy); }
    private double screenToWorldZ(double sx, double sy) { return camera.screenToWorldZ(sx, sy); }
    private double dirToScreenX(double dx, double dz)   { return camera.dirToScreenX(dx, dz); }
    private double dirToScreenY(double dx, double dz)   { return camera.dirToScreenY(dx, dz); }

}
