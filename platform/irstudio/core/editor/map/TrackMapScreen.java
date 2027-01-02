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

    private enum TopMenu {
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
    private static final int TOP_BAR_H = 26;
    private static final int BOTTOM_BAR_H = 26;
    private static final int RULER_SIZE = 12;
    private static final double[] GRID_STEPS = {1.0, 0.5, 4.0, 8.0, 16.0, 0.0};

    private static final int COLOR_BG = 0xFF1F262E;
    private static final int COLOR_BAR = 0xE8242424;
    private static final int COLOR_GRID_BLOCK = 0x22FFFFFF;
    private static final int COLOR_GRID_CHUNK = 0x5588AACC;

    private static final int COLOR_EDGE_STRAIGHT = 0xFFF2F6FA;
    private static final int COLOR_EDGE_CUSTOM = 0xFF3CE0FF;
    private static final int COLOR_EDGE_SWITCH = 0xFFFF55DC;
    private static final int COLOR_RUBBER_BAND = 0xDDFFE066;

    private static final int COLOR_NODE_NORMAL = 0xFF33E655;
    private static final int COLOR_NODE_SELECTED = 0xFF1AD9FF;
    private static final int COLOR_NODE_DRAG = 0xFFFFE61A;
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;
    private static final int COLOR_HANDLE = 0xFFFFAA22;
    private static final int COLOR_CROSSING = 0xFFFFC833;
    private static final int COLOR_WELD = 0xFF44FF88;

    private ToolMode toolMode = ToolMode.SELECT;
    private PenMode penMode = PenMode.STRAIGHT;

    private IVec3d penArcEndPos = null;
    private boolean penDraggingCurve = false;
    private boolean penDragIsNewStart = false;
    private IVec3d penCurveTargetPos = null;
    private float penCurveDragYaw = 0f;
    private double penCurveDragHandleLen = 0.0;
    private boolean penCurveDragged = false;
    private double penStartCustomHandleLen = 0.0;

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

    private Integer draggingNodeId = null;
    private boolean draggingNodeWasSelected = false;
    private boolean draggingNodeMoved = false;
    private boolean draggingNodeUndoPushed = false;
    private double nodeDragStartMouseX = 0.0;
    private double nodeDragStartMouseY = 0.0;

    private TrackGraphSession.HandleHit draggingHandle = null;
    private TrackSnapEngine.HandleGuideSnap activeHandleSnap = null;
    private IVec3d activeHandleOrigin = null;
    private double activeHandleLen = 0.0;
    private TrackNode weldTarget = null;
    private boolean isPanning = false;
    private int panButton = -1;
    private boolean spaceHeld = false;
    private double panLastX;
    private double panLastZ;
    private double panStartMouseX;
    private double panStartMouseY;
    private boolean panMoved = false;

    private boolean isBoxSelecting = false;
    private double boxStartX;
    private double boxStartY;
    private double boxCurrX;
    private double boxCurrY;
    private boolean boxAdditive = false;

    private boolean isGroupDragging = false;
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

    private IVec3d pendingRulerStart = null;
    private AngleMode angleMode = AngleMode.CENTER;
    private IVec3d pendingEdgeArcStart = null;
    private Float pendingEdgeArcTrackYaw = null;
    private IVec3d pendingEdgeArcRefCenter = null;
    private IVec3d pendingProtCenter = null;
    private Double pendingProtRadius = null;
    private Float pendingProtBaseYaw = null;
    private MeasureGuideStore.HandleHit draggingGuide = null;
    private IVec3d guideDragLastWorld = null;
    private final List<Button> angleModeWidgets = new ArrayList<>();
    private Button angleCenterBtn;
    private Button angleEdgeBtn;
    private int angleBarX0, angleBarY0, angleBarW, angleBarH;

    private double lastMouseX;
    private double lastMouseY;

    private String toastText = null;
    private long toastExpireMs = 0L;

    private Button selectBtn;
    private Button penBtn;
    private Button switchBtn;
    private Button rulerBtn;
    private Button protractorBtn;
    private Button flatYButton;
    private Button gridButton;
    private Button viewRotButton;
    private Button dimsButton;
    private Button uiScaleButton;
    private Button mapModeBtn;
    private Button gradeButton;
    private Button styleBtn;
    private Button undoBtn;
    private Button redoBtn;
    private Button presetsBtn;

    private TopMenu openTopMenu = TopMenu.NONE;
    private Button editMenuBtn;
    private Button viewMenuBtn;
    private Button snapMenuBtn;
    private Button trackMenuBtn;
    private final List<Button> editMenuWidgets = new ArrayList<>();
    private final List<Button> viewMenuWidgets = new ArrayList<>();
    private final List<Button> snapMenuWidgets = new ArrayList<>();
    private final List<Button> trackMenuWidgets = new ArrayList<>();
    private int menuPopX0, menuPopY0, menuPopW, menuPopH;
    private int editMenuDivY = -1;
    private int topStatusLeftBound, topStatusRightBound;
    private int brandX0, brandW;
    private String brandText = "IR Studio 1";
    private boolean penSingleStructure = true;
    private Button penSingleBtn;
    private int penBarDivX = -1;

    private final List<Button> penModeWidgets = new ArrayList<>();
    private final List<Integer> topBarDividers = new ArrayList<>();
    private final List<Integer> bottomBarDividers = new ArrayList<>();
    private Button penLineBtn;
    private Button penArcBtn;
    private Button penCurveBtn;
    private Button penSCurveBtn;
    private int penBarX0, penBarY0, penBarW, penBarH;
    private int bottomToolsX0;
    private Button delSelGuideBtn;
    private Button clearScaleGuidesBtn;
    private Button clearAngleGuidesBtn;
    private Button clearAllGuidesBtn;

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
        this.groupDragLastDelta = this.math.vec3dZero();
        centerOnPlayer();
        MapRegionCache.get().markLoadedChunksForRefresh();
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
        } else if (openTopMenu != TopMenu.NONE) {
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
        if (open && openTopMenu != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        if (presetsBtn != null) {
            presetsBtn.setMessage(Component.literal(open ? "Presets ▴" : "Presets ▾"));
        }
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    void onFixedYEdited(double clamped) {
        if (elevationMode == ElevationMode.FIXED) {
            fixedTrackY = clamped;
            if (flatYButton != null) {
                flatYButton.setMessage(Component.literal(elevationModeLabel()));
            }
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

    private void centerOnPlayer() {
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

    private void resetPendingGuidePlacement() {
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
        boolean vis = isAngleBarVisible();
        for (Button btn : angleModeWidgets) {
            btn.visible = vis;
            btn.active = vis;
        }
        if (angleCenterBtn != null) {
            angleCenterBtn.setMessage(Component.literal(angleMode == AngleMode.CENTER ? "[1 Center]" : "1 Center"));
        }
        if (angleEdgeBtn != null) {
            angleEdgeBtn.setMessage(Component.literal(angleMode == AngleMode.EDGE_ARC ? "[2 Edge Arc]" : "2 Edge Arc"));
        }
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
        boolean vis = isPenBarVisible();
        for (Button btn : penModeWidgets) {
            btn.visible = vis;
            btn.active = vis;
        }
        if (penLineBtn != null) {
            penLineBtn.setMessage(Component.literal(penMode == PenMode.STRAIGHT ? "[1 Line]" : "1 Line"));
        }
        if (penArcBtn != null) {
            penArcBtn.setMessage(Component.literal(penMode == PenMode.ARC ? "[2 Arc]" : "2 Arc"));
        }
        if (penCurveBtn != null) {
            penCurveBtn.setMessage(Component.literal(penMode == PenMode.CURVE ? "[3 Curve]" : "3 Curve"));
        }
        if (penSCurveBtn != null) {
            penSCurveBtn.setMessage(Component.literal(penMode == PenMode.S_CURVE ? "[4 S-Curve]" : "4 S-Curve"));
        }
        if (penSingleBtn != null) {
            penSingleBtn.setMessage(Component.literal(penSingleStructure ? "[5 Single]" : "5 Chain"));
        }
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
        if (selectBtn != null) {
            selectBtn.setMessage(Component.literal(toolMode == ToolMode.SELECT ? "[V] Select" : "V Select"));
        }
        if (penBtn != null) {
            penBtn.setMessage(Component.literal(toolMode == ToolMode.PEN ? "[P] Pen" : "P Pen"));
        }
        if (switchBtn != null) {
            switchBtn.setMessage(Component.literal(toolMode == ToolMode.SWITCH ? "[S] Switch" : "S Switch"));
        }
        if (rulerBtn != null) {
            rulerBtn.setMessage(Component.literal(toolMode == ToolMode.RULER ? "[T] Scale" : "T Scale"));
        }
        if (protractorBtn != null) {
            protractorBtn.setMessage(Component.literal(toolMode == ToolMode.PROTRACTOR ? "[O] Angle" : "O Angle"));
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        // Disable MC 1.21.1's Gaussian blur and dark wash so the map stays razor-sharp.
    }

    private int fitBtnW(int minW, String... labels) {
        return StudioGuiChrome.fitBtnW(this.font, minW, labels);
    }

    private int fitBtnW(int minW, int pad, String... labels) {
        return StudioGuiChrome.fitBtnW(this.font, minW, pad, labels);
    }

    private void setPresetsOpen(boolean open) {
        presetsUi.setOpen(open);
    }

    private void setOpenTopMenu(TopMenu menu) {
        TopMenu target = (menu != null) ? menu : TopMenu.NONE;
        this.openTopMenu = target;
        if (target != TopMenu.NONE && presetsUi.isOpen()) {
            presetsUi.setOpen(false);
        }

        TrackGraphSession session = TrackGraphSession.get();
        boolean isEdit = (target == TopMenu.EDIT);
        boolean isView = (target == TopMenu.VIEW);
        boolean isSnap = (target == TopMenu.SNAP);
        boolean isTrack = (target == TopMenu.TRACK);

        for (Button b : editMenuWidgets) {
            b.visible = isEdit;
            b.active = isEdit;
        }
        if (undoBtn != null) undoBtn.active = isEdit && session.canUndo();
        if (redoBtn != null) redoBtn.active = isEdit && session.canRedo();
        MeasureGuideStore guides = MeasureGuideStore.get();
        if (delSelGuideBtn != null) delSelGuideBtn.active = isEdit && guides.hasSelection();
        if (clearScaleGuidesBtn != null) clearScaleGuidesBtn.active = isEdit && guides.hasRulers();
        if (clearAngleGuidesBtn != null) clearAngleGuidesBtn.active = isEdit && guides.hasProtractors();
        if (clearAllGuidesBtn != null) clearAllGuidesBtn.active = isEdit && !guides.isEmpty();
        for (Button b : viewMenuWidgets) {
            b.visible = isView;
            b.active = isView;
        }
        for (Button b : snapMenuWidgets) {
            b.visible = isSnap;
            b.active = isSnap;
        }
        for (Button b : trackMenuWidgets) {
            b.visible = isTrack;
            b.active = isTrack;
        }

        if (editMenuBtn != null) editMenuBtn.setMessage(Component.literal(isEdit ? "Edit ▴" : "Edit ▾"));
        if (viewMenuBtn != null) viewMenuBtn.setMessage(Component.literal(isView ? "View ▴" : "View ▾"));
        if (snapMenuBtn != null) snapMenuBtn.setMessage(Component.literal(isSnap ? "Snap ▴" : "Snap ▾"));
        if (trackMenuBtn != null) trackMenuBtn.setMessage(Component.literal(isTrack ? "Track ▴" : "Track ▾"));

        List<Button> activeList = switch (target) {
            case EDIT -> editMenuWidgets;
            case VIEW -> viewMenuWidgets;
            case SNAP -> snapMenuWidgets;
            case TRACK -> trackMenuWidgets;
            case NONE -> Collections.emptyList();
        };
        Button trigger = switch (target) {
            case EDIT -> editMenuBtn;
            case VIEW -> viewMenuBtn;
            case SNAP -> snapMenuBtn;
            case TRACK -> trackMenuBtn;
            case NONE -> null;
        };
        if (trigger != null && !activeList.isEmpty()) {
            int pad = 5;
            int itemW = activeList.get(0).getWidth();
            int itemH = activeList.get(0).getHeight();
            int gap = 2;
            boolean hasEditGuidesSection = (target == TopMenu.EDIT && activeList.size() > 3);
            int extraGap = hasEditGuidesSection ? 16 : 0;
            menuPopW = itemW + pad * 2;
            menuPopH = activeList.size() * itemH + (activeList.size() - 1) * gap + extraGap + pad * 2;
            menuPopX0 = Math.max(4, Math.min(this.width - menuPopW - 4, trigger.getX()));
            menuPopY0 = TOP_BAR_H + 2;
            int iy = menuPopY0 + pad;
            editMenuDivY = -1;
            for (int idx = 0; idx < activeList.size(); idx++) {
                if (hasEditGuidesSection && idx == 3) {
                    editMenuDivY = iy + 2;
                    iy += extraGap;
                }
                activeList.get(idx).setPosition(menuPopX0 + pad, iy);
                iy += itemH + gap;
            }
        } else {
            menuPopW = 0;
            menuPopH = 0;
            editMenuDivY = -1;
        }
        syncInspectorWidgets(session);
    }

    private void toggleTopMenu(TopMenu menu) {
        setOpenTopMenu(openTopMenu == menu ? TopMenu.NONE : menu);
    }

    @Override
    protected void init() {
        super.init();

        //! REFACTOR
        camera.setViewport(this.width, this.height, TOP_BAR_H, BOTTOM_BAR_H);
        //! REFACTOR

        StudioGuiScale.applyForScreen(this);
        penModeWidgets.clear();
        editMenuWidgets.clear();
        viewMenuWidgets.clear();
        snapMenuWidgets.clear();
        trackMenuWidgets.clear();
        topBarDividers.clear();
        bottomBarDividers.clear();

        int h = 18;
        int ty = 4;

        // ===== 1. COMPACT CAD MENU BAR (Brand | Edit/View/Snap/Track dropdowns | Center status | Build) =====
        int wEdit = fitBtnW(40, "Edit ▾", "Edit ▴");
        int wView = fitBtnW(42, "View ▾", "View ▴");
        int wSnap = fitBtnW(42, "Snap ▾", "Snap ▴");
        int wTrack = fitBtnW(46, "Track ▾", "Track ▴");
        int wBuild = fitBtnW(44, "Build");
        int menusW = wEdit + 2 + wView + 2 + wSnap + 2 + wTrack;

        String fullBrand = "IR Studio 1";
        String shortBrand = "IR 1";
        int fullBrandW = this.font.width(fullBrand) + 8;
        int shortBrandW = this.font.width(shortBrand) + 8;
        brandX0 = 8;
        if (brandX0 + fullBrandW + 10 + menusW + 12 + wBuild + 6 <= this.width) {
            brandText = fullBrand;
            brandW = fullBrandW;
        } else if (brandX0 + shortBrandW + 10 + menusW + 12 + wBuild + 6 <= this.width) {
            brandText = shortBrand;
            brandW = shortBrandW;
        } else {
            brandText = "";
            brandW = 0;
        }

        int buildX = this.width - wBuild - 6;
        topBarDividers.add(buildX - 5);

        int lx;
        if (brandW > 0) {
            topBarDividers.add(brandX0 + brandW + 2);
            lx = brandX0 + brandW + 7;
        } else {
            lx = 6;
        }

        editMenuBtn = Button.builder(Component.literal("Edit ▾"), b -> toggleTopMenu(TopMenu.EDIT))
                .bounds(lx, ty, wEdit, h).build();
        addRenderableWidget(editMenuBtn);
        lx += wEdit + 2;

        viewMenuBtn = Button.builder(Component.literal("View ▾"), b -> toggleTopMenu(TopMenu.VIEW))
                .bounds(lx, ty, wView, h).build();
        addRenderableWidget(viewMenuBtn);
        lx += wView + 2;

        snapMenuBtn = Button.builder(Component.literal("Snap ▾"), b -> toggleTopMenu(TopMenu.SNAP))
                .bounds(lx, ty, wSnap, h).build();
        addRenderableWidget(snapMenuBtn);
        lx += wSnap + 2;

        trackMenuBtn = Button.builder(Component.literal("Track ▾"), b -> toggleTopMenu(TopMenu.TRACK))
                .bounds(lx, ty, wTrack, h).build();
        addRenderableWidget(trackMenuBtn);
        lx += wTrack;

        topStatusLeftBound = lx + 8;
        topStatusRightBound = buildX - 9;
        addRenderableWidget(Button.builder(Component.literal("Build"), b -> commitAndClose())
                .bounds(buildX, ty, wBuild, h).build());

        // ===== 2. FULL-WIDTH BOTTOM BAR — 3 Balanced Zones (Left: Scale | Center: Tools | Right: Actions) =====
        int wSelect = fitBtnW(54, "[V] Select", "V Select");
        int wPen = fitBtnW(42, "[P] Pen", "P Pen");
        int wSwitch = fitBtnW(54, "[S] Switch", "S Switch");
        int wRuler = fitBtnW(48, "[T] Scale", "T Scale");
        int wProt = fitBtnW(50, "[O] Angle", "O Angle");
        int wParallel = fitBtnW(54, "+Parallel");
        int wPresets = fitBtnW(58, "Presets ▴", "Presets ▾");

        int botGap = 2;
        int botDiv = 8;
        int toolsW = wSelect + botGap + wPen + botGap + wSwitch + botDiv + wRuler + botGap + wProt;
        int actionsW = wParallel + botDiv + wPresets;
        if (toolsW + actionsW + 18 > this.width) {
            botGap = 1;
            botDiv = 4;
            toolsW = wSelect + botGap + wPen + botGap + wSwitch + botDiv + wRuler + botGap + wProt;
            actionsW = wParallel + botDiv + wPresets;
        }
        int botDivOff = botDiv >= 8 ? 3 : 1;
        int by = this.height - BOTTOM_BAR_H + 4;

        int actionsX = this.width - actionsW - 6;
        int toolsX = Math.max(6, Math.min(actionsX - toolsW - 8, (this.width - toolsW) / 2));
        bottomToolsX0 = toolsX;

        // Center Zone: [V Select] [P Pen] [S Switch]  │  [T Scale] [O Angle]
        int btx = toolsX;
        selectBtn = Button.builder(Component.literal("[V] Select"), b -> setToolMode(ToolMode.SELECT))
                .bounds(btx, by, wSelect, h).build();
        addRenderableWidget(selectBtn);
        btx += wSelect + botGap;

        penBtn = Button.builder(Component.literal("P Pen"), b -> setToolMode(ToolMode.PEN))
                .bounds(btx, by, wPen, h).build();
        addRenderableWidget(penBtn);
        btx += wPen + botGap;

        switchBtn = Button.builder(Component.literal("S Switch"), b -> setToolMode(ToolMode.SWITCH))
                .bounds(btx, by, wSwitch, h).build();
        addRenderableWidget(switchBtn);
        btx += wSwitch;
        bottomBarDividers.add(btx + botDivOff);
        btx += botDiv;

        rulerBtn = Button.builder(Component.literal("T Scale"), b -> setToolMode(ToolMode.RULER))
                .bounds(btx, by, wRuler, h).build();
        addRenderableWidget(rulerBtn);
        btx += wRuler + botGap;

        protractorBtn = Button.builder(Component.literal("O Angle"), b -> setToolMode(ToolMode.PROTRACTOR))
                .bounds(btx, by, wProt, h).build();
        addRenderableWidget(protractorBtn);

        // Right Zone: [+Parallel]  │  [Presets ▾]
        int bax = actionsX;
        addRenderableWidget(Button.builder(Component.literal("+Parallel"), b -> TrackGraphSession.get().duplicateSelectedParallel(5.0))
                .bounds(bax, by, wParallel, h).build());
        bax += wParallel;
        bottomBarDividers.add(bax + botDivOff);
        bax += botDiv;

        presetsBtn = Button.builder(Component.literal(presetsUi.isOpen() ? "Presets ▴" : "Presets ▾"), b -> setPresetsOpen(!presetsUi.isOpen()))
                .bounds(bax, by, wPresets, h).build();
        addRenderableWidget(presetsBtn);

        // ===== 2b. FLOATING PEN TRACK-TYPE SUB-BAR (above bottom bar tools when Pen is active) =====
        int ph = 16;
        int wP1 = fitBtnW(44, "[1 Line]", "1 Line");
        int wP2 = fitBtnW(42, "[2 Arc]", "2 Arc");
        int wP3 = fitBtnW(52, "[3 Curve]", "3 Curve");
        int wP4 = fitBtnW(62, "[4 S-Curve]", "4 S-Curve");
        int wPSingle = fitBtnW(52, "[5 Single]", "5 Chain");
        penBarW = 4 + wP1 + 2 + wP2 + 2 + wP3 + 2 + wP4 + 8 + wPSingle + 4;
        penBarH = 22;
        penBarX0 = Math.max(4, Math.min(this.width - penBarW - 4, toolsX + (toolsW - penBarW) / 2));
        penBarY0 = this.height - BOTTOM_BAR_H - penBarH - 4;
        int pbx = penBarX0 + 4;
        int pby = penBarY0 + 3;

        penLineBtn = Button.builder(Component.literal("1 Line"), b -> setPenMode(PenMode.STRAIGHT))
                .bounds(pbx, pby, wP1, ph).build();
        addRenderableWidget(penLineBtn);
        penModeWidgets.add(penLineBtn);
        pbx += wP1 + 2;

        penArcBtn = Button.builder(Component.literal("2 Arc"), b -> setPenMode(PenMode.ARC))
                .bounds(pbx, pby, wP2, ph).build();
        addRenderableWidget(penArcBtn);
        penModeWidgets.add(penArcBtn);
        pbx += wP2 + 2;

        penCurveBtn = Button.builder(Component.literal("3 Curve"), b -> setPenMode(PenMode.CURVE))
                .bounds(pbx, pby, wP3, ph).build();
        addRenderableWidget(penCurveBtn);
        penModeWidgets.add(penCurveBtn);
        pbx += wP3 + 2;

        penSCurveBtn = Button.builder(Component.literal("4 S-Curve"), b -> setPenMode(PenMode.S_CURVE))
                .bounds(pbx, pby, wP4, ph).build();
        addRenderableWidget(penSCurveBtn);
        penModeWidgets.add(penSCurveBtn);
        pbx += wP4;
        penBarDivX = pbx + 3;
        pbx += 8;

        penSingleBtn = Button.builder(Component.literal("[5 Single]"), b -> togglePenSingleStructure())
                .bounds(pbx, pby, wPSingle, ph).build();
        addRenderableWidget(penSingleBtn);
        penModeWidgets.add(penSingleBtn);

        syncPenModeWidgets();
        // Floating Angle mode sub-bar (centered above bottom toolbar when O Angle is active)
        angleModeWidgets.clear();
        int wA1 = 68;
        int wA2 = 76;
        angleBarW = wA1 + wA2 + 10;
        angleBarH = 22;
        angleBarX0 = Math.max(4, Math.min(this.width - angleBarW - 4, toolsX + (toolsW - angleBarW) / 2));
        angleBarY0 = this.height - BOTTOM_BAR_H - angleBarH - 4;
        int abx = angleBarX0 + 4;
        int aby = angleBarY0 + 3;

        angleCenterBtn = Button.builder(Component.literal("1 Center"), b -> setAngleMode(AngleMode.CENTER))
                .bounds(abx, aby, wA1, ph).build();
        addRenderableWidget(angleCenterBtn);
        angleModeWidgets.add(angleCenterBtn);
        abx += wA1 + 2;

        angleEdgeBtn = Button.builder(Component.literal("2 Edge Arc"), b -> setAngleMode(AngleMode.EDGE_ARC))
                .bounds(abx, aby, wA2, ph).build();
        addRenderableWidget(angleEdgeBtn);
        angleModeWidgets.add(angleEdgeBtn);

        syncAngleModeWidgets();
        updateToolLabels();

        presetsUi.init(this.width, this.height, BOTTOM_BAR_H, h, this.font);
        singleInspUi.init(TOP_BAR_H, RULER_SIZE, this.font);
        multiInspUi.init(this.width, TOP_BAR_H, RULER_SIZE, this.font);
        guideInspUi.init(this.width, this.height, BOTTOM_BAR_H, this.font);
        // ===== 5. TOP MENU BAR DROPDOWNS (registered last so they render on top & receive clicks first) =====
        int menuItemH = 18;
        int editW = 158;
        int viewW = 160;
        int snapW = 156;
        int trackW = 156;

        // Edit dropdown
        undoBtn = Button.builder(Component.literal("Undo (Ctrl+Z)"), b -> TrackGraphSession.get().undo())
                .bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, undoBtn);
        redoBtn = Button.builder(Component.literal("Redo (Ctrl+Y)"), b -> TrackGraphSession.get().redo())
                .bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, redoBtn);
        addMenuWidget(editMenuWidgets, Button.builder(Component.literal("Clear Graph"), b -> {
            TrackGraphSession.get().clear();
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, editW, menuItemH).build());
        delSelGuideBtn = Button.builder(Component.literal("Delete Selected Guide"), b -> {
            if (MeasureGuideStore.get().deleteSelected()) {
                showToast("Removed selected guide");
            }
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, delSelGuideBtn);
        clearScaleGuidesBtn = Button.builder(Component.literal("Clear Scale Guides"), b -> {
            int count = MeasureGuideStore.get().clearRulers();
            pendingRulerStart = null;
            showToast(count > 0 ? "Cleared " + count + " scale guide(s)" : "No scale guides to clear");
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearScaleGuidesBtn);
        clearAngleGuidesBtn = Button.builder(Component.literal("Clear Angle Guides"), b -> {
            int count = MeasureGuideStore.get().clearProtractors();
            pendingEdgeArcStart = null;
            pendingEdgeArcTrackYaw = null;
            pendingEdgeArcRefCenter = null;
            pendingProtCenter = null;
            pendingProtRadius = null;
            pendingProtBaseYaw = null;
            showToast(count > 0 ? "Cleared " + count + " angle guide(s)" : "No angle guides to clear");
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearAngleGuidesBtn);
        clearAllGuidesBtn = Button.builder(Component.literal("Clear All Guides"), b -> {
            MeasureGuideStore.get().clearAll();
            resetPendingGuidePlacement();
            showToast("Cleared all placed scales & protractors");
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, editW, menuItemH).build();
        addMenuWidget(editMenuWidgets, clearAllGuidesBtn);

        // View dropdown
        addMenuWidget(viewMenuWidgets, Button.builder(Component.literal("Center on Player"), b -> {
            centerOnPlayer();
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, viewW, menuItemH).build());
        addMenuWidget(viewMenuWidgets, Button.builder(Component.literal("Fit to Graph"), b -> {
            fitViewToGraph();
            setOpenTopMenu(TopMenu.NONE);
        }).bounds(0, 0, viewW, menuItemH).build());

        viewRotButton = Button.builder(Component.literal("Orient: " + camera.orientationLabel()), b -> {
            camera.rotateQuarterTurn(Minecraft.getInstance().gameDirectory);
            b.setMessage(Component.literal("Orient: " + camera.orientationLabel()));
            showToast("Map orientation: " + camera.orientationLabel() + " (saved)");
        }).bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, viewRotButton);

        mapModeBtn = Button.builder(Component.literal("Map: " + MapRegionCache.get().getViewMode().label), b -> cycleMapViewMode())
                .bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, mapModeBtn);
        dimsButton = Button.builder(Component.literal(dimsLabel()), b -> {
            showDimensions = !showDimensions;
            b.setMessage(Component.literal(dimsLabel()));
        }).bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, dimsButton);
        uiScaleButton = Button.builder(Component.literal(uiScaleMenuLabel()), b -> cycleStudioGuiScale())
                .bounds(0, 0, viewW, menuItemH).build();
        addMenuWidget(viewMenuWidgets, uiScaleButton);

        // Snap dropdown
        gridButton = Button.builder(Component.literal(gridLabel()), b -> cycleGridStep())
                .bounds(0, 0, snapW, menuItemH).build();
        addMenuWidget(snapMenuWidgets, gridButton);
        flatYButton = Button.builder(Component.literal(elevationModeLabel()), b -> cycleElevationMode())
                .bounds(0, 0, snapW, menuItemH).build();
        addMenuWidget(snapMenuWidgets, flatYButton);

        // Track dropdown
        gradeButton = Button.builder(Component.literal(gradeLabel()), b -> {
            TrackGraphSession.GradeMode next = TrackGraphSession.get().cycleGradeMode();
            b.setMessage(Component.literal(gradeLabel()));
            String hint = switch (next) {
                case OFF -> "Terrain Grading: OFF";
                case SLOPE_1_1 -> "Terrain Grading: 1:1 (45° Slopes & Valleys)";
                case SLOPE_1_2 -> "Terrain Grading: 1:2 (Gentle Slopes & Valleys)";
            };
            showToast(hint);
        }).bounds(0, 0, trackW, menuItemH).build();
        addMenuWidget(trackMenuWidgets, gradeButton);
        styleBtn = Button.builder(Component.literal("Track Style... (B)"), b -> {
            setOpenTopMenu(TopMenu.NONE);
            Minecraft.getInstance().setScreen(new TrackSettingsScreen(this));
        }).bounds(0, 0, trackW, menuItemH).build();
        addMenuWidget(trackMenuWidgets, styleBtn);

        setOpenTopMenu(openTopMenu);
    }

    private void addMenuWidget(List<Button> list, Button btn) {
        list.add(btn);
        addRenderableWidget(btn);
    }

    void cycleMapViewMode() {
        MapRegionCache.MapViewMode next = MapRegionCache.get().cycleViewMode();
        if (mapModeBtn != null) {
            mapModeBtn.setMessage(Component.literal("Map: " + next.label));
        }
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
        if (gridButton != null) {
            gridButton.setMessage(Component.literal(gridLabel()));
        }
        showToast("Snap " + gridLabel());
    }

    private double sampleSurfaceTrackY(double wx, double wz) {
        double fallback = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getY() : 64.0;
        return MapRegionCache.get().getTrackY((int) Math.floor(wx), (int) Math.floor(wz), fallback);
    }

    private double getEffectiveFixedY() {
        return Double.isFinite(fixedTrackY) ? fixedTrackY : sampleSurfaceTrackY(camera.centerX(), camera.centerZ());
    }

    private String elevationModeLabel() {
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

    private String gradeLabel() {
        return switch (TrackGraphSession.get().getGradeMode()) {
            case OFF -> "Grading: OFF";
            case SLOPE_1_1 -> "Grading: 1:1";
            case SLOPE_1_2 -> "Grading: 1:2";
        };
    }

    private String uiScaleMenuLabel() {
        if (StudioGuiScale.getMode() == 0) {
            return "GUI Scale: Auto";
        }
        return "GUI Scale: " + StudioGuiScale.resolveEffectiveScale(Minecraft.getInstance()) + "x";
    }

    private void cycleStudioGuiScale() {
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
        if (flatYButton != null) {
            flatYButton.setMessage(Component.literal(elevationModeLabel()));
        }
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
        if (flatYButton != null) {
            flatYButton.setMessage(Component.literal(elevationModeLabel()));
        }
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
        return openTopMenu != TopMenu.NONE && menuPopX0 < singleInspUi.rightEdge() + 4;
    }

    private boolean isGuideCardVisible(TrackGraphSession session) {
        return guideInspUi.isVisible(presetsUi.isOpen());
    }

    private void syncInspectorWidgets(TrackGraphSession session) {
        boolean multi = session.hasMultiSelection();
        TrackNode sel = session.getNode(session.getSelectedNodeId());
        boolean single = !multi && sel != null && !topMenuOverlapsLeftInspector();
        singleInspUi.sync(session, sel, single);
        guideInspUi.sync(isGuideCardVisible(session));
        multiInspUi.sync(session, multi);
    }

    private String dimsLabel() {
        return showDimensions ? "Dimensions: ON" : "Dimensions: OFF";
    }

    double resolvePresetY(double cx, double cz) {
        if (elevationMode == ElevationMode.FIXED) {
            return getEffectiveFixedY();
        }
        return sampleSurfaceTrackY(cx, cz);
    }

    private String gridLabel() {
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
        boolean overOverlayEarly = (isPenBarVisible() && StudioGuiChrome.isInsideRect(mouseX, mouseY, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && StudioGuiChrome.isInsideRect(mouseX, mouseY, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || presetsUi.isPointInside(mouseX, mouseY)
                || (openTopMenu != TopMenu.NONE && StudioGuiChrome.isInsideRect(mouseX, mouseY, menuPopX0, menuPopY0, menuPopW, menuPopH))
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
        boolean overDock = (isPenBarVisible() && StudioGuiChrome.isInsideRect(mouseX, mouseY, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && StudioGuiChrome.isInsideRect(mouseX, mouseY, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || presetsUi.isPointInside(mouseX, mouseY)
                || (openTopMenu != TopMenu.NONE && StudioGuiChrome.isInsideRect(mouseX, mouseY, menuPopX0, menuPopY0, menuPopW, menuPopH))
                || (inspNode != null && !topMenuOverlapsLeftInspector() && singleInspUi.isPointInside(mouseX, mouseY))
                || guideInspUi.isPointInside(mouseX, mouseY, presetsUi.isOpen())
                || (isMulti && multiInspUi.isPointInside(mouseX, mouseY))
                || profileModel.isPointInside(mouseX, mouseY);

        List<IVec3d> activeProfilePts = null;

        if (mouseY >= mapTop && mouseY < mapBottom && !isPanning && !keyRotateController.isActive() && !overDock) {
            double pickRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());

            if (draggingNodeId != null) {
                TrackNode dragged = session.getNode(draggingNodeId);
                if (dragged != null) {
                    trackSnap.applySnaps(session, rawWX, rawWZ, dragged.pos.y(), dragged.id, null, true, gridStep);
                    if (showDimensions && camera.pixelsPerBlock() >= 3.0) {
                        trackLayerRenderer.drawTrackSpacingGuide(gg, this.font, session, dragged.pos, dragged.id, gauge);
                    }
                }
                if (weldTarget != null) {
                    int wx = (int) Math.round(worldToScreenX(weldTarget.pos.x(), weldTarget.pos.z()));
                    int wz = (int) Math.round(worldToScreenY(weldTarget.pos.x(), weldTarget.pos.z()));
                    gg.fill(wx - 7, wz - 7, wx + 8, wz + 8, 0xFF000000);
                    gg.fill(wx - 6, wz - 6, wx + 7, wz + 7, COLOR_WELD);
                    gg.drawString(this.font, "[WELD]", wx + 10, wz - 4, COLOR_WELD, true);
                }
            } else if (draggingHandle == null) {
                if (toolMode == ToolMode.SELECT) {
                    TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
                    if (nearHandle != null) {
                        int hx = (int) Math.round(worldToScreenX(nearHandle.handlePos().x(), nearHandle.handlePos().z()));
                        int hz = (int) Math.round(worldToScreenY(nearHandle.handlePos().x(), nearHandle.handlePos().z()));
                        gg.drawString(this.font, "HANDLE", hx + 8, hz - 4, COLOR_HANDLE, true);
                    } else if (!isGroupDragging && !isBoxSelecting) {
                        TrackNode hoverNode = session.findNearestNode(rawWorld, pickRadius);
                        if (hoverNode != null) {
                            int hx = (int) Math.round(worldToScreenX(hoverNode.pos.x(), hoverNode.pos.z()));
                            int hz = (int) Math.round(worldToScreenY(hoverNode.pos.x(), hoverNode.pos.z()));
                            int ringCol = 0xEE55FFFF;
                            gg.fill(hx - 7, hz - 7, hx + 8, hz - 6, ringCol);
                            gg.fill(hx - 7, hz + 7, hx + 8, hz + 8, ringCol);
                            gg.fill(hx - 7, hz - 6, hx - 6, hz + 7, ringCol);
                            gg.fill(hx + 7, hz - 6, hx + 8, hz + 7, ringCol);
                        }
                    }
                } else if (toolMode == ToolMode.PEN) {
                    if (penDraggingCurve && penCurveTargetPos != null) {
                        if (penDragIsNewStart) {
                            int sx = (int) Math.round(worldToScreenX(penCurveTargetPos.x(), penCurveTargetPos.z()));
                            int sz = (int) Math.round(worldToScreenY(penCurveTargetPos.x(), penCurveTargetPos.z()));
                            if (penCurveDragged && penCurveDragHandleLen >= 0.5) {
                                IVec3d hFwd = penCurveTargetPos.add(math.fromYaw(penCurveDragHandleLen, penCurveDragYaw));
                                IVec3d hBack = penCurveTargetPos.add(math.fromYaw(penCurveDragHandleLen, TrackNode.normalizeYaw(penCurveDragYaw + 180f)));
                                double hx = worldToScreenX(hFwd.x(), hFwd.z());
                                double hz = worldToScreenY(hFwd.x(), hFwd.z());
                                double bx = worldToScreenX(hBack.x(), hBack.z());
                                double bz = worldToScreenY(hBack.x(), hBack.z());
                                draw2d.drawLine(gg, bx, bz, hx, hz, 0xCCFFFFFF, 1);
                                int ihx = (int) Math.round(hx), ihz = (int) Math.round(hz);
                                int ibx = (int) Math.round(bx), ibz = (int) Math.round(bz);
                                gg.fill(ihx - 4, ihz - 4, ihx + 5, ihz + 5, 0xFF000000);
                                gg.fill(ihx - 3, ihz - 3, ihx + 4, ihz + 4, COLOR_HANDLE);
                                gg.fill(ibx - 3, ibz - 3, ibx + 4, ibz + 4, COLOR_HANDLE);
                            }
                            gg.fill(sx - 5, sz - 5, sx + 6, sz + 6, 0xFF000000);
                            gg.fill(sx - 3, sz - 3, sx + 4, sz + 4, COLOR_NODE_SELECTED);
                            if (showDimensions) {
                                draw2d.drawDimensionPill(gg, this.font, penCurveTargetPos,
                                        String.format("START ∠%.0f° H:%.1fm", penCurveDragYaw, penCurveDragHandleLen),
                                        COLOR_RUBBER_BAND);
                            }
                        } else {
                            TrackNode sel = session.getNode(session.getSelectedNodeId());
                            if (sel != null && sel.pos.distanceTo(penCurveTargetPos) >= 1.0) {
                                int portA = TrackGraphSession.portForDirection(math, sel.yaw, penCurveTargetPos.subtract(sel.pos));
                                float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                float endYaw = penCurveDragged ? penCurveDragYaw : math.toYaw(penCurveTargetPos.subtract(sel.pos));
                                float endBack = TrackNode.normalizeYaw(endYaw + 180f);
                                double hA = penStartCustomHandleLen;
                                double hB = penCurveDragged ? penCurveDragHandleLen : 0.0;
                                List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, penCurveTargetPos, endBack, hA, hB);
                                trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                activeProfilePts = previewPts;

                                if (penCurveDragged && penCurveDragHandleLen >= 0.5) {
                                    IVec3d hOut = penCurveTargetPos.add(math.fromYaw(penCurveDragHandleLen, endYaw));
                                    IVec3d hIn = penCurveTargetPos.add(math.fromYaw(penCurveDragHandleLen, endBack));
                                    double ox = worldToScreenX(hOut.x(), hOut.z()), oy = worldToScreenY(hOut.x(), hOut.z());
                                    double ix = worldToScreenX(hIn.x(), hIn.z()), iy = worldToScreenY(hIn.x(), hIn.z());
                                    draw2d.drawLine(gg, ix, iy, ox, oy, 0xCCFFFFFF, 1);
                                    int iox = (int) Math.round(ox), ioy = (int) Math.round(oy);
                                    int iix = (int) Math.round(ix), iiy = (int) Math.round(iy);
                                    gg.fill(iox - 4, ioy - 4, iox + 5, ioy + 5, 0xFF000000);
                                    gg.fill(iox - 3, ioy - 3, iox + 4, ioy + 4, COLOR_HANDLE);
                                    gg.fill(iix - 4, iiy - 4, iix + 5, iiy + 5, 0xFF000000);
                                    gg.fill(iix - 3, iiy - 3, iix + 4, iiy + 4, COLOR_HANDLE);
                                }
                                if (showDimensions) {
                                    TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                    String label = pm.minRadius() < 500.0
                                            ? String.format("CURVE L:%.1fm R%.0f H:%.1f", pm.arcLength(), pm.minRadius(), hB)
                                            : String.format("CURVE L:%.1fm H:%.1f", pm.arcLength(), hB);
                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                    draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                }
                            }
                        }
                    } else if (penMode == PenMode.ARC && penArcEndPos != null && session.getSelectedNodeId() != null) {
                        TrackNode sel = session.getNode(session.getSelectedNodeId());
                        if (sel != null) {
                            TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(math, sel.pos, hoverWorld, penArcEndPos);
                            if (sol != null) {
                                List<IVec3d> previewPts = curveMath.sampleThreePointArcPts(sel.pos, penArcEndPos, sol, session);
                                trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                activeProfilePts = previewPts;

                                if (showDimensions) {
                                    double cx = worldToScreenX(sol.center().x(), sol.center().z());
                                    double cy = worldToScreenY(sol.center().x(), sol.center().z());
                                    draw2d.drawLine(gg, cx, cy, worldToScreenX(sel.pos.x(), sel.pos.z()), worldToScreenY(sel.pos.x(), sel.pos.z()), 0x77FFE066, 1);
                                    draw2d.drawLine(gg, cx, cy, worldToScreenX(penArcEndPos.x(), penArcEndPos.z()), worldToScreenY(penArcEndPos.x(), penArcEndPos.z()), 0x77FFE066, 1);
                                    int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
                                    gg.fill(icx - 4, icy, icx + 5, icy + 1, 0xDDFFE066);
                                    gg.fill(icx, icy - 4, icx + 1, icy + 5, 0xDDFFE066);
                                    draw2d.drawDimensionPill(gg, this.font, sol.center(), String.format("R%.0fm", sol.radius()), COLOR_RUBBER_BAND);

                                    TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                    String label = String.format("ARC R%.0f (%.0f°) L:%.1fm%s",
                                            sol.radius(), sol.sweepDeg(), pm.arcLength(), sol.needsSplit() ? " [2 segs]" : "");
                                    int col = sol.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                    draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                }
                            } else {
                                List<IVec3d> chordPts = List.of(sel.pos, penArcEndPos);
                                trackLayerRenderer.drawRealisticTrack(gg, chordPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                if (showDimensions) {
                                    IVec3d mid = sel.pos.add(penArcEndPos).scale(0.5);
                                    draw2d.drawDimensionPill(gg, this.font, mid, "Move off chord to bend arc", COLOR_RUBBER_BAND);
                                }
                            }
                            int ex = (int) Math.round(worldToScreenX(penArcEndPos.x(), penArcEndPos.z()));
                            int ez = (int) Math.round(worldToScreenY(penArcEndPos.x(), penArcEndPos.z()));
                            gg.fill(ex - 4, ez - 4, ex + 5, ez + 5, 0xFF000000);
                            gg.fill(ex - 2, ez - 2, ex + 3, ez + 3, COLOR_RUBBER_BAND);
                        }
                    } else {
                        TrackNode nearNode = session.findNearestNode(rawWorld, pickRadius);
                        if (nearNode != null) {
                            int nx = (int) Math.round(worldToScreenX(nearNode.pos.x(), nearNode.pos.z()));
                            int nz = (int) Math.round(worldToScreenY(nearNode.pos.x(), nearNode.pos.z()));
                            if (session.getSelectedNodeId() != null && session.getSelectedNodeId() != nearNode.id) {
                                gg.drawString(this.font, "[CONNECT]", nx + 8, nz - 14, COLOR_WELD, true);
                            } else if (session.getSelectedNodeId() == null) {
                                gg.drawString(this.font, "[START]", nx + 8, nz - 14, COLOR_NODE_SELECTED, true);
                            }
                        } else {
                            if (showDimensions && camera.pixelsPerBlock() >= 3.0) {
                                int excludeId = session.getSelectedNodeId() != null ? session.getSelectedNodeId() : -1;
                                trackLayerRenderer.drawTrackSpacingGuide(gg, this.font, session, hoverWorld, excludeId, gauge);
                            }
                            if (session.getSelectedNodeId() != null) {
                                TrackNode sel = session.getNode(session.getSelectedNodeId());
                                if (sel != null) {
                                    switch (penMode) {
                                        case STRAIGHT -> {
                                            IVec3d target = computeStraightTarget(sel, rawWX, rawWZ, baseY, session);
                                            if (sel.pos.distanceTo(target) >= 1.0) {
                                                List<IVec3d> previewPts = List.of(sel.pos, target);
                                                trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                                    float cYaw = math.toYaw(target.subtract(sel.pos));
                                                    String label = String.format("STRAIGHT L:%.1fm ∠%.0f°", pm.arcLength(), cYaw);
                                                    int col = COLOR_RUBBER_BAND;
                                                    if (Math.abs(target.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                                                        double gPct = ((target.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                                                        label += String.format(" %+.1f%%", gPct);
                                                        if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                        else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                    }
                                                    draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                                }
                                            }
                                        }
                                        case ARC -> {
                                            if (sel.pos.distanceTo(hoverWorld) >= 1.2) {
                                                int portA = TrackGraphSession.portForDirection(math, sel.yaw, hoverWorld.subtract(sel.pos));
                                                float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                                TrackGraphSession.ArcSolution previewArc = TrackGraphSession.solveCircularArc(math, sel.pos, depYawA, hoverWorld);
                                                if (previewArc != null) {
                                                    List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, hoverWorld,
                                                            TrackNode.normalizeYaw(previewArc.endYaw() + 180f),
                                                            previewArc.handleLen(), previewArc.handleLen());
                                                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                                    activeProfilePts = previewPts;
                                                    if (showDimensions) {
                                                        trackLayerRenderer.drawArcRadiusGuide(gg, this.font, previewArc, sel.pos, hoverWorld);
                                                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                                        String label = String.format("ARC L:%.1fm R%.0f (%.0f°)",
                                                                pm.arcLength(), previewArc.radius(), previewArc.sweepDeg());
                                                        int col = previewArc.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                        if (Math.abs(hoverWorld.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                                                            double gPct = ((hoverWorld.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                                                            label += String.format(" %+.1f%%", gPct);
                                                            if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                            else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                        }
                                                        draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                                    }
                                                } else {
                                                    float chordYaw = math.toYaw(hoverWorld.subtract(sel.pos));
                                                    boolean collinear = GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f;
                                                    List<IVec3d> chordPts = List.of(sel.pos, hoverWorld);
                                                    trackLayerRenderer.drawRealisticTrack(gg, chordPts, collinear ? COLOR_RUBBER_BAND : 0xCCFFAA22, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                                    activeProfilePts = chordPts;
                                                    if (showDimensions) {
                                                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(chordPts);
                                                        String msg = collinear
                                                                ? String.format("STRAIGHT L:%.1fm", pm.arcLength())
                                                                : "Sweep too sharp — shorten or split";
                                                        draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), msg, collinear ? COLOR_RUBBER_BAND : 0xFFFFB84D);
                                                    }
                                                }
                                            }
                                        }
                                        case CURVE -> {
                                            if (sel.pos.distanceTo(hoverWorld) >= 1.2) {
                                                float depYawA;
                                                if (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && !sel.yawManuallySet && session.countEdgesForNode(sel.id) == 0) {
                                                    depYawA = sel.yaw;
                                                } else {
                                                    int portA = TrackGraphSession.portForDirection(math, sel.yaw, hoverWorld.subtract(sel.pos));
                                                    depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                                }
                                                float endYaw = math.toYaw(hoverWorld.subtract(sel.pos));
                                                List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, hoverWorld,
                                                        TrackNode.normalizeYaw(endYaw + 180f), penStartCustomHandleLen, 0.0);
                                                trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                                    String label = pm.minRadius() < 500.0
                                                            ? String.format("CURVE L:%.1fm R%.0f (drag to bend)", pm.arcLength(), pm.minRadius())
                                                            : String.format("CURVE L:%.1fm (drag to bend)", pm.arcLength());
                                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                    if (Math.abs(hoverWorld.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                                                        double gPct = ((hoverWorld.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                                                        label += String.format(" %+.1f%%", gPct);
                                                        if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                        else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                    }
                                                    draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                                }
                                            }
                                        }
                                        case S_CURVE -> {
                                            if (sel.pos.distanceTo(hoverWorld) >= 1.5) {
                                                TrackCurveMath.SCurveParams sp = curveMath.computeSCurveParams(sel, hoverWorld, session);
                                                List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, sp.depYaw(), hoverWorld,
                                                        TrackNode.normalizeYaw(sp.depYaw() + 180f), sp.handleLen(), sp.handleLen());
                                                trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, this.width, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                                                    String label = pm.minRadius() < 500.0
                                                            ? String.format("S-CURVE L:%.1fm Δ%.1fm R%.0f", pm.arcLength(), sp.lateralOffset(), pm.minRadius())
                                                            : String.format("S-CURVE L:%.1fm Δ%.1fm", pm.arcLength(), sp.lateralOffset());
                                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                    draw2d.drawDimensionPill(gg, this.font, pm.midPoint(), label, col);
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    int cx = (int) Math.round(worldToScreenX(hoverWX, hoverWZ));
                    int cz = (int) Math.round(worldToScreenY(hoverWX, hoverWZ));
                    gg.fill(cx - 2, cz - 2, cx + 3, cz + 3, 0xCCFFFFFF);
                } else if (toolMode == ToolMode.SWITCH) {
                    double switchPick = Math.max(1.2, 12.0 / camera.pixelsPerBlock());
                    TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, switchPick);
                    TrackGraphSession.CurveHit curveHit = (edgeHit == null)
                            ? session.findNearestCurveEdge(rawWorld, switchPick)
                            : null;
                    IVec3d badgePos = (edgeHit != null) ? edgeHit.projectedPos()
                            : (curveHit != null) ? curveHit.projectedPos() : null;
                    if (badgePos != null) {
                        int hx = (int) Math.round(worldToScreenX(badgePos.x(), badgePos.z()));
                        int hz = (int) Math.round(worldToScreenY(badgePos.x(), badgePos.z()));
                        gg.fill(hx - 6, hz - 6, hx + 7, hz + 7, 0xFF000000);
                        gg.fill(hx - 5, hz - 5, hx + 6, hz + 6, COLOR_NODE_SWITCH);
                        gg.drawString(this.font, "[+SWITCH]", hx + 9, hz - 4, 0xFFFF88EE, true);
                    }
                }
            }
        }

        // Live snap & alignment cues for Scale / Angle placement and dragging
        IVec3d guidePreviewWorld = hoverWorld;
        GuideSnapEngine.ProtractorArmSnap guidePreviewArm = null;
        GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview = null;
        if (mouseY >= mapTop && mouseY < mapBottom && !isPanning && !keyRotateController.isActive() && !overDock) {
            if (draggingGuide != null) {
                MeasureGuideStore store = MeasureGuideStore.get();
                switch (draggingGuide.kind()) {
                    case RULER_A -> {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.a.y(),
                                    new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, true, gridStep);
                        }
                    }
                    case RULER_B -> {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.b.y(),
                                    new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, true, gridStep);
                        }
                    }
                    case PROTRACTOR_CENTER -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null && !p.lockBase && !p.lockRay) {
                            guidePreviewWorld = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, p.center.y(), draggingGuide, true, gridStep);
                        }
                    }
                    case PROTRACTOR_BASE -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null) {
                            guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, null, draggingGuide, true);
                        }
                    }
                    case PROTRACTOR_RAY -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null) {
                            guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, draggingGuide, true);
                        }
                    }
                    default -> {
                    }
                }
            } else if (toolMode == ToolMode.RULER) {
                TrackNode anchor = (pendingRulerStart != null)
                        ? new TrackNode(-1, pendingRulerStart, 0f, TrackNode.NodeKind.ENDPOINT)
                        : null;
                guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, baseY, anchor, null, true, gridStep);
                int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFEE88);
                gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFEE88);
            } else if (toolMode == ToolMode.PROTRACTOR) {
                if (angleMode == AngleMode.EDGE_ARC && pendingProtCenter == null) {
                    if (pendingEdgeArcStart == null) {
                        guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, baseY, null, null, true, gridStep);
                        int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                        int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                        gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFFF88);
                        gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFFF88);
                    } else {
                        edgeCenterPreview = guideSnap.computeEdgeArcCenter(session, pendingEdgeArcStart, pendingEdgeArcTrackYaw, rawWX, rawWZ, true, gridStep);
                        guidePreviewWorld = edgeCenterPreview.center();
                    }
                } else if (pendingProtCenter == null) {
                    guidePreviewWorld = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, baseY, null, true, gridStep);
                    int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                    int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                    gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCC88FFEE);
                    gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCC88FFEE);
                } else {
                    guidePreviewArm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, true);
                    guidePreviewWorld = pendingProtCenter.add(math.fromYaw(guidePreviewArm.radius(), guidePreviewArm.yaw()));
                }
            }
        }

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

        // Sync Undo/Redo, Edit guide actions, and Node Inspector states
        MeasureGuideStore guideStore = MeasureGuideStore.get();
        boolean isEditMenuOpen = (openTopMenu == TopMenu.EDIT);
        if (undoBtn != null) undoBtn.active = isEditMenuOpen && session.canUndo();
        if (redoBtn != null) redoBtn.active = isEditMenuOpen && session.canRedo();
        if (delSelGuideBtn != null) delSelGuideBtn.active = isEditMenuOpen && guideStore.hasSelection();
        if (clearScaleGuidesBtn != null) clearScaleGuidesBtn.active = isEditMenuOpen && guideStore.hasRulers();
        if (clearAngleGuidesBtn != null) clearAngleGuidesBtn.active = isEditMenuOpen && guideStore.hasProtractors();
        if (clearAllGuidesBtn != null) clearAllGuidesBtn.active = isEditMenuOpen && !guideStore.isEmpty();
        syncInspectorWidgets(session);

        // Slim top bar (dark-stone Minecraft GUI chrome with beveled zone dividers)
        gg.fill(0, 0, this.width, TOP_BAR_H, COLOR_BAR);
        gg.fill(0, 0, this.width, 1, 0xFF4A4A4A);
        gg.fill(0, TOP_BAR_H - 1, this.width, TOP_BAR_H, 0xFF000000);
        for (int dx : topBarDividers) {
            gg.fill(dx, 5, dx + 1, TOP_BAR_H - 5, 0xFF141414);
            gg.fill(dx + 1, 5, dx + 2, TOP_BAR_H - 5, 0xFF5E5E5E);
        }
        if (brandW > 0) {
            gg.drawString(this.font, brandText, brandX0 + 2, 9, 0xFFE6E6E6, false);
        }

        // Right-aligned read-only quick-status summary slot beside Build (only when room allows)
        int availStatusW = topStatusRightBound - topStatusLeftBound;
        if (availStatusW >= 64) {
            String status = String.format("%s · %s · %s · %s",
                    viewRotLabel(), MapRegionCache.get().getViewMode().label, gridLabel(), shortElevationSummary());
            if (this.font.width(status) + 12 > availStatusW) {
                status = String.format("%s · %s · %s",
                        viewRotLabel(), MapRegionCache.get().getViewMode().label, shortElevationSummary());
            }
            if (this.font.width(status) + 12 > availStatusW) {
                status = String.format("%s · %s", viewRotLabel(), shortElevationSummary());
            }
            int sw = this.font.width(status) + 12;
            if (sw <= availStatusW) {
                int sx = topStatusRightBound - sw;
                StudioGuiChrome.drawMcSlot(gg, sx, 4, sw, 18);
                gg.drawString(this.font, status, sx + 6, 9, 0xFFD0D8E0, false);
            }
        }

        // Full-width bottom bar (dark-stone Minecraft GUI chrome mirroring top bar)
        int botTop = this.height - BOTTOM_BAR_H;
        gg.fill(0, botTop, this.width, this.height, COLOR_BAR);
        gg.fill(0, botTop, this.width, botTop + 1, 0xFF000000);
        gg.fill(0, botTop + 1, this.width, botTop + 2, 0xFF4A4A4A);
        for (int dx : bottomBarDividers) {
            gg.fill(dx, botTop + 5, dx + 1, this.height - 5, 0xFF141414);
            gg.fill(dx + 1, botTop + 5, dx + 2, this.height - 5, 0xFF5E5E5E);
        }
        if (showDimensions) {
            terrainGridRenderer.drawScaleBar(gg, this.font, botTop, bottomToolsX0, gauge);
        }

        // Floating Pen track-type sub-bar (visible when Pen tool is active)
        if (isPenBarVisible()) {
            drawFloatingPanel(gg, penBarX0, penBarY0, penBarW, penBarH);
            if (penBarDivX > 0) {
                gg.fill(penBarDivX, penBarY0 + 4, penBarDivX + 1, penBarY0 + penBarH - 4, 0xFF141414);
                gg.fill(penBarDivX + 1, penBarY0 + 4, penBarDivX + 2, penBarY0 + penBarH - 4, 0xFF5E5E5E);
            }
        }
        // Floating Angle mode sub-bar (visible when O Angle tool is active)
        if (isAngleBarVisible()) {
            drawFloatingPanel(gg, angleBarX0, angleBarY0, angleBarW, angleBarH);
        }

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

        if (openTopMenu != TopMenu.NONE) {
            StudioGuiChrome.drawMcPanel(gg, menuPopX0, menuPopY0, menuPopW, menuPopH);
            if (openTopMenu == TopMenu.EDIT && editMenuDivY > 0) {
                StudioGuiChrome.drawMcDividerH(gg, menuPopX0 + 6, editMenuDivY, menuPopX0 + menuPopW - 6);
                gg.drawString(this.font, "GUIDES", menuPopX0 + 7, editMenuDivY + 5, 0xFFFFCC55, false);
            }
        }

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private void drawFloatingPanel(GuiGraphics gg, int x0, int y0, int w, int h) {
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);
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
        boolean overTopMenu = openTopMenu != TopMenu.NONE && StudioGuiChrome.isInsideRect(mx, my, menuPopX0, menuPopY0, menuPopW, menuPopH);
        if (!overInsp && !overPop && !overTopMenu) {
            unfocusAllInputs();
        }
        if (my < TOP_BAR_H
                || my >= this.height - BOTTOM_BAR_H
                || (isPenBarVisible() && StudioGuiChrome.isInsideRect(mx, my, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && StudioGuiChrome.isInsideRect(mx, my, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || overPop
                || overTopMenu
                || overInsp) {
            return super.mouseClicked(mx, my, button);
        }
        if (openTopMenu != TopMenu.NONE) {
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

    private IVec3d computeStraightTarget(TrackNode sel, double rawWX, double rawWZ, double baseY, TrackGraphSession session) {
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
