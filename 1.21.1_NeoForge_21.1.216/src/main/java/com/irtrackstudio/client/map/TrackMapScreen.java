package com.irtrackstudio.client.map;

import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.MinecraftClient;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.text.PlayerMessage;
import com.irtrackstudio.graph.CompiledPiece;
import com.irtrackstudio.graph.GraphCompiler;
import com.irtrackstudio.graph.TrackEdge;
import com.irtrackstudio.graph.TrackGraphSession;
import com.irtrackstudio.graph.TrackNode;
import com.irtrackstudio.graph.TrackPresets;
import com.irtrackstudio.net.CommitGraphPacket;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * Interactive 2D top-down track CAD screen with Figma-style tool modes:
 * - [V] Select (free-form cursor): select/drag nodes, drag Bézier handles, weld endpoints
 * - [P] Pen (draw & connect): place/extend tracks, click any node to connect two isolated tracks
 * - [S] Switch / Split: click straight edges for switches, click curves to split smoothly
 */
public class TrackMapScreen extends Screen {
    private enum ToolMode {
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

    private enum PenMode {
        STRAIGHT("Line"),
        ARC("Arc"),
        CURVE("Curve"),
        S_CURVE("S-Curve");

        final String label;

        PenMode(String label) {
            this.label = label;
        }
    }

    private enum AngleMode {
        CENTER,
        EDGE_ARC
    }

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

    private Vec3d penArcEndPos = null;
    private boolean penDraggingCurve = false;
    private boolean penDragIsNewStart = false;
    private Vec3d penCurveTargetPos = null;
    private float penCurveDragYaw = 0f;
    private double penCurveDragHandleLen = 0.0;
    private boolean penCurveDragged = false;
    private double penStartCustomHandleLen = 0.0;

    private static final String[] DIRS = {"N", "E", "S", "W"};
    private static final String CLIENT_PREFS_PATH = "config/irtrackstudio-client.properties";
    private static int savedMapQuarterTurns = 0; // Default: N-Up (0) like JourneyMap
    private static boolean prefsLoaded = false;

    private double viewCenterX;
    private double viewCenterZ;
    private double pixelsPerBlock = 10.0;
    // 0 = N-Up (-Z up, +X right), 1 = E-Up (+X up, +Z right), 2 = S-Up (+Z up, -X right), 3 = W-Up (-X up, -Z right)
    private int mapQuarterTurns = 0;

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
    private int presetRadius = 16;

    private Double alignGuideX = null;
    private Double alignGuideZ = null;
    private Vec3d alignSourceX = null;
    private Vec3d alignSourceZ = null;
    private Vec3d guideSnapPoint = null;
    private String guideSnapLabel = null;
    private Vec3d guideAngleRayOrigin = null;
    private Float guideAngleRayYaw = null;

    private Integer draggingNodeId = null;
    private boolean draggingNodeWasSelected = false;
    private boolean draggingNodeMoved = false;
    private boolean draggingNodeUndoPushed = false;
    private double nodeDragStartMouseX = 0.0;
    private double nodeDragStartMouseY = 0.0;
    private record HandleGuideSnap(float yaw, String badge, Vec3d guideSegA, Vec3d guideSegB) {
    }

    private TrackGraphSession.HandleHit draggingHandle = null;
    private HandleGuideSnap activeHandleSnap = null;
    private Vec3d activeHandleOrigin = null;
    private double activeHandleLen = 0.0;
    private boolean isKeyRotatingHandle = false;
    private int keyRotateNodeId = -1;
    private float keyRotateOrigYaw = 0f;
    private boolean keyRotateOrigManual = false;
    private Map<Integer, double[]> keyRotateOrigHandles = null;
    private boolean keyRotateFlip180 = false;
    private boolean keyRotateUndoPushed = false;
    private double keyRotateOrbitPx = 48.0;
    private double keyRotateVirtDX = 48.0;
    private double keyRotateVirtDY = 0.0;
    private double keyRotateLastMouseX = 0.0;
    private double keyRotateLastMouseY = 0.0;
    private boolean cursorHiddenForRotate = false;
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
    private Vec3d groupDragOriginWorld = null;
    private Vec3d groupDragLastDelta = Vec3d.ZERO;
    private int groupDragClickedNodeId = -1;
    private TrackEdge groupDragClickedEdge = null;
    private boolean groupDragFromEmptyBox = false;
    private Map<Integer, Vec3d> groupDragOrigPositions = null;
    private boolean groupDragMoved = false;
    private boolean groupDragUndoPushed = false;
    private boolean groupDragHadMulti = false;
    private double groupDragStartMouseX = 0.0;
    private double groupDragStartMouseY = 0.0;

    private int lastClickedNodeId = -1;
    private long lastClickTimeMs = 0L;
    private int lastClickedEdgeId = -1;
    private long lastEdgeClickTimeMs = 0L;

    // Interactive Elevation Profile (Height Map) editor state
    private record ProfileNodeMarker(
            int nodeId,
            double s,
            double trackY,
            double groundY,
            double worldX,
            double worldZ,
            TrackNode.NodeKind kind,
            boolean selected,
            int screenX,
            int screenY
    ) {
    }

    private record ProfileBtn(int x0, int y0, int w, int h, String id, String label) {
    }

    private boolean profileVisible = false;
    private int profX0, profY0, profW, profH;
    private int profPlotX0, profPlotY0, profPlotW, profPlotH;
    private double profMinY = 0.0, profMaxY = 10.0;
    private double profTotalLen = 0.0;
    private boolean profInteractive = false;
    private List<Integer> profActiveNodeIds = Collections.emptyList();
    private List<ProfileNodeMarker> profNodes = Collections.emptyList();
    private List<Vec3d> profSamplesWorld = Collections.emptyList();
    private List<ProfileBtn> profButtons = Collections.emptyList();
    private Integer profDraggingNodeId = null;
    private boolean profDragUndoPushed = false;
    private double profDragMinY = 0.0, profDragMaxY = 10.0;
    private boolean profDragSnappedGround = false;
    private Integer profHoveredNodeId = null;
    private Vec3d profHoverWorldPos = null;
    private int profLastClickedNodeId = -1;
    private long profLastClickMs = 0L;

    private boolean hasSelBoxBounds = false;
    private int selBoxX0, selBoxY0, selBoxX1, selBoxY1;
    private double selRawMinSX, selRawMaxSX, selRawMinSY, selRawMaxSY;
    private int hoveredScaleCorner = -1;
    private int draggingScaleCorner = -1;
    private Map<Integer, Vec3d> scaleOrigPositions = null;
    private Map<Integer, double[]> scaleOrigHandles = null;
    private Vec3d scaleCornerAnchorWorld = null;
    private Vec3d scaleCenterWorld = null;
    private Vec3d scaleStartMouseWorld = null;
    private double scaleLastFactor = 1.0;
    private boolean scaleUndoPushed = false;
    private TrackEdge hoveredEdge = null;

    private Vec3d pendingRulerStart = null;
    private AngleMode angleMode = AngleMode.CENTER;
    private Vec3d pendingEdgeArcStart = null;
    private Float pendingEdgeArcTrackYaw = null;
    private Vec3d pendingEdgeArcRefCenter = null;
    private Vec3d pendingProtCenter = null;
    private Double pendingProtRadius = null;
    private Float pendingProtBaseYaw = null;
    private MeasureGuideStore.HandleHit draggingGuide = null;
    private Vec3d guideDragLastWorld = null;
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

    private boolean presetsOpen = false;
    private final List<Button> presetWidgets = new ArrayList<>();
    private final List<Button> penModeWidgets = new ArrayList<>();
    private final List<Integer> topBarDividers = new ArrayList<>();
    private final List<Integer> bottomBarDividers = new ArrayList<>();
    private Button penLineBtn;
    private Button penArcBtn;
    private Button penCurveBtn;
    private Button penSCurveBtn;
    private int penBarX0, penBarY0, penBarW, penBarH;
    private final List<Button> inspectorWidgets = new ArrayList<>();
    private final List<Button> multiInspectorWidgets = new ArrayList<>();
    private Button inspSmoothBtn;
    private Button inspFitArcBtn;
    private Button inspHApplyBtn;
    private Button inspPromoteBtn;
    private Button multiPasteBtn;
    private EditBox yawInput;
    private EditBox yInput;
    private EditBox handleInput;
    private EditBox multiYInput;
    private EditBox radiusInput;
    private int lastInspNodeId = -1;
    private float lastInspYaw = Float.NaN;
    private double lastInspY = Double.NaN;
    private double lastInspHandle = Double.NaN;
    private double lastMultiY = Double.NaN;
    private int lastMultiCount = -1;
    private int bottomToolsX0;
    private int popX0, popY0, popW, popH;
    private int popRLabelX, popRLabelY, popMUnitX, popDivY, popSec1Y, popSec2Y;
    private Button delSelGuideBtn;
    private Button clearScaleGuidesBtn;
    private Button clearAngleGuidesBtn;
    private Button clearAllGuidesBtn;
    private final List<Button> guideInspectorWidgets = new ArrayList<>();
    private EditBox guideVal1Input;
    private EditBox guideVal2Input;
    private Button guideNudge1A, guideNudge1B, guideNudge1C, guideNudge1D;
    private Button guideNudge2A, guideNudge2B, guideNudge2C;
    private Button guideLock1Btn;
    private Button guideLock2Btn;
    private Button guideDeleteBtn;
    private int guideCardX0, guideCardY0, guideCardW, guideCardH;
    private int guideDiv1Y, guideSec1Y, guideDiv2Y, guideSec2Y;
    private int lastGuideKey = 0;
    private double lastGuideVal1 = Double.NaN;
    private double lastGuideVal2 = Double.NaN;
    private int inspX0, inspY0, inspW, inspH;
    private int inspDiv1Y, inspSec1Y, inspDiv2Y, inspSec2Y;
    private int multiInspX0, multiInspY0, multiInspW, multiInspH;
    private int multiDiv1Y, multiSec1Y, multiDiv2Y, multiSec2Y;

    private record CachedEdge(
            TrackEdge edge,
            List<Vec3d> pts,
            List<Vec3d> leftRail,
            List<Vec3d> rightRail,
            List<Vec3d> leftBed,
            List<Vec3d> rightBed,
            double minX, double maxX, double minZ, double maxZ,
            CurveMetrics metrics,
            int railColor,
            boolean isTurnout
    ) {
    }

    private long cachedGeomVersion = -1L;
    private double cachedGauge = -1.0;
    private final List<CachedEdge> cachedEdges = new ArrayList<>();
    private final List<Vec3d> cachedCrossings = new ArrayList<>();

    public TrackMapScreen() {
        super(Component.literal("IR Track Studio — 2D Map"));
        centerOnPlayer();
        this.mapQuarterTurns = loadSavedQuarterTurns();
        MapRegionCache.get().markLoadedChunksForRefresh();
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

    private static int loadSavedQuarterTurns() {
        if (!prefsLoaded) {
            prefsLoaded = true;
            File file = new File(Minecraft.getInstance().gameDirectory, CLIENT_PREFS_PATH);
            if (file.isFile()) {
                Properties props = new Properties();
                try (FileInputStream fis = new FileInputStream(file)) {
                    props.load(fis);
                    String raw = props.getProperty("map_quarter_turns");
                    if (raw != null) {
                        savedMapQuarterTurns = Integer.parseInt(raw.trim()) & 3;
                    }
                } catch (IOException | NumberFormatException ignored) {
                    savedMapQuarterTurns = 0;
                }
            }
        }
        return savedMapQuarterTurns;
    }

    private static void saveQuarterTurns(int turns) {
        savedMapQuarterTurns = turns & 3;
        prefsLoaded = true;
        File file = new File(Minecraft.getInstance().gameDirectory, CLIENT_PREFS_PATH);
        Properties props = new Properties();
        if (file.isFile()) {
            try (FileInputStream fis = new FileInputStream(file)) {
                props.load(fis);
            } catch (IOException ignored) {
            }
        }
        props.setProperty("map_quarter_turns", String.valueOf(savedMapQuarterTurns));
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            props.store(fos, "IR Track Studio client preferences");
        } catch (IOException ignored) {
        }
    }

    private String viewRotLabel() {
        return DIRS[mapQuarterTurns] + "-Up";
    }

    private void centerOnPlayer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            this.viewCenterX = mc.player.getX();
            this.viewCenterZ = mc.player.getZ();
        }
    }

    private void resetGroupDragState() {
        this.isGroupDragging = false;
        this.groupDragOrigPositions = null;
        this.groupDragOriginWorld = null;
        this.groupDragLastDelta = Vec3d.ZERO;
        this.groupDragClickedNodeId = -1;
        this.groupDragClickedEdge = null;
        this.groupDragFromEmptyBox = false;
        this.groupDragMoved = false;
        this.groupDragUndoPushed = false;
        this.groupDragHadMulti = false;
    }

    private Vec3d screenDeltaToWorld(double screenDx, double screenDz) {
        return switch (mapQuarterTurns) {
            case 1 -> new Vec3d(-screenDz, 0.0, screenDx);
            case 2 -> new Vec3d(-screenDx, 0.0, -screenDz);
            case 3 -> new Vec3d(screenDz, 0.0, -screenDx);
            default -> new Vec3d(screenDx, 0.0, screenDz);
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
        return toolMode == ToolMode.PROTRACTOR && !presetsOpen;
    }

    private void setAngleMode(AngleMode mode) {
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
        return toolMode == ToolMode.PEN && !presetsOpen;
    }

    private void setPenMode(PenMode mode) {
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

    private void cyclePenMode() {
        PenMode[] vals = PenMode.values();
        setPenMode(vals[(penMode.ordinal() + 1) % vals.length]);
    }

    private void togglePenSingleStructure() {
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

    private void warpCursorToGui(double guiX, double guiY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isWindowActive()) {
            return;
        }
        Window win = mc.getWindow();
        double clampedX = Math.max(6.0, Math.min(this.width - 6.0, guiX));
        double clampedY = Math.max(TOP_BAR_H + 6.0, Math.min(this.height - BOTTOM_BAR_H - 6.0, guiY));
        double winX = clampedX * ((double) win.getScreenWidth() / Math.max(1, win.getGuiScaledWidth()));
        double winY = clampedY * ((double) win.getScreenHeight() / Math.max(1, win.getGuiScaledHeight()));
        GLFW.glfwSetCursorPos(win.getWindow(), winX, winY);
        this.lastMouseX = clampedX;
        this.lastMouseY = clampedY;
    }

    private void setCursorHiddenForRotate(boolean hidden) {
        if (this.cursorHiddenForRotate == hidden) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            GLFW.glfwSetInputMode(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR,
                    hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
        }
        this.cursorHiddenForRotate = hidden;
    }

    private void startKeyHandleRotate(TrackGraphSession session) {
        if (session.getSelectedCount() != 1) {
            showToast("Select a single node to rotate its handle (E)");
            return;
        }
        TrackNode node = session.getNode(session.getSelectedNodeId());
        if (node == null) {
            showToast("Select a single node to rotate its handle (E)");
            return;
        }
        unfocusAllInputs();
        this.draggingHandle = null;
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        this.isKeyRotatingHandle = true;
        this.keyRotateNodeId = node.id;
        this.keyRotateOrigYaw = node.yaw;
        this.keyRotateOrigManual = node.yawManuallySet;
        this.keyRotateOrigHandles = session.captureConnectedHandleLengths(node.id);
        this.keyRotateUndoPushed = false;
        this.keyRotateFlip180 = false;
        double hLen = session.getSelectedHandleLength();
        this.keyRotateOrbitPx = Double.isFinite(hLen) ? Math.max(36.0, Math.min(96.0, hLen * pixelsPerBlock)) : 48.0;
        Vec3d fwd = VecUtil.fromYaw(1.0, node.yaw);
        double dsx = dirToScreenX(fwd.x, fwd.z);
        double dsy = dirToScreenY(fwd.x, fwd.z);
        double dn = Math.hypot(dsx, dsy);
        if (dn > 1e-4) {
            this.keyRotateVirtDX = (dsx / dn) * keyRotateOrbitPx;
            this.keyRotateVirtDY = (dsy / dn) * keyRotateOrbitPx;
        } else {
            this.keyRotateVirtDX = keyRotateOrbitPx;
            this.keyRotateVirtDY = 0.0;
        }
        this.keyRotateLastMouseX = this.lastMouseX;
        this.keyRotateLastMouseY = this.lastMouseY;
        setCursorHiddenForRotate(true);
        if (this.lastMouseX < 24.0 || this.lastMouseX > this.width - 24.0
                || this.lastMouseY < TOP_BAR_H + 24.0 || this.lastMouseY > this.height - BOTTOM_BAR_H - 24.0) {
            double cx = this.width * 0.5;
            double cy = this.height * 0.5;
            warpCursorToGui(cx, cy);
            this.keyRotateLastMouseX = cx;
            this.keyRotateLastMouseY = cy;
        }
    }

    private void confirmKeyHandleRotate() {
        if (this.cursorHiddenForRotate) {
            TrackNode n = TrackGraphSession.get().getNode(this.keyRotateNodeId);
            if (n != null) {
                double nsx = worldToScreenX(n.pos.x, n.pos.z);
                double nsy = worldToScreenY(n.pos.x, n.pos.z);
                if (nsx >= 0.0 && nsx <= this.width && nsy >= TOP_BAR_H && nsy <= this.height - BOTTOM_BAR_H) {
                    Vec3d fwd = VecUtil.fromYaw(1.0, n.yaw);
                    double dsx = dirToScreenX(fwd.x, fwd.z);
                    double dsy = dirToScreenY(fwd.x, fwd.z);
                    double dn = Math.hypot(dsx, dsy);
                    if (dn > 1e-4) {
                        warpCursorToGui(nsx + (dsx / dn) * keyRotateOrbitPx, nsy + (dsy / dn) * keyRotateOrbitPx);
                    }
                }
            }
            setCursorHiddenForRotate(false);
        }
        this.isKeyRotatingHandle = false;
        this.keyRotateNodeId = -1;
        this.keyRotateOrigHandles = null;
        this.keyRotateUndoPushed = false;
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        this.lastInspYaw = Float.NaN;
        this.lastInspHandle = Double.NaN;
    }

    private void updateKeyHandleRotate(TrackGraphSession session, double mouseX, double mouseY) {
        if (!isKeyRotatingHandle) {
            return;
        }
        TrackNode rotNode = session.getNode(keyRotateNodeId);
        if (rotNode == null || session.getSelectedCount() != 1 || !Minecraft.getInstance().isWindowActive()) {
            confirmKeyHandleRotate();
            return;
        }
        double mdx = mouseX - keyRotateLastMouseX;
        double mdy = mouseY - keyRotateLastMouseY;
        keyRotateLastMouseX = mouseX;
        keyRotateLastMouseY = mouseY;

        if (!isPanning) {
            boolean freeForm = Screen.hasAltDown();
            keyRotateVirtDX += mdx;
            keyRotateVirtDY += mdy;
            double vdist = Math.hypot(keyRotateVirtDX, keyRotateVirtDY);
            if (!freeForm && vdist > 1e-3) {
                keyRotateVirtDX = (keyRotateVirtDX / vdist) * keyRotateOrbitPx;
                keyRotateVirtDY = (keyRotateVirtDY / vdist) * keyRotateOrbitPx;
            }

            double nsx = worldToScreenX(rotNode.pos.x, rotNode.pos.z);
            double nsy = worldToScreenY(rotNode.pos.x, rotNode.pos.z);
            double aimWX = screenToWorldX(nsx + keyRotateVirtDX, nsy + keyRotateVirtDY);
            double aimWZ = screenToWorldZ(nsx + keyRotateVirtDX, nsy + keyRotateVirtDY);
            double dist = Math.hypot(aimWX - rotNode.pos.x, aimWZ - rotNode.pos.z);
            if (dist > 0.25) {
                HandleGuideSnap hSnap = freeForm ? null : snapHandleBearing(rotNode.pos.x, rotNode.pos.z, aimWX, aimWZ, false);
                float aimYaw = (hSnap != null)
                        ? hSnap.yaw()
                        : TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(aimWX - rotNode.pos.x, 0.0, aimWZ - rotNode.pos.z)));
                float targetNodeYaw = TrackNode.normalizeYaw(aimYaw + (keyRotateFlip180 ? 180f : 0f));
                if (!keyRotateUndoPushed && GraphCompiler.angleDelta(targetNodeYaw, keyRotateOrigYaw) > 0.05f) {
                    session.pushUndoSnapshot();
                    keyRotateUndoPushed = true;
                }
                session.setNodeYawRaw(rotNode.id, targetNodeYaw, true);
                if (freeForm && dist >= 1.0) {
                    if (Double.isFinite(session.getSelectedHandleLength())) {
                        if (!keyRotateUndoPushed) {
                            session.pushUndoSnapshot();
                            keyRotateUndoPushed = true;
                        }
                        session.setNodeHandleLengthRaw(rotNode.id, dist);
                    }
                    keyRotateOrbitPx = Math.max(36.0, Math.min(96.0, Math.hypot(keyRotateVirtDX, keyRotateVirtDY)));
                }
                activeHandleSnap = hSnap;
                activeHandleOrigin = rotNode.pos;
                activeHandleLen = freeForm ? dist : (keyRotateOrbitPx / Math.max(0.1, pixelsPerBlock));
            } else {
                activeHandleSnap = null;
                activeHandleOrigin = rotNode.pos;
                activeHandleLen = 0.0;
            }

            // Re-center hidden OS cursor only near screen edges so user can spin endlessly without per-frame warping
            if (mouseX < 20.0 || mouseX > this.width - 20.0
                    || mouseY < TOP_BAR_H + 20.0 || mouseY > this.height - BOTTOM_BAR_H - 20.0) {
                double cx = this.width * 0.5;
                double cy = this.height * 0.5;
                warpCursorToGui(cx, cy);
                keyRotateLastMouseX = cx;
                keyRotateLastMouseY = cy;
            }
        }
    }

    private void cancelKeyHandleRotate(TrackGraphSession session) {
        if (keyRotateNodeId >= 0) {
            session.setNodeYawRaw(keyRotateNodeId, keyRotateOrigYaw, keyRotateOrigManual);
            session.restoreConnectedHandleLengths(keyRotateOrigHandles);
        }
        confirmKeyHandleRotate();
        showToast("Handle rotation cancelled");
    }

    private void setToolMode(ToolMode mode) {
        this.toolMode = mode;
        if (this.isKeyRotatingHandle) {
            confirmKeyHandleRotate();
        }
        this.draggingHandle = null;
        this.activeHandleSnap = null;
        this.activeHandleOrigin = null;
        this.activeHandleLen = 0.0;
        this.draggingNodeId = null;
        this.weldTarget = null;
        this.isBoxSelecting = false;
        this.hoveredEdge = null;
        this.profDraggingNodeId = null;
        this.profDragUndoPushed = false;
        this.profDragSnappedGround = false;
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

    private void showToast(String msg) {
        this.toastText = msg;
        this.toastExpireMs = System.currentTimeMillis() + 2500L;
    }

    private void copySelectionWithToast() {
        int n = TrackGraphSession.get().copySelected();
        if (n > 0) {
            showToast("Copied " + n + " node(s) — Ctrl+V to paste");
        } else {
            showToast("Select nodes first to copy");
        }
    }

    private void pasteClipboardAt(boolean atCursor) {
        TrackGraphSession session = TrackGraphSession.get();
        double tx;
        double tz;
        if (atCursor && lastMouseY >= TOP_BAR_H && lastMouseY < this.height - BOTTOM_BAR_H) {
            tx = screenToWorldX(lastMouseX, lastMouseY);
            tz = screenToWorldZ(lastMouseX, lastMouseY);
        } else {
            tx = viewCenterX;
            tz = viewCenterZ;
        }
        double ty = resolvePlacementY(snap(tx), snap(tz), session);
        TrackGraphSession.PasteResult res = session.pasteAt(new Vec3d(tx, ty, tz), gridStep);
        if (res.nodesPasted() > 0) {
            setToolMode(ToolMode.SELECT);
            showToast("Pasted " + res.nodesPasted() + " node(s), " + res.edgesPasted() + " edge(s)"
                    + (res.edgeLimitHit() ? " [edge limit!]" : ""));
        } else {
            showToast("Clipboard empty — press Ctrl+C first");
        }
    }

    private void duplicateSelectionWithToast() {
        TrackGraphSession session = TrackGraphSession.get();
        Vec3d off = screenDeltaToWorld(4.0, 0.0);
        TrackGraphSession.PasteResult res = session.duplicateSelected(off.x, off.z);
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
        return fitBtnW(minW, 10, labels);
    }

    private int fitBtnW(int minW, int pad, String... labels) {
        int max = 0;
        for (String s : labels) {
            max = Math.max(max, this.font.width(s));
        }
        return Math.max(minW, max + pad);
    }

    private void setPresetsOpen(boolean open) {
        if (open && openTopMenu != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        this.presetsOpen = open;
        for (Button btn : presetWidgets) {
            btn.visible = open;
            btn.active = open;
        }
        if (radiusInput != null) {
            radiusInput.visible = open;
            radiusInput.active = open;
            radiusInput.setEditable(open);
            if (!open) {
                radiusInput.setFocused(false);
            } else {
                radiusInput.setValue(String.valueOf(presetRadius));
            }
        }
        if (presetsBtn != null) {
            presetsBtn.setMessage(Component.literal(open ? "Presets ▴" : "Presets ▾"));
        }
        syncPenModeWidgets();
        syncAngleModeWidgets();
    }

    private void setOpenTopMenu(TopMenu menu) {
        TopMenu target = (menu != null) ? menu : TopMenu.NONE;
        this.openTopMenu = target;
        if (target != TopMenu.NONE && presetsOpen) {
            this.presetsOpen = false;
            for (Button btn : presetWidgets) {
                btn.visible = false;
                btn.active = false;
            }
            if (radiusInput != null) {
                radiusInput.visible = false;
                radiusInput.active = false;
                radiusInput.setEditable(false);
                radiusInput.setFocused(false);
            }
            if (presetsBtn != null) {
                presetsBtn.setMessage(Component.literal("Presets ▾"));
            }
            syncPenModeWidgets();
            syncAngleModeWidgets();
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
        StudioGuiScale.applyForScreen(this);
        presetWidgets.clear();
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

        presetsBtn = Button.builder(Component.literal(presetsOpen ? "Presets ▴" : "Presets ▾"), b -> setPresetsOpen(!presetsOpen))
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

        // ===== 3. FLOATING PRESETS POPOVER (above bottom bar, right-aligned over Presets button) =====
        popW = 296;
        popH = 114;
        popX0 = Math.max(4, this.width - popW - 6);
        popY0 = this.height - BOTTOM_BAR_H - popH - 4;
        int popIx = popX0 + 8;

        // Section 1 Header: CURVES & ARCS  |  Radius: [-] [16] [+] m
        popSec1Y = popY0 + 10;
        int rCtrlY = popY0 + 6;
        int rCtrlH = 16;
        int rxEnd = popIx + 280;
        int mW = this.font.width("m");
        popMUnitX = rxEnd - mW;
        int rPlusX = popMUnitX - 2 - 16;
        int rBoxX = rPlusX - 2 - 36;
        int rMinusX = rBoxX - 2 - 16;
        int rLblW = this.font.width("Radius:");
        popRLabelX = rMinusX - 4 - rLblW;
        popRLabelY = rCtrlY + 4;

        addPresetWidget(Button.builder(Component.literal("-"), b -> {
            int step = Screen.hasShiftDown() ? 20 : (presetRadius > 64 ? 16 : 4);
            presetRadius = Math.max(8, presetRadius - step);
            if (radiusInput != null) radiusInput.setValue(String.valueOf(presetRadius));
        }).bounds(rMinusX, rCtrlY, 16, rCtrlH).build());

        radiusInput = new EditBox(this.font, rBoxX, rCtrlY, 36, rCtrlH, Component.literal("Radius"));
        radiusInput.setMaxLength(4);
        radiusInput.setValue(String.valueOf(presetRadius));
        radiusInput.setTextColor(0xFFEAF2FA);
        radiusInput.setResponder(text -> {
            if (text == null || text.trim().isEmpty()) {
                return;
            }
            try {
                int parsed = Integer.parseInt(text.trim());
                if (parsed >= 8 && parsed <= 300) {
                    presetRadius = parsed;
                }
            } catch (NumberFormatException ignored) {
            }
        });
        addRenderableWidget(radiusInput);

        addPresetWidget(Button.builder(Component.literal("+"), b -> {
            int step = Screen.hasShiftDown() ? 20 : (presetRadius >= 64 ? 16 : 4);
            presetRadius = Math.min(300, presetRadius + step);
            if (radiusInput != null) radiusInput.setValue(String.valueOf(presetRadius));
        }).bounds(rPlusX, rCtrlY, 16, rCtrlH).build());

        // Row 1: Curves & Arcs (4 flush buttons across 280px)
        int py1 = popY0 + 25;
        int px = popIx;
        addPresetWidget(Button.builder(Component.literal("Circle"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampCircle(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, presetRadius)) {
                showToast("Added Circle — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(px, py1, 68, h).build());
        px += 70;

        addPresetWidget(Button.builder(Component.literal("Ellipse"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampEllipse(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, presetRadius * 1.4, presetRadius * 0.85)) {
                showToast("Added Ellipse — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(px, py1, 69, h).build());
        px += 71;

        addPresetWidget(Button.builder(Component.literal("90° Arc"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampArc(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, presetRadius, 90.0)) {
                showToast("Added 90° Arc — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(px, py1, 69, h).build());
        px += 71;

        addPresetWidget(Button.builder(Component.literal("45° Arc"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampArc(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, presetRadius, 45.0)) {
                showToast("Added 45° Arc — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(px, py1, 68, h).build());

        // Section 2 Header: JUNCTIONS & YARDS
        popDivY = popY0 + 48;
        popSec2Y = popY0 + 54;

        // Row 2: Crossovers (2 flush buttons across 280px)
        int py2 = popY0 + 66;
        addPresetWidget(Button.builder(Component.literal("Single X-Over"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampSingleCrossover(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, 6.0, 28.0)) {
                showToast("Added Single X-Over — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(popIx, py2, 138, h).build());

        addPresetWidget(Button.builder(Component.literal("Double X-Over"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampDoubleCrossover(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, 6.0, 32.0)) {
                showToast("Added Double X-Over — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(popIx + 142, py2, 138, h).build());

        // Row 3: Crossings & Yards (2 flush buttons across 280px)
        int py3 = popY0 + 88;
        addPresetWidget(Button.builder(Component.literal("2-Track Cross"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampTwoTrackCrossing(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, 5.0, 24.0)) {
                showToast("Added 2-Track Cross — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(popIx, py3, 138, h).build());

        addPresetWidget(Button.builder(Component.literal("4-Track Ladder"), b -> {
            double cx = snap(viewCenterX);
            double cz = snap(viewCenterZ);
            if (TrackPresets.stampYardLadder(TrackGraphSession.get(), cx, resolvePresetY(cx, cz), cz, 4, 5.0, 36.0)) {
                showToast("Added 4-Track Ladder — drag to position");
            } else {
                showToast("Edge limit (" + TrackGraphSession.MAX_EDGES + ") reached — clear or build first");
            }
            setToolMode(ToolMode.SELECT);
            setPresetsOpen(false);
        }).bounds(popIx + 142, py3, 138, h).build());

        setPresetsOpen(presetsOpen);

        // ===== 4. FLOATING SINGLE-NODE INSPECTOR (top-left, sectioned Presets style) =====
        inspectorWidgets.clear();
        inspW = 224;
        inspH = 186;
        inspX0 = RULER_SIZE + 8;
        inspY0 = TOP_BAR_H + RULER_SIZE + 8;
        int ih = 16;
        int ix = inspX0 + 8;
        inspDiv1Y = inspY0 + 29;
        inspSec1Y = inspY0 + 35;
        int iy1 = inspY0 + 47;
        int iy2 = inspY0 + 66;
        int iy3 = inspY0 + 85;
        inspDiv2Y = inspY0 + 106;
        inspSec2Y = inspY0 + 112;
        int iy4 = inspY0 + 124;
        int iy5 = inspY0 + 143;
        int iy6 = inspY0 + 162;

        // Row 1: exact Yaw field + quick nudges (flush 208px)
        yawInput = new EditBox(this.font, ix + 34, iy1, 48, ih, Component.literal("Yaw"));
        yawInput.setMaxLength(10);
        yawInput.setValue("0.0");
        yawInput.setTextColor(0xFFFFFFFF);
        addRenderableWidget(yawInput);
        addInspectorWidget(Button.builder(Component.literal("✓"), b -> applyYawInput())
                .bounds(ix + 84, iy1, 18, ih).build());
        addInspectorWidget(Button.builder(Component.literal("-5°"), b -> TrackGraphSession.get().rotateSelectedNode(-5f))
                .bounds(ix + 104, iy1, 25, ih).build());
        addInspectorWidget(Button.builder(Component.literal("-1°"), b -> TrackGraphSession.get().rotateSelectedNode(-1f))
                .bounds(ix + 131, iy1, 24, ih).build());
        addInspectorWidget(Button.builder(Component.literal("+1°"), b -> TrackGraphSession.get().rotateSelectedNode(1f))
                .bounds(ix + 157, iy1, 24, ih).build());
        addInspectorWidget(Button.builder(Component.literal("+5°"), b -> TrackGraphSession.get().rotateSelectedNode(5f))
                .bounds(ix + 183, iy1, 25, ih).build());

        // Row 2: direct elevation Y field (abs like 72 / -10, or relative like +5 / ~-3) + ±1 + Surface (flush 208px)
        yInput = new EditBox(this.font, ix + 34, iy2, 48, ih, Component.literal("Y"));
        yInput.setMaxLength(10);
        yInput.setValue("64.0");
        yInput.setTextColor(0xFFFFFFFF);
        addRenderableWidget(yInput);
        addInspectorWidget(Button.builder(Component.literal("✓"), b -> applyYInput(yInput, false))
                .bounds(ix + 84, iy2, 18, ih).build());
        addInspectorWidget(Button.builder(Component.literal("-1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(-1.0))
                .bounds(ix + 104, iy2, 22, ih).build());
        addInspectorWidget(Button.builder(Component.literal("+1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(1.0))
                .bounds(ix + 128, iy2, 22, ih).build());
        addInspectorWidget(Button.builder(Component.literal("Surface"), b -> snapSelectedToGround())
                .bounds(ix + 152, iy2, 56, ih).build());

        // Row 3: direct handle length H field + Smooth + Fit Arc (flush 208px)
        handleInput = new EditBox(this.font, ix + 34, iy3, 48, ih, Component.literal("Handle"));
        handleInput.setMaxLength(8);
        handleInput.setValue("");
        handleInput.setTextColor(0xFFFFFFFF);
        addRenderableWidget(handleInput);
        inspHApplyBtn = Button.builder(Component.literal("✓"), b -> applyHandleInput())
                .bounds(ix + 84, iy3, 18, ih).build();
        addInspectorWidget(inspHApplyBtn);
        inspSmoothBtn = Button.builder(Component.literal("Smooth"), b -> TrackGraphSession.get().smoothSelectedNode())
                .bounds(ix + 104, iy3, 51, ih).build();
        addInspectorWidget(inspSmoothBtn);
        inspFitArcBtn = Button.builder(Component.literal("Fit Arc"), b -> {
            if (TrackGraphSession.get().fitArcToSelectedEdge()) {
                showToast("Fitted constant-radius circular arc");
            }
        }).bounds(ix + 157, iy3, 51, ih).build();
        addInspectorWidget(inspFitArcBtn);

        // Row 4: angle & grid snaps (flush 208px)
        addInspectorWidget(Button.builder(Component.literal("Snap 15°"), b -> TrackGraphSession.get().snapSelectedNodeYaw(15f))
                .bounds(ix, iy4, 68, ih).build());
        addInspectorWidget(Button.builder(Component.literal("Snap 45°"), b -> TrackGraphSession.get().snapSelectedNodeYaw(45f))
                .bounds(ix + 70, iy4, 68, ih).build());
        addInspectorWidget(Button.builder(Component.literal("Snap Grid"), b -> {
            double step = gridStep > 0.0 ? gridStep : 1.0;
            if (TrackGraphSession.get().snapSelectedToGrid(step)) {
                showToast(String.format("Snapped node to %.1fm grid", step));
            }
        }).bounds(ix + 140, iy4, 68, ih).build());

        // Row 5: switch / lock Y (flush 208px)
        inspPromoteBtn = Button.builder(Component.literal("+Switch"), b -> TrackGraphSession.get().promoteSelectedNodeToSwitch())
                .bounds(ix, iy5, 102, ih).build();
        addInspectorWidget(inspPromoteBtn);
        addInspectorWidget(Button.builder(Component.literal("Lock Y Here"), b -> {
            TrackNode sel = TrackGraphSession.get().getNode(TrackGraphSession.get().getSelectedNodeId());
            if (sel != null) {
                lockFixedYAt(sel.pos.y, Screen.hasShiftDown());
            }
        }).bounds(ix + 106, iy5, 102, ih).build());

        // Row 6: snap all / delete (flush 208px)
        addInspectorWidget(Button.builder(Component.literal("All → Surf"), b -> snapAllToSurface())
                .bounds(ix, iy6, 102, ih).build());
        addInspectorWidget(Button.builder(Component.literal("Delete"), b -> TrackGraphSession.get().deleteSelectedNode())
                .bounds(ix + 106, iy6, 102, ih).build());

        // ===== 4b. FLOATING FULL-STRUCTURE INSPECTOR (top-right, sectioned Presets style) =====
        multiInspectorWidgets.clear();
        multiInspW = 224;
        multiInspH = 167;
        multiInspX0 = this.width - multiInspW - 8;
        multiInspY0 = TOP_BAR_H + RULER_SIZE + 8;
        int mix = multiInspX0 + 8;
        multiDiv1Y = multiInspY0 + 29;
        multiSec1Y = multiInspY0 + 35;
        int miy1 = multiInspY0 + 47;
        int miy2 = multiInspY0 + 66;
        multiDiv2Y = multiInspY0 + 87;
        multiSec2Y = multiInspY0 + 93;
        int miy3 = multiInspY0 + 105;
        int miy4 = multiInspY0 + 124;
        int miy5 = multiInspY0 + 143;

        // Row 1: direct elevation Y field (levels all selected nodes, or +N / ~-N shifts) + ±1 + Surface (flush 208px)
        multiYInput = new EditBox(this.font, mix + 34, miy1, 48, ih, Component.literal("Multi Y"));
        multiYInput.setMaxLength(10);
        multiYInput.setValue("64.0");
        multiYInput.setTextColor(0xFFFFFFFF);
        addRenderableWidget(multiYInput);
        addMultiInspectorWidget(Button.builder(Component.literal("✓"), b -> applyYInput(multiYInput, true))
                .bounds(mix + 84, miy1, 18, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("-1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(-1.0))
                .bounds(mix + 104, miy1, 22, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("+1"), b -> TrackGraphSession.get().nudgeSelectedNodeY(1.0))
                .bounds(mix + 128, miy1, 22, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("Surface"), b -> snapSelectedToGround())
                .bounds(mix + 152, miy1, 56, ih).build());

        // Row 2: lock Y / snap all to surface (flush 208px)
        addMultiInspectorWidget(Button.builder(Component.literal("Lock Y Here"), b -> {
            TrackGraphSession s = TrackGraphSession.get();
            double sumY = 0.0;
            int cnt = 0;
            for (int id : s.getSelectedNodeIds()) {
                TrackNode n = s.getNode(id);
                if (n != null) {
                    sumY += n.pos.y;
                    cnt++;
                }
            }
            if (cnt > 0) {
                double avgY = sumY / cnt;
                boolean shift = Screen.hasShiftDown();
                if (!shift) {
                    s.setSelectedNodeY(avgY);
                }
                lockFixedYAt(avgY, shift);
            }
        }).bounds(mix, miy2, 102, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("All → Surf"), b -> snapAllToSurface())
                .bounds(mix + 106, miy2, 102, ih).build());

        // Row 3: straighten / snap grid (flush 208px)
        addMultiInspectorWidget(Button.builder(Component.literal("Straighten"), b -> straightenSelectedWithToast())
                .bounds(mix, miy3, 102, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("Snap Grid"), b -> {
            double step = gridStep > 0.0 ? gridStep : 1.0;
            if (TrackGraphSession.get().snapSelectedToGrid(step)) {
                showToast(String.format("Snapped selection to %.1fm grid", step));
            }
        }).bounds(mix + 106, miy3, 102, ih).build());

        // Row 4: copy / dup / rotate (flush 208px)
        addMultiInspectorWidget(Button.builder(Component.literal("Copy"), b -> copySelectionWithToast())
                .bounds(mix, miy4, 42, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("Dup"), b -> duplicateSelectionWithToast())
                .bounds(mix + 44, miy4, 38, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("-15°"), b -> TrackGraphSession.get().rotateSelectedNode(-15f))
                .bounds(mix + 84, miy4, 40, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("+15°"), b -> TrackGraphSession.get().rotateSelectedNode(15f))
                .bounds(mix + 126, miy4, 40, ih).build());
        addMultiInspectorWidget(Button.builder(Component.literal("90°"), b -> TrackGraphSession.get().rotateSelectedNode(90f))
                .bounds(mix + 168, miy4, 40, ih).build());

        // Row 5: paste / delete (flush 208px)
        multiPasteBtn = Button.builder(Component.literal("Paste"), b -> pasteClipboardAt(false))
                .bounds(mix, miy5, 102, ih).build();
        addMultiInspectorWidget(multiPasteBtn);
        addMultiInspectorWidget(Button.builder(Component.literal("Delete"), b -> TrackGraphSession.get().deleteSelectedNode())
                .bounds(mix + 106, miy5, 102, ih).build());

        // ===== 4c. SELECTED GUIDE INSPECTOR (bottom-right, sectioned Presets style) =====
        guideInspectorWidgets.clear();
        guideCardW = 224;
        guideCardH = 148;
        guideCardX0 = this.width - guideCardW - 8;
        guideCardY0 = this.height - BOTTOM_BAR_H - guideCardH - 6;
        int gix = guideCardX0 + 8;
        guideDiv1Y = guideCardY0 + 29;
        guideSec1Y = guideCardY0 + 35;
        int giy1 = guideCardY0 + 47;
        int giy2 = guideCardY0 + 66;
        guideDiv2Y = guideCardY0 + 87;
        guideSec2Y = guideCardY0 + 93;
        int giy3 = guideCardY0 + 105;
        int giy4 = guideCardY0 + 124;

        // Row 1: Len (Scale) or Sweep (Angle) + ✓ + 4 nudges (flush 208px)
        guideVal1Input = new EditBox(this.font, gix + 34, giy1, 48, ih, Component.literal("Guide1"));
        guideVal1Input.setMaxLength(10);
        guideVal1Input.setValue("0.0");
        guideVal1Input.setTextColor(0xFFFFFFFF);
        addRenderableWidget(guideVal1Input);
        addGuideInspectorWidget(Button.builder(Component.literal("✓"), b -> applyGuideVal1Input())
                .bounds(gix + 84, giy1, 18, ih).build());
        guideNudge1A = Button.builder(Component.literal("-5"), b -> adjustGuideVal1(MeasureGuideStore.get().getSelectedRuler() != null ? -5.0 : -15.0))
                .bounds(gix + 104, giy1, 25, ih).build();
        addGuideInspectorWidget(guideNudge1A);
        guideNudge1B = Button.builder(Component.literal("-1"), b -> adjustGuideVal1(MeasureGuideStore.get().getSelectedRuler() != null ? -1.0 : -5.0))
                .bounds(gix + 131, giy1, 24, ih).build();
        addGuideInspectorWidget(guideNudge1B);
        guideNudge1C = Button.builder(Component.literal("+1"), b -> adjustGuideVal1(MeasureGuideStore.get().getSelectedRuler() != null ? 1.0 : 5.0))
                .bounds(gix + 157, giy1, 24, ih).build();
        addGuideInspectorWidget(guideNudge1C);
        guideNudge1D = Button.builder(Component.literal("+5"), b -> adjustGuideVal1(MeasureGuideStore.get().getSelectedRuler() != null ? 5.0 : 15.0))
                .bounds(gix + 183, giy1, 25, ih).build();
        addGuideInspectorWidget(guideNudge1D);

        // Row 2: Angle (Scale) or Arm R (Angle) + ✓ + 3 buttons (flush 208px)
        guideVal2Input = new EditBox(this.font, gix + 34, giy2, 48, ih, Component.literal("Guide2"));
        guideVal2Input.setMaxLength(10);
        guideVal2Input.setValue("0.0");
        guideVal2Input.setTextColor(0xFFFFFFFF);
        addRenderableWidget(guideVal2Input);
        addGuideInspectorWidget(Button.builder(Component.literal("✓"), b -> applyGuideVal2Input())
                .bounds(gix + 84, giy2, 18, ih).build());
        guideNudge2A = Button.builder(Component.literal("-15°"), b -> adjustGuideVal2(MeasureGuideStore.get().getSelectedRuler() != null ? -15.0 : -1.0))
                .bounds(gix + 104, giy2, 33, ih).build();
        addGuideInspectorWidget(guideNudge2A);
        guideNudge2B = Button.builder(Component.literal("+15°"), b -> adjustGuideVal2(MeasureGuideStore.get().getSelectedRuler() != null ? 15.0 : 1.0))
                .bounds(gix + 139, giy2, 33, ih).build();
        addGuideInspectorWidget(guideNudge2B);
        guideNudge2C = Button.builder(Component.literal("Snap"), b -> {
            if (MeasureGuideStore.get().getSelectedRuler() != null) {
                snapSelectedGuideBearing15();
            } else {
                adjustGuideVal2(5.0);
            }
        }).bounds(gix + 174, giy2, 34, ih).build();
        addGuideInspectorWidget(guideNudge2C);

        // Row 3: Lock A/B (Scale) or Lock Base/Ray (Angle) (flush 208px)
        guideLock1Btn = Button.builder(Component.literal("Lock A"), b -> toggleGuideLock1())
                .bounds(gix, giy3, 102, ih).build();
        addGuideInspectorWidget(guideLock1Btn);
        guideLock2Btn = Button.builder(Component.literal("Lock B"), b -> toggleGuideLock2())
                .bounds(gix + 106, giy3, 102, ih).build();
        addGuideInspectorWidget(guideLock2Btn);

        // Row 4: Snap Grid / Delete (flush 208px)
        addGuideInspectorWidget(Button.builder(Component.literal("Snap Grid"), b -> snapSelectedGuideToGrid())
                .bounds(gix, giy4, 102, ih).build());
        guideDeleteBtn = Button.builder(Component.literal("Delete"), b -> {
            if (MeasureGuideStore.get().deleteSelected()) {
                showToast("Removed selected guide");
            }
        }).bounds(gix + 106, giy4, 102, ih).build();
        addGuideInspectorWidget(guideDeleteBtn);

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
        viewRotButton = Button.builder(Component.literal("Orient: " + viewRotLabel()), b -> {
            mapQuarterTurns = (mapQuarterTurns + 1) & 3;
            saveQuarterTurns(mapQuarterTurns);
            b.setMessage(Component.literal("Orient: " + viewRotLabel()));
            showToast("Map orientation: " + viewRotLabel() + " (saved)");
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

    private void cycleMapViewMode() {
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
            return (int) Math.floor(sel.pos.y);
        }
        for (TrackNode n : session.getNodes()) {
            return (int) Math.floor(n.pos.y);
        }
        return (int) Math.floor(sampleSurfaceTrackY(viewCenterX, viewCenterZ));
    }

    private void cycleGridStep() {
        gridStepIndex = (gridStepIndex + 1) % GRID_STEPS.length;
        gridStep = GRID_STEPS[gridStepIndex];
        if (gridButton != null) {
            gridButton.setMessage(Component.literal(gridLabel()));
        }
        showToast("Snap " + gridLabel());
    }

    private void applyYawInput() {
        if (yawInput == null) {
            return;
        }
        try {
            float parsed = Float.parseFloat(yawInput.getValue().trim());
            if (!Float.isFinite(parsed)) {
                showToast("Invalid angle");
                return;
            }
            if (TrackGraphSession.get().setSelectedNodeYaw(parsed)) {
                float norm = TrackNode.normalizeYaw(parsed);
                lastInspYaw = norm;
                yawInput.setValue(String.format("%.1f", norm));
                showToast(String.format("Node yaw set to %.1f°", norm));
            }
        } catch (NumberFormatException e) {
            showToast("Invalid angle");
        } finally {
            yawInput.setFocused(false);
        }
    }

    private void applyYInput(EditBox box, boolean multi) {
        if (box == null) {
            return;
        }
        String raw = box.getValue().trim();
        try {
            TrackGraphSession session = TrackGraphSession.get();
            if (raw.startsWith("~")) {
                double delta = Double.parseDouble(raw.substring(1).trim());
                if (!Double.isFinite(delta)) {
                    showToast("Invalid Y offset");
                    return;
                }
                if (session.nudgeSelectedNodeY(delta)) {
                    showToast(String.format("Shifted Y by %+.1f", delta));
                }
            } else if (raw.startsWith("+")) {
                double delta = Double.parseDouble(raw.substring(1).trim());
                if (!Double.isFinite(delta)) {
                    showToast("Invalid Y offset");
                    return;
                }
                if (session.nudgeSelectedNodeY(delta)) {
                    showToast(String.format("Shifted Y by %+.1f", delta));
                }
            } else {
                double target = Double.parseDouble(raw);
                if (!Double.isFinite(target)) {
                    showToast("Invalid Y elevation");
                    return;
                }
                double clamped = Math.max(-64.0, Math.min(320.0, target));
                if (session.setSelectedNodeY(clamped)) {
                    if (elevationMode == ElevationMode.FIXED) {
                        fixedTrackY = clamped;
                        if (flatYButton != null) {
                            flatYButton.setMessage(Component.literal(elevationModeLabel()));
                        }
                    }
                    if (multi) {
                        lastMultiY = clamped;
                    } else {
                        lastInspY = clamped;
                    }
                    box.setValue(String.format("%.1f", clamped));
                    showToast(multi
                            ? String.format("Leveled selection to Y %.1f", clamped)
                            : String.format("Node Y set to %.1f", clamped));
                }
            }
        } catch (NumberFormatException e) {
            showToast("Invalid Y (use 72, -10, +5, or ~-5)");
        } finally {
            box.setFocused(false);
            lastInspNodeId = -1;
            lastMultiCount = -1;
        }
    }

    private void applyHandleInput() {
        if (handleInput == null) {
            return;
        }
        try {
            double len = Double.parseDouble(handleInput.getValue().trim());
            if (!Double.isFinite(len) || len < 1.0) {
                showToast("Handle length must be >= 1");
                return;
            }
            if (TrackGraphSession.get().setSelectedHandleLength(len)) {
                double updated = TrackGraphSession.get().getSelectedHandleLength();
                lastInspHandle = updated;
                handleInput.setValue(String.format("%.1f", updated));
                showToast(String.format("Handle length set to %.1fm", updated));
            }
        } catch (NumberFormatException e) {
            showToast("Invalid handle length");
        } finally {
            handleInput.setFocused(false);
        }
    }

    private void applyRadiusInput() {
        if (radiusInput == null) {
            return;
        }
        try {
            int parsed = Integer.parseInt(radiusInput.getValue().trim());
            presetRadius = Math.max(8, Math.min(300, parsed));
            radiusInput.setValue(String.valueOf(presetRadius));
            showToast("Preset radius: " + presetRadius + "m");
        } catch (NumberFormatException e) {
            radiusInput.setValue(String.valueOf(presetRadius));
            showToast("Invalid radius (8–300)");
        } finally {
            radiusInput.setFocused(false);
        }
    }

    private double sampleSurfaceTrackY(double wx, double wz) {
        double fallback = Minecraft.getInstance().player != null ? Minecraft.getInstance().player.getY() : 64.0;
        return MapRegionCache.get().getTrackY((int) Math.floor(wx), (int) Math.floor(wz), fallback);
    }

    private double getEffectiveFixedY() {
        return Double.isFinite(fixedTrackY) ? fixedTrackY : sampleSurfaceTrackY(viewCenterX, viewCenterZ);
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
            pixelsPerBlock = Math.max(0.25, Math.min(32.0, pixelsPerBlock * (oldScale / newScale)));
        }
        this.resize(mc, mc.getWindow().getGuiScaledWidth(), mc.getWindow().getGuiScaledHeight());
        showToast(StudioGuiScale.toastLabel(mc));
    }

    private void cycleElevationMode() {
        TrackGraphSession session = TrackGraphSession.get();
        elevationMode = switch (elevationMode) {
            case SURFACE -> ElevationMode.CHAIN;
            case CHAIN -> {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                if (sel != null) {
                    fixedTrackY = sel.pos.y;
                } else if (!Double.isFinite(fixedTrackY)) {
                    fixedTrackY = sampleSurfaceTrackY(viewCenterX, viewCenterZ);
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

    private void lockFixedYAt(double targetY, boolean alsoLevelAll) {
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        fixedTrackY = clamped;
        elevationMode = ElevationMode.FIXED;
        if (alsoLevelAll) {
            TrackGraphSession.get().setAllNodesY(clamped);
            lastInspY = Double.NaN;
            lastMultiY = Double.NaN;
        }
        if (flatYButton != null) {
            flatYButton.setMessage(Component.literal(elevationModeLabel()));
        }
        showToast(alsoLevelAll
                ? String.format("Locked & leveled all nodes to Y %.1f", clamped)
                : String.format("Locked elevation at Y %.1f", clamped));
    }

    private void snapSelectedToGround() {
        TrackGraphSession session = TrackGraphSession.get();
        boolean ok = session.snapSelectedNodesToGround(this::sampleSurfaceTrackY);
        if (ok) {
            lastInspY = Double.NaN;
            lastMultiY = Double.NaN;
            TrackNode sel = session.getNode(session.getSelectedNodeId());
            if (sel != null && session.getSelectedCount() == 1) {
                showToast(String.format("Snapped to surface Y: %.1f", sel.pos.y));
            } else {
                showToast("Snapped selection to surface Y");
            }
        }
    }

    private void snapAllToSurface() {
        boolean ok = TrackGraphSession.get().snapAllNodesToGround(this::sampleSurfaceTrackY);
        if (ok) {
            lastInspY = Double.NaN;
            lastMultiY = Double.NaN;
            showToast("Snapped all nodes to terrain surface");
        }
    }

    private void unfocusAllInputs() {
        if (yawInput != null && yawInput.isFocused()) yawInput.setFocused(false);
        if (yInput != null && yInput.isFocused()) yInput.setFocused(false);
        if (handleInput != null && handleInput.isFocused()) handleInput.setFocused(false);
        if (multiYInput != null && multiYInput.isFocused()) multiYInput.setFocused(false);
        if (radiusInput != null && radiusInput.isFocused()) radiusInput.setFocused(false);
        if (guideVal1Input != null && guideVal1Input.isFocused()) guideVal1Input.setFocused(false);
        if (guideVal2Input != null && guideVal2Input.isFocused()) guideVal2Input.setFocused(false);
    }

    private void addGuideInspectorWidget(Button btn) {
        guideInspectorWidgets.add(btn);
        addRenderableWidget(btn);
    }

    private void applyGuideVal1Input() {
        if (guideVal1Input == null) {
            return;
        }
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        try {
            double val = Double.parseDouble(guideVal1Input.getValue().trim());
            if (!Double.isFinite(val)) {
                showToast("Invalid value");
                return;
            }
            if (selR != null) {
                if (!selR.setLengthXZ(val)) {
                    showToast("Unlock A or B to resize");
                } else {
                    lastGuideVal1 = selR.lengthXZ();
                    guideVal1Input.setValue(String.format("%.1f", lastGuideVal1));
                    showToast(String.format("Scale length → %.1fm", lastGuideVal1));
                }
            } else if (selP != null) {
                if (!selP.setSweepDeg(val)) {
                    showToast("Unlock Base or Ray to change sweep");
                } else {
                    lastGuideVal1 = selP.signedSweepDeg();
                    guideVal1Input.setValue(String.format("%.1f", lastGuideVal1));
                    showToast(String.format("Angle sweep → %.1f°", lastGuideVal1));
                }
            }
        } catch (NumberFormatException e) {
            showToast("Invalid number");
        } finally {
            guideVal1Input.setFocused(false);
        }
    }

    private void applyGuideVal2Input() {
        if (guideVal2Input == null) {
            return;
        }
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        try {
            double val = Double.parseDouble(guideVal2Input.getValue().trim());
            if (!Double.isFinite(val)) {
                showToast("Invalid value");
                return;
            }
            if (selR != null) {
                if (!selR.setBearingYaw((float) val)) {
                    showToast("Unlock A or B to rotate");
                } else {
                    lastGuideVal2 = selR.yawDeg();
                    guideVal2Input.setValue(String.format("%.1f", lastGuideVal2));
                    showToast(String.format("Scale bearing → %.1f°", lastGuideVal2));
                }
            } else if (selP != null) {
                selP.setRadius(val);
                lastGuideVal2 = selP.radius;
                guideVal2Input.setValue(String.format("%.1f", lastGuideVal2));
                showToast(String.format("Arm radius → %.1fm", lastGuideVal2));
            }
        } catch (NumberFormatException e) {
            showToast("Invalid number");
        } finally {
            guideVal2Input.setFocused(false);
        }
    }

    private void adjustGuideVal1(double delta) {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (!selR.setLengthXZ(selR.lengthXZ() + delta)) {
                showToast("Unlock A or B to resize");
            } else {
                lastGuideVal1 = Double.NaN;
            }
        } else if (selP != null) {
            if (!selP.setSweepDeg(selP.signedSweepDeg() + delta)) {
                showToast("Unlock Base or Ray to change sweep");
            } else {
                lastGuideVal1 = Double.NaN;
            }
        }
    }

    private void adjustGuideVal2(double delta) {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (!selR.setBearingYaw((float) (selR.yawDeg() + delta))) {
                showToast("Unlock A or B to rotate");
            } else {
                lastGuideVal2 = Double.NaN;
            }
        } else if (selP != null) {
            selP.setRadius(selP.radius + delta);
            lastGuideVal2 = Double.NaN;
        }
    }

    private void snapSelectedGuideBearing15() {
        MeasureGuideStore.MeasureRuler selR = MeasureGuideStore.get().getSelectedRuler();
        if (selR == null) {
            return;
        }
        float snapped = (float) (Math.round(selR.yawDeg() / 15.0) * 15.0);
        if (!selR.setBearingYaw(snapped)) {
            showToast("Unlock A or B to rotate");
        } else {
            lastGuideVal2 = Double.NaN;
            showToast(String.format("Snapped bearing → %.0f°", TrackNode.normalizeYaw(snapped)));
        }
    }

    private void toggleGuideLock1() {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            selR.lockA = !selR.lockA;
            showToast(selR.lockA ? "Scale endpoint A locked" : "Scale endpoint A unlocked");
        } else if (selP != null) {
            selP.lockBase = !selP.lockBase;
            showToast(selP.edgeArc
                    ? (selP.lockBase ? "Arc start edge locked" : "Arc start edge unlocked")
                    : (selP.lockBase ? "Angle Base arm locked" : "Angle Base arm unlocked"));
        }
    }

    private void toggleGuideLock2() {
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            selR.lockB = !selR.lockB;
            showToast(selR.lockB ? "Scale endpoint B locked" : "Scale endpoint B unlocked");
        } else if (selP != null) {
            selP.lockRay = !selP.lockRay;
            showToast(selP.edgeArc
                    ? (selP.lockRay ? "Arc end locked" : "Arc end unlocked")
                    : (selP.lockRay ? "Angle Ray arm locked" : "Angle Ray arm unlocked"));
        }
    }

    private void snapSelectedGuideToGrid() {
        double step = gridStep > 0.0 ? gridStep : 1.0;
        MeasureGuideStore store = MeasureGuideStore.get();
        MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
        MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
        if (selR != null) {
            if (selR.lockA && selR.lockB) {
                showToast("Both endpoints are locked");
            } else if (selR.snapToGrid(step)) {
                lastGuideVal1 = Double.NaN;
                lastGuideVal2 = Double.NaN;
                showToast(String.format("Snapped scale to %.1fm grid", step));
            } else {
                showToast("Scale already on grid");
            }
        } else if (selP != null) {
            if (selP.snapToGrid(step)) {
                showToast(String.format("Snapped center to %.1fm grid", step));
            } else {
                showToast("Center already on grid");
            }
        }
    }

    private void addInspectorWidget(Button btn) {
        inspectorWidgets.add(btn);
        addRenderableWidget(btn);
    }

    private void addMultiInspectorWidget(Button btn) {
        multiInspectorWidgets.add(btn);
        addRenderableWidget(btn);
    }

    private boolean topMenuOverlapsLeftInspector() {
        return openTopMenu != TopMenu.NONE && menuPopX0 < inspX0 + inspW + 4;
    }

    private boolean isGuideCardVisible(TrackGraphSession session) {
        return MeasureGuideStore.get().hasSelection() && !presetsOpen;
    }

    private void syncInspectorWidgets(TrackGraphSession session) {
        boolean multi = session.hasMultiSelection();
        TrackNode sel = session.getNode(session.getSelectedNodeId());
        boolean single = !multi && sel != null && !topMenuOverlapsLeftInspector();
        for (Button btn : inspectorWidgets) {
            btn.visible = single;
            btn.active = single;
        }
        boolean showGuide = isGuideCardVisible(session);
        for (Button btn : guideInspectorWidgets) {
            btn.visible = showGuide;
            btn.active = showGuide;
        }
        if (showGuide) {
            MeasureGuideStore store = MeasureGuideStore.get();
            MeasureGuideStore.MeasureRuler selR = store.getSelectedRuler();
            MeasureGuideStore.MeasureProtractor selP = store.getSelectedProtractor();
            int key = 0;
            double v1 = Double.NaN;
            double v2 = Double.NaN;
            if (selR != null) {
                key = selR.id;
                v1 = selR.lengthXZ();
                v2 = selR.yawDeg();
                if (guideNudge1A != null) guideNudge1A.setMessage(Component.literal("-5"));
                if (guideNudge1B != null) guideNudge1B.setMessage(Component.literal("-1"));
                if (guideNudge1C != null) guideNudge1C.setMessage(Component.literal("+1"));
                if (guideNudge1D != null) guideNudge1D.setMessage(Component.literal("+5"));
                if (guideNudge2A != null) guideNudge2A.setMessage(Component.literal("-15°"));
                if (guideNudge2B != null) guideNudge2B.setMessage(Component.literal("+15°"));
                if (guideNudge2C != null) guideNudge2C.setMessage(Component.literal("Snap"));
                if (guideLock1Btn != null) guideLock1Btn.setMessage(Component.literal(selR.lockA ? "[A: LOCK]" : "Lock A"));
                if (guideLock2Btn != null) guideLock2Btn.setMessage(Component.literal(selR.lockB ? "[B: LOCK]" : "Lock B"));
            } else if (selP != null) {
                key = -selP.id;
                v1 = selP.signedSweepDeg();
                v2 = selP.radius;
                if (guideNudge1A != null) guideNudge1A.setMessage(Component.literal("-15"));
                if (guideNudge1B != null) guideNudge1B.setMessage(Component.literal("-5"));
                if (guideNudge1C != null) guideNudge1C.setMessage(Component.literal("+5"));
                if (guideNudge1D != null) guideNudge1D.setMessage(Component.literal("+15"));
                if (guideNudge2A != null) guideNudge2A.setMessage(Component.literal("-1"));
                if (guideNudge2B != null) guideNudge2B.setMessage(Component.literal("+1"));
                if (guideNudge2C != null) guideNudge2C.setMessage(Component.literal("+5"));
                if (guideLock1Btn != null) {
                    guideLock1Btn.setMessage(Component.literal(selP.edgeArc
                            ? (selP.lockBase ? "[Edge: LOCK]" : "Lock Edge")
                            : (selP.lockBase ? "[Base: LOCK]" : "Lock Base")));
                }
                if (guideLock2Btn != null) {
                    guideLock2Btn.setMessage(Component.literal(selP.edgeArc
                            ? (selP.lockRay ? "[End: LOCK]" : "Lock End")
                            : (selP.lockRay ? "[Ray: LOCK]" : "Lock Ray")));
                }
            }
            boolean guideChanged = (key != lastGuideKey);
            if (guideVal1Input != null) {
                guideVal1Input.visible = true;
                guideVal1Input.active = true;
                guideVal1Input.setEditable(true);
                if (!guideVal1Input.isFocused() && (guideChanged || Double.isNaN(lastGuideVal1) || Math.abs(v1 - lastGuideVal1) > 0.05)) {
                    lastGuideVal1 = v1;
                    guideVal1Input.setValue(String.format("%.1f", v1));
                }
            }
            if (guideVal2Input != null) {
                guideVal2Input.visible = true;
                guideVal2Input.active = true;
                guideVal2Input.setEditable(true);
                if (!guideVal2Input.isFocused() && (guideChanged || Double.isNaN(lastGuideVal2) || Math.abs(v2 - lastGuideVal2) > 0.05)) {
                    lastGuideVal2 = v2;
                    guideVal2Input.setValue(String.format("%.1f", v2));
                }
            }
            lastGuideKey = key;
        } else {
            lastGuideKey = 0;
            lastGuideVal1 = Double.NaN;
            lastGuideVal2 = Double.NaN;
            if (guideVal1Input != null) {
                guideVal1Input.visible = false;
                guideVal1Input.active = false;
                guideVal1Input.setEditable(false);
                guideVal1Input.setFocused(false);
            }
            if (guideVal2Input != null) {
                guideVal2Input.visible = false;
                guideVal2Input.active = false;
                guideVal2Input.setEditable(false);
                guideVal2Input.setFocused(false);
            }
        }
        if (single) {
            int deg = session.countEdgesForNode(sel.id);
            boolean hasCurve = false;
            boolean hasCustom = false;
            for (TrackEdge e : session.getEdges()) {
                if (e.nodeAId == sel.id || e.nodeBId == sel.id) {
                    if (e.kind != TrackEdge.EdgeKind.STRAIGHT) {
                        hasCurve = true;
                    }
                    if (e.kind == TrackEdge.EdgeKind.CUSTOM) {
                        hasCustom = true;
                    }
                }
            }
            if (inspSmoothBtn != null) {
                inspSmoothBtn.active = (deg == 2);
            }
            if (inspFitArcBtn != null) {
                inspFitArcBtn.active = hasCustom;
            }
            if (inspHApplyBtn != null) {
                inspHApplyBtn.active = hasCurve;
            }
            if (inspPromoteBtn != null) {
                inspPromoteBtn.active = (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && deg >= 2);
            }
            boolean nodeChanged = (sel.id != lastInspNodeId);
            if (yawInput != null) {
                yawInput.visible = true;
                yawInput.active = true;
                yawInput.setEditable(true);
                if (!yawInput.isFocused() && (nodeChanged || Float.isNaN(lastInspYaw) || Math.abs(sel.yaw - lastInspYaw) > 1e-3f)) {
                    lastInspYaw = sel.yaw;
                    yawInput.setValue(String.format("%.1f", sel.yaw));
                }
            }
            if (yInput != null) {
                yInput.visible = true;
                yInput.active = true;
                yInput.setEditable(true);
                if (!yInput.isFocused() && (nodeChanged || Double.isNaN(lastInspY) || Math.abs(sel.pos.y - lastInspY) > 1e-3)) {
                    lastInspY = sel.pos.y;
                    yInput.setValue(String.format("%.1f", sel.pos.y));
                }
            }
            if (handleInput != null) {
                handleInput.visible = true;
                handleInput.active = hasCurve;
                handleInput.setEditable(hasCurve);
                if (!hasCurve) {
                    handleInput.setFocused(false);
                    if (nodeChanged || !Double.isNaN(lastInspHandle)) {
                        lastInspHandle = Double.NaN;
                        handleInput.setValue("—");
                    }
                } else {
                    double hLen = session.getSelectedHandleLength();
                    if (!handleInput.isFocused() && (nodeChanged || Double.isNaN(lastInspHandle) || Math.abs(hLen - lastInspHandle) > 0.05)) {
                        lastInspHandle = hLen;
                        handleInput.setValue(String.format("%.1f", hLen));
                    }
                }
            }
            lastInspNodeId = sel.id;
        } else {
            lastInspNodeId = -1;
            lastInspYaw = Float.NaN;
            lastInspY = Double.NaN;
            lastInspHandle = Double.NaN;
            if (yawInput != null) {
                yawInput.visible = false;
                yawInput.active = false;
                yawInput.setEditable(false);
                yawInput.setFocused(false);
            }
            if (yInput != null) {
                yInput.visible = false;
                yInput.active = false;
                yInput.setEditable(false);
                yInput.setFocused(false);
            }
            if (handleInput != null) {
                handleInput.visible = false;
                handleInput.active = false;
                handleInput.setEditable(false);
                handleInput.setFocused(false);
            }
        }
        for (Button btn : multiInspectorWidgets) {
            btn.visible = multi;
            btn.active = multi;
        }
        if (multiPasteBtn != null) {
            multiPasteBtn.active = multi && session.hasClipboard();
        }
        if (multiYInput != null) {
            multiYInput.visible = multi;
            multiYInput.active = multi;
            multiYInput.setEditable(multi);
            if (multi) {
                int cnt = 0;
                double sumY = 0.0;
                for (int id : session.getSelectedNodeIds()) {
                    TrackNode n = session.getNode(id);
                    if (n != null) {
                        sumY += n.pos.y;
                        cnt++;
                    }
                }
                double avgY = cnt > 0 ? sumY / cnt : 64.0;
                if (!multiYInput.isFocused() && (cnt != lastMultiCount || Double.isNaN(lastMultiY) || Math.abs(avgY - lastMultiY) > 1e-3)) {
                    lastMultiCount = cnt;
                    lastMultiY = avgY;
                    multiYInput.setValue(String.format("%.1f", avgY));
                }
            } else {
                lastMultiCount = -1;
                lastMultiY = Double.NaN;
                multiYInput.setFocused(false);
            }
        }
    }

    private void addPresetWidget(Button btn) {
        presetWidgets.add(btn);
        addRenderableWidget(btn);
    }

    private String dimsLabel() {
        return showDimensions ? "Dimensions: ON" : "Dimensions: OFF";
    }

    private double resolvePresetY(double cx, double cz) {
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

    private void ensureGeometryCache(TrackGraphSession session, double gauge) {
        long ver = session.getGeometryVersion();
        if (ver == cachedGeomVersion && Math.abs(gauge - cachedGauge) < 1e-6) {
            return;
        }
        cachedGeomVersion = ver;
        cachedGauge = gauge;
        cachedEdges.clear();
        cachedCrossings.clear();

        double railHalf = gauge * 0.5;
        double tieHalf = gauge * 0.875;
        Map<Integer, Double> nodeGrades = GraphCompiler.computeNodeVerticalGrades(session);

        for (TrackEdge edge : session.getEdges()) {
            TrackNode a = session.getNode(edge.nodeAId);
            TrackNode b = session.getNode(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            boolean isTurnoutEdge = (edge.kind == TrackEdge.EdgeKind.SWITCH_DIVERGING)
                    || session.countEdgesOnPort(a.id, edge.portA) >= 2
                    || session.countEdgesOnPort(b.id, edge.portB) >= 2;
            int col;
            if (isTurnoutEdge) {
                col = COLOR_EDGE_SWITCH;
            } else if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
                col = COLOR_EDGE_STRAIGHT;
            } else {
                col = COLOR_EDGE_CUSTOM;
            }

            List<Vec3d> pts;
            boolean flatStraight = (edge.kind == TrackEdge.EdgeKind.STRAIGHT)
                    && Math.abs(b.pos.y - a.pos.y) < 0.05;
            if (flatStraight) {
                pts = List.of(a.pos, b.pos);
            } else {
                Vec3d[] cp = GraphCompiler.computeEdgeControlPoints(session, edge, nodeGrades);
                if (cp != null) {
                    double dist = b.pos.subtract(a.pos).length();
                    int steps = Math.max(16, Math.min(64, (int) Math.ceil(dist * 0.8)));
                    pts = new ArrayList<>(steps + 1);
                    for (int i = 0; i <= steps; i++) {
                        pts.add(TrackGraphSession.evalCubic(cp[0], cp[1], cp[2], cp[3], i / (double) steps));
                    }
                } else {
                    pts = sampleCubic(
                            session,
                            a.pos, edge.departureYawAtA(a),
                            b.pos, edge.departureYawAtB(b),
                            edge.handleLenA, edge.handleLenB
                    );
                }
            }

            int n = pts.size();
            List<Vec3d> leftRail = new ArrayList<>(n);
            List<Vec3d> rightRail = new ArrayList<>(n);
            List<Vec3d> leftBed = new ArrayList<>(n);
            List<Vec3d> rightBed = new ArrayList<>(n);
            double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < n; i++) {
                Vec3d prev = pts.get(Math.max(0, i - 1));
                Vec3d next = pts.get(Math.min(n - 1, i + 1));
                double tx = next.x - prev.x;
                double tz = next.z - prev.z;
                double tLen = Math.hypot(tx, tz);
                double nx = tLen > 1e-6 ? -tz / tLen : 1.0;
                double nz = tLen > 1e-6 ? tx / tLen : 0.0;

                Vec3d p = pts.get(i);
                leftRail.add(new Vec3d(p.x + nx * railHalf, p.y, p.z + nz * railHalf));
                rightRail.add(new Vec3d(p.x - nx * railHalf, p.y, p.z - nz * railHalf));
                leftBed.add(new Vec3d(p.x + nx * tieHalf, p.y, p.z + nz * tieHalf));
                rightBed.add(new Vec3d(p.x - nx * tieHalf, p.y, p.z - nz * tieHalf));

                if (p.x < minX) minX = p.x;
                if (p.x > maxX) maxX = p.x;
                if (p.z < minZ) minZ = p.z;
                if (p.z > maxZ) maxZ = p.z;
            }
            if (n == 0) {
                minX = maxX = minZ = maxZ = 0.0;
            } else {
                minX -= tieHalf;
                maxX += tieHalf;
                minZ -= tieHalf;
                maxZ += tieHalf;
            }
            CurveMetrics metrics = computeMetrics(pts);
            cachedEdges.add(new CachedEdge(edge, pts, leftRail, rightRail, leftBed, rightBed,
                    minX, maxX, minZ, maxZ, metrics, col, isTurnoutEdge));
        }

        int count = cachedEdges.size();
        for (int i = 0; i < count; i++) {
            CachedEdge e1 = cachedEdges.get(i);
            for (int j = i + 1; j < count; j++) {
                CachedEdge e2 = cachedEdges.get(j);
                if (e1.maxX() < e2.minX() || e2.maxX() < e1.minX()
                        || e1.maxZ() < e2.minZ() || e2.maxZ() < e1.minZ()) {
                    continue;
                }
                if (sharesNode(e1.edge(), e2.edge())) {
                    continue;
                }
                List<Vec3d> p1s = e1.pts();
                List<Vec3d> p2s = e2.pts();
                for (int a = 0; a < p1s.size() - 1; a++) {
                    Vec3d p1 = p1s.get(a);
                    Vec3d p2 = p1s.get(a + 1);
                    for (int b = 0; b < p2s.size() - 1; b++) {
                        Vec3d q1 = p2s.get(b);
                        Vec3d q2 = p2s.get(b + 1);
                        Vec3d inter = intersectXZ(p1, p2, q1, q2);
                        if (inter != null) {
                            cachedCrossings.add(inter);
                        }
                    }
                }
            }
        }
    }

    private void fitViewToGraph() {
        TrackGraphSession session = TrackGraphSession.get();
        double gauge = session.getBaseSettings().gauge.value();
        ensureGeometryCache(session, gauge);

        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
        if (!cachedEdges.isEmpty()) {
            for (CachedEdge ce : cachedEdges) {
                if (ce.minX() < minX) minX = ce.minX();
                if (ce.maxX() > maxX) maxX = ce.maxX();
                if (ce.minZ() < minZ) minZ = ce.minZ();
                if (ce.maxZ() > maxZ) maxZ = ce.maxZ();
            }
        } else {
            for (TrackNode n : session.getNodes()) {
                if (n.pos.x < minX) minX = n.pos.x;
                if (n.pos.x > maxX) maxX = n.pos.x;
                if (n.pos.z < minZ) minZ = n.pos.z;
                if (n.pos.z > maxZ) maxZ = n.pos.z;
            }
        }
        if (Double.isInfinite(minX)) {
            centerOnPlayer();
            pixelsPerBlock = 10.0;
            showToast("Centered on player");
            return;
        }
        viewCenterX = (minX + maxX) * 0.5;
        viewCenterZ = (minZ + maxZ) * 0.5;
        double spanX = Math.max(0.0, maxX - minX);
        double spanZ = Math.max(0.0, maxZ - minZ);
        if (spanX < 1.0 && spanZ < 1.0) {
            pixelsPerBlock = 10.0;
            showToast("Centered on graph");
            return;
        }
        boolean xIsHorizontal = (mapQuarterTurns == 0 || mapQuarterTurns == 2);
        double screenSpanX = xIsHorizontal ? spanX : spanZ;
        double screenSpanY = xIsHorizontal ? spanZ : spanX;
        double availW = Math.max(120.0, this.width - 120.0);
        double availH = Math.max(120.0, (this.height - TOP_BAR_H - BOTTOM_BAR_H) - 100.0);
        double fitX = screenSpanX > 1e-3 ? availW / screenSpanX : 16.0;
        double fitY = screenSpanY > 1e-3 ? availH / screenSpanY : 16.0;
        pixelsPerBlock = Math.max(0.25, Math.min(16.0, Math.min(fitX, fitY)));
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
        double cullPad = Math.max(4.0, 24.0 / pixelsPerBlock);

        // 1. Streamed 256×256 region-tile GPU quads (nearest-neighbor crisp blocks)
        TrackGraphSession session = TrackGraphSession.get();
        int refTrackY = resolveReferenceTrackY(session);
        MapRegionCache regionCache = MapRegionCache.get();
        regionCache.setReferenceY(refTrackY);
        regionCache.pumpViewport(viewMinX, viewMaxX, viewMinZ, viewMaxZ, 8);

        int minRX = Math.floorDiv((int) Math.floor(viewMinX), MapRegionCache.REGION_SIZE);
        int maxRX = Math.floorDiv((int) Math.ceil(viewMaxX), MapRegionCache.REGION_SIZE);
        int minRZ = Math.floorDiv((int) Math.floor(viewMinZ), MapRegionCache.REGION_SIZE);
        int maxRZ = Math.floorDiv((int) Math.ceil(viewMaxZ), MapRegionCache.REGION_SIZE);

        gg.flush();
        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        for (int rz = minRZ; rz <= maxRZ; rz++) {
            for (int rx = minRX; rx <= maxRX; rx++) {
                MapRegionCache.RegionTile tile = regionCache.getLoadedTile(rx, rz);
                if (tile == null || tile.textureId == null) {
                    continue;
                }
                float x00 = (float) worldToScreenX(tile.minX, tile.minZ);
                float y00 = (float) worldToScreenY(tile.minX, tile.minZ);
                float x01 = (float) worldToScreenX(tile.minX, tile.minZ + MapRegionCache.REGION_SIZE);
                float y01 = (float) worldToScreenY(tile.minX, tile.minZ + MapRegionCache.REGION_SIZE);
                float x11 = (float) worldToScreenX(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ + MapRegionCache.REGION_SIZE);
                float y11 = (float) worldToScreenY(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ + MapRegionCache.REGION_SIZE);
                float x10 = (float) worldToScreenX(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ);
                float y10 = (float) worldToScreenY(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ);

                tile.setSmoothFilter(pixelsPerBlock < 1.0);
                RenderSystem.setShaderTexture(0, tile.textureId);
                BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                buf.addVertex(mat, x00, y00, 0f).setUv(0f, 0f);
                buf.addVertex(mat, x01, y01, 0f).setUv(0f, 1f);
                buf.addVertex(mat, x11, y11, 0f).setUv(1f, 1f);
                buf.addVertex(mat, x10, y10, 0f).setUv(1f, 0f);
                BufferUploader.drawWithShader(buf.buildOrThrow());
            }
        }
        RenderSystem.enableCull();

        int minWX = (int) Math.floor(viewMinX) - 1;
        int maxWX = (int) Math.ceil(viewMaxX) + 1;
        int minWZ = (int) Math.floor(viewMinZ) - 1;
        int maxWZ = (int) Math.ceil(viewMaxZ) + 1;

        // 2. Adaptive grid lines (O(screen) instead of O(world blocks))
        boolean xIsVertical = (mapQuarterTurns == 0 || mapQuarterTurns == 2);
        int minorStep;
        int majorStep;
        int minorCol;
        int majorCol;
        if (pixelsPerBlock >= 8.0) {
            minorStep = 1;
            majorStep = 16;
            minorCol = COLOR_GRID_BLOCK;
            majorCol = COLOR_GRID_CHUNK;
        } else if (pixelsPerBlock >= 2.0) {
            minorStep = 16;
            majorStep = 64;
            minorCol = 0x3388AACC;
            majorCol = COLOR_GRID_CHUNK;
        } else if (pixelsPerBlock >= 0.6) {
            minorStep = 64;
            majorStep = 256;
            minorCol = 0x2E88AACC;
            majorCol = 0x6699CCEE;
        } else {
            minorStep = 256;
            majorStep = 1024;
            minorCol = 0x3388AACC;
            majorCol = 0x77AADDFF;
        }
        int startWX = Math.floorDiv(minWX, minorStep) * minorStep;
        for (int wx = startWX; wx <= maxWX; wx += minorStep) {
            int col = (Math.floorMod(wx, majorStep) == 0) ? majorCol : minorCol;
            if (xIsVertical) {
                int sx = (int) Math.round(worldToScreenX(wx, viewCenterZ));
                gg.fill(sx, mapTop, sx + 1, mapBottom, col);
            } else {
                int sy = (int) Math.round(worldToScreenY(wx, viewCenterZ));
                gg.fill(0, sy, this.width, sy + 1, col);
            }
        }
        int startWZ = Math.floorDiv(minWZ, minorStep) * minorStep;
        for (int wz = startWZ; wz <= maxWZ; wz += minorStep) {
            int col = (Math.floorMod(wz, majorStep) == 0) ? majorCol : minorCol;
            if (xIsVertical) {
                int sy = (int) Math.round(worldToScreenY(viewCenterX, wz));
                gg.fill(0, sy, this.width, sy + 1, col);
            } else {
                int sx = (int) Math.round(worldToScreenX(viewCenterX, wz));
                gg.fill(sx, mapTop, sx + 1, mapBottom, col);
            }
        }

        // 2b. Update E-key handle rotation BEFORE ensureGeometryCache so curves rebuild on the exact same frame
        updateKeyHandleRotate(session, mouseX, mouseY);

        // 3. Draw cached edges with viewport AABB culling & 4-tier zoom LOD
        double gauge = session.getBaseSettings().gauge.value();
        double gaugeScale = session.getBaseSettings().gauge.scale();
        ensureGeometryCache(session, gauge);

        boolean isMultiEarly = session.hasMultiSelection();
        TrackNode inspNodeEarly = isMultiEarly ? null : session.getNode(session.getSelectedNodeId());
        boolean overOverlayEarly = (isPenBarVisible() && isInsideRect(mouseX, mouseY, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && isInsideRect(mouseX, mouseY, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || (presetsOpen && isInsideRect(mouseX, mouseY, popX0, popY0, popW, popH))
                || (openTopMenu != TopMenu.NONE && isInsideRect(mouseX, mouseY, menuPopX0, menuPopY0, menuPopW, menuPopH))
                || (inspNodeEarly != null && !topMenuOverlapsLeftInspector() && isInsideRect(mouseX, mouseY, inspX0, inspY0, inspW, inspH))
                || (isGuideCardVisible(session) && isInsideRect(mouseX, mouseY, guideCardX0, guideCardY0, guideCardW, guideCardH))
                || (isMultiEarly && isInsideRect(mouseX, mouseY, multiInspX0, multiInspY0, multiInspW, multiInspH))
                || (profileVisible && isInsideRect(mouseX, mouseY, profX0, profY0, profW, profH));

        hoveredEdge = null;
        if (toolMode == ToolMode.SELECT && !isPanning && !spaceHeld && !isBoxSelecting
                && !isGroupDragging && !isKeyRotatingHandle && draggingNodeId == null && draggingHandle == null
                && mouseY >= mapTop && mouseY < mapBottom && !overOverlayEarly) {
            double hWX = screenToWorldX(mouseX, mouseY);
            double hWZ = screenToWorldZ(mouseX, mouseY);
            Vec3d hRaw = new Vec3d(hWX, resolvePlacementY(snap(hWX), snap(hWZ), session), hWZ);
            double hPick = Math.max(1.0, 12.0 / pixelsPerBlock);
            if (session.findNearestHandle(hRaw, hPick) == null && session.findNearestNode(hRaw, hPick) == null) {
                hoveredEdge = session.findNearestEdge(hRaw, hPick);
            }
        }

        double cullMinX = viewMinX - cullPad;
        double cullMaxX = viewMaxX + cullPad;
        double cullMinZ = viewMinZ - cullPad;
        double cullMaxZ = viewMaxZ + cullPad;
        double tieHalf = gauge * 0.875;

        for (CachedEdge ce : cachedEdges) {
            if (ce.maxX() < cullMinX || ce.minX() > cullMaxX || ce.maxZ() < cullMinZ || ce.minZ() > cullMaxZ) {
                continue;
            }
            TrackEdge edge = ce.edge();
            int hlThick = pixelsPerBlock >= 2.5
                    ? Math.max(4, (int) Math.round(pixelsPerBlock * 0.45))
                    : 6;
            if (hoveredEdge != null && hoveredEdge.id == edge.id) {
                drawPoly(gg, ce.pts(), 0x77FFFFFF, hlThick);
            }
            if (session.hasMultiSelection() && session.isNodeSelected(edge.nodeAId) && session.isNodeSelected(edge.nodeBId)) {
                drawPoly(gg, ce.pts(), 0x551AD9FF, hlThick);
            }
            if (pixelsPerBlock >= 6.0) {
                // Tier 1: Full realistic gauge rails, clearance bed, sleepers, centerline
                if (session.getGradeMode() != TrackGraphSession.GradeMode.OFF) {
                    int bandThick = Math.max(8, (int) Math.round(pixelsPerBlock * (tieHalf * 2.0 + 2.0)));
                    drawPoly(gg, ce.pts(), 0x2855CC66, bandThick);
                }
                drawPoly(gg, ce.leftBed(), 0x7714181E, 1);
                drawPoly(gg, ce.rightBed(), 0x7714181E, 1);
                drawSleepers(gg, ce.pts(), tieHalf, gaugeScale, mapTop, mapBottom);
                int railThick = Math.max(1, (int) Math.round(pixelsPerBlock * 0.11));
                drawPoly(gg, ce.leftRail(), 0xCC000000, railThick + 2);
                drawPoly(gg, ce.rightRail(), 0xCC000000, railThick + 2);
                drawPoly(gg, ce.leftRail(), ce.railColor(), railThick);
                drawPoly(gg, ce.rightRail(), ce.railColor(), railThick);
                drawPoly(gg, ce.pts(), 0x44FFFFFF, 1);
            } else if (pixelsPerBlock >= 2.5) {
                // Tier 2: Dual rails with dark outline (no sleepers/bed/centerline)
                if (session.getGradeMode() != TrackGraphSession.GradeMode.OFF) {
                    int bandThick = Math.max(6, (int) Math.round(pixelsPerBlock * (tieHalf * 2.0 + 2.0)));
                    drawPoly(gg, ce.pts(), 0x2855CC66, bandThick);
                }
                int railThick = Math.max(1, (int) Math.round(pixelsPerBlock * 0.14));
                drawPoly(gg, ce.leftRail(), 0xCC000000, railThick + 2);
                drawPoly(gg, ce.rightRail(), 0xCC000000, railThick + 2);
                drawPoly(gg, ce.leftRail(), ce.railColor(), railThick);
                drawPoly(gg, ce.rightRail(), ce.railColor(), railThick);
            } else if (pixelsPerBlock >= 0.8) {
                // Tier 3: Macro corridor stroke
                drawPoly(gg, ce.pts(), 0xCC000000, 5);
                drawPoly(gg, ce.pts(), ce.railColor(), 3);
            } else {
                // Tier 4: Strategic schematic stroke
                drawPoly(gg, ce.pts(), 0xCC000000, 4);
                drawPoly(gg, ce.pts(), ce.railColor(), 2);
            }
        }

        // 3b. CAD per-edge dimensions (length + min curve radius + grade %) — cached & viewport-culled
        if (showDimensions && pixelsPerBlock >= 6.5) {
            for (CachedEdge ce : cachedEdges) {
                if (ce.maxX() < cullMinX || ce.minX() > cullMaxX || ce.maxZ() < cullMinZ || ce.minZ() > cullMaxZ) {
                    continue;
                }
                CurveMetrics m = ce.metrics();
                String text;
                int textCol = 0xFFEAF2FA;
                if (ce.edge().kind != TrackEdge.EdgeKind.STRAIGHT && m.minRadius() < 500.0) {
                    text = String.format("%.1fm R%.0f", m.arcLength(), m.minRadius());
                    if (m.minRadius() < 12.0) {
                        textCol = 0xFFFFB84D;
                    }
                } else {
                    text = String.format("%.1fm", m.arcLength());
                }
                TrackNode ea = session.getNode(ce.edge().nodeAId);
                TrackNode eb = session.getNode(ce.edge().nodeBId);
                if (ea != null && eb != null && Math.abs(eb.pos.y - ea.pos.y) >= 0.25 && m.arcLength() >= 1.0) {
                    double gradePct = ((eb.pos.y - ea.pos.y) / m.arcLength()) * 100.0;
                    text += String.format(" %+.1f%%", gradePct);
                    if (Math.abs(gradePct) > 4.5) {
                        textCol = 0xFFFF6666;
                    } else if (Math.abs(gradePct) > 2.5) {
                        textCol = 0xFFFFB84D;
                    }
                }
                drawDimensionPill(gg, m.midPoint(), text, textCol);
            }
        }

        // 4. Cached crossing intersection diamonds (viewport-culled & zoom LOD)
        if (pixelsPerBlock >= 0.8) {
            for (Vec3d inter : cachedCrossings) {
                if (inter.x < cullMinX || inter.x > cullMaxX || inter.z < cullMinZ || inter.z > cullMaxZ) {
                    continue;
                }
                int ix = (int) Math.round(worldToScreenX(inter.x, inter.z));
                int iz = (int) Math.round(worldToScreenY(inter.x, inter.z));
                if (pixelsPerBlock >= 2.5) {
                    gg.fill(ix - 5, iz - 1, ix + 6, iz + 2, 0xFF000000);
                    gg.fill(ix - 1, iz - 5, ix + 2, iz + 6, 0xFF000000);
                    gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, COLOR_CROSSING);
                } else {
                    gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, 0xFF000000);
                    gg.fill(ix - 2, iz - 2, ix + 3, iz + 3, COLOR_CROSSING);
                }
            }
        }

        // 5. Figma Bézier handles on selected node
        for (TrackGraphSession.HandleHit h : session.getVisibleHandles()) {
            TrackNode anchor = session.getNode(h.isStart() ? h.edge().nodeAId : h.edge().nodeBId);
            if (anchor == null) {
                continue;
            }
            double ax = worldToScreenX(anchor.pos.x, anchor.pos.z);
            double ay = worldToScreenY(anchor.pos.x, anchor.pos.z);
            double hx = worldToScreenX(h.handlePos().x, h.handlePos().z);
            double hy = worldToScreenY(h.handlePos().x, h.handlePos().z);
            drawLine(gg, ax, ay, hx, hy, 0xAAFFFFFF, 1);

            int ix = (int) Math.round(hx);
            int iy = (int) Math.round(hy);
            gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
            gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, COLOR_HANDLE);
            gg.fill(ix - 1, iy - 1, ix + 2, iy + 2, 0xFFFFFFFF);
        }

        // 5a. Interactive E-key handle rotation dial (pure render — updated before ensureGeometryCache)
        if (isKeyRotatingHandle) {
            TrackNode rotNode = session.getNode(keyRotateNodeId);
            if (rotNode != null) {
                double nsx = worldToScreenX(rotNode.pos.x, rotNode.pos.z);
                double nsy = worldToScreenY(rotNode.pos.x, rotNode.pos.z);
                boolean freeForm = Screen.hasAltDown();

                // Circular orbit ring around node (dimmed when Alt free-form is active)
                int ringCol = freeForm ? 0x33FFDD66 : 0x66FFDD66;
                int ringSegs = 36;
                for (int i = 0; i < ringSegs; i++) {
                    double a0 = (i * Math.PI * 2.0) / ringSegs;
                    double a1 = ((i + 1) * Math.PI * 2.0) / ringSegs;
                    drawLine(gg,
                            nsx + Math.cos(a0) * keyRotateOrbitPx, nsy + Math.sin(a0) * keyRotateOrbitPx,
                            nsx + Math.cos(a1) * keyRotateOrbitPx, nsy + Math.sin(a1) * keyRotateOrbitPx,
                            ringCol, 1);
                }

                // Node lock ring
                int inx = (int) Math.round(nsx);
                int iny = (int) Math.round(nsy);
                int rr = 8;
                gg.fill(inx - rr, iny - rr, inx + rr + 1, iny - rr + 1, 0xFFFFDD44);
                gg.fill(inx - rr, iny + rr, inx + rr + 1, iny + rr + 1, 0xFFFFDD44);
                gg.fill(inx - rr, iny - rr, inx - rr + 1, iny + rr + 1, 0xFFFFDD44);
                gg.fill(inx + rr, iny - rr, inx + rr + 1, iny + rr + 1, 0xFFFFDD44);

                // Handle spoke & knob (follows virtual cursor freely on Alt, locked to orbit ring otherwise)
                double knobSX;
                double knobSY;
                int spokeCol;
                if (freeForm) {
                    knobSX = nsx + keyRotateVirtDX;
                    knobSY = nsy + keyRotateVirtDY;
                    spokeCol = 0xFFFFDD66;
                } else {
                    Vec3d knobDir = VecUtil.fromYaw(1.0, rotNode.yaw);
                    double kdx = dirToScreenX(knobDir.x, knobDir.z);
                    double kdy = dirToScreenY(knobDir.x, knobDir.z);
                    double kn = Math.hypot(kdx, kdy);
                    knobSX = kn > 1e-4 ? nsx + (kdx / kn) * keyRotateOrbitPx : (nsx + keyRotateVirtDX);
                    knobSY = kn > 1e-4 ? nsy + (kdy / kn) * keyRotateOrbitPx : (nsy + keyRotateVirtDY);
                    spokeCol = activeHandleSnap != null ? 0xFF55FFFF : 0xFFFFAA22;
                }
                drawLine(gg, nsx, nsy, knobSX, knobSY, 0xCC000000, 4);
                drawLine(gg, nsx, nsy, knobSX, knobSY, spokeCol, 2);

                int ikx = (int) Math.round(knobSX);
                int iky = (int) Math.round(knobSY);
                gg.fill(ikx - 5, iky - 5, ikx + 6, iky + 6, 0xFF000000);
                gg.fill(ikx - 4, iky - 4, ikx + 5, iky + 5, spokeCol);
                gg.fill(ikx - 1, iky - 1, ikx + 2, iky + 2, 0xFFFFFFFF);

                if (freeForm) {
                    double hLen = session.getSelectedHandleLength();
                    String yLbl = Double.isFinite(hLen)
                            ? String.format("∠ %.1f° · H:%.1fm [FREE]", rotNode.yaw, hLen)
                            : String.format("∠ %.1f° [FREE]", rotNode.yaw);
                    int bw = this.font.width(yLbl);
                    int lx = ikx + 10;
                    int ly = iky - 10;
                    gg.fill(lx - 2, ly - 1, lx + bw + 2, ly + 9, 0xDD10141A);
                    gg.drawString(this.font, yLbl, lx, ly, 0xFFFFDD66, false);
                } else if (activeHandleSnap == null) {
                    String yLbl = String.format("∠ %.1f°", rotNode.yaw);
                    int bw = this.font.width(yLbl);
                    int lx = ikx + 10;
                    int ly = iky - 10;
                    gg.fill(lx - 2, ly - 1, lx + bw + 2, ly + 9, 0xDD10141A);
                    gg.drawString(this.font, yLbl, lx, ly, 0xFFFFDD66, false);
                }
            }
        }

        // 5b. Parallel sight ray & matched-guide highlight when dragging or key-rotating a yaw handle
        if ((draggingHandle != null || isKeyRotatingHandle || (penDraggingCurve && penCurveDragged))
                && activeHandleSnap != null && activeHandleOrigin != null) {
            if (activeHandleSnap.guideSegA() != null && activeHandleSnap.guideSegB() != null) {
                double gaX = worldToScreenX(activeHandleSnap.guideSegA().x, activeHandleSnap.guideSegA().z);
                double gaY = worldToScreenY(activeHandleSnap.guideSegA().x, activeHandleSnap.guideSegA().z);
                double gbX = worldToScreenX(activeHandleSnap.guideSegB().x, activeHandleSnap.guideSegB().z);
                double gbY = worldToScreenY(activeHandleSnap.guideSegB().x, activeHandleSnap.guideSegB().z);
                drawLine(gg, gaX, gaY, gbX, gbY, 0xCC55FFFF, 3);
            }
            double rayHalf = Math.max(40.0, activeHandleLen * 2.0);
            Vec3d rDir = VecUtil.fromYaw(1.0, activeHandleSnap.yaw());
            Vec3d rStart = activeHandleOrigin.add(rDir.scale(-rayHalf));
            Vec3d rEnd = activeHandleOrigin.add(rDir.scale(rayHalf));
            double sx0 = worldToScreenX(rStart.x, rStart.z);
            double sy0 = worldToScreenY(rStart.x, rStart.z);
            double sx1 = worldToScreenX(rEnd.x, rEnd.z);
            double sy1 = worldToScreenY(rEnd.x, rEnd.z);
            double segLen = Math.hypot(sx1 - sx0, sy1 - sy0);
            int dashCount = Math.max(1, (int) (segLen / 8.0));
            for (int i = 0; i < dashCount; i += 2) {
                double t0 = i / (double) dashCount;
                double t1 = Math.min(1.0, (i + 1) / (double) dashCount);
                drawLine(gg, sx0 + (sx1 - sx0) * t0, sy0 + (sy1 - sy0) * t0,
                        sx0 + (sx1 - sx0) * t1, sy0 + (sy1 - sy0) * t1, 0xDD55FFFF, 1);
            }
            Vec3d tip = activeHandleOrigin.add(rDir.scale(Math.max(4.0, activeHandleLen)));
            int tx = (int) Math.round(worldToScreenX(tip.x, tip.z)) + 8;
            int ty = (int) Math.round(worldToScreenY(tip.x, tip.z)) - 12;
            String badge = String.format("[%s · %.1f°]", activeHandleSnap.badge(), activeHandleSnap.yaw());
            int bw = this.font.width(badge);
            gg.fill(tx - 2, ty - 1, tx + bw + 2, ty + 9, 0xDD10141A);
            gg.drawString(this.font, badge, tx, ty, 0xFF55FFFF, false);
        }

        // 6. Mode-specific hover cues
        alignGuideX = null;
        alignGuideZ = null;
        alignSourceX = null;
        alignSourceZ = null;
        guideSnapPoint = null;
        guideSnapLabel = null;
        guideAngleRayOrigin = null;
        guideAngleRayYaw = null;
        double rawWX = screenToWorldX(mouseX, mouseY);
        double rawWZ = screenToWorldZ(mouseX, mouseY);
        double baseY = resolvePlacementY(snap(rawWX), snap(rawWZ), session);
        TrackNode penAnchor = (toolMode == ToolMode.PEN) ? session.getNode(session.getSelectedNodeId()) : null;
        int penExclude = (penAnchor != null) ? penAnchor.id : -1;
        boolean recordHoverGuides = (toolMode == ToolMode.PEN && draggingNodeId == null && draggingHandle == null);
        Vec3d hoverWorld = applySnaps(session, rawWX, rawWZ, baseY, penExclude, penAnchor, recordHoverGuides);
        double hoverWX = hoverWorld.x;
        double hoverWZ = hoverWorld.z;
        Vec3d rawWorld = new Vec3d(rawWX, baseY, rawWZ);

        boolean isMulti = session.hasMultiSelection();
        TrackNode inspNode = isMulti ? null : session.getNode(session.getSelectedNodeId());
        boolean overDock = (isPenBarVisible() && isInsideRect(mouseX, mouseY, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && isInsideRect(mouseX, mouseY, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || (presetsOpen && isInsideRect(mouseX, mouseY, popX0, popY0, popW, popH))
                || (openTopMenu != TopMenu.NONE && isInsideRect(mouseX, mouseY, menuPopX0, menuPopY0, menuPopW, menuPopH))
                || (inspNode != null && !topMenuOverlapsLeftInspector() && isInsideRect(mouseX, mouseY, inspX0, inspY0, inspW, inspH))
                || (isGuideCardVisible(session) && isInsideRect(mouseX, mouseY, guideCardX0, guideCardY0, guideCardW, guideCardH))
                || (isMulti && isInsideRect(mouseX, mouseY, multiInspX0, multiInspY0, multiInspW, multiInspH))
                || (profileVisible && isInsideRect(mouseX, mouseY, profX0, profY0, profW, profH));

        List<Vec3d> activeProfilePts = null;

        if (mouseY >= mapTop && mouseY < mapBottom && !isPanning && !isKeyRotatingHandle && !overDock) {
            double pickRadius = Math.max(1.0, 12.0 / pixelsPerBlock);

            if (draggingNodeId != null) {
                TrackNode dragged = session.getNode(draggingNodeId);
                if (dragged != null) {
                    applySnaps(session, rawWX, rawWZ, dragged.pos.y, dragged.id, null, true);
                    if (showDimensions && pixelsPerBlock >= 3.0) {
                        drawTrackSpacingGuide(gg, session, dragged.pos, dragged.id, gauge);
                    }
                }
                if (weldTarget != null) {
                    int wx = (int) Math.round(worldToScreenX(weldTarget.pos.x, weldTarget.pos.z));
                    int wz = (int) Math.round(worldToScreenY(weldTarget.pos.x, weldTarget.pos.z));
                    gg.fill(wx - 7, wz - 7, wx + 8, wz + 8, 0xFF000000);
                    gg.fill(wx - 6, wz - 6, wx + 7, wz + 7, COLOR_WELD);
                    gg.drawString(this.font, "[WELD]", wx + 10, wz - 4, COLOR_WELD, true);
                }
            } else if (draggingHandle == null) {
                if (toolMode == ToolMode.SELECT) {
                    TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
                    if (nearHandle != null) {
                        int hx = (int) Math.round(worldToScreenX(nearHandle.handlePos().x, nearHandle.handlePos().z));
                        int hz = (int) Math.round(worldToScreenY(nearHandle.handlePos().x, nearHandle.handlePos().z));
                        gg.drawString(this.font, "HANDLE", hx + 8, hz - 4, COLOR_HANDLE, true);
                    } else if (!isGroupDragging && !isBoxSelecting) {
                        TrackNode hoverNode = session.findNearestNode(rawWorld, pickRadius);
                        if (hoverNode != null) {
                            int hx = (int) Math.round(worldToScreenX(hoverNode.pos.x, hoverNode.pos.z));
                            int hz = (int) Math.round(worldToScreenY(hoverNode.pos.x, hoverNode.pos.z));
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
                            int sx = (int) Math.round(worldToScreenX(penCurveTargetPos.x, penCurveTargetPos.z));
                            int sz = (int) Math.round(worldToScreenY(penCurveTargetPos.x, penCurveTargetPos.z));
                            if (penCurveDragged && penCurveDragHandleLen >= 0.5) {
                                Vec3d hFwd = penCurveTargetPos.add(VecUtil.fromYaw(penCurveDragHandleLen, penCurveDragYaw));
                                Vec3d hBack = penCurveTargetPos.add(VecUtil.fromYaw(penCurveDragHandleLen, TrackNode.normalizeYaw(penCurveDragYaw + 180f)));
                                double hx = worldToScreenX(hFwd.x, hFwd.z);
                                double hz = worldToScreenY(hFwd.x, hFwd.z);
                                double bx = worldToScreenX(hBack.x, hBack.z);
                                double bz = worldToScreenY(hBack.x, hBack.z);
                                drawLine(gg, bx, bz, hx, hz, 0xCCFFFFFF, 1);
                                int ihx = (int) Math.round(hx), ihz = (int) Math.round(hz);
                                int ibx = (int) Math.round(bx), ibz = (int) Math.round(bz);
                                gg.fill(ihx - 4, ihz - 4, ihx + 5, ihz + 5, 0xFF000000);
                                gg.fill(ihx - 3, ihz - 3, ihx + 4, ihz + 4, COLOR_HANDLE);
                                gg.fill(ibx - 3, ibz - 3, ibx + 4, ibz + 4, COLOR_HANDLE);
                            }
                            gg.fill(sx - 5, sz - 5, sx + 6, sz + 6, 0xFF000000);
                            gg.fill(sx - 3, sz - 3, sx + 4, sz + 4, COLOR_NODE_SELECTED);
                            if (showDimensions) {
                                drawDimensionPill(gg, penCurveTargetPos,
                                        String.format("START ∠%.0f° H:%.1fm", penCurveDragYaw, penCurveDragHandleLen),
                                        COLOR_RUBBER_BAND);
                            }
                        } else {
                            TrackNode sel = session.getNode(session.getSelectedNodeId());
                            if (sel != null && sel.pos.distanceTo(penCurveTargetPos) >= 1.0) {
                                int portA = TrackGraphSession.portForDirection(sel.yaw, penCurveTargetPos.subtract(sel.pos));
                                float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                float endYaw = penCurveDragged ? penCurveDragYaw : VecUtil.toYaw(penCurveTargetPos.subtract(sel.pos));
                                float endBack = TrackNode.normalizeYaw(endYaw + 180f);
                                double hA = penStartCustomHandleLen;
                                double hB = penCurveDragged ? penCurveDragHandleLen : 0.0;
                                List<Vec3d> previewPts = sampleCubic(session, sel.pos, depYawA, penCurveTargetPos, endBack, hA, hB);
                                drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                activeProfilePts = previewPts;

                                if (penCurveDragged && penCurveDragHandleLen >= 0.5) {
                                    Vec3d hOut = penCurveTargetPos.add(VecUtil.fromYaw(penCurveDragHandleLen, endYaw));
                                    Vec3d hIn = penCurveTargetPos.add(VecUtil.fromYaw(penCurveDragHandleLen, endBack));
                                    double ox = worldToScreenX(hOut.x, hOut.z), oy = worldToScreenY(hOut.x, hOut.z);
                                    double ix = worldToScreenX(hIn.x, hIn.z), iy = worldToScreenY(hIn.x, hIn.z);
                                    drawLine(gg, ix, iy, ox, oy, 0xCCFFFFFF, 1);
                                    int iox = (int) Math.round(ox), ioy = (int) Math.round(oy);
                                    int iix = (int) Math.round(ix), iiy = (int) Math.round(iy);
                                    gg.fill(iox - 4, ioy - 4, iox + 5, ioy + 5, 0xFF000000);
                                    gg.fill(iox - 3, ioy - 3, iox + 4, ioy + 4, COLOR_HANDLE);
                                    gg.fill(iix - 4, iiy - 4, iix + 5, iiy + 5, 0xFF000000);
                                    gg.fill(iix - 3, iiy - 3, iix + 4, iiy + 4, COLOR_HANDLE);
                                }
                                if (showDimensions) {
                                    CurveMetrics pm = computeMetrics(previewPts);
                                    String label = pm.minRadius() < 500.0
                                            ? String.format("CURVE L:%.1fm R%.0f H:%.1f", pm.arcLength(), pm.minRadius(), hB)
                                            : String.format("CURVE L:%.1fm H:%.1f", pm.arcLength(), hB);
                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                    drawDimensionPill(gg, pm.midPoint(), label, col);
                                }
                            }
                        }
                    } else if (penMode == PenMode.ARC && penArcEndPos != null && session.getSelectedNodeId() != null) {
                        TrackNode sel = session.getNode(session.getSelectedNodeId());
                        if (sel != null) {
                            TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(sel.pos, hoverWorld, penArcEndPos);
                            if (sol != null) {
                                List<Vec3d> previewPts = sampleThreePointArcPts(sel.pos, penArcEndPos, sol, session);
                                drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                activeProfilePts = previewPts;

                                if (showDimensions) {
                                    double cx = worldToScreenX(sol.center().x, sol.center().z);
                                    double cy = worldToScreenY(sol.center().x, sol.center().z);
                                    drawLine(gg, cx, cy, worldToScreenX(sel.pos.x, sel.pos.z), worldToScreenY(sel.pos.x, sel.pos.z), 0x77FFE066, 1);
                                    drawLine(gg, cx, cy, worldToScreenX(penArcEndPos.x, penArcEndPos.z), worldToScreenY(penArcEndPos.x, penArcEndPos.z), 0x77FFE066, 1);
                                    int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
                                    gg.fill(icx - 4, icy, icx + 5, icy + 1, 0xDDFFE066);
                                    gg.fill(icx, icy - 4, icx + 1, icy + 5, 0xDDFFE066);
                                    drawDimensionPill(gg, sol.center(), String.format("R%.0fm", sol.radius()), COLOR_RUBBER_BAND);

                                    CurveMetrics pm = computeMetrics(previewPts);
                                    String label = String.format("ARC R%.0f (%.0f°) L:%.1fm%s",
                                            sol.radius(), sol.sweepDeg(), pm.arcLength(), sol.needsSplit() ? " [2 segs]" : "");
                                    int col = sol.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                    drawDimensionPill(gg, pm.midPoint(), label, col);
                                }
                            } else {
                                List<Vec3d> chordPts = List.of(sel.pos, penArcEndPos);
                                drawRealisticTrack(gg, chordPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                if (showDimensions) {
                                    Vec3d mid = sel.pos.add(penArcEndPos).scale(0.5);
                                    drawDimensionPill(gg, mid, "Move off chord to bend arc", COLOR_RUBBER_BAND);
                                }
                            }
                            int ex = (int) Math.round(worldToScreenX(penArcEndPos.x, penArcEndPos.z));
                            int ez = (int) Math.round(worldToScreenY(penArcEndPos.x, penArcEndPos.z));
                            gg.fill(ex - 4, ez - 4, ex + 5, ez + 5, 0xFF000000);
                            gg.fill(ex - 2, ez - 2, ex + 3, ez + 3, COLOR_RUBBER_BAND);
                        }
                    } else {
                        TrackNode nearNode = session.findNearestNode(rawWorld, pickRadius);
                        if (nearNode != null) {
                            int nx = (int) Math.round(worldToScreenX(nearNode.pos.x, nearNode.pos.z));
                            int nz = (int) Math.round(worldToScreenY(nearNode.pos.x, nearNode.pos.z));
                            if (session.getSelectedNodeId() != null && session.getSelectedNodeId() != nearNode.id) {
                                gg.drawString(this.font, "[CONNECT]", nx + 8, nz - 14, COLOR_WELD, true);
                            } else if (session.getSelectedNodeId() == null) {
                                gg.drawString(this.font, "[START]", nx + 8, nz - 14, COLOR_NODE_SELECTED, true);
                            }
                        } else {
                            if (showDimensions && pixelsPerBlock >= 3.0) {
                                int excludeId = session.getSelectedNodeId() != null ? session.getSelectedNodeId() : -1;
                                drawTrackSpacingGuide(gg, session, hoverWorld, excludeId, gauge);
                            }
                            if (session.getSelectedNodeId() != null) {
                                TrackNode sel = session.getNode(session.getSelectedNodeId());
                                if (sel != null) {
                                    switch (penMode) {
                                        case STRAIGHT -> {
                                            Vec3d target = computeStraightTarget(sel, rawWX, rawWZ, baseY, session);
                                            if (sel.pos.distanceTo(target) >= 1.0) {
                                                List<Vec3d> previewPts = List.of(sel.pos, target);
                                                drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    CurveMetrics pm = computeMetrics(previewPts);
                                                    float cYaw = VecUtil.toYaw(target.subtract(sel.pos));
                                                    String label = String.format("STRAIGHT L:%.1fm ∠%.0f°", pm.arcLength(), cYaw);
                                                    int col = COLOR_RUBBER_BAND;
                                                    if (Math.abs(target.y - sel.pos.y) >= 0.25 && pm.arcLength() >= 1.0) {
                                                        double gPct = ((target.y - sel.pos.y) / pm.arcLength()) * 100.0;
                                                        label += String.format(" %+.1f%%", gPct);
                                                        if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                        else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                    }
                                                    drawDimensionPill(gg, pm.midPoint(), label, col);
                                                }
                                            }
                                        }
                                        case ARC -> {
                                            if (sel.pos.distanceTo(hoverWorld) >= 1.2) {
                                                int portA = TrackGraphSession.portForDirection(sel.yaw, hoverWorld.subtract(sel.pos));
                                                float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                                TrackGraphSession.ArcSolution previewArc = TrackGraphSession.solveCircularArc(sel.pos, depYawA, hoverWorld);
                                                if (previewArc != null) {
                                                    List<Vec3d> previewPts = sampleCubic(session, sel.pos, depYawA, hoverWorld,
                                                            TrackNode.normalizeYaw(previewArc.endYaw() + 180f),
                                                            previewArc.handleLen(), previewArc.handleLen());
                                                    drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                                    activeProfilePts = previewPts;
                                                    if (showDimensions) {
                                                        drawArcRadiusGuide(gg, previewArc, sel.pos, hoverWorld);
                                                        CurveMetrics pm = computeMetrics(previewPts);
                                                        String label = String.format("ARC L:%.1fm R%.0f (%.0f°)",
                                                                pm.arcLength(), previewArc.radius(), previewArc.sweepDeg());
                                                        int col = previewArc.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                        if (Math.abs(hoverWorld.y - sel.pos.y) >= 0.25 && pm.arcLength() >= 1.0) {
                                                            double gPct = ((hoverWorld.y - sel.pos.y) / pm.arcLength()) * 100.0;
                                                            label += String.format(" %+.1f%%", gPct);
                                                            if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                            else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                        }
                                                        drawDimensionPill(gg, pm.midPoint(), label, col);
                                                    }
                                                } else {
                                                    float chordYaw = VecUtil.toYaw(hoverWorld.subtract(sel.pos));
                                                    boolean collinear = GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f;
                                                    List<Vec3d> chordPts = List.of(sel.pos, hoverWorld);
                                                    drawRealisticTrack(gg, chordPts, collinear ? COLOR_RUBBER_BAND : 0xCCFFAA22, gauge, gaugeScale, mapTop, mapBottom, true);
                                                    activeProfilePts = chordPts;
                                                    if (showDimensions) {
                                                        CurveMetrics pm = computeMetrics(chordPts);
                                                        String msg = collinear
                                                                ? String.format("STRAIGHT L:%.1fm", pm.arcLength())
                                                                : "Sweep too sharp — shorten or split";
                                                        drawDimensionPill(gg, pm.midPoint(), msg, collinear ? COLOR_RUBBER_BAND : 0xFFFFB84D);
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
                                                    int portA = TrackGraphSession.portForDirection(sel.yaw, hoverWorld.subtract(sel.pos));
                                                    depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                                                }
                                                float endYaw = VecUtil.toYaw(hoverWorld.subtract(sel.pos));
                                                List<Vec3d> previewPts = sampleCubic(session, sel.pos, depYawA, hoverWorld,
                                                        TrackNode.normalizeYaw(endYaw + 180f), penStartCustomHandleLen, 0.0);
                                                drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    CurveMetrics pm = computeMetrics(previewPts);
                                                    String label = pm.minRadius() < 500.0
                                                            ? String.format("CURVE L:%.1fm R%.0f (drag to bend)", pm.arcLength(), pm.minRadius())
                                                            : String.format("CURVE L:%.1fm (drag to bend)", pm.arcLength());
                                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                    if (Math.abs(hoverWorld.y - sel.pos.y) >= 0.25 && pm.arcLength() >= 1.0) {
                                                        double gPct = ((hoverWorld.y - sel.pos.y) / pm.arcLength()) * 100.0;
                                                        label += String.format(" %+.1f%%", gPct);
                                                        if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                                        else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                                                    }
                                                    drawDimensionPill(gg, pm.midPoint(), label, col);
                                                }
                                            }
                                        }
                                        case S_CURVE -> {
                                            if (sel.pos.distanceTo(hoverWorld) >= 1.5) {
                                                SCurveParams sp = computeSCurveParams(sel, hoverWorld, session);
                                                List<Vec3d> previewPts = sampleCubic(session, sel.pos, sp.depYaw(), hoverWorld,
                                                        TrackNode.normalizeYaw(sp.depYaw() + 180f), sp.handleLen(), sp.handleLen());
                                                drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, mapTop, mapBottom, true);
                                                activeProfilePts = previewPts;
                                                if (showDimensions) {
                                                    CurveMetrics pm = computeMetrics(previewPts);
                                                    String label = pm.minRadius() < 500.0
                                                            ? String.format("S-CURVE L:%.1fm Δ%.1fm R%.0f", pm.arcLength(), sp.lateralOffset(), pm.minRadius())
                                                            : String.format("S-CURVE L:%.1fm Δ%.1fm", pm.arcLength(), sp.lateralOffset());
                                                    int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                                                    drawDimensionPill(gg, pm.midPoint(), label, col);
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
                    double switchPick = Math.max(1.2, 12.0 / pixelsPerBlock);
                    TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, switchPick);
                    TrackGraphSession.CurveHit curveHit = (edgeHit == null)
                            ? session.findNearestCurveEdge(rawWorld, switchPick)
                            : null;
                    Vec3d badgePos = (edgeHit != null) ? edgeHit.projectedPos()
                            : (curveHit != null) ? curveHit.projectedPos() : null;
                    if (badgePos != null) {
                        int hx = (int) Math.round(worldToScreenX(badgePos.x, badgePos.z));
                        int hz = (int) Math.round(worldToScreenY(badgePos.x, badgePos.z));
                        gg.fill(hx - 6, hz - 6, hx + 7, hz + 7, 0xFF000000);
                        gg.fill(hx - 5, hz - 5, hx + 6, hz + 6, COLOR_NODE_SWITCH);
                        gg.drawString(this.font, "[+SWITCH]", hx + 9, hz - 4, 0xFFFF88EE, true);
                    }
                }
            }
        }

        // Live snap & alignment cues for Scale / Angle placement and dragging
        Vec3d guidePreviewWorld = hoverWorld;
        ProtractorArmSnap guidePreviewArm = null;
        EdgeArcCenterPreview edgeCenterPreview = null;
        if (mouseY >= mapTop && mouseY < mapBottom && !isPanning && !isKeyRotatingHandle && !overDock) {
            if (draggingGuide != null) {
                MeasureGuideStore store = MeasureGuideStore.get();
                switch (draggingGuide.kind()) {
                    case RULER_A -> {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = snapGuidePoint(session, rawWX, rawWZ, r.a.y,
                                    new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, true);
                        }
                    }
                    case RULER_B -> {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = snapGuidePoint(session, rawWX, rawWZ, r.b.y,
                                    new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, true);
                        }
                    }
                    case PROTRACTOR_CENTER -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null && !p.lockBase && !p.lockRay) {
                            guidePreviewWorld = snapProtractorCenterPoint(session, rawWX, rawWZ, p.center.y, draggingGuide, true);
                        }
                    }
                    case PROTRACTOR_BASE -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null) {
                            snapProtractorArm(session, p.center, rawWX, rawWZ, null, draggingGuide, true);
                        }
                    }
                    case PROTRACTOR_RAY -> {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                        if (p != null) {
                            snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, draggingGuide, true);
                        }
                    }
                    default -> {
                    }
                }
            } else if (toolMode == ToolMode.RULER) {
                TrackNode anchor = (pendingRulerStart != null)
                        ? new TrackNode(-1, pendingRulerStart, 0f, TrackNode.NodeKind.ENDPOINT)
                        : null;
                guidePreviewWorld = snapGuidePoint(session, rawWX, rawWZ, baseY, anchor, null, true);
                int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x, guidePreviewWorld.z));
                int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x, guidePreviewWorld.z));
                gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFEE88);
                gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFEE88);
            } else if (toolMode == ToolMode.PROTRACTOR) {
                if (angleMode == AngleMode.EDGE_ARC && pendingProtCenter == null) {
                    if (pendingEdgeArcStart == null) {
                        guidePreviewWorld = snapGuidePoint(session, rawWX, rawWZ, baseY, null, null, true);
                        int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x, guidePreviewWorld.z));
                        int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x, guidePreviewWorld.z));
                        gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFFF88);
                        gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFFF88);
                    } else {
                        edgeCenterPreview = computeEdgeArcCenter(session, pendingEdgeArcStart, pendingEdgeArcTrackYaw, rawWX, rawWZ, true);
                        guidePreviewWorld = edgeCenterPreview.center();
                    }
                } else if (pendingProtCenter == null) {
                    guidePreviewWorld = snapProtractorCenterPoint(session, rawWX, rawWZ, baseY, null, true);
                    int gsx = (int) Math.round(worldToScreenX(guidePreviewWorld.x, guidePreviewWorld.z));
                    int gsy = (int) Math.round(worldToScreenY(guidePreviewWorld.x, guidePreviewWorld.z));
                    gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCC88FFEE);
                    gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCC88FFEE);
                } else {
                    guidePreviewArm = snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, true);
                    guidePreviewWorld = pendingProtCenter.add(VecUtil.fromYaw(guidePreviewArm.radius(), guidePreviewArm.yaw()));
                }
            }
        }

        // 6b. Figma-style endpoint alignment guides (X / Z magnetic snap) + guide snap badges
        if ((alignGuideX != null || alignGuideZ != null) && !isPanning && !overDock) {
            int guideCol = 0xCCFF5577;
            if (alignGuideX != null) {
                double sx0 = worldToScreenX(alignGuideX, viewMinZ);
                double sy0 = worldToScreenY(alignGuideX, viewMinZ);
                double sx1 = worldToScreenX(alignGuideX, viewMaxZ);
                double sy1 = worldToScreenY(alignGuideX, viewMaxZ);
                drawLine(gg, sx0, sy0, sx1, sy1, guideCol, 1);
                if (alignSourceX != null) {
                    int ax = (int) Math.round(worldToScreenX(alignSourceX.x, alignSourceX.z));
                    int ay = (int) Math.round(worldToScreenY(alignSourceX.x, alignSourceX.z));
                    gg.fill(ax - 3, ay - 3, ax + 4, ay + 4, guideCol);
                }
            }
            if (alignGuideZ != null) {
                double sx0 = worldToScreenX(viewMinX, alignGuideZ);
                double sy0 = worldToScreenY(viewMinX, alignGuideZ);
                double sx1 = worldToScreenX(viewMaxX, alignGuideZ);
                double sy1 = worldToScreenY(viewMaxX, alignGuideZ);
                drawLine(gg, sx0, sy0, sx1, sy1, guideCol, 1);
                if (alignSourceZ != null) {
                    int az = (int) Math.round(worldToScreenX(alignSourceZ.x, alignSourceZ.z));
                    int azy = (int) Math.round(worldToScreenY(alignSourceZ.x, alignSourceZ.z));
                    gg.fill(az - 3, azy - 3, az + 4, azy + 4, guideCol);
                }
            }
        }
        if (guideAngleRayOrigin != null && guideAngleRayYaw != null && !isPanning && !overDock) {
            double span = Math.max(viewMaxX - viewMinX, viewMaxZ - viewMinZ) * 1.5;
            Vec3d d = VecUtil.fromYaw(span, guideAngleRayYaw);
            Vec3d r0 = guideAngleRayOrigin.subtract(d);
            Vec3d r1 = guideAngleRayOrigin.add(d);
            drawLine(gg, worldToScreenX(r0.x, r0.z), worldToScreenY(r0.x, r0.z),
                    worldToScreenX(r1.x, r1.z), worldToScreenY(r1.x, r1.z), 0x8844E6B8, 1);
        }
        if (guideSnapPoint != null && !isPanning && !overDock) {
            int spx = (int) Math.round(worldToScreenX(guideSnapPoint.x, guideSnapPoint.z));
            int spy = (int) Math.round(worldToScreenY(guideSnapPoint.x, guideSnapPoint.z));
            int spCol = "[TRACK]".equals(guideSnapLabel) ? 0xFF3CE0FF
                    : ("[GUIDE]".equals(guideSnapLabel) ? 0xFFFFEE88 : COLOR_WELD);
            gg.fill(spx - 5, spy - 5, spx + 6, spy + 6, 0xFF000000);
            gg.fill(spx - 4, spy - 4, spx + 5, spy + 5, spCol);
            gg.fill(spx - 2, spy - 2, spx + 3, spy + 3, 0xFF10141A);
            if (guideSnapLabel != null) {
                gg.drawString(this.font, guideSnapLabel, spx + 8, spy - 4, spCol, true);
            }
        } else if (guideSnapLabel != null && guideAngleRayOrigin != null && guideAngleRayYaw != null && !isPanning && !overDock) {
            Vec3d lblPos = guideAngleRayOrigin.add(VecUtil.fromYaw(Math.max(3.0, 26.0 / pixelsPerBlock), guideAngleRayYaw));
            int lx = (int) Math.round(worldToScreenX(lblPos.x, lblPos.z));
            int ly = (int) Math.round(worldToScreenY(lblPos.x, lblPos.z));
            gg.drawString(this.font, guideSnapLabel, lx + 4, ly - 4, 0xFF88FFEE, true);
        }

        // 6c. Placeable Scales & Protractors (rendered persistently across edits/builds)
        drawPlacedGuides(gg, guidePreviewWorld, guidePreviewArm, edgeCenterPreview, mouseY >= mapTop && mouseY < mapBottom && !overDock);

        // 7. Nodes + protractor ring + graduated tangent ruler + tangent arrows + labels
        Integer selId = session.getSelectedNodeId();
        Integer dragId = session.getGrabbedNodeId();
        if (session.getSelectedCount() == 1 && selId != null) {
            TrackNode selGuide = session.getNode(selId);
            if (selGuide != null) {
                drawNodeProtractorGuide(gg, selGuide);
            }
        }
        int boxMinX = (int) Math.round(Math.min(boxStartX, boxCurrX));
        int boxMaxX = (int) Math.round(Math.max(boxStartX, boxCurrX));
        int boxMinY = (int) Math.round(Math.min(boxStartY, boxCurrY));
        int boxMaxY = (int) Math.round(Math.max(boxStartY, boxCurrY));
        boolean activeMarquee = isBoxSelecting && Math.hypot(boxCurrX - boxStartX, boxCurrY - boxStartY) >= 4.0;

        for (TrackNode node : session.getNodes()) {
            if (node.pos.x < cullMinX || node.pos.x > cullMaxX || node.pos.z < cullMinZ || node.pos.z > cullMaxZ) {
                continue;
            }
            boolean isSelected = session.isNodeSelected(node.id);
            boolean isDragged = (dragId != null && dragId == node.id);
            boolean isSwitch = (node.kind == TrackNode.NodeKind.SWITCH_ROOT);

            double sx = worldToScreenX(node.pos.x, node.pos.z);
            double sy = worldToScreenY(node.pos.x, node.pos.z);
            int ix = (int) Math.round(sx);
            int iy = (int) Math.round(sy);
            boolean inMarquee = activeMarquee && sx >= boxMinX && sx <= boxMaxX && sy >= boxMinY && sy <= boxMaxY;

            int col;
            if (isDragged) {
                col = COLOR_NODE_DRAG;
            } else if (isSwitch) {
                col = COLOR_NODE_SWITCH;
            } else if (isSelected) {
                col = COLOR_NODE_SELECTED;
            } else {
                col = COLOR_NODE_NORMAL;
            }

            if (pixelsPerBlock >= 6.0) {
                // Tier 1: full tangent arrows, node squares, labels
                Vec3d dir = VecUtil.fromYaw(Math.max(1.4, 14.0 / pixelsPerBlock), node.yaw);
                double tx = worldToScreenX(node.pos.x + dir.x, node.pos.z + dir.z);
                double ty = worldToScreenY(node.pos.x + dir.x, node.pos.z + dir.z);
                drawLine(gg, sx, sy, tx, ty, 0xFF000000, 3);
                drawLine(gg, sx, sy, tx, ty, isSwitch ? COLOR_NODE_SWITCH : 0xFFFFFFFF, isSwitch ? 2 : 1);

                if (isSwitch) {
                    Vec3d back = VecUtil.fromYaw(-0.6, node.yaw);
                    Vec3d side = VecUtil.fromYaw(0.4, TrackNode.normalizeYaw(node.yaw + 90f));
                    double ax = worldToScreenX(node.pos.x + dir.x + back.x + side.x, node.pos.z + dir.z + back.z + side.z);
                    double ay = worldToScreenY(node.pos.x + dir.x + back.x + side.x, node.pos.z + dir.z + back.z + side.z);
                    double bx = worldToScreenX(node.pos.x + dir.x + back.x - side.x, node.pos.z + dir.z + back.z - side.z);
                    double by = worldToScreenY(node.pos.x + dir.x + back.x - side.x, node.pos.z + dir.z + back.z - side.z);
                    drawLine(gg, tx, ty, ax, ay, 0xFF000000, 3);
                    drawLine(gg, tx, ty, bx, by, 0xFF000000, 3);
                    drawLine(gg, tx, ty, ax, ay, COLOR_NODE_SWITCH, 2);
                    drawLine(gg, tx, ty, bx, by, COLOR_NODE_SWITCH, 2);
                }

                if (isSelected || inMarquee) {
                    gg.fill(ix - 6, iy - 6, ix + 7, iy + 7, COLOR_NODE_SELECTED);
                }
                gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, 0xFF000000);
                gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, col);

                String label = "#" + node.id + (isSwitch ? " SW" : "");
                gg.drawString(this.font, label, ix + 7, iy - 4, 0xFFFFFFFF, true);
            } else if (pixelsPerBlock >= 2.5) {
                // Tier 2: compact nodes, arrows & labels only for switches/selected/dragged
                if (isSwitch || isSelected || isDragged) {
                    Vec3d dir = VecUtil.fromYaw(Math.max(1.4, 12.0 / pixelsPerBlock), node.yaw);
                    double tx = worldToScreenX(node.pos.x + dir.x, node.pos.z + dir.z);
                    double ty = worldToScreenY(node.pos.x + dir.x, node.pos.z + dir.z);
                    drawLine(gg, sx, sy, tx, ty, 0xFF000000, 3);
                    drawLine(gg, sx, sy, tx, ty, isSwitch ? COLOR_NODE_SWITCH : 0xFFFFFFFF, isSwitch ? 2 : 1);
                    if (isSwitch) {
                        Vec3d back = VecUtil.fromYaw(-0.6, node.yaw);
                        Vec3d side = VecUtil.fromYaw(0.4, TrackNode.normalizeYaw(node.yaw + 90f));
                        double ax = worldToScreenX(node.pos.x + dir.x + back.x + side.x, node.pos.z + dir.z + back.z + side.z);
                        double ay = worldToScreenY(node.pos.x + dir.x + back.x + side.x, node.pos.z + dir.z + back.z + side.z);
                        double bx = worldToScreenX(node.pos.x + dir.x + back.x - side.x, node.pos.z + dir.z + back.z - side.z);
                        double by = worldToScreenY(node.pos.x + dir.x + back.x - side.x, node.pos.z + dir.z + back.z - side.z);
                        drawLine(gg, tx, ty, ax, ay, 0xFF000000, 3);
                        drawLine(gg, tx, ty, bx, by, 0xFF000000, 3);
                        drawLine(gg, tx, ty, ax, ay, COLOR_NODE_SWITCH, 2);
                        drawLine(gg, tx, ty, bx, by, COLOR_NODE_SWITCH, 2);
                    }
                }
                if (isSelected || inMarquee) {
                    gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, COLOR_NODE_SELECTED);
                }
                gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
                gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, col);
                if (isSwitch || isSelected || isDragged) {
                    String label = "#" + node.id + (isSwitch ? " SW" : "");
                    gg.drawString(this.font, label, ix + 6, iy - 4, 0xFFFFFFFF, true);
                }
            } else if (pixelsPerBlock >= 0.8) {
                // Tier 3: macro hubs & tiny waypoint dots
                if (isSwitch || isSelected || isDragged || inMarquee) {
                    if (isSelected || inMarquee) {
                        gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, COLOR_NODE_SELECTED);
                    }
                    gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
                    gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, col);
                    if ((isSelected || isDragged) && session.getSelectedCount() <= 4) {
                        gg.drawString(this.font, "#" + node.id + (isSwitch ? " SW" : ""), ix + 6, iy - 4, 0xFFFFFFFF, true);
                    }
                } else {
                    gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, 0xFF000000);
                    gg.fill(ix - 1, iy - 1, ix + 2, iy + 2, col);
                }
            } else {
                // Tier 4: strategic switch hubs & selected/dragged nodes only
                if (isSwitch || isSelected || isDragged || inMarquee) {
                    if (isSelected || inMarquee) {
                        gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, COLOR_NODE_SELECTED);
                    }
                    gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, 0xFF000000);
                    gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, col);
                }
            }
        }

        // 7a. Multi-selection bounding box & marquee selection rectangle
        hasSelBoxBounds = false;
        if (isMulti) {
            double minSX = Double.POSITIVE_INFINITY, maxSX = Double.NEGATIVE_INFINITY;
            double minSY = Double.POSITIVE_INFINITY, maxSY = Double.NEGATIVE_INFINITY;
            double selMinX = Double.POSITIVE_INFINITY, selMaxX = Double.NEGATIVE_INFINITY;
            double selMinZ = Double.POSITIVE_INFINITY, selMaxZ = Double.NEGATIVE_INFINITY;
            int cnt = 0;
            for (int id : session.getSelectedNodeIds()) {
                TrackNode n = session.getNode(id);
                if (n == null) {
                    continue;
                }
                double sx = worldToScreenX(n.pos.x, n.pos.z);
                double sy = worldToScreenY(n.pos.x, n.pos.z);
                minSX = Math.min(minSX, sx);
                maxSX = Math.max(maxSX, sx);
                minSY = Math.min(minSY, sy);
                maxSY = Math.max(maxSY, sy);
                selMinX = Math.min(selMinX, n.pos.x);
                selMaxX = Math.max(selMaxX, n.pos.x);
                selMinZ = Math.min(selMinZ, n.pos.z);
                selMaxZ = Math.max(selMaxZ, n.pos.z);
                cnt++;
            }
            if (cnt > 1) {
                selRawMinSX = minSX;
                selRawMaxSX = maxSX;
                selRawMinSY = minSY;
                selRawMaxSY = maxSY;
                int bx0 = (int) Math.floor(minSX) - 10;
                int by0 = (int) Math.floor(minSY) - 10;
                int bx1 = (int) Math.ceil(maxSX) + 10;
                int by1 = (int) Math.ceil(maxSY) + 10;
                hasSelBoxBounds = true;
                selBoxX0 = bx0;
                selBoxY0 = by0;
                selBoxX1 = bx1;
                selBoxY1 = by1;
                if (draggingScaleCorner == -1) {
                    hoveredScaleCorner = (toolMode == ToolMode.SELECT && !overDock) ? hitTestScaleCorner(mouseX, mouseY) : -1;
                }
                gg.fill(bx0, by0, bx1, by1, 0x181AD9FF);
                gg.fill(bx0, by0, bx1, by0 + 1, 0xCC1AD9FF);
                gg.fill(bx0, by1 - 1, bx1, by1, 0xCC1AD9FF);
                gg.fill(bx0, by0, bx0 + 1, by1, 0xCC1AD9FF);
                gg.fill(bx1 - 1, by0, bx1, by1, 0xCC1AD9FF);

                // Figma-style draggable corner scale handles (0=NW, 1=NE, 2=SW, 3=SE)
                int[][] corners = {{bx0, by0}, {bx1, by0}, {bx0, by1}, {bx1, by1}};
                for (int ci = 0; ci < 4; ci++) {
                    int hx = corners[ci][0];
                    int hy = corners[ci][1];
                    boolean active = (ci == draggingScaleCorner || ci == hoveredScaleCorner);
                    int borderCol = active ? 0xFFFFE61A : 0xFF1AD9FF;
                    int fillCol = active ? 0xFFFFEE77 : 0xFFFFFFFF;
                    gg.fill(hx - 4, hy - 4, hx + 5, hy + 5, 0xFF000000);
                    gg.fill(hx - 3, hy - 3, hx + 4, hy + 4, borderCol);
                    gg.fill(hx - 2, hy - 2, hx + 3, hy + 3, fillCol);
                }

                String bbLabel = String.format("%d nodes · %.0f×%.0fm", cnt, selMaxX - selMinX, selMaxZ - selMinZ);
                if (draggingScaleCorner != -1) {
                    bbLabel += String.format("  ×%.2f", scaleLastFactor);
                    Vec3d activeAnchor = Screen.hasAltDown() ? scaleCenterWorld : scaleCornerAnchorWorld;
                    if (activeAnchor != null) {
                        int ax = (int) Math.round(worldToScreenX(activeAnchor.x, activeAnchor.z));
                        int ay = (int) Math.round(worldToScreenY(activeAnchor.x, activeAnchor.z));
                        gg.fill(ax - 5, ay, ax + 6, ay + 1, 0xFFFFE61A);
                        gg.fill(ax, ay - 5, ax + 1, ay + 6, 0xFFFFE61A);
                    }
                    String scalePill = String.format("×%.2f%s", scaleLastFactor, Screen.hasShiftDown() ? " [0.1×]" : "");
                    int spw = this.font.width(scalePill);
                    gg.fill(mouseX + 10, mouseY - 14, mouseX + 14 + spw, mouseY - 3, 0xDD10141A);
                    gg.drawString(this.font, scalePill, mouseX + 12, mouseY - 12, 0xFFFFE61A, false);
                } else if (isGroupDragging && groupDragLastDelta != null) {
                    bbLabel += String.format("  Δ%.1f,%.1f", groupDragLastDelta.x, groupDragLastDelta.z);
                }
                int tw = this.font.width(bbLabel);
                gg.fill(bx0, by0 - 12, bx0 + tw + 6, by0, 0xCC10141A);
                gg.drawString(this.font, bbLabel, bx0 + 3, by0 - 10, COLOR_NODE_SELECTED, false);
            }
        }
        if (activeMarquee) {
            gg.fill(boxMinX, boxMinY, boxMaxX, boxMaxY, 0x331AD9FF);
            gg.fill(boxMinX, boxMinY, boxMaxX, boxMinY + 1, 0xFF1AD9FF);
            gg.fill(boxMinX, boxMaxY - 1, boxMaxX, boxMaxY, 0xFF1AD9FF);
            gg.fill(boxMinX, boxMinY, boxMinX + 1, boxMaxY, 0xFF1AD9FF);
            gg.fill(boxMaxX - 1, boxMinY, boxMaxX, boxMaxY, 0xFF1AD9FF);
        }

        // 7b. Visual origin-conflict markers (Voxel Tycoon style, viewport-culled)
        for (cam72cam.mod.math.Vec3i conflict : session.getConflictOrigins()) {
            if (conflict.x + 0.5 < cullMinX || conflict.x + 0.5 > cullMaxX
                    || conflict.z + 0.5 < cullMinZ || conflict.z + 0.5 > cullMaxZ) {
                continue;
            }
            int cx = (int) Math.round(worldToScreenX(conflict.x + 0.5, conflict.z + 0.5));
            int cz = (int) Math.round(worldToScreenY(conflict.x + 0.5, conflict.z + 0.5));
            int r = Math.max(8, (int) Math.round(pixelsPerBlock * 0.65));
            gg.fill(cx - r, cz - r, cx + r + 1, cz + r + 1, 0x66FF2222);
            gg.fill(cx - r, cz - r, cx + r + 1, cz - r + 1, 0xFFFF4444);
            gg.fill(cx - r, cz + r, cx + r + 1, cz + r + 1, 0xFFFF4444);
            gg.fill(cx - r, cz - r, cx - r + 1, cz + r + 1, 0xFFFF4444);
            gg.fill(cx + r, cz - r, cx + r + 1, cz + r + 1, 0xFFFF4444);
            gg.drawString(this.font, "[ORIGIN OVERLAP]", cx + r + 4, cz - 4, 0xFFFF6666, true);
        }
        cam72cam.mod.math.Vec3i blocked = session.getLastBlockedOrigin();
        if (blocked != null
                && blocked.x + 0.5 >= cullMinX && blocked.x + 0.5 <= cullMaxX
                && blocked.z + 0.5 >= cullMinZ && blocked.z + 0.5 <= cullMaxZ) {
            int bx = (int) Math.round(worldToScreenX(blocked.x + 0.5, blocked.z + 0.5));
            int bz = (int) Math.round(worldToScreenY(blocked.x + 0.5, blocked.z + 0.5));
            int r = Math.max(9, (int) Math.round(pixelsPerBlock * 0.7));
            int fillCol = ((System.currentTimeMillis() / 350L) & 1L) == 0L ? 0x88FF2222 : 0x55CC1111;
            gg.fill(bx - r, bz - r, bx + r + 1, bz + r + 1, fillCol);
            gg.fill(bx - r, bz - r, bx + r + 1, bz - r + 1, 0xFFFF4444);
            gg.fill(bx - r, bz + r, bx + r + 1, bz + r + 1, 0xFFFF4444);
            gg.fill(bx - r, bz - r, bx - r + 1, bz + r + 1, 0xFFFF4444);
            gg.fill(bx + r, bz - r, bx + r + 1, bz + r + 1, 0xFFFF4444);
            gg.drawString(this.font, "[BLOCKED — FIX & RETRY]", bx + r + 4, bz - 4, 0xFFFF6666, true);
        }
        Set<Integer> overloadedNodes = session.getOverloadedSwitchNodes();
        for (int ovId : overloadedNodes) {
            TrackNode ov = session.getNode(ovId);
            if (ov == null || ov.pos.x < cullMinX || ov.pos.x > cullMaxX
                    || ov.pos.z < cullMinZ || ov.pos.z > cullMaxZ) {
                continue;
            }
            int ox = (int) Math.round(worldToScreenX(ov.pos.x, ov.pos.z));
            int oz = (int) Math.round(worldToScreenY(ov.pos.x, ov.pos.z));
            int r = 9;
            gg.fill(ox - r, oz - r, ox + r + 1, oz + r + 1, 0x44FF9900);
            gg.fill(ox - r, oz - r, ox + r + 1, oz - r + 1, 0xFFFFAA00);
            gg.fill(ox - r, oz + r, ox + r + 1, oz + r + 1, 0xFFFFAA00);
            gg.fill(ox - r, oz - r, ox - r + 1, oz + r + 1, 0xFFFFAA00);
            gg.fill(ox + r, oz - r, ox + r + 1, oz + r + 1, 0xFFFFAA00);
            gg.drawString(this.font, "[3-WAY LIMIT]", ox + r + 4, oz - 12, 0xFFFFB84D, true);
        }

        // 8. Player marker + rulers + compass edge badges + dynamic scale bar
        drawPlayerMarker(gg);
        if (showDimensions) {
            drawRulers(gg, mapTop, mapBottom, viewMinX, viewMaxX, viewMinZ, viewMaxZ, hoverWX, hoverWZ, session);
        }
        drawCompass(gg, mapTop, mapBottom);
        if (showDimensions && regionCache.getViewMode() == MapRegionCache.MapViewMode.CUT_FILL) {
            drawCutFillLegend(gg, mapBottom, refTrackY);
        }
        buildAndDrawElevationProfile(gg, mapTop, mapBottom, mouseX, mouseY, session, activeProfilePts, regionCache);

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
                drawMcSlot(gg, sx, 4, sw, 18);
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
            drawScaleBar(gg, botTop, gauge);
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
        if (presetsOpen) {
            drawMcPanel(gg, popX0, popY0, popW, popH);
            gg.drawString(this.font, "CURVES & ARCS", popX0 + 8, popSec1Y, 0xFF55FFFF, false);
            gg.drawString(this.font, "Radius:", popRLabelX, popRLabelY, 0xFFD0D8E0, false);
            gg.drawString(this.font, "m", popMUnitX, popRLabelY, 0xFFAAAAAA, false);
            drawMcDividerH(gg, popX0 + 8, popDivY, popX0 + popW - 8);
            gg.drawString(this.font, "JUNCTIONS & YARDS", popX0 + 8, popSec2Y, 0xFFFFCC55, false);
        }

        // Full-Structure (multi-selection) inspector card — top-right (sectioned Presets style)
        if (isMulti) {
            drawMcPanel(gg, multiInspX0, multiInspY0, multiInspW, multiInspH);

            double insMinX = Double.POSITIVE_INFINITY, insMaxX = Double.NEGATIVE_INFINITY;
            double insMinZ = Double.POSITIVE_INFINITY, insMaxZ = Double.NEGATIVE_INFINITY;
            double avgY = 0.0;
            int cnt = 0;
            for (int id : session.getSelectedNodeIds()) {
                TrackNode n = session.getNode(id);
                if (n != null) {
                    insMinX = Math.min(insMinX, n.pos.x);
                    insMaxX = Math.max(insMaxX, n.pos.x);
                    insMinZ = Math.min(insMinZ, n.pos.z);
                    insMaxZ = Math.max(insMaxZ, n.pos.z);
                    avgY += n.pos.y;
                    cnt++;
                }
            }
            if (cnt > 0) avgY /= cnt;
            int internalEdges = session.countSelectedInternalEdges();
            String eLbl = internalEdges + " edges";
            gg.drawString(this.font, "STRUCTURE · " + cnt + "N", multiInspX0 + 8, multiInspY0 + 7, 0xFFFFCC55, false);
            gg.drawString(this.font, eLbl, multiInspX0 + multiInspW - 8 - this.font.width(eLbl), multiInspY0 + 7, 0xFFAAAAAA, false);
            gg.drawString(this.font, String.format("%.0f×%.0fm · Avg Y:%.1f", insMaxX - insMinX, insMaxZ - insMinZ, avgY),
                    multiInspX0 + 8, multiInspY0 + 18, 0xFFD0D8E0, false);

            drawMcDividerH(gg, multiInspX0 + 8, multiDiv1Y, multiInspX0 + multiInspW - 8);
            gg.drawString(this.font, "ELEVATION", multiInspX0 + 8, multiSec1Y, 0xFF55FFFF, false);
            String relHint = "+N / ~-N";
            gg.drawString(this.font, relHint, multiInspX0 + multiInspW - 8 - this.font.width(relHint), multiSec1Y, 0xFF888888, false);
            gg.drawString(this.font, "Elev", multiInspX0 + 8, multiInspY0 + 51, 0xFFD0D8E0, false);

            drawMcDividerH(gg, multiInspX0 + 8, multiDiv2Y, multiInspX0 + multiInspW - 8);
            gg.drawString(this.font, "TRANSFORM & EDIT", multiInspX0 + 8, multiSec2Y, 0xFFFFCC55, false);
        } else if (inspNode != null && !topMenuOverlapsLeftInspector()) {
            // Single-Node inspector card — top-left (sectioned Presets style)
            drawMcPanel(gg, inspX0, inspY0, inspW, inspH);
            String kindStr = switch (inspNode.kind) {
                case SWITCH_ROOT -> "SWITCH";
                case WAYPOINT -> "WAYPOINT";
                case ENDPOINT -> "ENDPOINT";
            };
            int kindCol = inspNode.kind == TrackNode.NodeKind.SWITCH_ROOT ? COLOR_NODE_SWITCH : 0xFF55FFFF;
            String eLbl = "Edges:" + session.countEdgesForNode(inspNode.id);
            gg.drawString(this.font, "NODE #" + inspNode.id + " · " + kindStr, inspX0 + 8, inspY0 + 7, kindCol, false);
            gg.drawString(this.font, eLbl, inspX0 + inspW - 8 - this.font.width(eLbl), inspY0 + 7, 0xFFAAAAAA, false);
            gg.drawString(this.font, String.format("XZ:%.0f,%.0f · Y:%.1f · Yaw:%.1f°",
                    inspNode.pos.x, inspNode.pos.z, inspNode.pos.y, inspNode.yaw),
                    inspX0 + 8, inspY0 + 18, 0xFFD0D8E0, false);

            drawMcDividerH(gg, inspX0 + 8, inspDiv1Y, inspX0 + inspW - 8);
            gg.drawString(this.font, "TRANSFORM", inspX0 + 8, inspSec1Y, 0xFF55FFFF, false);
            gg.drawString(this.font, "Yaw", inspX0 + 8, inspY0 + 51, 0xFFD0D8E0, false);
            gg.drawString(this.font, "Elev", inspX0 + 8, inspY0 + 70, 0xFFD0D8E0, false);
            gg.drawString(this.font, "Curve", inspX0 + 8, inspY0 + 89, 0xFFD0D8E0, false);

            drawMcDividerH(gg, inspX0 + 8, inspDiv2Y, inspX0 + inspW - 8);
            gg.drawString(this.font, "SNAP & ACTIONS", inspX0 + 8, inspSec2Y, 0xFFFFCC55, false);
        }

        // Selected Guide inspector card — bottom-right (sectioned Presets style)
        if (isGuideCardVisible(session)) {
            drawMcPanel(gg, guideCardX0, guideCardY0, guideCardW, guideCardH);
            MeasureGuideStore.MeasureRuler selR = MeasureGuideStore.get().getSelectedRuler();
            MeasureGuideStore.MeasureProtractor selP = MeasureGuideStore.get().getSelectedProtractor();
            if (selR != null) {
                int locks = (selR.lockA ? 1 : 0) + (selR.lockB ? 1 : 0);
                String statusLbl = locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selR.lockA ? "A Locked" : "B Locked"));
                int statusCol = locks > 0 ? 0xFFFF7777 : 0xFFAAAAAA;
                gg.drawString(this.font, "SCALE #" + selR.id, guideCardX0 + 8, guideCardY0 + 7, 0xFF55FFFF, false);
                gg.drawString(this.font, statusLbl, guideCardX0 + guideCardW - 8 - this.font.width(statusLbl), guideCardY0 + 7, statusCol, false);
                gg.drawString(this.font, String.format("A:%.0f,%.0f → B:%.0f,%.0f",
                        selR.a.x, selR.a.z, selR.b.x, selR.b.z),
                        guideCardX0 + 8, guideCardY0 + 18, 0xFFD0D8E0, false);

                drawMcDividerH(gg, guideCardX0 + 8, guideDiv1Y, guideCardX0 + guideCardW - 8);
                gg.drawString(this.font, "MEASUREMENTS", guideCardX0 + 8, guideSec1Y, 0xFF55FFFF, false);
                String unitHint = "m / deg";
                gg.drawString(this.font, unitHint, guideCardX0 + guideCardW - 8 - this.font.width(unitHint), guideSec1Y, 0xFF888888, false);
                gg.drawString(this.font, "Len", guideCardX0 + 8, guideCardY0 + 51, 0xFFD0D8E0, false);
                gg.drawString(this.font, "Angle", guideCardX0 + 8, guideCardY0 + 70, 0xFFD0D8E0, false);
            } else if (selP != null) {
                int locks = (selP.lockBase ? 1 : 0) + (selP.lockRay ? 1 : 0);
                String statusLbl = selP.edgeArc
                        ? (locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selP.lockBase ? "Edge Lock" : "End Lock")))
                        : (locks == 0 ? "Free" : (locks == 2 ? "2 Locked" : (selP.lockBase ? "Base Lock" : "Ray Lock")));
                int statusCol = locks > 0 ? 0xFFFF7777 : 0xFFAAAAAA;
                String titleLbl = (selP.edgeArc ? "ARC #" : "ANGLE #") + selP.id;
                String summaryLbl = selP.edgeArc
                        ? String.format("R:%.1fm · Δ%.1f° · L:%.1fm", selP.radius, selP.absSweepDeg(), selP.arcLength())
                        : String.format("C:%.0f,%.0f · Δ%.1f° · R:%.0fm",
                                selP.center.x, selP.center.z, selP.absSweepDeg(), selP.radius);
                gg.drawString(this.font, titleLbl, guideCardX0 + 8, guideCardY0 + 7, 0xFFFFCC55, false);
                gg.drawString(this.font, statusLbl, guideCardX0 + guideCardW - 8 - this.font.width(statusLbl), guideCardY0 + 7, statusCol, false);
                gg.drawString(this.font, summaryLbl, guideCardX0 + 8, guideCardY0 + 18, 0xFFD0D8E0, false);

                drawMcDividerH(gg, guideCardX0 + 8, guideDiv1Y, guideCardX0 + guideCardW - 8);
                gg.drawString(this.font, "MEASUREMENTS", guideCardX0 + 8, guideSec1Y, 0xFF55FFFF, false);
                String unitHint = "deg / m";
                gg.drawString(this.font, unitHint, guideCardX0 + guideCardW - 8 - this.font.width(unitHint), guideSec1Y, 0xFF888888, false);
                gg.drawString(this.font, "Sweep", guideCardX0 + 8, guideCardY0 + 51, 0xFFD0D8E0, false);
                gg.drawString(this.font, selP.edgeArc ? "Rad" : "Arm R", guideCardX0 + 8, guideCardY0 + 70, 0xFFD0D8E0, false);
            }
            drawMcDividerH(gg, guideCardX0 + 8, guideDiv2Y, guideCardX0 + guideCardW - 8);
            gg.drawString(this.font, "LOCK & ACTIONS", guideCardX0 + 8, guideSec2Y, 0xFFFFCC55, false);
        }

        // Minimal top-center pill shown ONLY for conflicts, warnings, or active toasts
        String bannerText = null;
        int bannerColor = 0xFF66FFAA;
        if (isKeyRotatingHandle) {
            bannerText = "ROTATE HANDLE · Move: aim · Alt: freeform · Scroll: len · RMB: pan · Click/E: apply · Esc: cancel";
            bannerColor = 0xFFFFDD66;
        } else if (session.getEdgeCount() > 0 && session.hasOriginConflict()) {
            bannerText = "CONFLICT: [ORIGIN OVERLAP] — nudge node 1 block!";
            bannerColor = 0xFFFF6666;
        } else if (!overloadedNodes.isEmpty()) {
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
            drawMcPanel(gg, menuPopX0, menuPopY0, menuPopW, menuPopH);
            if (openTopMenu == TopMenu.EDIT && editMenuDivY > 0) {
                drawMcDividerH(gg, menuPopX0 + 6, editMenuDivY, menuPopX0 + menuPopW - 6);
                gg.drawString(this.font, "GUIDES", menuPopX0 + 7, editMenuDivY + 5, 0xFFFFCC55, false);
            }
        }

        super.render(gg, mouseX, mouseY, partialTick);
    }

    static void drawMcDividerH(GuiGraphics gg, int x0, int y, int x1) {
        gg.fill(x0, y, x1, y + 1, 0xFF141414);
        gg.fill(x0, y + 1, x1, y + 2, 0xFF5E5E5E);
    }

    static void drawMcPanel(GuiGraphics gg, int x0, int y0, int w, int h) {
        // Drop shadow
        gg.fill(x0 + 2, y0 + 2, x0 + w + 2, y0 + h + 2, 0x66000000);
        // 1px crisp black outer border
        gg.fill(x0, y0, x0 + w, y0 + h, 0xFF000000);
        // Dark-stone Minecraft GUI body
        gg.fill(x0 + 1, y0 + 1, x0 + w - 1, y0 + h - 1, 0xFF2B2B2B);
        // 2px top & left light stone bevel
        gg.fill(x0 + 1, y0 + 1, x0 + w - 1, y0 + 3, 0xFF5E5E5E);
        gg.fill(x0 + 1, y0 + 1, x0 + 3, y0 + h - 1, 0xFF5E5E5E);
        // 2px bottom & right dark stone bevel
        gg.fill(x0 + 1, y0 + h - 3, x0 + w - 1, y0 + h - 1, 0xFF141414);
        gg.fill(x0 + w - 3, y0 + 1, x0 + w - 1, y0 + h - 1, 0xFF141414);
        // Neutral bevel corners
        gg.fill(x0 + w - 3, y0 + 1, x0 + w - 1, y0 + 3, 0xFF3A3A3A);
        gg.fill(x0 + 1, y0 + h - 3, x0 + 3, y0 + h - 1, 0xFF3A3A3A);
    }

    static void drawMcSlot(GuiGraphics gg, int x0, int y0, int w, int h) {
        gg.fill(x0, y0, x0 + w, y0 + h, 0xFF181818);
        gg.fill(x0, y0, x0 + w - 1, y0 + 1, 0xFF0A0A0A);
        gg.fill(x0, y0, x0 + 1, y0 + h - 1, 0xFF0A0A0A);
        gg.fill(x0, y0 + h - 1, x0 + w, y0 + h, 0xFF4A4A4A);
        gg.fill(x0 + w - 1, y0, x0 + w, y0 + h, 0xFF4A4A4A);
    }

    private void drawFloatingPanel(GuiGraphics gg, int x0, int y0, int w, int h) {
        drawMcPanel(gg, x0, y0, w, h);
    }

    private static boolean isInsideRect(double mx, double my, int x0, int y0, int w, int h) {
        return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
    }

    private Vec3d applySnaps(TrackGraphSession session, double rawWX, double rawWZ, double y, int excludeNodeId, TrackNode angleAnchor) {
        return applySnaps(session, rawWX, rawWZ, y, excludeNodeId, angleAnchor, false, null, null);
    }

    private Vec3d applySnaps(TrackGraphSession session, double rawWX, double rawWZ, double y, int excludeNodeId, TrackNode angleAnchor, boolean recordGuides) {
        return applySnaps(session, rawWX, rawWZ, y, excludeNodeId, angleAnchor, recordGuides, null, null);
    }

    private Vec3d applySnaps(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            int excludeNodeId, TrackNode angleAnchor, boolean recordGuides,
            MeasureGuideStore.HandleHit excludeGuide, Vec3d extraAlignAnchor
    ) {
        double sx = snap(rawWX);
        double sz = snap(rawWZ);

        // Shift: 15° angle snap relative to anchor node (AnyRail style)
        if (Screen.hasShiftDown() && angleAnchor != null) {
            double dx = rawWX - angleAnchor.pos.x;
            double dz = rawWZ - angleAnchor.pos.z;
            double dist = Math.hypot(dx, dz);
            if (dist >= 1.0) {
                double rDist = Math.round(dist);
                double yawDeg = VecUtil.toYaw(new Vec3d(dx, 0, dz));
                float snappedYaw = (float) (Math.round(yawDeg / 15.0) * 15.0);
                Vec3d v = VecUtil.fromYaw(rDist, snappedYaw);
                if (recordGuides) {
                    alignGuideX = null;
                    alignGuideZ = null;
                    alignSourceX = null;
                    alignSourceZ = null;
                    guideAngleRayOrigin = angleAnchor.pos;
                    guideAngleRayYaw = snappedYaw;
                    guideSnapLabel = "[15°]";
                }
                return new Vec3d(angleAnchor.pos.x + v.x, y, angleAnchor.pos.z + v.z);
            }
        }

        // Figma-style orthogonal endpoint alignment snap (X / Z guides to existing nodes, guides, & active anchor)
        if (!Screen.hasAltDown()) {
            MeasureGuideStore store = MeasureGuideStore.get();
            Vec3d guidePt = store.findNearestSnapPointExcluding(new Vec3d(rawWX, y, rawWZ), Math.max(0.6, 8.0 / pixelsPerBlock), excludeGuide);
            if (guidePt != null) {
                sx = guidePt.x;
                sz = guidePt.z;
                if (recordGuides) {
                    guideSnapPoint = guidePt;
                    guideSnapLabel = "[GUIDE]";
                }
            }
            double alignTol = Math.max(0.35, 7.0 / pixelsPerBlock);
            double bestDX = alignTol;
            double bestDZ = alignTol;
            Vec3d matchX = null;
            Vec3d matchZ = null;
            for (TrackNode n : session.getNodes()) {
                if (n.id == excludeNodeId) {
                    continue;
                }
                double dx = Math.abs(rawWX - n.pos.x);
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = n.pos;
                }
                double dz = Math.abs(rawWZ - n.pos.z);
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = n.pos;
                }
            }
            for (Vec3d gp : store.getSnapPointsExcluding(excludeGuide)) {
                double dx = Math.abs(rawWX - gp.x);
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = gp;
                }
                double dz = Math.abs(rawWZ - gp.z);
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = gp;
                }
            }
            if (extraAlignAnchor != null) {
                double dx = Math.abs(rawWX - extraAlignAnchor.x);
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = extraAlignAnchor;
                }
                double dz = Math.abs(rawWZ - extraAlignAnchor.z);
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = extraAlignAnchor;
                }
            }
            if (matchX != null) {
                sx = matchX.x;
                if (recordGuides) {
                    alignGuideX = matchX.x;
                    alignSourceX = matchX;
                }
            }
            if (matchZ != null) {
                sz = matchZ.z;
                if (recordGuides) {
                    alignGuideZ = matchZ.z;
                    alignSourceZ = matchZ;
                }
            }
        }

        // Magnetic parallel snap to integer center-to-center spacing (Transport Fever 2 style)
        if (!Screen.hasAltDown() && pixelsPerBlock >= 2.0) {
            Vec3d bestSnap = null;
            double bestDiff = 0.45;
            for (TrackEdge edge : session.getEdges()) {
                if (edge.kind != TrackEdge.EdgeKind.STRAIGHT) {
                    continue;
                }
                if (edge.nodeAId == excludeNodeId || edge.nodeBId == excludeNodeId) {
                    continue;
                }
                TrackNode a = session.getNode(edge.nodeAId);
                TrackNode b = session.getNode(edge.nodeBId);
                if (a == null || b == null) {
                    continue;
                }
                double abx = b.pos.x - a.pos.x;
                double abz = b.pos.z - a.pos.z;
                double lenSq = abx * abx + abz * abz;
                if (lenSq < 1e-4) {
                    continue;
                }
                double t = ((rawWX - a.pos.x) * abx + (rawWZ - a.pos.z) * abz) / lenSq;
                if (t < 0.0 || t > 1.0) {
                    continue;
                }
                double px = a.pos.x + abx * t;
                double pz = a.pos.z + abz * t;
                double ox = rawWX - px;
                double oz = rawWZ - pz;
                double d = Math.hypot(ox, oz);
                if (d >= 2.5 && d <= 20.0) {
                    double target = Math.round(d);
                    double diff = Math.abs(d - target);
                    if (diff < bestDiff) {
                        bestDiff = diff;
                        bestSnap = new Vec3d(px + (ox / d) * target, y, pz + (oz / d) * target);
                    }
                }
            }
            if (bestSnap != null) {
                return bestSnap;
            }
        }

        return new Vec3d(sx, y, sz);
    }

    private static boolean sharesNode(TrackEdge a, TrackEdge b) {
        return a.nodeAId == b.nodeAId || a.nodeAId == b.nodeBId
                || a.nodeBId == b.nodeAId || a.nodeBId == b.nodeBId;
    }

    private static Vec3d intersectXZ(Vec3d p1, Vec3d p2, Vec3d q1, Vec3d q2) {
        double d1x = p2.x - p1.x;
        double d1z = p2.z - p1.z;
        double d2x = q2.x - q1.x;
        double d2z = q2.z - q1.z;
        double denom = d1x * d2z - d1z * d2x;
        if (Math.abs(denom) < 1e-6) {
            return null;
        }
        double t = ((q1.x - p1.x) * d2z - (q1.z - p1.z) * d2x) / denom;
        double u = ((q1.x - p1.x) * d1z - (q1.z - p1.z) * d1x) / denom;
        if (t > 0.01 && t < 0.99 && u > 0.01 && u < 0.99) {
            return new Vec3d(p1.x + t * d1x, p1.y, p1.z + t * d1z);
        }
        return null;
    }

    private List<Vec3d> sampleCubic(TrackGraphSession session, TrackNode a, TrackNode b, double handleLenA, double handleLenB) {
        return sampleCubic(session, a.pos, a.yaw, b.pos, TrackNode.normalizeYaw(b.yaw + 180f), handleLenA, handleLenB);
    }

    private List<Vec3d> sampleCubic(TrackGraphSession session, Vec3d p0, float yawA, Vec3d p3, float yawBBack, double handleLenA, double handleLenB) {
        double dist = p3.subtract(p0).length();
        double[] defH = GraphCompiler.defaultHandles(p0, yawA, p3, yawBBack, session.getBaseSettings().curvosity);
        double hA = handleLenA > 0.1 ? handleLenA : defH[0];
        double hB = handleLenB > 0.1 ? handleLenB : defH[1];

        Vec3d p1 = p0.add(VecUtil.fromYaw(hA, yawA));
        Vec3d p2 = p3.add(VecUtil.fromYaw(hB, yawBBack));

        int steps = Math.max(12, Math.min(64, (int) Math.ceil(dist * 0.8)));
        List<Vec3d> pts = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            pts.add(TrackGraphSession.evalCubic(p0, p1, p2, p3, i / (double) steps));
        }
        return pts;
    }

    private record CurveMetrics(double arcLength, double minRadius, Vec3d midPoint) {
    }

    private void drawRealisticTrack(
            GuiGraphics gg,
            List<Vec3d> pts,
            int railColor,
            double gauge,
            double gaugeScale,
            int mapTop,
            int mapBottom,
            boolean ghost
    ) {
        int n = pts.size();
        if (n < 2) {
            return;
        }
        if (ghost && pixelsPerBlock < 2.5) {
            drawPoly(gg, pts, 0xCC000000, 5);
            drawPoly(gg, pts, railColor, 3);
            return;
        }
        double railHalf = gauge * 0.5;
        double tieHalf = gauge * 0.875;

        List<Vec3d> leftRail = new ArrayList<>(n);
        List<Vec3d> rightRail = new ArrayList<>(n);
        List<Vec3d> leftBed = new ArrayList<>(n);
        List<Vec3d> rightBed = new ArrayList<>(n);

        for (int i = 0; i < n; i++) {
            Vec3d prev = pts.get(Math.max(0, i - 1));
            Vec3d next = pts.get(Math.min(n - 1, i + 1));
            double tx = next.x - prev.x;
            double tz = next.z - prev.z;
            double tLen = Math.hypot(tx, tz);
            double nx = tLen > 1e-6 ? -tz / tLen : 1.0;
            double nz = tLen > 1e-6 ? tx / tLen : 0.0;

            Vec3d p = pts.get(i);
            leftRail.add(new Vec3d(p.x + nx * railHalf, p.y, p.z + nz * railHalf));
            rightRail.add(new Vec3d(p.x - nx * railHalf, p.y, p.z - nz * railHalf));
            leftBed.add(new Vec3d(p.x + nx * tieHalf, p.y, p.z + nz * tieHalf));
            rightBed.add(new Vec3d(p.x - nx * tieHalf, p.y, p.z - nz * tieHalf));
        }

        // 1. Clearance corridor edges
        int bedCol = ghost ? 0x55FFE066 : 0x7714181E;
        drawPoly(gg, leftBed, bedCol, 1);
        drawPoly(gg, rightBed, bedCol, 1);

        // 2. Crossties (sleepers) spaced by gauge scale
        if (!ghost && pixelsPerBlock >= 5.5) {
            drawSleepers(gg, pts, tieHalf, gaugeScale, mapTop, mapBottom);
        }

        // 3. Dual rails with dark outline
        int railThick = Math.max(1, (int) Math.round(pixelsPerBlock * 0.11));
        int outlineCol = ghost ? 0x88000000 : 0xCC000000;
        drawPoly(gg, leftRail, outlineCol, railThick + 2);
        drawPoly(gg, rightRail, outlineCol, railThick + 2);
        drawPoly(gg, leftRail, railColor, railThick);
        drawPoly(gg, rightRail, railColor, railThick);

        // 4. Faint centerline
        drawPoly(gg, pts, ghost ? 0x44FFE066 : 0x44FFFFFF, 1);
    }

    private void drawSleepers(GuiGraphics gg, List<Vec3d> pts, double tieHalf, double gaugeScale, int mapTop, int mapBottom) {
        int n = pts.size();
        double tieStep = Math.max(0.65, 0.55 * gaugeScale);
        double nextTieDist = tieStep * 0.5;
        double walked = 0.0;
        int tieThick = Math.max(1, (int) Math.round(pixelsPerBlock * 0.16));
        int tieColor = 0xFF5A3E28;

        for (int i = 0; i < n - 1; i++) {
            Vec3d a = pts.get(i);
            Vec3d b = pts.get(i + 1);
            double segDx = b.x - a.x;
            double segDz = b.z - a.z;
            double segLen = Math.hypot(segDx, segDz);
            if (segLen < 1e-5) {
                continue;
            }
            double nx = -segDz / segLen;
            double nz = segDx / segLen;

            while (nextTieDist <= walked + segLen) {
                double frac = (nextTieDist - walked) / segLen;
                double cx = a.x + segDx * frac;
                double cz = a.z + segDz * frac;
                double scx = worldToScreenX(cx, cz);
                double scy = worldToScreenY(cx, cz);
                if (scx >= -40 && scx <= this.width + 40 && scy >= mapTop - 40 && scy <= mapBottom + 40) {
                    double lx = worldToScreenX(cx + nx * tieHalf, cz + nz * tieHalf);
                    double ly = worldToScreenY(cx + nx * tieHalf, cz + nz * tieHalf);
                    double rx = worldToScreenX(cx - nx * tieHalf, cz - nz * tieHalf);
                    double ry = worldToScreenY(cx - nx * tieHalf, cz - nz * tieHalf);
                    drawLine(gg, lx, ly, rx, ry, tieColor, tieThick);
                }
                nextTieDist += tieStep;
            }
            walked += segLen;
        }
    }

    private CurveMetrics computeMetrics(List<Vec3d> pts) {
        int n = pts.size();
        if (n < 2) {
            return new CurveMetrics(0.0, Double.POSITIVE_INFINITY, pts.isEmpty() ? Vec3d.ZERO : pts.get(0));
        }
        double total = 0.0;
        double[] segLen = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            Vec3d a = pts.get(i);
            Vec3d b = pts.get(i + 1);
            double l = Math.hypot(b.x - a.x, b.z - a.z);
            segLen[i] = l;
            total += l;
        }
        double half = total * 0.5;
        double walked = 0.0;
        Vec3d mid = pts.get(n / 2);
        for (int i = 0; i < n - 1; i++) {
            if (walked + segLen[i] >= half && segLen[i] > 1e-6) {
                double t = (half - walked) / segLen[i];
                Vec3d a = pts.get(i);
                Vec3d b = pts.get(i + 1);
                mid = new Vec3d(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
                break;
            }
            walked += segLen[i];
        }
        double minR = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n - 2; i++) {
            Vec3d a = pts.get(i);
            Vec3d b = pts.get(i + 1);
            Vec3d c = pts.get(i + 2);
            double d1x = b.x - a.x;
            double d1z = b.z - a.z;
            double d2x = c.x - b.x;
            double d2z = c.z - b.z;
            double l1 = segLen[i];
            double l2 = segLen[i + 1];
            if (l1 < 1e-4 || l2 < 1e-4) {
                continue;
            }
            double dot = (d1x * d2x + d1z * d2z) / (l1 * l2);
            dot = Math.max(-1.0, Math.min(1.0, dot));
            double dTheta = Math.acos(dot);
            if (dTheta > 0.002) {
                double ds = (l1 + l2) * 0.5;
                minR = Math.min(minR, ds / dTheta);
            }
        }
        return new CurveMetrics(total, minR, mid);
    }

    private void drawDimensionPill(GuiGraphics gg, Vec3d worldPos, String text, int textColor) {
        int sx = (int) Math.round(worldToScreenX(worldPos.x, worldPos.z));
        int sy = (int) Math.round(worldToScreenY(worldPos.x, worldPos.z));
        int tw = this.font.width(text);
        int pad = 2;
        int x0 = sx - tw / 2 - pad;
        int y0 = sy - 5 - pad;
        gg.fill(x0, y0, x0 + tw + pad * 2, y0 + 10 + pad, 0xCC10141A);
        gg.drawString(this.font, text, sx - tw / 2, sy - 4, textColor, false);
    }

    private void drawTrackSpacingGuide(GuiGraphics gg, TrackGraphSession session, Vec3d activePos, int excludeNodeId, double gauge) {
        Vec3d bestProj = null;
        double bestDist = 20.0;
        for (TrackEdge edge : session.getEdges()) {
            if (edge.kind != TrackEdge.EdgeKind.STRAIGHT) {
                continue;
            }
            if (edge.nodeAId == excludeNodeId || edge.nodeBId == excludeNodeId) {
                continue;
            }
            TrackNode a = session.getNode(edge.nodeAId);
            TrackNode b = session.getNode(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double abx = b.pos.x - a.pos.x;
            double abz = b.pos.z - a.pos.z;
            double lenSq = abx * abx + abz * abz;
            if (lenSq < 1e-4) {
                continue;
            }
            double t = ((activePos.x - a.pos.x) * abx + (activePos.z - a.pos.z) * abz) / lenSq;
            if (t < 0.0 || t > 1.0) {
                continue;
            }
            double px = a.pos.x + abx * t;
            double pz = a.pos.z + abz * t;
            double d = Math.hypot(activePos.x - px, activePos.z - pz);
            if (d > 0.25 && d < bestDist) {
                bestDist = d;
                bestProj = new Vec3d(px, a.pos.y, pz);
            }
        }
        if (bestProj == null) {
            return;
        }
        int col = bestDist < gauge * 1.9 ? 0xFFFF6666 : 0xFF66FF99;
        drawLine(gg,
                worldToScreenX(activePos.x, activePos.z), worldToScreenY(activePos.x, activePos.z),
                worldToScreenX(bestProj.x, bestProj.z), worldToScreenY(bestProj.x, bestProj.z),
                col, 1);
        Vec3d mid = new Vec3d((activePos.x + bestProj.x) * 0.5, activePos.y, (activePos.z + bestProj.z) * 0.5);
        drawDimensionPill(gg, mid, String.format("Δ %.1fm", bestDist), col);
    }

    private void drawCutFillLegend(GuiGraphics gg, int mapBottom, int refY) {
        String txt = "Ref Y:" + (refY - 1) + "  CUT  LVL  FILL";
        int w = this.font.width(txt) + 34;
        int x0 = this.width - w - 8;
        int y0 = isGuideCardVisible(TrackGraphSession.get()) ? (guideCardY0 - 17) : (mapBottom - 20);
        drawMcSlot(gg, x0, y0, w, 13);
        int cx = x0 + 4;
        String p1 = "Ref Y:" + (refY - 1) + " ";
        gg.drawString(this.font, p1, cx, y0 + 3, 0xFFEAF2FA, false);
        cx += this.font.width(p1) + 2;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFFE13237);
        cx += 8;
        gg.drawString(this.font, "CUT", cx, y0 + 3, 0xFFFF9988, false);
        cx += this.font.width("CUT") + 5;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFF38DC6E);
        cx += 8;
        gg.drawString(this.font, "LVL", cx, y0 + 3, 0xFF88FFAA, false);
        cx += this.font.width("LVL") + 5;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFF2D7DF5);
        cx += 8;
        gg.drawString(this.font, "FILL", cx, y0 + 3, 0xFF88CCFF, false);
    }

    private List<Integer> traceProfileChain(TrackGraphSession session, int seedId, Set<Integer> allowed) {
        if (session.getNode(seedId) == null) {
            return Collections.emptyList();
        }
        ArrayDeque<Integer> deque = new ArrayDeque<>();
        Set<Integer> visited = new HashSet<>();
        deque.add(seedId);
        visited.add(seedId);

        // Walk forward from port +1
        int curr = seedId;
        int prev = -1;
        int outPort = 1;
        for (int step = 0; step < 16; step++) {
            TrackEdge nextEdge = nextEdgeFrom(session, curr, prev, outPort, visited, allowed);
            if (nextEdge == null) {
                if (step == 0) {
                    nextEdge = nextEdgeFrom(session, curr, prev, 0, visited, allowed);
                }
                if (nextEdge == null) {
                    break;
                }
            }
            int nextId = (nextEdge.nodeAId == curr) ? nextEdge.nodeBId : nextEdge.nodeAId;
            int arrPort = (nextEdge.nodeAId == nextId) ? nextEdge.portA : nextEdge.portB;
            visited.add(nextId);
            deque.addLast(nextId);
            prev = curr;
            curr = nextId;
            outPort = -arrPort;
        }

        // Walk backward from port -1
        curr = seedId;
        prev = deque.size() > 1 ? new ArrayList<>(deque).get(1) : -1;
        outPort = -1;
        for (int step = 0; step < 16; step++) {
            TrackEdge prevEdge = nextEdgeFrom(session, curr, prev, outPort, visited, allowed);
            if (prevEdge == null) {
                if (step == 0) {
                    prevEdge = nextEdgeFrom(session, curr, prev, 0, visited, allowed);
                }
                if (prevEdge == null) {
                    break;
                }
            }
            int prevId = (prevEdge.nodeAId == curr) ? prevEdge.nodeBId : prevEdge.nodeAId;
            int arrPort = (prevEdge.nodeAId == prevId) ? prevEdge.portA : prevEdge.portB;
            visited.add(prevId);
            deque.addFirst(prevId);
            prev = curr;
            curr = prevId;
            outPort = -arrPort;
        }

        return new ArrayList<>(deque);
    }

    private TrackEdge nextEdgeFrom(
            TrackGraphSession session,
            int currId,
            int prevId,
            int port,
            Set<Integer> visited,
            Set<Integer> allowed
    ) {
        TrackEdge best = null;
        int bestScore = Integer.MAX_VALUE;
        for (TrackEdge edge : session.getEdges()) {
            boolean atA = (edge.nodeAId == currId);
            boolean atB = (edge.nodeBId == currId);
            if (!atA && !atB) {
                continue;
            }
            int otherId = atA ? edge.nodeBId : edge.nodeAId;
            if (otherId == prevId || visited.contains(otherId)) {
                continue;
            }
            if (allowed != null && !allowed.contains(otherId)) {
                continue;
            }
            if (port != 0) {
                int ePort = atA ? edge.portA : edge.portB;
                if (ePort != port) {
                    continue;
                }
            }
            int score = edge.isSwitchMain ? 0 : (edge.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING ? 1 : 2);
            if (best == null || score < bestScore || (score == bestScore && edge.id < best.id)) {
                best = edge;
                bestScore = score;
            }
        }
        return best;
    }

    private List<Vec3d> getCachedEdgePointsOrdered(TrackGraphSession session, int fromId, int toId) {
        for (CachedEdge ce : cachedEdges) {
            if (ce.edge().nodeAId == fromId && ce.edge().nodeBId == toId) {
                return ce.pts();
            }
            if (ce.edge().nodeAId == toId && ce.edge().nodeBId == fromId) {
                List<Vec3d> rev = new ArrayList<>(ce.pts().size());
                for (int i = ce.pts().size() - 1; i >= 0; i--) {
                    rev.add(ce.pts().get(i));
                }
                return rev;
            }
        }
        TrackNode a = session.getNode(fromId);
        TrackNode b = session.getNode(toId);
        if (a != null && b != null) {
            return List.of(a.pos, b.pos);
        }
        return Collections.emptyList();
    }

    private void buildAndDrawElevationProfile(
            GuiGraphics gg,
            int mapTop,
            int mapBottom,
            int mouseX,
            int mouseY,
            TrackGraphSession session,
            List<Vec3d> previewPts,
            MapRegionCache regionCache
    ) {
        List<Integer> chainIds = Collections.emptyList();
        boolean interactive = false;

        if (profDraggingNodeId != null && profActiveNodeIds.size() >= 2) {
            List<Integer> kept = new ArrayList<>(profActiveNodeIds.size());
            for (int id : profActiveNodeIds) {
                if (session.getNode(id) != null) {
                    kept.add(id);
                }
            }
            if (kept.size() >= 2) {
                chainIds = kept;
                interactive = true;
            }
        }

        if (chainIds.isEmpty() && previewPts != null && previewPts.size() >= 2) {
            interactive = false;
        } else if (chainIds.isEmpty() && session.getSelectedCount() > 0) {
            Integer seed = session.getSelectedNodeId();
            if (seed == null || session.getNode(seed) == null) {
                for (int id : session.getSelectedNodeIds()) {
                    if (session.getNode(id) != null) {
                        seed = id;
                        break;
                    }
                }
            }
            if (seed != null) {
                List<Integer> traced = traceProfileChain(
                        session,
                        seed,
                        session.hasMultiSelection() ? session.getSelectedNodeIds() : null
                );
                if (traced.size() < 2 && session.hasMultiSelection()) {
                    traced = traceProfileChain(session, seed, null);
                }
                if (traced.size() >= 2) {
                    // Preserve orientation if editing the exact same node set; otherwise deterministic low->high ID order
                    boolean sameSet = profActiveNodeIds.size() == traced.size()
                            && new HashSet<>(profActiveNodeIds).equals(new HashSet<>(traced));
                    if (sameSet) {
                        chainIds = new ArrayList<>(profActiveNodeIds);
                    } else {
                        if (traced.get(0) > traced.get(traced.size() - 1)) {
                            Collections.reverse(traced);
                        }
                        chainIds = traced;
                    }
                    interactive = true;
                }
            }
        } else if (chainIds.isEmpty() && hoveredEdge != null) {
            int lo = Math.min(hoveredEdge.nodeAId, hoveredEdge.nodeBId);
            int hi = Math.max(hoveredEdge.nodeAId, hoveredEdge.nodeBId);
            if (session.getNode(lo) != null && session.getNode(hi) != null) {
                chainIds = List.of(lo, hi);
                interactive = true;
            }
        }

        List<Vec3d> fullPts;
        double[] nodeCumS = null;
        if (interactive && chainIds.size() >= 2) {
            fullPts = new ArrayList<>();
            nodeCumS = new double[chainIds.size()];
            double runningS = 0.0;
            for (int i = 0; i < chainIds.size() - 1; i++) {
                List<Vec3d> segPts = getCachedEdgePointsOrdered(session, chainIds.get(i), chainIds.get(i + 1));
                if (segPts.size() < 2) {
                    nodeCumS[i + 1] = runningS;
                    continue;
                }
                int startIdx = fullPts.isEmpty() ? 0 : 1;
                if (fullPts.isEmpty()) {
                    nodeCumS[i] = 0.0;
                }
                for (int j = startIdx; j < segPts.size(); j++) {
                    Vec3d p = segPts.get(j);
                    if (!fullPts.isEmpty()) {
                        Vec3d last = fullPts.get(fullPts.size() - 1);
                        runningS += Math.hypot(p.x - last.x, p.z - last.z);
                    }
                    fullPts.add(p);
                }
                nodeCumS[i + 1] = runningS;
            }
            profActiveNodeIds = chainIds;
        } else if (previewPts != null && previewPts.size() >= 2) {
            fullPts = previewPts;
            profActiveNodeIds = Collections.emptyList();
        } else {
            profileVisible = false;
            profInteractive = false;
            profNodes = Collections.emptyList();
            profActiveNodeIds = Collections.emptyList();
            profSamplesWorld = Collections.emptyList();
            profButtons = Collections.emptyList();
            profHoveredNodeId = null;
            profHoverWorldPos = null;
            return;
        }

        int n = fullPts.size();
        if (n < 2) {
            profileVisible = false;
            return;
        }
        double[] cumLen = new double[n];
        double totalLen = 0.0;
        for (int i = 1; i < n; i++) {
            Vec3d a = fullPts.get(i - 1);
            Vec3d b = fullPts.get(i);
            totalLen += Math.hypot(b.x - a.x, b.z - a.z);
            cumLen[i] = totalLen;
        }
        if (totalLen < 1.0) {
            profileVisible = false;
            return;
        }

        int leftMargin = showDimensions ? RULER_SIZE + 6 : 8;
        int w = Math.min(340, Math.max(248, (this.width - leftMargin - 20) / 3));
        int h = 94;
        int maxAllowedH = Math.max(64, mapBottom - mapTop - 14);
        h = Math.min(h, maxAllowedH);
        int x0 = leftMargin;
        int y0 = mapBottom - h - 6;

        profX0 = x0;
        profY0 = y0;
        profW = w;
        profH = h;
        profPlotX0 = x0 + 32;
        profPlotY0 = y0 + 21;
        profPlotW = Math.max(40, w - 38);
        profPlotH = Math.max(28, h - 27);
        profTotalLen = totalLen;
        profInteractive = interactive;
        profileVisible = true;

        int samples = 64;
        double[] trackYs = new double[samples];
        double[] groundYs = new double[samples];
        List<Vec3d> sampleWorlds = new ArrayList<>(samples);
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxCut = 0.0;
        double maxFill = 0.0;

        int seg = 0;
        for (int i = 0; i < samples; i++) {
            double targetS = (totalLen * i) / (samples - 1);
            while (seg < n - 2 && cumLen[seg + 1] < targetS) {
                seg++;
            }
            double s0 = cumLen[seg];
            double s1 = cumLen[seg + 1];
            double f = (s1 - s0 > 1e-6) ? Math.max(0.0, Math.min(1.0, (targetS - s0) / (s1 - s0))) : 0.0;
            Vec3d a = fullPts.get(seg);
            Vec3d b = fullPts.get(seg + 1);
            double px = a.x + (b.x - a.x) * f;
            double py = a.y + (b.y - a.y) * f;
            double pz = a.z + (b.z - a.z) * f;

            double gy = regionCache.getTrackY((int) Math.floor(px), (int) Math.floor(pz), py);
            trackYs[i] = py;
            groundYs[i] = gy;
            sampleWorlds.add(new Vec3d(px, py, pz));

            minY = Math.min(minY, Math.min(py, gy));
            maxY = Math.max(maxY, Math.max(py, gy));
            double diff = gy - py;
            if (diff > maxCut) maxCut = diff;
            if (-diff > maxFill) maxFill = -diff;
        }
        profSamplesWorld = sampleWorlds;

        double maxGradePct = 0.0;
        if (interactive && nodeCumS != null) {
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                if (tn != null) {
                    double gy = regionCache.getTrackY((int) Math.floor(tn.pos.x), (int) Math.floor(tn.pos.z), tn.pos.y);
                    minY = Math.min(minY, Math.min(tn.pos.y, gy));
                    maxY = Math.max(maxY, Math.max(tn.pos.y, gy));
                }
                if (i < chainIds.size() - 1) {
                    TrackNode na = session.getNode(chainIds.get(i));
                    TrackNode nb = session.getNode(chainIds.get(i + 1));
                    double segLen = nodeCumS[i + 1] - nodeCumS[i];
                    if (na != null && nb != null && segLen >= 0.5) {
                        double g = Math.abs(((nb.pos.y - na.pos.y) / segLen) * 100.0);
                        if (g > maxGradePct) {
                            maxGradePct = g;
                        }
                    }
                }
            }
        } else {
            maxGradePct = Math.abs(((fullPts.get(n - 1).y - fullPts.get(0).y) / totalLen) * 100.0);
        }

        if (profDraggingNodeId != null) {
            profMinY = profDragMinY;
            profMaxY = profDragMaxY;
        } else {
            double lo = Math.floor(minY - 2.0);
            double hi = Math.ceil(maxY + 3.0);
            if (hi - lo < 8.0) {
                double mid = (lo + hi) * 0.5;
                lo = Math.floor(mid - 4.0);
                hi = Math.ceil(mid + 4.0);
            }
            profMinY = lo;
            profMaxY = hi;
        }
        double spanY = Math.max(1.0, profMaxY - profMinY);

        // Compute interactive node handle screen positions
        List<ProfileNodeMarker> markers = new ArrayList<>();
        if (interactive && nodeCumS != null) {
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                if (tn == null) {
                    continue;
                }
                double gy = regionCache.getTrackY((int) Math.floor(tn.pos.x), (int) Math.floor(tn.pos.z), tn.pos.y);
                int sx = profPlotX0 + (int) Math.round((nodeCumS[i] / totalLen) * profPlotW);
                int sy = profPlotY0 + profPlotH - (int) Math.round(((tn.pos.y - profMinY) / spanY) * profPlotH);
                sx = Math.max(profPlotX0, Math.min(profPlotX0 + profPlotW, sx));
                sy = Math.max(profPlotY0, Math.min(profPlotY0 + profPlotH, sy));
                markers.add(new ProfileNodeMarker(
                        tn.id,
                        nodeCumS[i],
                        tn.pos.y,
                        gy,
                        tn.pos.x,
                        tn.pos.z,
                        tn.kind,
                        session.isNodeSelected(tn.id),
                        sx,
                        sy
                ));
            }
        }
        profNodes = markers;

        // Update hover cross-highlight state BEFORE drawing the profile panel
        profHoveredNodeId = null;
        profHoverWorldPos = null;
        if (profDraggingNodeId != null) {
            profHoveredNodeId = profDraggingNodeId;
        } else if (isInsideRect(mouseX, mouseY, profX0, profY0, profW, profH)) {
            ProfileNodeMarker bestHover = null;
            double bestD = 10.0;
            for (ProfileNodeMarker m : markers) {
                double d = Math.hypot(mouseX - m.screenX(), mouseY - m.screenY());
                if (d <= bestD) {
                    bestD = d;
                    bestHover = m;
                }
            }
            if (bestHover != null) {
                profHoveredNodeId = bestHover.nodeId();
            } else if (mouseX >= profPlotX0 && mouseX <= profPlotX0 + profPlotW
                    && mouseY >= profPlotY0 && mouseY <= profPlotY0 + profPlotH
                    && !sampleWorlds.isEmpty()) {
                double frac = Math.max(0.0, Math.min(1.0, (mouseX - profPlotX0) / (double) Math.max(1, profPlotW)));
                int idx = Math.max(0, Math.min(sampleWorlds.size() - 1, (int) Math.round(frac * (sampleWorlds.size() - 1))));
                profHoverWorldPos = sampleWorlds.get(idx);
            }
        }

        // Cross-highlight hovered/dragged profile node or terrain station on the 2D map
        if (profHoveredNodeId != null) {
            TrackNode hn = session.getNode(profHoveredNodeId);
            if (hn != null) {
                int mxMap = (int) Math.round(worldToScreenX(hn.pos.x, hn.pos.z));
                int myMap = (int) Math.round(worldToScreenY(hn.pos.x, hn.pos.z));
                int r = 9;
                int ringCol = profDraggingNodeId != null ? 0xFFFFEE55 : 0xFF55FFFF;
                gg.fill(mxMap - r, myMap - r, mxMap + r + 1, myMap - r + 1, ringCol);
                gg.fill(mxMap - r, myMap + r, mxMap + r + 1, myMap + r + 1, ringCol);
                gg.fill(mxMap - r, myMap - r, mxMap - r + 1, myMap + r + 1, ringCol);
                gg.fill(mxMap + r, myMap - r, mxMap + r + 1, myMap + r + 1, ringCol);
                String lbl = String.format("#%d Y:%.1f", hn.id, hn.pos.y);
                int tw = this.font.width(lbl);
                int lx = mxMap + r + 4;
                int ly = myMap - 5;
                gg.fill(lx - 2, ly - 1, lx + tw + 2, ly + 9, 0xCC10141A);
                gg.drawString(this.font, lbl, lx, ly, ringCol, false);
            }
        } else if (profHoverWorldPos != null) {
            int mxMap = (int) Math.round(worldToScreenX(profHoverWorldPos.x, profHoverWorldPos.z));
            int myMap = (int) Math.round(worldToScreenY(profHoverWorldPos.x, profHoverWorldPos.z));
            gg.fill(mxMap - 4, myMap, mxMap + 5, myMap + 1, 0xFFFFEE55);
            gg.fill(mxMap, myMap - 4, mxMap + 1, myMap + 5, 0xFFFFEE55);
            gg.fill(mxMap - 1, myMap - 1, mxMap + 2, myMap + 2, 0xFF000000);
            gg.fill(mxMap, myMap, mxMap + 1, myMap + 1, 0xFFFFFFFF);
        }

        // Draw Minecraft-styled Elevation Profile Panel
        drawMcPanel(gg, x0, y0, w, h);
        drawMcSlot(gg, profPlotX0 - 1, profPlotY0 - 1, profPlotW + 2, profPlotH + 2);

        // Right-aligned header micro-buttons
        List<ProfileBtn> buttons = new ArrayList<>();
        int bx = x0 + w - 5;
        int by = y0 + 4;
        int bh = 13;

        if (interactive) {
            if (markers.size() >= 3) {
                int bw = this.font.width("Smooth") + 6;
                bx -= bw;
                buttons.add(new ProfileBtn(bx, by, bw, bh, "smooth", "Smooth"));
                bx -= 2;
            }
            int surfW = this.font.width("Surf") + 6;
            bx -= surfW;
            buttons.add(new ProfileBtn(bx, by, surfW, bh, "surf", "Surf"));
            int flatW = this.font.width("Flat") + 6;
            bx -= flatW + 2;
            buttons.add(new ProfileBtn(bx, by, flatW, bh, "flat", "Flat"));
        }
        profButtons = buttons;

        for (ProfileBtn btn : buttons) {
            boolean hovered = isInsideRect(mouseX, mouseY, btn.x0(), btn.y0(), btn.w(), btn.h());
            int bg = hovered ? 0xFF5A6578 : 0xFF3E3E3E;
            int hi = hovered ? 0xFF9FB2CC : 0xFF757575;
            int lo = hovered ? 0xFF283040 : 0xFF1E1E1E;
            gg.fill(btn.x0(), btn.y0(), btn.x0() + btn.w(), btn.y0() + btn.h(), bg);
            gg.fill(btn.x0(), btn.y0(), btn.x0() + btn.w(), btn.y0() + 1, hi);
            gg.fill(btn.x0(), btn.y0(), btn.x0() + 1, btn.y0() + btn.h(), hi);
            gg.fill(btn.x0(), btn.y0() + btn.h() - 1, btn.x0() + btn.w(), btn.y0() + btn.h(), lo);
            gg.fill(btn.x0() + btn.w() - 1, btn.y0(), btn.x0() + btn.w(), btn.y0() + btn.h(), lo);
            int tw = this.font.width(btn.label());
            gg.drawString(this.font, btn.label(), btn.x0() + (btn.w() - tw) / 2, btn.y0() + 3, 0xFFEFEFEF, false);
        }

        // Left-aligned header title (never overlaps buttons)
        int maxTitleW = Math.max(40, bx - (x0 + 6) - 4);
        String title = interactive
                ? String.format("HEIGHT · %dn · %.0fm · MAX %.1f%%", markers.size(), totalLen, maxGradePct)
                : String.format("PREVIEW · CUT:+%.0f FILL:-%.0f %.1f%%", maxCut, maxFill, maxGradePct);
        if (this.font.width(title) > maxTitleW) {
            title = interactive
                    ? String.format("Y · %dn · %.0fm · %.1f%%", markers.size(), totalLen, maxGradePct)
                    : String.format("CUT:+%.0f FILL:-%.0f", maxCut, maxFill);
        }
        if (this.font.width(title) > maxTitleW) {
            title = interactive ? String.format("%dn · %.0fm", markers.size(), totalLen) : "PREVIEW";
        }
        gg.drawString(this.font, title, x0 + 6, y0 + 6, interactive ? 0xFF55FFFF : 0xFFFFEE55, false);

        // Horizontal Y-axis gridlines & labels
        int tickStep = spanY <= 12.0 ? 2 : (spanY <= 30.0 ? 5 : (spanY <= 60.0 ? 10 : 20));
        int firstTick = (int) Math.ceil(profMinY / tickStep) * tickStep;
        int lastTickY = Integer.MIN_VALUE;
        for (int ty = firstTick; ty <= (int) Math.floor(profMaxY); ty += tickStep) {
            int gy = profPlotY0 + profPlotH - (int) Math.round(((ty - profMinY) / spanY) * profPlotH);
            if (gy < profPlotY0 || gy > profPlotY0 + profPlotH) {
                continue;
            }
            gg.fill(profPlotX0, gy, profPlotX0 + profPlotW, gy + 1, 0x26FFFFFF);
            if (Math.abs(gy - lastTickY) >= 10) {
                String lbl = String.valueOf(ty);
                int tw = this.font.width(lbl);
                int labelY = Math.max(profPlotY0 - 1, Math.min(profPlotY0 + profPlotH - 7, gy - 3));
                gg.drawString(this.font, lbl, profPlotX0 - tw - 3, labelY, 0xFFAAAAAA, false);
                lastTickY = gy;
            }
        }

        // Terrain cross-section, CUT (red), FILL (blue), ground line, and track curve
        int baseBottom = profPlotY0 + profPlotH;
        int prevTPix = -1;
        int prevGPix = -1;
        for (int i = 0; i < samples; i++) {
            int sx0 = profPlotX0 + (i * profPlotW) / samples;
            int sx1 = Math.max(sx0 + 1, profPlotX0 + ((i + 1) * profPlotW) / samples);
            int gPix = baseBottom - (int) Math.round(((groundYs[i] - profMinY) / spanY) * profPlotH);
            int tPix = baseBottom - (int) Math.round(((trackYs[i] - profMinY) / spanY) * profPlotH);
            gPix = Math.max(profPlotY0, Math.min(baseBottom, gPix));
            tPix = Math.max(profPlotY0, Math.min(baseBottom, tPix));

            // Natural terrain fill
            gg.fill(sx0, gPix, sx1, baseBottom, 0xFF2E542E);
            if (gPix < tPix) {
                // Ground above track -> CUT (red)
                gg.fill(sx0, gPix, sx1, tPix, 0xAAEE4433);
            } else if (tPix < gPix) {
                // Ground below track -> FILL (blue)
                gg.fill(sx0, tPix, sx1, gPix, 0x993388FF);
            }
            // Ground top line
            gg.fill(sx0, gPix, sx1, Math.min(baseBottom, gPix + 1), 0xFF66BB66);
            if (prevGPix >= 0 && Math.abs(gPix - prevGPix) > 1) {
                int loY = Math.min(prevGPix, gPix);
                int hiY = Math.max(prevGPix, gPix);
                gg.fill(sx0, loY, sx0 + 1, hiY, 0xFF66BB66);
            }
            // Track grade line
            gg.fill(sx0, Math.max(profPlotY0, tPix - 1), sx1, Math.min(baseBottom, tPix + 1), 0xFFFFEE55);
            if (prevTPix >= 0 && Math.abs(tPix - prevTPix) > 1) {
                int loY = Math.min(prevTPix, tPix);
                int hiY = Math.max(prevTPix, tPix);
                gg.fill(sx0, loY, sx0 + 1, hiY, 0xFFFFEE55);
            }
            prevGPix = gPix;
            prevTPix = tPix;
        }

        // Station dashed vertical lines & per-segment grade labels
        for (int i = 0; i < markers.size(); i++) {
            ProfileNodeMarker m = markers.get(i);
            for (int sy = profPlotY0; sy < baseBottom; sy += 4) {
                gg.fill(m.screenX(), sy, m.screenX() + 1, Math.min(baseBottom, sy + 2), 0x44FFFFFF);
            }
            if (i < markers.size() - 1) {
                ProfileNodeMarker next = markers.get(i + 1);
                int gapPx = next.screenX() - m.screenX();
                double segLen = next.s() - m.s();
                if (gapPx >= 30 && segLen >= 0.5) {
                    double gPct = ((next.trackY() - m.trackY()) / segLen) * 100.0;
                    String gStr = String.format("%+.1f%%", gPct);
                    int gCol = Math.abs(gPct) > 4.5 ? 0xFFFF6666 : (Math.abs(gPct) > 2.5 ? 0xFFFFB84D : 0xFF99FF99);
                    int gw = this.font.width(gStr);
                    int gx = (m.screenX() + next.screenX() - gw) / 2;
                    int gy = profPlotY0 + 2;
                    gg.fill(gx - 1, gy - 1, gx + gw + 1, gy + 8, 0xAA10141A);
                    gg.drawString(this.font, gStr, gx, gy, gCol, false);
                }
            }
        }

        // Draggable Node Handles
        ProfileNodeMarker activeReadout = null;
        for (ProfileNodeMarker m : markers) {
            boolean isDrag = (profDraggingNodeId != null && profDraggingNodeId == m.nodeId());
            boolean isHov = (profHoveredNodeId != null && profHoveredNodeId == m.nodeId());
            if (isDrag || isHov) {
                activeReadout = m;
            }
            int half = (isDrag || isHov) ? 5 : 4;
            int col = m.selected() ? 0xFF1AD9FF : (m.kind() == TrackNode.NodeKind.SWITCH_ROOT ? 0xFFFF44CC : 0xFFFFEE55);
            if (isDrag || isHov) {
                gg.fill(m.screenX() - half - 1, m.screenY() - half - 1, m.screenX() + half + 2, m.screenY() + half + 2, 0xFFFFFFFF);
            }
            gg.fill(m.screenX() - half, m.screenY() - half, m.screenX() + half + 1, m.screenY() + half + 1, 0xFF000000);
            gg.fill(m.screenX() - half + 1, m.screenY() - half + 1, m.screenX() + half, m.screenY() + half, col);
            gg.fill(m.screenX(), m.screenY(), m.screenX() + 1, m.screenY() + 1, 0xFFFFFFFF);
        }

        // Live node readout pill & hint
        if (activeReadout != null) {
            double delta = activeReadout.trackY() - activeReadout.groundY();
            String tag;
            if ((profDraggingNodeId != null && profDraggingNodeId == activeReadout.nodeId() && profDragSnappedGround)
                    || Math.abs(delta) < 0.05) {
                tag = "[GROUND]";
            } else if (delta > 0.0) {
                tag = String.format("(+%.1fm FILL)", delta);
            } else {
                tag = String.format("(%.1fm CUT)", delta);
            }
            String pill = String.format("#%d Y:%.1f %s", activeReadout.nodeId(), activeReadout.trackY(), tag);
            int pw = this.font.width(pill);
            int px = Math.max(profPlotX0 + 2, Math.min(profPlotX0 + profPlotW - pw - 4, activeReadout.screenX() - pw / 2));
            int py = activeReadout.screenY() - 16;
            if (py < profPlotY0 + 2) {
                py = Math.min(baseBottom - 10, activeReadout.screenY() + 8);
            }
            gg.fill(px - 2, py - 1, px + pw + 2, py + 9, 0xDD10141A);
            gg.drawString(this.font, pill, px, py, 0xFFFFEE55, false);
        }
    }

    private boolean handleProfileClick(double mx, double my, int button) {
        TrackGraphSession session = TrackGraphSession.get();
        if (button == 0) {
            for (ProfileBtn btn : profButtons) {
                if (isInsideRect(mx, my, btn.x0(), btn.y0(), btn.w(), btn.h())) {
                    switch (btn.id()) {
                        case "flat" -> {
                            if (!profNodes.isEmpty()) {
                                double targetY = profNodes.get(0).trackY();
                                for (ProfileNodeMarker m : profNodes) {
                                    if (m.selected()) {
                                        targetY = m.trackY();
                                        break;
                                    }
                                }
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (ProfileNodeMarker m : profNodes) {
                                    updates.put(m.nodeId(), targetY);
                                }
                                if (session.setNodesYMap(updates)) {
                                    showToast(String.format("Flattened %d nodes to Y %.1f", profNodes.size(), targetY));
                                } else {
                                    showToast(String.format("Chain already flat at Y %.1f", targetY));
                                }
                            }
                        }
                        case "surf" -> {
                            if (!profNodes.isEmpty()) {
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (ProfileNodeMarker m : profNodes) {
                                    updates.put(m.nodeId(), sampleSurfaceTrackY(m.worldX(), m.worldZ()));
                                }
                                if (session.setNodesYMap(updates)) {
                                    showToast(String.format("Matched %d nodes to surface", profNodes.size()));
                                } else {
                                    showToast("Nodes already at surface");
                                }
                            }
                        }
                        case "smooth" -> {
                            if (profNodes.size() >= 3 && profTotalLen > 1e-4) {
                                double y0 = profNodes.get(0).trackY();
                                double y1 = profNodes.get(profNodes.size() - 1).trackY();
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (int i = 1; i < profNodes.size() - 1; i++) {
                                    ProfileNodeMarker m = profNodes.get(i);
                                    double interp = y0 + (y1 - y0) * (m.s() / profTotalLen);
                                    double rounded = Math.round(interp * 10.0) / 10.0;
                                    updates.put(m.nodeId(), rounded);
                                }
                                double gradePct = ((y1 - y0) / profTotalLen) * 100.0;
                                if (session.setNodesYMap(updates)) {
                                    showToast(String.format("Smoothed grade to %+.1f%%", gradePct));
                                } else {
                                    showToast(String.format("Grade already smooth (%+.1f%%)", gradePct));
                                }
                            }
                        }
                    }
                    return true;
                }
            }
        }

        if (profInteractive) {
            ProfileNodeMarker hit = null;
            double bestD = 10.0;
            for (ProfileNodeMarker m : profNodes) {
                double d = Math.hypot(mx - m.screenX(), my - m.screenY());
                if (d <= bestD) {
                    bestD = d;
                    hit = m;
                }
            }
            if (hit != null) {
                if (button == 1) {
                    double gy = sampleSurfaceTrackY(hit.worldX(), hit.worldZ());
                    if (session.setNodeY(hit.nodeId(), gy)) {
                        showToast(String.format("Node #%d → surface Y %.1f", hit.nodeId(), gy));
                    } else {
                        showToast(String.format("Node #%d already at surface", hit.nodeId()));
                    }
                    return true;
                }
                if (button == 0) {
                    long now = System.currentTimeMillis();
                    if (hit.nodeId() == profLastClickedNodeId && now - profLastClickMs < 350L) {
                        double gy = sampleSurfaceTrackY(hit.worldX(), hit.worldZ());
                        if (session.setNodeY(hit.nodeId(), gy)) {
                            showToast(String.format("Node #%d → surface Y %.1f", hit.nodeId(), gy));
                        }
                        profLastClickedNodeId = -1;
                        return true;
                    }
                    profLastClickedNodeId = hit.nodeId();
                    profLastClickMs = now;
                    session.setSelectedNodeId(hit.nodeId());
                    profDraggingNodeId = hit.nodeId();
                    profDragUndoPushed = false;
                    profDragMinY = profMinY;
                    profDragMaxY = profMaxY;
                    profDragSnappedGround = false;
                    return true;
                }
            }
        }
        return true;
    }

    private void updateProfileNodeDrag(double my) {
        if (profDraggingNodeId == null) {
            return;
        }
        TrackGraphSession session = TrackGraphSession.get();
        TrackNode node = session.getNode(profDraggingNodeId);
        if (node == null) {
            profDraggingNodeId = null;
            profDragUndoPushed = false;
            return;
        }
        double frac = 1.0 - ((my - profPlotY0) / (double) Math.max(1, profPlotH));
        double rawY = profDragMinY + frac * (profDragMaxY - profDragMinY);
        if (rawY > profDragMaxY - 1.0) {
            profDragMaxY = Math.min(324.0, Math.ceil(rawY + 2.0));
        } else if (rawY < profDragMinY + 1.0) {
            profDragMinY = Math.max(-68.0, Math.floor(rawY - 2.0));
        }
        double gy = sampleSurfaceTrackY(node.pos.x, node.pos.z);
        double targetY;
        if (!Screen.hasAltDown() && Math.abs(rawY - gy) <= 0.6) {
            targetY = gy;
            profDragSnappedGround = true;
        } else {
            double step = Screen.hasShiftDown() ? 0.5 : 1.0;
            targetY = Math.round(rawY / step) * step;
            profDragSnappedGround = false;
        }
        targetY = Math.max(-64.0, Math.min(320.0, targetY));
        if (Math.abs(targetY - node.pos.y) >= 1e-4) {
            if (!profDragUndoPushed) {
                session.pushUndoSnapshot();
                profDragUndoPushed = true;
            }
            session.setNodeYRaw(profDraggingNodeId, targetY);
        }
    }

    private void drawScaleBar(GuiGraphics gg, int botTop, double gauge) {
        int maxW = bottomToolsX0 - 14;
        if (maxW < 60) {
            return;
        }
        int[] candidates = {2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000};
        int chosen = 10;
        double bestDiff = Double.MAX_VALUE;
        for (int c : candidates) {
            double diff = Math.abs(c * pixelsPerBlock - 68.0);
            if (diff < bestDiff) {
                bestDiff = diff;
                chosen = c;
            }
        }
        int barPx = Math.max(16, Math.min(Math.max(16, maxW - 12), (int) Math.round(chosen * pixelsPerBlock)));
        String distStr = chosen >= 1000 ? (chosen / 1000) + "km" : chosen + "m";
        String zoomStr = pixelsPerBlock >= 1.0
                ? String.format("%.1f px/m", pixelsPerBlock)
                : String.format("%.2f px/m", pixelsPerBlock);
        String label = String.format("%s · %s · %.2fm", distStr, zoomStr, gauge);
        if (this.font.width(label) + 12 > maxW) {
            label = String.format("%s · %s", distStr, zoomStr);
        }
        if (this.font.width(label) + 12 > maxW) {
            label = distStr;
        }
        int tw = this.font.width(label);
        int boxW = Math.min(maxW, Math.max(barPx, tw) + 12);
        int x0 = 6;
        int y0 = botTop + 3;

        drawMcSlot(gg, x0, y0, boxW, 20);
        int bx = x0 + 6;
        int by = y0 + 3;
        gg.fill(bx, by + 2, bx + barPx, by + 3, 0xFFEAF2FA);
        gg.fill(bx, by, bx + 1, by + 5, 0xFFEAF2FA);
        gg.fill(bx + barPx - 1, by, bx + barPx, by + 5, 0xFFEAF2FA);
        gg.drawString(this.font, label, bx, by + 6, 0xFFD8D8D8, false);
    }

    private void drawPoly(GuiGraphics gg, List<Vec3d> pts, int color, int thickness) {
        for (int i = 0; i < pts.size() - 1; i++) {
            Vec3d a = pts.get(i);
            Vec3d b = pts.get(i + 1);
            drawLine(gg, worldToScreenX(a.x, a.z), worldToScreenY(a.x, a.z),
                    worldToScreenX(b.x, b.z), worldToScreenY(b.x, b.z), color, thickness);
        }
    }

    private void drawPlayerMarker(GuiGraphics gg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double px = worldToScreenX(mc.player.getX(), mc.player.getZ());
        double pz = worldToScreenY(mc.player.getX(), mc.player.getZ());
        float pYaw = TrackNode.normalizeYaw(-mc.player.getYRot());

        Vec3d fwd = VecUtil.fromYaw(1.0, pYaw);
        Vec3d right = VecUtil.fromYaw(1.0, TrackNode.normalizeYaw(pYaw + 90f));
        double fwdSX = dirToScreenX(fwd.x, fwd.z);
        double fwdSY = dirToScreenY(fwd.x, fwd.z);
        double rightSX = dirToScreenX(right.x, right.z);
        double rightSY = dirToScreenY(right.x, right.z);

        double tipX = px + fwdSX * 11.0;
        double tipZ = pz + fwdSY * 11.0;
        double leftX = px - fwdSX * 6.0 - rightSX * 6.0;
        double leftZ = pz - fwdSY * 6.0 - rightSY * 6.0;
        double rightX = px - fwdSX * 6.0 + rightSX * 6.0;
        double rightZ = pz - fwdSY * 6.0 + rightSY * 6.0;

        drawLine(gg, leftX, leftZ, tipX, tipZ, 0xFF000000, 4);
        drawLine(gg, rightX, rightZ, tipX, tipZ, 0xFF000000, 4);
        drawLine(gg, leftX, leftZ, rightX, rightZ, 0xFF000000, 4);
        drawLine(gg, leftX, leftZ, tipX, tipZ, 0xFFFFFFFF, 2);
        drawLine(gg, rightX, rightZ, tipX, tipZ, 0xFFFFFFFF, 2);
        drawLine(gg, leftX, leftZ, rightX, rightZ, 0xFFFFFFFF, 2);

        int ix = (int) Math.round(px);
        int iz = (int) Math.round(pz);
        gg.fill(ix - 4, iz - 4, ix + 5, iz + 5, 0xFF000000);
        gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, 0xFFFF4433);
        gg.fill(ix - 1, iz - 1, ix + 2, iz + 2, 0xFFFFFFFF);
        gg.drawString(this.font, "YOU", ix + 8, iz - 4, 0xFFFFEEAA, true);
    }

    private int hitTestScaleCorner(double mx, double my) {
        if (!hasSelBoxBounds || toolMode != ToolMode.SELECT) {
            return -1;
        }
        int[][] corners = {{selBoxX0, selBoxY0}, {selBoxX1, selBoxY0}, {selBoxX0, selBoxY1}, {selBoxX1, selBoxY1}};
        for (int i = 0; i < 4; i++) {
            if (Math.abs(mx - corners[i][0]) <= 8.0 && Math.abs(my - corners[i][1]) <= 8.0) {
                return i;
            }
        }
        return -1;
    }

    private record ProtractorArmSnap(double radius, float yaw) {
    }

    private record EdgeArcCenterPreview(Vec3d center, double radius, float baseYaw, boolean tangentLocked) {
    }

    private EdgeArcCenterPreview computeEdgeArcCenter(TrackGraphSession session, Vec3d edgeStart, Float trackYaw, double rawWX, double rawWZ, boolean preview) {
        if (trackYaw != null && !Screen.hasAltDown()) {
            float normalYaw = TrackNode.normalizeYaw(trackYaw + 90f);
            Vec3d nDir = VecUtil.fromYaw(1.0, normalYaw);
            double proj = (rawWX - edgeStart.x) * nDir.x + (rawWZ - edgeStart.z) * nDir.z;
            double sign = proj >= 0.0 ? 1.0 : -1.0;
            double absR = Math.max(3.0, Math.abs(proj));
            if (gridStep > 0.0) {
                absR = Math.max(3.0, Math.round(absR / gridStep) * gridStep);
            }
            Vec3d c = new Vec3d(edgeStart.x + nDir.x * sign * absR, edgeStart.y, edgeStart.z + nDir.z * sign * absR);
            float baseYaw = TrackNode.normalizeYaw(normalYaw + (sign > 0.0 ? 180f : 0f));
            return new EdgeArcCenterPreview(c, absR, baseYaw, true);
        }
        Vec3d c = snapGuidePoint(session, rawWX, rawWZ, edgeStart.y,
                new TrackNode(-1, edgeStart, 0f, TrackNode.NodeKind.ENDPOINT), null, preview);
        double dist = Math.hypot(edgeStart.x - c.x, edgeStart.z - c.z);
        float baseYaw = dist >= 1e-4 ? TrackNode.normalizeYaw(VecUtil.toYaw(edgeStart.subtract(c))) : 0f;
        double rad = Math.max(3.0, dist);
        if (dist < 3.0) {
            c = edgeStart.subtract(VecUtil.fromYaw(rad, baseYaw));
        }
        return new EdgeArcCenterPreview(c, rad, baseYaw, false);
    }

    private Vec3d snapGuidePoint(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            TrackNode angleAnchor, MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides
    ) {
        double pickR = Math.max(0.8, 9.0 / pixelsPerBlock);
        Vec3d rawWorld = new Vec3d(rawWX, y, rawWZ);
        if (!Screen.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null) {
                if (recordGuides) {
                    guideSnapPoint = nearNode.pos;
                    guideSnapLabel = "[NODE]";
                    if (angleAnchor != null) {
                        if (Math.abs(nearNode.pos.x - angleAnchor.pos.x) < 0.05) {
                            alignGuideX = angleAnchor.pos.x;
                            alignSourceX = angleAnchor.pos;
                        }
                        if (Math.abs(nearNode.pos.z - angleAnchor.pos.z) < 0.05) {
                            alignGuideZ = angleAnchor.pos.z;
                            alignSourceZ = angleAnchor.pos;
                        }
                    }
                }
                return nearNode.pos;
            }
            Vec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null) {
                if (recordGuides) {
                    guideSnapPoint = nearGuide;
                    guideSnapLabel = "[GUIDE]";
                }
                return nearGuide;
            }
            MeasureGuideStore.RimSnap rimSnap = MeasureGuideStore.get().findNearestProtractorRim(rawWorld, pickR * 0.75, excludeGuide);
            if (rimSnap != null) {
                if (recordGuides) {
                    guideSnapPoint = rimSnap.point();
                    guideSnapLabel = "[RIM]";
                }
                return rimSnap.point();
            }
            double trackR = pickR * 0.75;
            TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, trackR);
            if (edgeHit != null) {
                if (recordGuides) {
                    guideSnapPoint = edgeHit.projectedPos();
                    guideSnapLabel = "[TRACK]";
                }
                return edgeHit.projectedPos();
            }
            TrackGraphSession.CurveHit curveHit = session.findNearestCurveEdge(rawWorld, trackR);
            if (curveHit != null) {
                if (recordGuides) {
                    guideSnapPoint = curveHit.projectedPos();
                    guideSnapLabel = "[TRACK]";
                }
                return curveHit.projectedPos();
            }
        }
        return applySnaps(session, rawWX, rawWZ, y, -1, angleAnchor, recordGuides, excludeGuide,
                angleAnchor != null ? angleAnchor.pos : null);
    }

    private Vec3d snapProtractorCenterPoint(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides
    ) {
        double pickR = Math.max(0.8, 9.0 / pixelsPerBlock);
        Vec3d rawWorld = new Vec3d(rawWX, y, rawWZ);
        if (!Screen.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null) {
                if (recordGuides) {
                    guideSnapPoint = nearNode.pos;
                    guideSnapLabel = "[NODE]";
                }
                return nearNode.pos;
            }
            Vec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null) {
                if (recordGuides) {
                    guideSnapPoint = nearGuide;
                    guideSnapLabel = "[GUIDE]";
                }
                return nearGuide;
            }
            double trackR = pickR * 0.75;
            TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, trackR);
            if (edgeHit != null) {
                if (recordGuides) {
                    guideSnapPoint = edgeHit.projectedPos();
                    guideSnapLabel = "[TRACK]";
                }
                return edgeHit.projectedPos();
            }
            TrackGraphSession.CurveHit curveHit = session.findNearestCurveEdge(rawWorld, trackR);
            if (curveHit != null) {
                if (recordGuides) {
                    guideSnapPoint = curveHit.projectedPos();
                    guideSnapLabel = "[TRACK]";
                }
                return curveHit.projectedPos();
            }
            MeasureGuideStore.DiameterLineSnap dSnap = MeasureGuideStore.get().findNearestDiameterLine(rawWorld, pickR * 0.85, excludeGuide);
            if (dSnap != null) {
                Vec3d u = VecUtil.fromYaw(1.0, dSnap.axisYaw());
                double along = (dSnap.point().x - dSnap.refCenter().x) * u.x + (dSnap.point().z - dSnap.refCenter().z) * u.z;
                if (gridStep > 0.0 && !Screen.hasShiftDown()) {
                    double snappedAlong = Math.round(along / gridStep) * gridStep;
                    if (Math.abs(snappedAlong) >= 0.5) {
                        along = snappedAlong;
                    }
                }
                Vec3d pt = new Vec3d(dSnap.refCenter().x + u.x * along, y, dSnap.refCenter().z + u.z * along);
                if (recordGuides) {
                    guideAngleRayOrigin = dSnap.refCenter();
                    guideAngleRayYaw = dSnap.axisYaw();
                    guideSnapPoint = pt;
                    guideSnapLabel = "[DIAMETER]";
                }
                return pt;
            }
        }
        return applySnaps(session, rawWX, rawWZ, y, -1, null, recordGuides, excludeGuide, null);
    }

    private ProtractorArmSnap snapProtractorArm(
            TrackGraphSession session, Vec3d center, double rawWX, double rawWZ,
            Float baseYaw, MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides
    ) {
        double pickR = Math.max(0.8, 9.0 / pixelsPerBlock);
        Vec3d rawWorld = new Vec3d(rawWX, center.y, rawWZ);
        if (!Screen.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null && nearNode.pos.distanceTo(center) > 0.5) {
                Vec3d d = nearNode.pos.subtract(center);
                float yaw = TrackNode.normalizeYaw(VecUtil.toYaw(d));
                if (recordGuides) {
                    guideSnapPoint = nearNode.pos;
                    guideSnapLabel = "[NODE]";
                    guideAngleRayOrigin = center;
                    guideAngleRayYaw = yaw;
                }
                return new ProtractorArmSnap(Math.max(3.0, Math.hypot(d.x, d.z)), yaw);
            }
            Vec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null && nearGuide.distanceTo(center) > 0.5) {
                Vec3d d = nearGuide.subtract(center);
                float yaw = TrackNode.normalizeYaw(VecUtil.toYaw(d));
                if (recordGuides) {
                    guideSnapPoint = nearGuide;
                    guideSnapLabel = "[GUIDE]";
                    guideAngleRayOrigin = center;
                    guideAngleRayYaw = yaw;
                }
                return new ProtractorArmSnap(Math.max(3.0, Math.hypot(d.x, d.z)), yaw);
            }
        }

        double ddx = rawWX - center.x;
        double ddz = rawWZ - center.z;
        double dist = Math.hypot(ddx, ddz);
        double rad = Math.max(4.0, dist);
        float rawYaw = dist > 0.25 ? TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(ddx, 0.0, ddz))) : (baseYaw != null ? baseYaw : 0f);
        float finalYaw = rawYaw;
        String snapLbl = null;

        if (Screen.hasShiftDown()) {
            if (baseYaw != null) {
                double rel = ((rawYaw - baseYaw + 540.0) % 360.0) - 180.0;
                double snappedRel = Math.round(rel / 15.0) * 15.0;
                finalYaw = TrackNode.normalizeYaw((float) (baseYaw + snappedRel));
            } else {
                finalYaw = TrackNode.normalizeYaw((float) (Math.round(rawYaw / 15.0) * 15.0));
            }
            snapLbl = "[15°]";
        } else if (!Screen.hasAltDown() && dist > 0.25) {
            boolean matched = false;
            if (baseYaw != null) {
                double rel = ((rawYaw - baseYaw + 540.0) % 360.0) - 180.0;
                double absRel = Math.abs(rel);
                double[] targets = {0.0, 45.0, 90.0, 135.0, 180.0};
                for (double t : targets) {
                    if (Math.abs(absRel - t) <= 2.5) {
                        double signedT = rel < 0.0 ? -t : t;
                        finalYaw = TrackNode.normalizeYaw((float) (baseYaw + signedT));
                        snapLbl = String.format("[%.0f°]", t);
                        matched = true;
                        break;
                    }
                }
            }
            if (!matched) {
                double[] cardinals = {0.0, 90.0, 180.0, 270.0};
                for (double c : cardinals) {
                    double delta = Math.abs(((rawYaw - c + 540.0) % 360.0) - 180.0);
                    if (delta <= 2.5) {
                        finalYaw = (float) c;
                        snapLbl = "[CARDINAL]";
                        break;
                    }
                }
            }
        }

        if (!Screen.hasAltDown()) {
            MeasureGuideStore.TangentRadiusSnap tan = MeasureGuideStore.get().findNearestTangentRadius(center, rad, pickR * 0.85, excludeGuide);
            if (tan != null) {
                rad = tan.radius();
                if (recordGuides) {
                    guideSnapPoint = tan.touchPoint();
                    guideSnapLabel = String.format("[TANGENT R%.1fm]", tan.radius());
                    if (snapLbl == null) {
                        guideAngleRayOrigin = tan.refCenter();
                        guideAngleRayYaw = TrackNode.normalizeYaw(VecUtil.toYaw(center.subtract(tan.refCenter())));
                    }
                    snapLbl = guideSnapLabel;
                }
            }
        }

        if (recordGuides && snapLbl != null && guideSnapPoint == null) {
            guideAngleRayOrigin = center;
            guideAngleRayYaw = finalYaw;
            guideSnapLabel = snapLbl;
        }
        return new ProtractorArmSnap(rad, finalYaw);
    }

    private void drawPlacedGuides(GuiGraphics gg, Vec3d hoverWorld, ProtractorArmSnap previewArm, EdgeArcCenterPreview edgeCenterPreview, boolean showPreview) {
        MeasureGuideStore store = MeasureGuideStore.get();
        Integer selRulerId = store.getSelectedRulerId();
        Integer selProtId = store.getSelectedProtractorId();

        for (MeasureGuideStore.MeasureRuler r : store.getRulers()) {
            boolean selected = (selRulerId != null && selRulerId == r.id);
            drawMeasureRuler(gg, r.a, r.b, selected, false);
            if (r.lockA) {
                drawGuideLockBadge(gg, r.a);
            }
            if (r.lockB) {
                drawGuideLockBadge(gg, r.b);
            }
        }
        for (MeasureGuideStore.MeasureProtractor p : store.getProtractors()) {
            boolean selected = (selProtId != null && selProtId == p.id);
            drawMeasureProtractor(gg, p.center, p.radius, p.baseYaw, p.rayYaw, selected, false, p.edgeArc);
            if (p.lockBase) {
                drawGuideLockBadge(gg, p.baseTip());
            }
            if (p.lockRay) {
                drawGuideLockBadge(gg, p.rayTip());
            }
        }

        if (!showPreview) {
            return;
        }
        if (toolMode == ToolMode.RULER && pendingRulerStart != null) {
            drawMeasureRuler(gg, pendingRulerStart, hoverWorld, true, true);
        } else if (toolMode == ToolMode.PROTRACTOR) {
            if (angleMode == AngleMode.EDGE_ARC && pendingEdgeArcStart != null && pendingProtCenter == null) {
                if (edgeCenterPreview != null) {
                    drawEdgeArcCenterPreview(gg, pendingEdgeArcStart, pendingEdgeArcTrackYaw, edgeCenterPreview);
                }
            } else if (pendingProtCenter != null) {
                double rad;
                float hYaw;
                if (previewArm != null) {
                    rad = previewArm.radius();
                    hYaw = previewArm.yaw();
                } else {
                    Vec3d d = hoverWorld.subtract(pendingProtCenter);
                    double dist = Math.hypot(d.x, d.z);
                    hYaw = dist > 0.25 ? VecUtil.toYaw(d) : 0f;
                    rad = Math.max(4.0, dist);
                }
                boolean isEdgeArc = (angleMode == AngleMode.EDGE_ARC);
                if (pendingProtRadius == null) {
                    drawMeasureProtractor(gg, pendingProtCenter, rad, hYaw, hYaw, true, true, isEdgeArc);
                } else {
                    drawMeasureProtractor(gg, pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, hYaw, true, true, isEdgeArc);
                }
            }
        }
    }

    private void drawDashedLine(GuiGraphics gg, double x0, double y0, double x1, double y1, int color, int thickness, double dashPx, double gapPx) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1e-3) {
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        double step = dashPx + gapPx;
        for (double d = 0.0; d < len; d += step) {
            double end = Math.min(len, d + dashPx);
            drawLine(gg, x0 + ux * d, y0 + uy * d, x0 + ux * end, y0 + uy * end, color, thickness);
        }
    }

    private void drawTangentArrow(GuiGraphics gg, Vec3d pos, float yaw, int color) {
        Vec3d dir = VecUtil.fromYaw(1.0, yaw);
        double sx = worldToScreenX(pos.x, pos.z);
        double sy = worldToScreenY(pos.x, pos.z);
        double dx = dirToScreenX(dir.x, dir.z);
        double dy = dirToScreenY(dir.x, dir.z);
        double norm = Math.hypot(dx, dy);
        if (norm < 1e-4) {
            return;
        }
        dx /= norm;
        dy /= norm;
        double ex = sx + dx * 16.0;
        double ey = sy + dy * 16.0;
        double px = -dy;
        double py = dx;
        drawLine(gg, sx, sy, ex, ey, 0xCC000000, 3);
        drawLine(gg, sx, sy, ex, ey, color, 1);
        drawLine(gg, ex, ey, ex - dx * 5.0 + px * 3.5, ey - dy * 5.0 + py * 3.5, color, 1);
        drawLine(gg, ex, ey, ex - dx * 5.0 - px * 3.5, ey - dy * 5.0 - py * 3.5, color, 1);
    }

    private void drawEdgeArcCenterPreview(GuiGraphics gg, Vec3d edgeStart, Float trackYaw, EdgeArcCenterPreview cp) {
        Vec3d c = cp.center();
        double rad = cp.radius();
        int col = cp.tangentLocked() ? 0xDD88FFEE : 0xDDFFEE88;
        int dimCol = 0x5588FFEE;

        // Ghosted reference circle centered at C passing through edgeStart
        int segs = 48;
        for (int i = 0; i < segs; i++) {
            float y0 = (i * 360f) / segs;
            float y1 = ((i + 1) * 360f) / segs;
            Vec3d p0 = c.add(VecUtil.fromYaw(rad, y0));
            Vec3d p1 = c.add(VecUtil.fromYaw(rad, y1));
            drawLine(gg, worldToScreenX(p0.x, p0.z), worldToScreenY(p0.x, p0.z),
                    worldToScreenX(p1.x, p1.z), worldToScreenY(p1.x, p1.z), dimCol, 1);
        }
        for (int deg = 0; deg < 360; deg += 15) {
            float y = TrackNode.normalizeYaw(cp.baseYaw() + deg);
            Vec3d d = VecUtil.fromYaw(1.0, y);
            boolean major = (deg % 45 == 0);
            double rIn = Math.max(0.5, rad - (major ? 6.0 : 3.0) / pixelsPerBlock);
            Vec3d pIn = c.add(d.scale(rIn));
            Vec3d pOut = c.add(d.scale(rad));
            drawLine(gg, worldToScreenX(pIn.x, pIn.z), worldToScreenY(pIn.x, pIn.z),
                    worldToScreenX(pOut.x, pOut.z), worldToScreenY(pOut.x, pOut.z), major ? 0x9988FFEE : dimCol, 1);
        }

        double ex = worldToScreenX(edgeStart.x, edgeStart.z);
        double ey = worldToScreenY(edgeStart.x, edgeStart.z);
        double cx = worldToScreenX(c.x, c.z);
        double cy = worldToScreenY(c.x, c.z);

        // Tangent & perpendicular normal guidelines when anchored to a track node
        if (trackYaw != null) {
            Vec3d tDir = VecUtil.fromYaw(12.0, trackYaw);
            Vec3d tA = edgeStart.subtract(tDir);
            Vec3d tB = edgeStart.add(tDir);
            drawDashedLine(gg,
                    worldToScreenX(tA.x, tA.z), worldToScreenY(tA.x, tA.z),
                    worldToScreenX(tB.x, tB.z), worldToScreenY(tB.x, tB.z),
                    0x8888FFEE, 1, 5.0, 4.0);

            double ext = Math.max(rad + 10.0, 24.0);
            Vec3d nDir = VecUtil.fromYaw(ext, TrackNode.normalizeYaw(trackYaw + 90f));
            Vec3d nA = edgeStart.subtract(nDir);
            Vec3d nB = edgeStart.add(nDir);
            drawDashedLine(gg,
                    worldToScreenX(nA.x, nA.z), worldToScreenY(nA.x, nA.z),
                    worldToScreenX(nB.x, nB.z), worldToScreenY(nB.x, nB.z),
                    0x8855FFFF, 1, 4.0, 4.0);

            if (cp.tangentLocked()) {
                double tsx = dirToScreenX(tDir.x, tDir.z);
                double tsy = dirToScreenY(tDir.x, tDir.z);
                double tn = Math.hypot(tsx, tsy);
                double rsx = cx - ex;
                double rsy = cy - ey;
                double rn = Math.hypot(rsx, rsy);
                if (tn > 1e-4 && rn > 1e-4) {
                    double s = 7.0;
                    double tx = (tsx / tn) * s;
                    double ty = (tsy / tn) * s;
                    double rx = (rsx / rn) * s;
                    double ry = (rsy / rn) * s;
                    drawLine(gg, ex + tx, ey + ty, ex + tx + rx, ey + ty + ry, 0xCC55FFFF, 1);
                    drawLine(gg, ex + rx, ey + ry, ex + tx + rx, ey + ty + ry, 0xCC55FFFF, 1);
                }
            }
        }

        // Collinear diameter line when anchored on an existing circle's rim/tip
        if (pendingEdgeArcRefCenter != null && cp.tangentLocked()) {
            double rx = worldToScreenX(pendingEdgeArcRefCenter.x, pendingEdgeArcRefCenter.z);
            double ry = worldToScreenY(pendingEdgeArcRefCenter.x, pendingEdgeArcRefCenter.z);
            drawDashedLine(gg, rx, ry, cx, cy, 0xCC55FFFF, 1, 5.0, 3.0);
            int irx = (int) Math.round(rx), iry = (int) Math.round(ry);
            gg.fill(irx - 3, iry - 3, irx + 4, iry + 4, 0xFF000000);
            gg.fill(irx - 2, iry - 2, irx + 3, iry + 3, 0xFF55FFFF);
        }

        // Dashed radius spoke E <-> C + pill
        drawDashedLine(gg, ex, ey, cx, cy, 0xDDFFEE88, 2, 5.0, 4.0);
        Vec3d mid = new Vec3d((edgeStart.x + c.x) * 0.5, edgeStart.y, (edgeStart.z + c.z) * 0.5);
        String pill = cp.tangentLocked()
                ? String.format(pendingEdgeArcRefCenter != null ? "R%.1fm · Collinear ✓" : "R%.1fm · Tangent ✓", rad)
                : String.format("R%.1fm", rad);
        drawDimensionPill(gg, mid, pill, col);

        // Anchor & center handles
        int iex = (int) Math.round(ex), iey = (int) Math.round(ey);
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        gg.fill(iex - 4, iey - 4, iex + 5, iey + 5, 0xFF000000);
        gg.fill(iex - 3, iey - 3, iex + 4, iey + 4, 0xFFFFEE88);
        gg.fill(icx - 4, icy - 4, icx + 5, icy + 5, 0xFF000000);
        gg.fill(icx - 3, icy - 3, icx + 4, icy + 4, col);
    }

    private void drawGuideLockBadge(GuiGraphics gg, Vec3d pos) {
        int sx = (int) Math.round(worldToScreenX(pos.x, pos.z));
        int sy = (int) Math.round(worldToScreenY(pos.x, pos.z));
        int r = 5;
        gg.fill(sx - r - 1, sy - r - 1, sx + r + 2, sy - r, 0xCC000000);
        gg.fill(sx - r - 1, sy + r + 1, sx + r + 2, sy + r + 2, 0xCC000000);
        gg.fill(sx - r - 1, sy - r, sx - r, sy + r + 1, 0xCC000000);
        gg.fill(sx + r + 1, sy - r, sx + r + 2, sy + r + 1, 0xCC000000);
        gg.fill(sx - r, sy - r, sx + r + 1, sy - r + 1, 0xFFFF5555);
        gg.fill(sx - r, sy + r, sx + r + 1, sy + r + 1, 0xFFFF5555);
        gg.fill(sx - r, sy - r, sx - r + 1, sy + r + 1, 0xFFFF5555);
        gg.fill(sx + r, sy - r, sx + r + 1, sy + r + 1, 0xFFFF5555);
    }

    private void drawMeasureRuler(GuiGraphics gg, Vec3d a, Vec3d b, boolean selected, boolean preview) {
        double ax = worldToScreenX(a.x, a.z);
        double ay = worldToScreenY(a.x, a.z);
        double bx = worldToScreenX(b.x, b.z);
        double by = worldToScreenY(b.x, b.z);
        double len = Math.hypot(b.x - a.x, b.z - a.z);
        int mainCol = preview ? 0xDDFFEE88 : (selected ? 0xFFFFEE88 : 0xFFE6B84C);

        drawLine(gg, ax, ay, bx, by, 0xCC000000, 4);
        drawLine(gg, ax, ay, bx, by, mainCol, 2);

        if (len >= 0.5) {
            double ux = (b.x - a.x) / len;
            double uz = (b.z - a.z) / len;
            double px = -uz;
            double pz = ux;
            double sPerpX = dirToScreenX(px, pz);
            double sPerpY = dirToScreenY(px, pz);

            // End caps
            drawLine(gg, ax - sPerpX * 7, ay - sPerpY * 7, ax + sPerpX * 7, ay + sPerpY * 7, 0xCC000000, 3);
            drawLine(gg, ax - sPerpX * 7, ay - sPerpY * 7, ax + sPerpX * 7, ay + sPerpY * 7, mainCol, 1);
            drawLine(gg, bx - sPerpX * 7, by - sPerpY * 7, bx + sPerpX * 7, by + sPerpY * 7, 0xCC000000, 3);
            drawLine(gg, bx - sPerpX * 7, by - sPerpY * 7, bx + sPerpX * 7, by + sPerpY * 7, mainCol, 1);

            // Zoom-adaptive tick marks
            int tickStep;
            if (pixelsPerBlock >= 10.0) {
                tickStep = 1;
            } else if (pixelsPerBlock >= 4.0) {
                tickStep = 5;
            } else if (pixelsPerBlock >= 2.0) {
                tickStep = 10;
            } else if (pixelsPerBlock >= 0.8) {
                tickStep = 25;
            } else {
                tickStep = 100;
            }
            int labelEvery = (tickStep == 1) ? 5 : tickStep * 2;
            for (int d = tickStep; d < len - 0.1; d += tickStep) {
                double wx = a.x + ux * d;
                double wz = a.z + uz * d;
                double tx = worldToScreenX(wx, wz);
                double ty = worldToScreenY(wx, wz);
                boolean major = (d % labelEvery == 0);
                double tl = major ? 5.5 : 3.0;
                drawLine(gg, tx - sPerpX * tl, ty - sPerpY * tl, tx + sPerpX * tl, ty + sPerpY * tl, mainCol, 1);
                if (major && pixelsPerBlock >= 0.6) {
                    String lbl = d + "m";
                    gg.drawString(this.font, lbl, (int) Math.round(tx + sPerpX * 7) + 1, (int) Math.round(ty + sPerpY * 7) - 3, mainCol, true);
                }
            }

            float yaw = TrackNode.normalizeYaw(VecUtil.toYaw(b.subtract(a)));
            Vec3d mid = new Vec3d((a.x + b.x) * 0.5, a.y, (a.z + b.z) * 0.5);
            drawDimensionPill(gg, mid, String.format("%.1fm ∠%.1f°", len, yaw), mainCol);
        }

        // Draggable endpoint handles
        int iax = (int) Math.round(ax), iay = (int) Math.round(ay);
        int ibx = (int) Math.round(bx), iby = (int) Math.round(by);
        gg.fill(iax - 4, iay - 4, iax + 5, iay + 5, 0xFF000000);
        gg.fill(iax - 3, iay - 3, iax + 4, iay + 4, mainCol);
        gg.fill(ibx - 4, iby - 4, ibx + 5, iby + 5, 0xFF000000);
        gg.fill(ibx - 3, iby - 3, ibx + 4, iby + 4, mainCol);
    }

    private void drawMeasureProtractor(GuiGraphics gg, Vec3d center, double radius, float baseYaw, float rayYaw, boolean selected, boolean preview, boolean edgeArc) {
        double cx = worldToScreenX(center.x, center.z);
        double cy = worldToScreenY(center.x, center.z);
        int col = preview ? 0xDD88FFEE : (selected ? 0xFF88FFEE : 0xFF44E6B8);
        int dimCol = preview ? 0x5588FFEE : (selected ? 0x8888FFEE : 0x5544E6B8);

        // Ring at world radius
        int segs = 48;
        for (int i = 0; i < segs; i++) {
            float y0 = (i * 360f) / segs;
            float y1 = ((i + 1) * 360f) / segs;
            Vec3d p0 = center.add(VecUtil.fromYaw(radius, y0));
            Vec3d p1 = center.add(VecUtil.fromYaw(radius, y1));
            drawLine(gg, worldToScreenX(p0.x, p0.z), worldToScreenY(p0.x, p0.z),
                    worldToScreenX(p1.x, p1.z), worldToScreenY(p1.x, p1.z), dimCol, 1);
        }

        // Degree ticks relative to baseYaw
        for (int deg = 0; deg < 360; deg += 15) {
            float y = TrackNode.normalizeYaw(baseYaw + deg);
            Vec3d d = VecUtil.fromYaw(1.0, y);
            boolean major = (deg % 45 == 0);
            double rIn = Math.max(0.5, radius - (major ? 6.0 : 3.0) / pixelsPerBlock);
            Vec3d pIn = center.add(d.scale(rIn));
            Vec3d pOut = center.add(d.scale(radius));
            drawLine(gg, worldToScreenX(pIn.x, pIn.z), worldToScreenY(pIn.x, pIn.z),
                    worldToScreenX(pOut.x, pOut.z), worldToScreenY(pOut.x, pOut.z), major ? col : dimCol, 1);
        }

        double sweep = ((rayYaw - baseYaw + 540.0) % 360.0) - 180.0;
        double absSweep = Math.abs(sweep);
        Vec3d bTip = center.add(VecUtil.fromYaw(radius, baseYaw));
        Vec3d rTip = center.add(VecUtil.fromYaw(radius, rayYaw));

        if (edgeArc) {
            // Subtle radial spokes so the center stays readable without cluttering the outer curve
            drawLine(gg, cx, cy, worldToScreenX(bTip.x, bTip.z), worldToScreenY(bTip.x, bTip.z), dimCol, 1);
            drawLine(gg, cx, cy, worldToScreenX(rTip.x, rTip.z), worldToScreenY(rTip.x, rTip.z), dimCol, 1);

            if (absSweep > 0.5) {
                int arcSegs = Math.max(10, (int) Math.ceil(absSweep / 4.0));
                for (int i = 0; i < arcSegs; i++) {
                    float y0 = (float) (baseYaw + (sweep * i) / arcSegs);
                    float y1 = (float) (baseYaw + (sweep * (i + 1)) / arcSegs);
                    Vec3d p0 = center.add(VecUtil.fromYaw(radius, y0));
                    Vec3d p1 = center.add(VecUtil.fromYaw(radius, y1));
                    drawLine(gg, worldToScreenX(p0.x, p0.z), worldToScreenY(p0.x, p0.z),
                            worldToScreenX(p1.x, p1.z), worldToScreenY(p1.x, p1.z), 0xCC000000, 4);
                    drawLine(gg, worldToScreenX(p0.x, p0.z), worldToScreenY(p0.x, p0.z),
                            worldToScreenX(p1.x, p1.z), worldToScreenY(p1.x, p1.z), 0xFFFFEE88, 2);
                }
                float midYaw = (float) (baseYaw + sweep * 0.5);
                Vec3d pillPos = center.add(VecUtil.fromYaw(radius + 14.0 / pixelsPerBlock, midYaw));
                double arcLen = radius * Math.toRadians(absSweep);
                drawDimensionPill(gg, pillPos, String.format("R%.1fm · Δ%.1f° · L%.1fm", radius, absSweep, arcLen), 0xFFFFEE88);
            } else {
                Vec3d pillPos = center.add(VecUtil.fromYaw(radius * 0.5, baseYaw));
                drawDimensionPill(gg, pillPos, String.format("R%.1fm · Sweep arc", radius), col);
            }

            float tanOffset = sweep >= 0.0 ? 90f : -90f;
            drawTangentArrow(gg, bTip, TrackNode.normalizeYaw(baseYaw + tanOffset), col);
            drawTangentArrow(gg, rTip, TrackNode.normalizeYaw(rayYaw + tanOffset), 0xFFFFEE88);
        } else {
            // Swept arc between baseYaw and rayYaw (classic inner wedge)
            if (absSweep > 0.5) {
                int arcSegs = Math.max(8, (int) Math.ceil(absSweep / 5.0));
                double arcR = radius * 0.7;
                for (int i = 0; i < arcSegs; i++) {
                    float y0 = (float) (baseYaw + (sweep * i) / arcSegs);
                    float y1 = (float) (baseYaw + (sweep * (i + 1)) / arcSegs);
                    Vec3d p0 = center.add(VecUtil.fromYaw(arcR, y0));
                    Vec3d p1 = center.add(VecUtil.fromYaw(arcR, y1));
                    drawLine(gg, worldToScreenX(p0.x, p0.z), worldToScreenY(p0.x, p0.z),
                            worldToScreenX(p1.x, p1.z), worldToScreenY(p1.x, p1.z), col, 2);
                }
                float midYaw = (float) (baseYaw + sweep * 0.5);
                Vec3d pillPos = center.add(VecUtil.fromYaw(arcR * 1.15, midYaw));
                drawDimensionPill(gg, pillPos, String.format("Δ%.1f°  R%.1fm", absSweep, radius), col);
            } else {
                Vec3d pillPos = center.add(VecUtil.fromYaw(radius * 0.5, baseYaw));
                drawDimensionPill(gg, pillPos, String.format("∠%.1f°  R%.1fm", baseYaw, radius), col);
            }

            // Base reference arm & measured arm
            drawLine(gg, cx, cy, worldToScreenX(bTip.x, bTip.z), worldToScreenY(bTip.x, bTip.z), 0xCC000000, 4);
            drawLine(gg, cx, cy, worldToScreenX(bTip.x, bTip.z), worldToScreenY(bTip.x, bTip.z), col, 2);
            drawLine(gg, cx, cy, worldToScreenX(rTip.x, rTip.z), worldToScreenY(rTip.x, rTip.z), 0xCC000000, 4);
            drawLine(gg, cx, cy, worldToScreenX(rTip.x, rTip.z), worldToScreenY(rTip.x, rTip.z), 0xFFFFEE88, 2);
        }

        // Draggable center & arm tip handles
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        int ibx = (int) Math.round(worldToScreenX(bTip.x, bTip.z)), iby = (int) Math.round(worldToScreenY(bTip.x, bTip.z));
        int irx = (int) Math.round(worldToScreenX(rTip.x, rTip.z)), iry = (int) Math.round(worldToScreenY(rTip.x, rTip.z));
        gg.fill(icx - 4, icy - 4, icx + 5, icy + 5, 0xFF000000);
        gg.fill(icx - 3, icy - 3, icx + 4, icy + 4, col);
        gg.fill(ibx - 4, iby - 4, ibx + 5, iby + 5, 0xFF000000);
        gg.fill(ibx - 3, iby - 3, ibx + 4, iby + 4, col);
        gg.fill(irx - 4, iry - 4, irx + 5, iry + 5, 0xFF000000);
        gg.fill(irx - 3, iry - 3, irx + 4, iry + 4, 0xFFFFEE88);
    }

    private void drawRulers(GuiGraphics gg, int mapTop, int mapBottom,
                            double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ,
                            double hoverWX, double hoverWZ, TrackGraphSession session) {
        boolean xIsHoriz = (mapQuarterTurns == 0 || mapQuarterTurns == 2);
        int bgCol = 0xDD10141A;
        int tickCol = 0x88AAB8CC;
        int labelCol = 0xFFD0DCE8;

        gg.fill(RULER_SIZE, mapTop, this.width, mapTop + RULER_SIZE, bgCol);
        gg.fill(0, mapTop + RULER_SIZE, RULER_SIZE, mapBottom, bgCol);
        gg.fill(0, mapTop, RULER_SIZE, mapTop + RULER_SIZE, 0xEE18202B);
        gg.fill(RULER_SIZE, mapTop + RULER_SIZE, this.width, mapTop + RULER_SIZE + 1, 0xFF3A4656);
        gg.fill(RULER_SIZE, mapTop + RULER_SIZE, RULER_SIZE + 1, mapBottom, 0xFF3A4656);

        String corner = xIsHoriz ? "XZ" : "ZX";
        gg.drawString(this.font, corner, 1, mapTop + 2, 0xFF88AACC, false);

        int majorStep;
        int minorStep;
        if (pixelsPerBlock >= 12.0) {
            majorStep = 5; minorStep = 1;
        } else if (pixelsPerBlock >= 5.0) {
            majorStep = 10; minorStep = 2;
        } else if (pixelsPerBlock >= 2.0) {
            majorStep = 25; minorStep = 5;
        } else if (pixelsPerBlock >= 0.8) {
            majorStep = 100; minorStep = 20;
        } else {
            majorStep = 250; minorStep = 50;
        }

        // Selection span bars on top and left rulers
        if (!session.getSelectedNodeIds().isEmpty()) {
            double hMin = Double.POSITIVE_INFINITY, hMax = Double.NEGATIVE_INFINITY;
            double vMin = Double.POSITIVE_INFINITY, vMax = Double.NEGATIVE_INFINITY;
            for (int id : session.getSelectedNodeIds()) {
                TrackNode n = session.getNode(id);
                if (n == null) continue;
                double sx = worldToScreenX(n.pos.x, n.pos.z);
                double sy = worldToScreenY(n.pos.x, n.pos.z);
                hMin = Math.min(hMin, sx);
                hMax = Math.max(hMax, sx);
                vMin = Math.min(vMin, sy);
                vMax = Math.max(vMax, sy);
            }
            if (!Double.isInfinite(hMin)) {
                int x0 = Math.max(RULER_SIZE, (int) Math.floor(hMin));
                int x1 = Math.min(this.width, (int) Math.ceil(hMax) + 1);
                if (x1 > x0) {
                    gg.fill(x0, mapTop + RULER_SIZE - 2, x1, mapTop + RULER_SIZE, 0xAA1AD9FF);
                }
                int y0 = Math.max(mapTop + RULER_SIZE, (int) Math.floor(vMin));
                int y1 = Math.min(mapBottom, (int) Math.ceil(vMax) + 1);
                if (y1 > y0) {
                    gg.fill(RULER_SIZE - 2, y0, RULER_SIZE, y1, 0xAA1AD9FF);
                }
            }
        }

        // Horizontal (top) ruler ticks & labels
        double hWorldMin = xIsHoriz ? viewMinX : viewMinZ;
        double hWorldMax = xIsHoriz ? viewMaxX : viewMaxZ;
        int hStart = Math.floorDiv((int) Math.floor(hWorldMin), minorStep) * minorStep;
        int hEnd = (int) Math.ceil(hWorldMax);
        for (int w = hStart; w <= hEnd; w += minorStep) {
            int sx = (int) Math.round(xIsHoriz ? worldToScreenX(w, viewCenterZ) : worldToScreenX(viewCenterX, w));
            if (sx < RULER_SIZE || sx >= this.width) continue;
            boolean isMajor = (Math.floorMod(w, majorStep) == 0);
            gg.fill(sx, mapTop + (isMajor ? 2 : RULER_SIZE - 4), sx + 1, mapTop + RULER_SIZE, isMajor ? 0xFFD0DCE8 : tickCol);
            if (isMajor) {
                String lbl = formatRulerCoord(w);
                int tw = this.font.width(lbl);
                if (sx + 2 + tw < this.width - 2) {
                    gg.drawString(this.font, lbl, sx + 2, mapTop + 2, labelCol, false);
                }
            }
        }

        // Vertical (left) ruler ticks & labels
        double vWorldMin = xIsHoriz ? viewMinZ : viewMinX;
        double vWorldMax = xIsHoriz ? viewMaxZ : viewMaxX;
        int vStart = Math.floorDiv((int) Math.floor(vWorldMin), minorStep) * minorStep;
        int vEnd = (int) Math.ceil(vWorldMax);
        for (int w = vStart; w <= vEnd; w += minorStep) {
            int sy = (int) Math.round(xIsHoriz ? worldToScreenY(viewCenterX, w) : worldToScreenY(w, viewCenterZ));
            if (sy < mapTop + RULER_SIZE || sy >= mapBottom) continue;
            boolean isMajor = (Math.floorMod(w, majorStep) == 0);
            gg.fill(isMajor ? 2 : RULER_SIZE - 4, sy, RULER_SIZE, sy + 1, isMajor ? 0xFFD0DCE8 : tickCol);
            if (isMajor && sy + 10 < mapBottom - 26) {
                String lbl = formatRulerCoord(w);
                int tw = this.font.width(lbl);
                gg.fill(RULER_SIZE + 2, sy - 4, RULER_SIZE + 4 + tw, sy + 5, 0xAA10141A);
                gg.drawString(this.font, lbl, RULER_SIZE + 3, sy - 3, labelCol, false);
            }
        }

        // Live cursor ticks
        int csx = (int) Math.round(worldToScreenX(hoverWX, hoverWZ));
        int csy = (int) Math.round(worldToScreenY(hoverWX, hoverWZ));
        if (csx >= RULER_SIZE && csx < this.width) {
            gg.fill(csx, mapTop, csx + 1, mapTop + RULER_SIZE, 0xFF1AD9FF);
        }
        if (csy >= mapTop + RULER_SIZE && csy < mapBottom) {
            gg.fill(0, csy, RULER_SIZE, csy + 1, 0xFF1AD9FF);
        }
    }

    private static String formatRulerCoord(int v) {
        if (Math.abs(v) >= 1000 && v % 1000 == 0) {
            return (v / 1000) + "k";
        }
        if (Math.abs(v) >= 1000 && v % 500 == 0) {
            return String.format("%.1fk", v / 1000.0);
        }
        return String.valueOf(v);
    }

    private void drawNodeProtractorGuide(GuiGraphics gg, TrackNode selGuide) {
        double cx = worldToScreenX(selGuide.pos.x, selGuide.pos.z);
        double cy = worldToScreenY(selGuide.pos.x, selGuide.pos.z);

        // Graduated extended tangent ruler
        int span;
        int tickStep;
        if (pixelsPerBlock >= 6.0) {
            span = 30; tickStep = 5;
        } else if (pixelsPerBlock >= 1.5) {
            span = 100; tickStep = 20;
        } else {
            span = 400; tickStep = 100;
        }
        Vec3d fwd = VecUtil.fromYaw(span, selGuide.yaw);
        Vec3d side = VecUtil.fromYaw(Math.max(0.4, 5.0 / pixelsPerBlock), TrackNode.normalizeYaw(selGuide.yaw + 90f));
        Vec3d pBack = selGuide.pos.subtract(fwd);
        Vec3d pFwd = selGuide.pos.add(fwd);
        drawLine(gg,
                worldToScreenX(pBack.x, pBack.z), worldToScreenY(pBack.x, pBack.z),
                worldToScreenX(pFwd.x, pFwd.z), worldToScreenY(pFwd.x, pFwd.z),
                0x661AD9FF, 1);
        for (int tick = -span; tick <= span; tick += tickStep) {
            if (tick == 0) continue;
            Vec3d c = selGuide.pos.add(VecUtil.fromYaw(tick, selGuide.yaw));
            drawLine(gg,
                    worldToScreenX(c.x - side.x, c.z - side.z), worldToScreenY(c.x - side.x, c.z - side.z),
                    worldToScreenX(c.x + side.x, c.z + side.z), worldToScreenY(c.x + side.x, c.z + side.z),
                    0x881AD9FF, 1);
            if (showDimensions && Math.abs(tick) % (tickStep * 2) == 0) {
                int lx = (int) Math.round(worldToScreenX(c.x + side.x * 1.4, c.z + side.z * 1.4));
                int ly = (int) Math.round(worldToScreenY(c.x + side.x * 1.4, c.z + side.z * 1.4));
                gg.drawString(this.font, Math.abs(tick) + "m", lx + 2, ly - 3, 0xAA88EEFF, false);
            }
        }

        if (!showDimensions) {
            return;
        }

        // 42px screen-space protractor ring with 15°/45° ticks & exact yaw readout
        double ringR = 42.0;
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = (i * 2.0 * Math.PI) / segs;
            double a1 = ((i + 1) * 2.0 * Math.PI) / segs;
            drawLine(gg,
                    cx + Math.cos(a0) * ringR, cy + Math.sin(a0) * ringR,
                    cx + Math.cos(a1) * ringR, cy + Math.sin(a1) * ringR,
                    0x441AD9FF, 1);
        }
        for (int deg = 0; deg < 360; deg += 15) {
            Vec3d d = VecUtil.fromYaw(1.0, deg);
            double ux = dirToScreenX(d.x, d.z);
            double uy = dirToScreenY(d.x, d.z);
            boolean major = (deg % 45 == 0);
            double rIn = ringR - (major ? 6.0 : 3.0);
            drawLine(gg,
                    cx + ux * rIn, cy + uy * rIn,
                    cx + ux * ringR, cy + uy * ringR,
                    major ? 0xAA1AD9FF : 0x551AD9FF, 1);
        }
        Vec3d hDir = VecUtil.fromYaw(1.0, selGuide.yaw);
        double hx = dirToScreenX(hDir.x, hDir.z);
        double hy = dirToScreenY(hDir.x, hDir.z);
        drawLine(gg, cx, cy, cx + hx * (ringR + 8.0), cy + hy * (ringR + 8.0), 0xDD1AD9FF, 2);
        String yawTxt = String.format("%.1f°", selGuide.yaw);
        int yw = this.font.width(yawTxt);
        int lx = (int) Math.round(cx + hx * (ringR + 18.0)) - yw / 2;
        int ly = (int) Math.round(cy + hy * (ringR + 18.0)) - 4;
        gg.fill(lx - 2, ly - 1, lx + yw + 2, ly + 9, 0xCC10141A);
        gg.drawString(this.font, yawTxt, lx, ly, COLOR_NODE_SELECTED, false);
    }

    private void drawArcRadiusGuide(GuiGraphics gg, TrackGraphSession.ArcSolution arc, Vec3d startPos, Vec3d endPos) {
        Vec3d center = arc.center();
        if (center == null) {
            return;
        }
        double cx = worldToScreenX(center.x, center.z);
        double cy = worldToScreenY(center.x, center.z);
        drawLine(gg, cx, cy, worldToScreenX(startPos.x, startPos.z), worldToScreenY(startPos.x, startPos.z), 0x77FFE066, 1);
        drawLine(gg, cx, cy, worldToScreenX(endPos.x, endPos.z), worldToScreenY(endPos.x, endPos.z), 0x77FFE066, 1);
        int icx = (int) Math.round(cx);
        int icy = (int) Math.round(cy);
        gg.fill(icx - 4, icy, icx + 5, icy + 1, 0xDDFFE066);
        gg.fill(icx, icy - 4, icx + 1, icy + 5, 0xDDFFE066);
        drawDimensionPill(gg, center, String.format("R%.0fm", arc.radius()), COLOR_RUBBER_BAND);
    }

    private void drawCompass(GuiGraphics gg, int mapTop, int mapBottom) {
        int midX = this.width / 2;
        int midY = (mapTop + mapBottom) / 2;
        int topOff = showDimensions ? RULER_SIZE + 10 : 10;
        int leftOff = showDimensions ? RULER_SIZE + 12 : 12;
        drawCompassBadge(gg, DIRS[mapQuarterTurns], midX, mapTop + topOff);
        drawCompassBadge(gg, DIRS[(mapQuarterTurns + 1) & 3], this.width - 12, midY);
        drawCompassBadge(gg, DIRS[(mapQuarterTurns + 2) & 3], midX, mapBottom - 10);
        drawCompassBadge(gg, DIRS[(mapQuarterTurns + 3) & 3], leftOff, midY);
    }

    private void drawCompassBadge(GuiGraphics gg, String dir, int cx, int cy) {
        gg.fill(cx - 7, cy - 6, cx + 7, cy + 7, 0xCC10141A);
        int col = "N".equals(dir) ? 0xFFFF5555 : 0xFFE8F0FA;
        int tw = this.font.width(dir);
        gg.drawString(this.font, dir, cx - tw / 2, cy - 3, col, false);
    }

    private void drawLine(GuiGraphics gg, double x0, double y0, double x1, double y1, int color, int thickness) {
        int a = (color >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        float half = Math.max(0.5f, thickness * 0.5f);

        Matrix4f mat = gg.pose().last().pose();
        VertexConsumer vc = gg.bufferSource().getBuffer(RenderType.gui());
        if (len < 1e-3) {
            float fx = (float) x0;
            float fy = (float) y0;
            vc.addVertex(mat, fx - half, fy - half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx - half, fy + half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx + half, fy + half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx + half, fy - half, 0f).setColor(r, g, b, a);
            return;
        }
        float nx = (float) (-dy / len) * half;
        float ny = (float) (dx / len) * half;
        float fx0 = (float) x0;
        float fy0 = (float) y0;
        float fx1 = (float) x1;
        float fy1 = (float) y1;
        vc.addVertex(mat, fx0 + nx, fy0 + ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx1 + nx, fy1 + ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx1 - nx, fy1 - ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx0 - nx, fy0 - ny, 0f).setColor(r, g, b, a);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (isKeyRotatingHandle) {
            if (button == 0) {
                TrackNode n = TrackGraphSession.get().getNode(keyRotateNodeId);
                confirmKeyHandleRotate();
                if (n != null) {
                    showToast(String.format("Handle yaw set to %.1f°", n.yaw));
                }
                return true;
            }
            if (button == 1 || button == 2) {
                isPanning = true;
                panButton = button;
                panMoved = false;
                panStartMouseX = mx;
                panStartMouseY = my;
                panLastX = mx;
                panLastZ = my;
                return true;
            }
            return true;
        }
        TrackGraphSession curSession = TrackGraphSession.get();
        boolean curMulti = curSession.hasMultiSelection();
        TrackNode selForBounds = curMulti ? null : curSession.getNode(curSession.getSelectedNodeId());
        boolean overInsp = (selForBounds != null && !topMenuOverlapsLeftInspector() && isInsideRect(mx, my, inspX0, inspY0, inspW, inspH))
                || (isGuideCardVisible(curSession) && isInsideRect(mx, my, guideCardX0, guideCardY0, guideCardW, guideCardH))
                || (curMulti && isInsideRect(mx, my, multiInspX0, multiInspY0, multiInspW, multiInspH));
        boolean overPop = presetsOpen && isInsideRect(mx, my, popX0, popY0, popW, popH);
        boolean overTopMenu = openTopMenu != TopMenu.NONE && isInsideRect(mx, my, menuPopX0, menuPopY0, menuPopW, menuPopH);
        if (!overInsp && !overPop && !overTopMenu) {
            unfocusAllInputs();
        }
        if (my < TOP_BAR_H
                || my >= this.height - BOTTOM_BAR_H
                || (isPenBarVisible() && isInsideRect(mx, my, penBarX0, penBarY0, penBarW, penBarH))
                || (isAngleBarVisible() && isInsideRect(mx, my, angleBarX0, angleBarY0, angleBarW, angleBarH))
                || overPop
                || overTopMenu
                || overInsp) {
            return super.mouseClicked(mx, my, button);
        }
        if (openTopMenu != TopMenu.NONE) {
            setOpenTopMenu(TopMenu.NONE);
        }
        if (presetsOpen) {
            setPresetsOpen(false);
        }
        if (profileVisible && isInsideRect(mx, my, profX0, profY0, profW, profH)) {
            unfocusAllInputs();
            return handleProfileClick(mx, my, button);
        }

        TrackGraphSession session = TrackGraphSession.get();
        double rawWX = screenToWorldX(mx, my);
        double rawWZ = screenToWorldZ(mx, my);
        double y = resolvePlacementY(snap(rawWX), snap(rawWZ), session);
        Vec3d rawWorld = new Vec3d(rawWX, y, rawWZ);
        double pickRadius = Math.max(1.0, 12.0 / pixelsPerBlock);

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
                if (session.hasMultiSelection() && hasSelBoxBounds) {
                    int corner = hitTestScaleCorner(mx, my);
                    if (corner >= 0) {
                        draggingScaleCorner = corner;
                        scaleOrigPositions = session.captureSelectedPositions();
                        scaleOrigHandles = session.captureSelectedInternalHandles();
                        double sxSum = 0.0, szSum = 0.0;
                        int scnt = 0;
                        for (Vec3d p : scaleOrigPositions.values()) {
                            sxSum += p.x;
                            szSum += p.z;
                            scnt++;
                        }
                        scaleCenterWorld = scnt > 0 ? new Vec3d(sxSum / scnt, y, szSum / scnt) : rawWorld;
                        double oppSX = (corner == 0 || corner == 2) ? selRawMaxSX : selRawMinSX;
                        double oppSY = (corner == 0 || corner == 1) ? selRawMaxSY : selRawMinSY;
                        scaleCornerAnchorWorld = new Vec3d(screenToWorldX(oppSX, oppSY), y, screenToWorldZ(oppSX, oppSY));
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
                        groupDragOriginWorld = new Vec3d(rawWX, 0.0, rawWZ);
                        groupDragStartMouseX = mx;
                        groupDragStartMouseY = my;
                        groupDragLastDelta = Vec3d.ZERO;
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
                    groupDragOriginWorld = new Vec3d(rawWX, 0.0, rawWZ);
                    groupDragStartMouseX = mx;
                    groupDragStartMouseY = my;
                    groupDragLastDelta = Vec3d.ZERO;
                    groupDragOrigPositions = session.captureSelectedPositions();
                    groupDragMoved = false;
                    groupDragUndoPushed = false;
                    groupDragHadMulti = alreadyInMulti;
                    groupDragClickedNodeId = -1;
                    groupDragClickedEdge = nearEdge;
                    groupDragFromEmptyBox = false;
                    return true;
                }
                if (session.hasMultiSelection() && hasSelBoxBounds && !Screen.hasShiftDown()
                        && mx >= selBoxX0 && mx <= selBoxX1 && my >= selBoxY0 && my <= selBoxY1) {
                    isGroupDragging = true;
                    groupDragOriginWorld = new Vec3d(rawWX, 0.0, rawWZ);
                    groupDragStartMouseX = mx;
                    groupDragStartMouseY = my;
                    groupDragLastDelta = Vec3d.ZERO;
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
                        Vec3d snappedBulge = applySnaps(session, rawWX, rawWZ, y, sel.id, null);
                        TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(sel.pos, snappedBulge, penArcEndPos);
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
                Vec3d snappedPos = applySnaps(session, rawWX, rawWZ, y, penAnchor != null ? penAnchor.id : -1, penAnchor);
                float defaultYaw = Minecraft.getInstance().player != null
                        ? TrackNode.normalizeYaw(-Minecraft.getInstance().player.getYRot())
                        : 0f;

                switch (penMode) {
                    case STRAIGHT -> {
                        int beforeE = session.getEdgeCount();
                        Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                        Vec3d target = (penAnchor != null)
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
                            float startYaw = inferGuideStartYaw(snappedPos, defaultYaw);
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
                                ? VecUtil.toYaw(snappedPos.subtract(penAnchor.pos))
                                : defaultYaw;
                    }
                    case S_CURVE -> {
                        int beforeE = session.getEdgeCount();
                        Set<Integer> beforeIds = (penSingleStructure && penAnchor != null) ? captureNodeIds(session) : null;
                        if (penAnchor == null) {
                            session.addStartNode(snappedPos, defaultYaw, false);
                        } else if (penAnchor.pos.distanceTo(snappedPos) >= 1.5) {
                            SCurveParams sp = computeSCurveParams(penAnchor, snappedPos, session);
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
                double switchPick = Math.max(1.2, 12.0 / pixelsPerBlock);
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
                Vec3d pt = snapGuidePoint(session, rawWX, rawWZ, y, anchor, null, false);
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
                        Vec3d snapped = snapGuidePoint(session, rawWX, rawWZ, y, null, null, false);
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
                        EdgeArcCenterPreview cp = computeEdgeArcCenter(session, pendingEdgeArcStart, pendingEdgeArcTrackYaw, rawWX, rawWZ, false);
                        pendingProtCenter = cp.center();
                        pendingProtRadius = cp.radius();
                        pendingProtBaseYaw = cp.baseYaw();
                        showToast(String.format("Center set (R %.1fm) — click to sweep arc", cp.radius()));
                    } else {
                        ProtractorArmSnap arm = snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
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
                        pendingProtCenter = snapProtractorCenterPoint(session, rawWX, rawWZ, y, null, false);
                        pendingProtRadius = null;
                        pendingProtBaseYaw = null;
                        showToast("Protractor center set — click base arm");
                    } else if (pendingProtRadius == null) {
                        ProtractorArmSnap arm = snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, null, null, false);
                        pendingProtRadius = arm.radius();
                        pendingProtBaseYaw = arm.yaw();
                        showToast("Base arm set — click measured ray");
                    } else {
                        ProtractorArmSnap arm = snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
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

    private record SCurveParams(float depYaw, double handleLen, double lateralOffset) {
    }

    private float inferGuideStartYaw(Vec3d pos, float fallbackYaw) {
        final double threshSq = 0.35 * 0.35;
        MeasureGuideStore store = MeasureGuideStore.get();
        for (MeasureGuideStore.MeasureProtractor p : store.getProtractors()) {
            Vec3d bTip = p.baseTip();
            double dbx = pos.x - bTip.x, dbz = pos.z - bTip.z;
            if (dbx * dbx + dbz * dbz <= threshSq) {
                return p.edgeArc ? p.startTangentYaw() : p.baseYaw;
            }
            Vec3d rTip = p.rayTip();
            double drx = pos.x - rTip.x, drz = pos.z - rTip.z;
            if (drx * drx + drz * drz <= threshSq) {
                return p.edgeArc ? p.exitTangentYaw() : p.rayYaw;
            }
            double dcx = pos.x - p.center.x, dcz = pos.z - p.center.z;
            if (dcx * dcx + dcz * dcz <= threshSq) {
                return p.baseYaw;
            }
        }
        for (MeasureGuideStore.MeasureRuler r : store.getRulers()) {
            double dax = pos.x - r.a.x, daz = pos.z - r.a.z;
            if (dax * dax + daz * daz <= threshSq) {
                return r.yawDeg();
            }
            double dbx = pos.x - r.b.x, dbz = pos.z - r.b.z;
            if (dbx * dbx + dbz * dbz <= threshSq) {
                return r.yawDeg();
            }
        }
        return TrackNode.normalizeYaw((float) (Math.round(fallbackYaw / 15.0) * 15.0));
    }

    private Vec3d computeStraightTarget(TrackNode sel, double rawWX, double rawWZ, double baseY, TrackGraphSession session) {
        boolean lockAxis = !Screen.hasAltDown()
                && (sel.kind == TrackNode.NodeKind.SWITCH_ROOT || sel.yawManuallySet || session.countEdgesForNode(sel.id) > 0);
        if (lockAxis) {
            Vec3d fwd = VecUtil.fromYaw(1.0, sel.yaw);
            double proj = (rawWX - sel.pos.x) * fwd.x + (rawWZ - sel.pos.z) * fwd.z;
            double step = gridStep > 0.0 ? gridStep : 0.5;
            double snappedProj = Math.round(proj / step) * step;
            return new Vec3d(sel.pos.x + fwd.x * snappedProj, baseY, sel.pos.z + fwd.z * snappedProj);
        }
        return applySnaps(session, rawWX, rawWZ, baseY, sel.id, sel);
    }

    private SCurveParams computeSCurveParams(TrackNode sel, Vec3d target, TrackGraphSession session) {
        Vec3d d = target.subtract(sel.pos);
        float depYaw;
        if (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && !sel.yawManuallySet && session.countEdgesForNode(sel.id) == 0) {
            depYaw = (float) (Math.round(VecUtil.toYaw(d) / 45.0) * 45.0);
        } else {
            int portA = TrackGraphSession.portForDirection(sel.yaw, d);
            depYaw = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
        }
        depYaw = TrackNode.normalizeYaw(depYaw);
        Vec3d fwdDir = VecUtil.fromYaw(1.0, depYaw);
        Vec3d sideDir = VecUtil.fromYaw(1.0, TrackNode.normalizeYaw(depYaw + 90f));
        double fwd = d.x * fwdDir.x + d.z * fwdDir.z;
        double lat = d.x * sideDir.x + d.z * sideDir.z;
        double dist = Math.hypot(d.x, d.z);
        double h = Math.max(2.0, Math.max(Math.abs(fwd) * 0.5, dist * 0.42));
        return new SCurveParams(depYaw, h, Math.abs(lat));
    }

    private List<Vec3d> sampleThreePointArcPts(Vec3d startPos, Vec3d endPos, TrackGraphSession.ThreePointArcSolution sol, TrackGraphSession session) {
        if (!sol.needsSplit()) {
            return sampleCubic(session, startPos, sol.startYaw(), endPos,
                    TrackNode.normalizeYaw(sol.endYaw() + 180f), sol.singleHandleLen(), sol.singleHandleLen());
        }
        List<Vec3d> first = sampleCubic(session, startPos, sol.startYaw(), sol.midPos(),
                TrackNode.normalizeYaw(sol.midYaw() + 180f), sol.splitHandleLen(), sol.splitHandleLen());
        List<Vec3d> second = sampleCubic(session, sol.midPos(), sol.midYaw(), endPos,
                TrackNode.normalizeYaw(sol.endYaw() + 180f), sol.splitHandleLen(), sol.splitHandleLen());
        List<Vec3d> out = new ArrayList<>(first.size() + second.size());
        out.addAll(first);
        if (!second.isEmpty()) {
            out.addAll(second.subList(1, second.size()));
        }
        return out;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (profDraggingNodeId != null && button == 0) {
            updateProfileNodeDrag(my);
            return true;
        }
        if (penDraggingCurve && penCurveTargetPos != null && button == 0) {
            double rawWX = screenToWorldX(mx, my);
            double rawWZ = screenToWorldZ(mx, my);
            double ddx = rawWX - penCurveTargetPos.x;
            double ddz = rawWZ - penCurveTargetPos.z;
            double dist = Math.hypot(ddx, ddz);
            if (dist >= Math.max(0.8, 6.0 / pixelsPerBlock)) {
                penCurveDragged = true;
                HandleGuideSnap hSnap = snapHandleBearing(penCurveTargetPos.x, penCurveTargetPos.z, rawWX, rawWZ);
                float yaw = hSnap != null ? hSnap.yaw() : TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(ddx, 0.0, ddz)));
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
            Vec3d currWorld = new Vec3d(screenToWorldX(mx, my), scaleCenterWorld.y, screenToWorldZ(mx, my));
            Vec3d anchor = Screen.hasAltDown() ? scaleCenterWorld : scaleCornerAnchorWorld;
            double ox = scaleStartMouseWorld.x - anchor.x;
            double oz = scaleStartMouseWorld.z - anchor.z;
            double origDist = Math.hypot(ox, oz);
            if (origDist < 0.25) {
                anchor = scaleCenterWorld;
                ox = scaleStartMouseWorld.x - anchor.x;
                oz = scaleStartMouseWorld.z - anchor.z;
                origDist = Math.max(0.5, Math.hypot(ox, oz));
            }
            double cx = currWorld.x - anchor.x;
            double cz = currWorld.z - anchor.z;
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
            double y = guideDragLastWorld != null ? guideDragLastWorld.y : 64.0;
            MeasureGuideStore store = MeasureGuideStore.get();
            switch (draggingGuide.kind()) {
                case RULER_A -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockA) {
                        r.a = snapGuidePoint(session, rawWX, rawWZ, r.a.y, new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false);
                    }
                }
                case RULER_B -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockB) {
                        r.b = snapGuidePoint(session, rawWX, rawWZ, r.b.y, new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false);
                    }
                }
                case RULER_BODY -> {
                    MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                    if (r != null && !r.lockA && !r.lockB && guideDragLastWorld != null) {
                        double ddx = rawWX - guideDragLastWorld.x;
                        double ddz = rawWZ - guideDragLastWorld.z;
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
                            Vec3d pinned = p.baseTip();
                            if (!Screen.hasAltDown()) {
                                Vec3d nDir = VecUtil.fromYaw(1.0, TrackNode.normalizeYaw(p.baseYaw + 180f));
                                double proj = (rawWX - pinned.x) * nDir.x + (rawWZ - pinned.z) * nDir.z;
                                double newR = Math.max(3.0, proj);
                                if (gridStep > 0.0) {
                                    newR = Math.max(3.0, Math.round(newR / gridStep) * gridStep);
                                }
                                p.setRadius(newR);
                            } else {
                                double newR = Math.max(3.0, Math.min(500.0, Math.hypot(rawWX - pinned.x, rawWZ - pinned.z)));
                                float newBaseYaw = TrackNode.normalizeYaw(VecUtil.toYaw(pinned.subtract(new Vec3d(rawWX, pinned.y, rawWZ))));
                                p.baseYaw = newBaseYaw;
                                p.radius = newR;
                                p.center = pinned.subtract(VecUtil.fromYaw(p.radius, p.baseYaw));
                            }
                        } else if (p.lockRay && !p.lockBase) {
                            Vec3d pinned = p.rayTip();
                            if (!Screen.hasAltDown()) {
                                Vec3d nDir = VecUtil.fromYaw(1.0, TrackNode.normalizeYaw(p.rayYaw + 180f));
                                double proj = (rawWX - pinned.x) * nDir.x + (rawWZ - pinned.z) * nDir.z;
                                double newR = Math.max(3.0, proj);
                                if (gridStep > 0.0) {
                                    newR = Math.max(3.0, Math.round(newR / gridStep) * gridStep);
                                }
                                p.setRadius(newR);
                            } else {
                                double newR = Math.max(3.0, Math.min(500.0, Math.hypot(rawWX - pinned.x, rawWZ - pinned.z)));
                                float newRayYaw = TrackNode.normalizeYaw(VecUtil.toYaw(pinned.subtract(new Vec3d(rawWX, pinned.y, rawWZ))));
                                p.rayYaw = newRayYaw;
                                p.radius = newR;
                                p.center = pinned.subtract(VecUtil.fromYaw(p.radius, p.rayYaw));
                            }
                        } else {
                            p.center = snapProtractorCenterPoint(session, rawWX, rawWZ, p.center.y, draggingGuide, false);
                        }
                    }
                }
                case PROTRACTOR_BASE -> {
                    MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                    if (p != null && !p.lockBase) {
                        ProtractorArmSnap arm = snapProtractorArm(session, p.center, rawWX, rawWZ, null, draggingGuide, false);
                        p.baseYaw = arm.yaw();
                        p.radius = Math.max(3.0, arm.radius());
                    }
                }
                case PROTRACTOR_RAY -> {
                    MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                    if (p != null && !p.lockRay) {
                        ProtractorArmSnap arm = snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, draggingGuide, false);
                        p.rayYaw = arm.yaw();
                        p.radius = Math.max(3.0, arm.radius());
                    }
                }
            }
            guideDragLastWorld = new Vec3d(rawWX, y, rawWZ);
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
                double deltaX = Math.round((rawWX - groupDragOriginWorld.x) / step) * step;
                double deltaZ = Math.round((rawWZ - groupDragOriginWorld.z) / step) * step;
                groupDragLastDelta = new Vec3d(deltaX, 0.0, deltaZ);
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
                double dist = Math.hypot(wx - anchor.pos.x, wz - anchor.pos.z);
                HandleGuideSnap hSnap = dist > 0.25 ? snapHandleBearing(anchor.pos.x, anchor.pos.z, wx, wz) : null;
                activeHandleSnap = hSnap;
                activeHandleOrigin = anchor.pos;
                activeHandleLen = dist;
                if (hSnap != null) {
                    Vec3d tip = anchor.pos.add(VecUtil.fromYaw(dist, hSnap.yaw()));
                    session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), new Vec3d(tip.x, draggingHandle.handlePos().y, tip.z));
                    return true;
                }
            } else {
                activeHandleSnap = null;
            }
            session.updateEdgeHandle(draggingHandle.edge(), draggingHandle.isStart(), new Vec3d(wx, draggingHandle.handlePos().y, wz));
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
                    case CHAIN -> node.pos.y;
                    case SURFACE -> sampleSurfaceTrackY(rawWX, rawWZ);
                };

                double weldRadius = Math.max(1.0, 12.0 / pixelsPerBlock);
                weldTarget = session.findNearestNodeExcluding(new Vec3d(rawWX, y, rawWZ), weldRadius, draggingNodeId);
                if (weldTarget != null) {
                    session.moveGrabbedNode(weldTarget.pos);
                } else {
                    Vec3d snapped = applySnaps(session, rawWX, rawWZ, y, draggingNodeId, null);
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
            Vec3d wDelta = screenDeltaToWorld(-moveX / pixelsPerBlock, -moveY / pixelsPerBlock);
            viewCenterX += wDelta.x;
            viewCenterZ += wDelta.z;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0 && profDraggingNodeId != null) {
            TrackNode dragged = TrackGraphSession.get().getNode(profDraggingNodeId);
            if (profDragUndoPushed && dragged != null) {
                showToast(String.format("Node #%d height → Y %.1f", dragged.id, dragged.pos.y));
            }
            profDraggingNodeId = null;
            profDragUndoPushed = false;
            profDragSnappedGround = false;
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
                        float finalEndYaw = penCurveDragged ? penCurveDragYaw : VecUtil.toYaw(penCurveTargetPos.subtract(sel.pos));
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
                    double sx = worldToScreenX(n.pos.x, n.pos.z);
                    double sy = worldToScreenY(n.pos.x, n.pos.z);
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
            if (isKeyRotatingHandle) {
                keyRotateLastMouseX = mx;
                keyRotateLastMouseY = my;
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
                    double pickRadius = Math.max(1.0, 12.0 / pixelsPerBlock);
                    TrackNode near = session.findNearestNode(new Vec3d(rawWX, y, rawWZ), pickRadius);
                    if (near != null) {
                        session.setSelectedNodeId(near.id);
                        if (Screen.hasShiftDown()) {
                            session.deleteSelectedNode();
                        }
                    } else {
                        MeasureGuideStore.HandleHit gh = MeasureGuideStore.get().findHandleHit(new Vec3d(rawWX, y, rawWZ), pickRadius);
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
        if (isKeyRotatingHandle) {
            TrackGraphSession session = TrackGraphSession.get();
            double curLen = session.getSelectedHandleLength();
            if (Double.isFinite(curLen)) {
                if (!keyRotateUndoPushed) {
                    session.pushUndoSnapshot();
                    keyRotateUndoPushed = true;
                }
                double step = Screen.hasShiftDown() ? 5.0 : 1.0;
                double nextLen = Math.max(1.0, curLen + (scrollY > 0 ? step : -step));
                session.setNodeHandleLengthRaw(keyRotateNodeId, nextLen);
                showToast(String.format("Handle length → %.1fm", session.getSelectedHandleLength()));
            }
            return true;
        }
        if (profileVisible && isInsideRect(mx, my, profX0, profY0, profW, profH)) {
            if (profInteractive) {
                ProfileNodeMarker hit = null;
                double bestD = 14.0;
                for (ProfileNodeMarker m : profNodes) {
                    double d = Math.hypot(mx - m.screenX(), my - m.screenY());
                    if (d <= bestD) {
                        bestD = d;
                        hit = m;
                    }
                }
                if (hit != null) {
                    double step = Screen.hasShiftDown() ? 0.5 : 1.0;
                    double delta = scrollY > 0 ? step : -step;
                    double targetY = hit.trackY() + delta;
                    if (TrackGraphSession.get().setNodeY(hit.nodeId(), targetY)) {
                        showToast(String.format("Node #%d height → Y %.1f", hit.nodeId(), Math.max(-64.0, Math.min(320.0, targetY))));
                    }
                }
            }
            return true;
        }
        double beforeX = screenToWorldX(mx, my);
        double beforeZ = screenToWorldZ(mx, my);
        if (scrollY > 0) {
            pixelsPerBlock = Math.min(32.0, pixelsPerBlock * 1.15);
        } else if (scrollY < 0) {
            pixelsPerBlock = Math.max(0.25, pixelsPerBlock / 1.15);
        }
        double afterX = screenToWorldX(mx, my);
        double afterZ = screenToWorldZ(mx, my);
        viewCenterX += (beforeX - afterX);
        viewCenterZ += (beforeZ - afterZ);
        return true;
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_SPACE) {
            spaceHeld = false;
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (yawInput != null && yawInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYawInput();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                yawInput.setFocused(false);
                lastInspNodeId = -1;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (yInput != null && yInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYInput(yInput, false);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                yInput.setFocused(false);
                lastInspNodeId = -1;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (handleInput != null && handleInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyHandleInput();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                handleInput.setFocused(false);
                lastInspNodeId = -1;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (multiYInput != null && multiYInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyYInput(multiYInput, true);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                multiYInput.setFocused(false);
                lastMultiCount = -1;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (radiusInput != null && radiusInput.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyRadiusInput();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                radiusInput.setValue(String.valueOf(presetRadius));
                radiusInput.setFocused(false);
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (guideVal1Input != null && guideVal1Input.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyGuideVal1Input();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                guideVal1Input.setFocused(false);
                lastGuideKey = 0;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        if (guideVal2Input != null && guideVal2Input.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                applyGuideVal2Input();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                guideVal2Input.setFocused(false);
                lastGuideKey = 0;
                return true;
            }
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (isKeyRotatingHandle) {
            if (keyCode == GLFW.GLFW_KEY_E || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                TrackNode n = session.getNode(keyRotateNodeId);
                confirmKeyHandleRotate();
                if (n != null) {
                    showToast(String.format("Handle yaw set to %.1f°", n.yaw));
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancelKeyHandleRotate(session);
                return true;
            }
            return true;
        }
        if (Screen.hasControlDown()) {
            if (keyCode == GLFW.GLFW_KEY_Z) {
                if (Screen.hasShiftDown()) {
                    session.redo();
                } else {
                    session.undo();
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_Y) {
                session.redo();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_A) {
                session.selectAll();
                setToolMode(ToolMode.SELECT);
                showToast("Selected all " + session.getSelectedCount() + " node(s)");
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_C) {
                copySelectionWithToast();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_X) {
                if (session.copySelected() > 0) {
                    int n = session.getSelectedCount();
                    session.deleteSelectedNode();
                    showToast("Cut " + n + " node(s)");
                }
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_V) {
                pasteClipboardAt(true);
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_D) {
                duplicateSelectionWithToast();
                return true;
            }
        }
        switch (keyCode) {
            case GLFW.GLFW_KEY_1:
                if (toolMode == ToolMode.PEN) {
                    setPenMode(PenMode.STRAIGHT);
                    return true;
                }
                if (toolMode == ToolMode.PROTRACTOR) {
                    setAngleMode(AngleMode.CENTER);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_2:
                if (toolMode == ToolMode.PEN) {
                    setPenMode(PenMode.ARC);
                    return true;
                }
                if (toolMode == ToolMode.PROTRACTOR) {
                    setAngleMode(AngleMode.EDGE_ARC);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_3:
                if (toolMode == ToolMode.PEN) {
                    setPenMode(PenMode.CURVE);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_4:
                if (toolMode == ToolMode.PEN) {
                    setPenMode(PenMode.S_CURVE);
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_5:
                if (toolMode == ToolMode.PEN) {
                    togglePenSingleStructure();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_X:
                if (toolMode == ToolMode.PEN) {
                    cyclePenMode();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_V:
                setToolMode(ToolMode.SELECT);
                return true;
            case GLFW.GLFW_KEY_P:
                setToolMode(ToolMode.PEN);
                return true;
            case GLFW.GLFW_KEY_S:
                setToolMode(ToolMode.SWITCH);
                return true;
            case GLFW.GLFW_KEY_T:
                setToolMode(ToolMode.RULER);
                return true;
            case GLFW.GLFW_KEY_O:
                setToolMode(ToolMode.PROTRACTOR);
                return true;
            case GLFW.GLFW_KEY_B:
                Minecraft.getInstance().setScreen(new TrackSettingsScreen(this));
                return true;
            case GLFW.GLFW_KEY_H:
                cycleMapViewMode();
                return true;
            case GLFW.GLFW_KEY_N:
                session.startNewChain();
                setToolMode(ToolMode.PEN);
                return true;
            case GLFW.GLFW_KEY_R: {
                float rStep = Screen.hasAltDown() ? 1f : 15f;
                session.rotateSelectedNode(Screen.hasShiftDown() ? -rStep : rStep);
                return true;
            }
            case GLFW.GLFW_KEY_E:
                startKeyHandleRotate(session);
                return true;
            case GLFW.GLFW_KEY_Y:
                cycleElevationMode();
                return true;
            case GLFW.GLFW_KEY_G:
                cycleGridStep();
                return true;
            case GLFW.GLFW_KEY_F:
                session.flipSelectedSwitch();
                return true;
            case GLFW.GLFW_KEY_L:
                if (session.getSelectedCount() >= 2) {
                    straightenSelectedWithToast();
                    return true;
                }
                break;
            case GLFW.GLFW_KEY_DELETE:
            case GLFW.GLFW_KEY_BACKSPACE:
                if (MeasureGuideStore.get().hasSelection()) {
                    MeasureGuideStore.get().deleteSelected();
                    showToast("Removed guide");
                } else {
                    session.deleteSelectedNode();
                }
                return true;
            case GLFW.GLFW_KEY_ENTER:
            case GLFW.GLFW_KEY_KP_ENTER:
                commitAndClose();
                return true;
            case GLFW.GLFW_KEY_SPACE:
                spaceHeld = true;
                return true;
            case GLFW.GLFW_KEY_UP:
            case GLFW.GLFW_KEY_DOWN:
            case GLFW.GLFW_KEY_LEFT:
            case GLFW.GLFW_KEY_RIGHT: {
                double sx = (keyCode == GLFW.GLFW_KEY_LEFT) ? -1.0 : (keyCode == GLFW.GLFW_KEY_RIGHT ? 1.0 : 0.0);
                double sy = (keyCode == GLFW.GLFW_KEY_UP) ? -1.0 : (keyCode == GLFW.GLFW_KEY_DOWN ? 1.0 : 0.0);
                if (session.getSelectedCount() > 0) {
                    double step = Screen.hasShiftDown() ? 10.0 : (Screen.hasAltDown() ? 0.5 : 1.0);
                    Vec3d wDelta = screenDeltaToWorld(sx * step, sy * step);
                    session.nudgeSelectedXZ(wDelta.x, wDelta.z);
                    showToast(String.format("Nudged %d node(s) by %.1fm", session.getSelectedCount(), step));
                } else {
                    double panStep = Math.max(12.0, (Screen.hasShiftDown() ? 320.0 : 120.0) / pixelsPerBlock);
                    Vec3d wDelta = screenDeltaToWorld(sx * panStep, sy * panStep);
                    viewCenterX += wDelta.x;
                    viewCenterZ += wDelta.z;
                }
                return true;
            }
            case GLFW.GLFW_KEY_HOME:
            case GLFW.GLFW_KEY_0:
            case GLFW.GLFW_KEY_KP_0:
                fitViewToGraph();
                return true;
            case GLFW.GLFW_KEY_ESCAPE:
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
                        session.moveNodesFromSnapshot(groupDragOrigPositions, Vec3d.ZERO);
                    }
                    resetGroupDragState();
                } else if (openTopMenu != TopMenu.NONE) {
                    setOpenTopMenu(TopMenu.NONE);
                } else if (presetsOpen) {
                    setPresetsOpen(false);
                } else if (session.getSelectedCount() > 0) {
                    session.startNewChain();
                } else if (toolMode != ToolMode.SELECT) {
                    setToolMode(ToolMode.SELECT);
                } else {
                    this.onClose();
                }
                return true;
            case GLFW.GLFW_KEY_M:
                this.onClose();
                return true;
            default:
                return super.keyPressed(keyCode, scanCode, modifiers);
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private record ElevationWarningInfo(
            double minY,
            double maxY,
            int slopedEdgeCount,
            double maxGradePct,
            double levelTargetY,
            TrackGraphSession.GradeMode gradeMode,
            List<Vec3d> profilePts,
            double[] nodeCumS,
            double[] nodeTrackYs,
            double totalLen
    ) {
    }

    private ElevationWarningInfo analyzeElevationWarning(TrackGraphSession session) {
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        TrackNode firstNode = null;
        TrackNode minNode = null;
        TrackNode maxNode = null;
        for (TrackNode n : session.getNodes()) {
            if (firstNode == null) {
                firstNode = n;
            }
            if (n.pos.y < minY) {
                minY = n.pos.y;
                minNode = n;
            }
            if (n.pos.y > maxY) {
                maxY = n.pos.y;
                maxNode = n;
            }
        }
        if (firstNode == null) {
            return null;
        }
        int slopedEdges = 0;
        double maxGradePct = 0.0;
        TrackEdge steepestEdge = null;
        for (TrackEdge e : session.getEdges()) {
            TrackNode a = session.getNode(e.nodeAId);
            TrackNode b = session.getNode(e.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double dy = Math.abs(b.pos.y - a.pos.y);
            if (dy >= 0.05) {
                slopedEdges++;
                double horiz = Math.max(1.0, Math.hypot(b.pos.x - a.pos.x, b.pos.z - a.pos.z));
                double grade = (dy / horiz) * 100.0;
                if (grade > maxGradePct) {
                    maxGradePct = grade;
                    steepestEdge = e;
                }
            }
        }
        if (slopedEdges == 0 && (maxY - minY) < 0.05) {
            return null;
        }

        // Trace the steepest sloped chain for the confirmation height-map graph
        ensureGeometryCache(session, session.getBaseSettings().gauge.value());
        int seedId = steepestEdge != null
                ? Math.min(steepestEdge.nodeAId, steepestEdge.nodeBId)
                : minNode.id;
        List<Integer> chainIds = traceProfileChain(session, seedId, null);
        if (chainIds.size() >= 2 && chainIds.get(0) > chainIds.get(chainIds.size() - 1)) {
            Collections.reverse(chainIds);
        }

        List<Vec3d> fullPts = new ArrayList<>();
        double[] nodeCumS;
        double[] nodeTrackYs;
        double runningS = 0.0;
        if (chainIds.size() >= 2) {
            nodeCumS = new double[chainIds.size()];
            nodeTrackYs = new double[chainIds.size()];
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                nodeTrackYs[i] = tn != null ? tn.pos.y : minY;
            }
            for (int i = 0; i < chainIds.size() - 1; i++) {
                List<Vec3d> segPts = getCachedEdgePointsOrdered(session, chainIds.get(i), chainIds.get(i + 1));
                if (segPts.size() < 2) {
                    nodeCumS[i + 1] = runningS;
                    continue;
                }
                int startIdx = fullPts.isEmpty() ? 0 : 1;
                if (fullPts.isEmpty()) {
                    nodeCumS[i] = 0.0;
                }
                for (int j = startIdx; j < segPts.size(); j++) {
                    Vec3d p = segPts.get(j);
                    if (!fullPts.isEmpty()) {
                        Vec3d last = fullPts.get(fullPts.size() - 1);
                        runningS += Math.hypot(p.x - last.x, p.z - last.z);
                    }
                    fullPts.add(p);
                }
                nodeCumS[i + 1] = runningS;
            }
        } else {
            // Fallback for disconnected nodes at different heights
            fullPts.add(minNode.pos);
            fullPts.add(maxNode.pos);
            runningS = Math.max(1.0, Math.hypot(maxNode.pos.x - minNode.pos.x, maxNode.pos.z - minNode.pos.z));
            nodeCumS = new double[]{0.0, runningS};
            nodeTrackYs = new double[]{minNode.pos.y, maxNode.pos.y};
        }

        TrackNode sel = session.getNode(session.getSelectedNodeId());
        double levelTargetY = (sel != null) ? sel.pos.y : firstNode.pos.y;
        return new ElevationWarningInfo(
                minY, maxY, slopedEdges, maxGradePct, levelTargetY, session.getGradeMode(),
                fullPts, nodeCumS, nodeTrackYs, runningS
        );
    }

    private void straightenSelectedWithToast() {
        TrackGraphSession.StraightenResult res = TrackGraphSession.get().straightenSelectedPath();
        showToast(res.message());
    }

    private HandleGuideSnap snapHandleBearing(double nodeX, double nodeZ, double rawWX, double rawWZ) {
        return snapHandleBearing(nodeX, nodeZ, rawWX, rawWZ, true);
    }

    private HandleGuideSnap snapHandleBearing(double nodeX, double nodeZ, double rawWX, double rawWZ, boolean allowPointAim) {
        if (Screen.hasAltDown()) {
            return null;
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (allowPointAim) {
            double pickR = Math.max(0.8, 9.0 / pixelsPerBlock);
            Vec3d cursorWorld = new Vec3d(rawWX, 0.0, rawWZ);

            // Priority 1: Direct point aim at another node or guide point
            TrackNode nearNode = session.findNearestNode(cursorWorld, pickR);
            if (nearNode != null && Math.hypot(nearNode.pos.x - nodeX, nearNode.pos.z - nodeZ) > 0.5) {
                float yaw = TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(nearNode.pos.x - nodeX, 0.0, nearNode.pos.z - nodeZ)));
                return new HandleGuideSnap(yaw, "→ NODE #" + nearNode.id, new Vec3d(nodeX, nearNode.pos.y, nodeZ), nearNode.pos);
            }
            Vec3d nearGuide = MeasureGuideStore.get().findNearestSnapPoint(cursorWorld, pickR);
            if (nearGuide != null && Math.hypot(nearGuide.x - nodeX, nearGuide.z - nodeZ) > 0.5) {
                float yaw = TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(nearGuide.x - nodeX, 0.0, nearGuide.z - nodeZ)));
                return new HandleGuideSnap(yaw, "→ GUIDE", new Vec3d(nodeX, nearGuide.y, nodeZ), nearGuide);
            }
        }

        // Priority 2: Parallel to Scale / Angle / Edge Arc arms & tangents (within 4.0°)
        float rawYaw = TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(rawWX - nodeX, 0.0, rawWZ - nodeZ)));
        float bestDiff = 4.0f;
        HandleGuideSnap best = null;
        MeasureGuideStore store = MeasureGuideStore.get();

        for (MeasureGuideStore.MeasureRuler r : store.getRulers()) {
            float ry = r.yawDeg();
            float opp = TrackNode.normalizeYaw(ry + 180f);
            float d1 = GraphCompiler.angleDelta(rawYaw, ry);
            if (d1 <= bestDiff) {
                bestDiff = d1;
                best = new HandleGuideSnap(ry, "∥ SCALE #" + r.id, r.a, r.b);
            }
            float d2 = GraphCompiler.angleDelta(rawYaw, opp);
            if (d2 <= bestDiff) {
                bestDiff = d2;
                best = new HandleGuideSnap(opp, "∥ SCALE #" + r.id, r.a, r.b);
            }
        }
        for (MeasureGuideStore.MeasureProtractor p : store.getProtractors()) {
            Vec3d bTip = p.baseTip();
            Vec3d rTip = p.rayTip();
            float bOpp = TrackNode.normalizeYaw(p.baseYaw + 180f);
            float rOpp = TrackNode.normalizeYaw(p.rayYaw + 180f);
            float d1 = GraphCompiler.angleDelta(rawYaw, p.baseYaw);
            if (d1 <= bestDiff) {
                bestDiff = d1;
                best = new HandleGuideSnap(p.baseYaw, "∥ ANGLE #" + p.id, p.center, bTip);
            }
            float d2 = GraphCompiler.angleDelta(rawYaw, bOpp);
            if (d2 <= bestDiff) {
                bestDiff = d2;
                best = new HandleGuideSnap(bOpp, "∥ ANGLE #" + p.id, p.center, bTip);
            }
            float d3 = GraphCompiler.angleDelta(rawYaw, p.rayYaw);
            if (d3 <= bestDiff) {
                bestDiff = d3;
                best = new HandleGuideSnap(p.rayYaw, "∥ ANGLE #" + p.id, p.center, rTip);
            }
            float d4 = GraphCompiler.angleDelta(rawYaw, rOpp);
            if (d4 <= bestDiff) {
                bestDiff = d4;
                best = new HandleGuideSnap(rOpp, "∥ ANGLE #" + p.id, p.center, rTip);
            }

            // Tip tangents for ALL protractors (both Edge Arc and Center Angle guides)
            double sightLen = Math.min(12.0, p.radius * 0.5);
            String tanLbl = (p.edgeArc ? "∥ ARC #" : "⊥ ANGLE #") + p.id;
            float st = p.startTangentYaw();
            float stOpp = TrackNode.normalizeYaw(st + 180f);
            float et = p.exitTangentYaw();
            float etOpp = TrackNode.normalizeYaw(et + 180f);
            Vec3d stEnd = bTip.add(VecUtil.fromYaw(sightLen, st));
            Vec3d etEnd = rTip.add(VecUtil.fromYaw(sightLen, et));
            float dt1 = GraphCompiler.angleDelta(rawYaw, st);
            if (dt1 <= bestDiff) {
                bestDiff = dt1;
                best = new HandleGuideSnap(st, tanLbl, bTip, stEnd);
            }
            float dt2 = GraphCompiler.angleDelta(rawYaw, stOpp);
            if (dt2 <= bestDiff) {
                bestDiff = dt2;
                best = new HandleGuideSnap(stOpp, tanLbl, bTip, stEnd);
            }
            float dt3 = GraphCompiler.angleDelta(rawYaw, et);
            if (dt3 <= bestDiff) {
                bestDiff = dt3;
                best = new HandleGuideSnap(et, tanLbl, rTip, etEnd);
            }
            float dt4 = GraphCompiler.angleDelta(rawYaw, etOpp);
            if (dt4 <= bestDiff) {
                bestDiff = dt4;
                best = new HandleGuideSnap(etOpp, tanLbl, rTip, etEnd);
            }

            // Local rim tangent when the rotated node sits directly on this guide's circumference
            double ndx = nodeX - p.center.x;
            double ndz = nodeZ - p.center.z;
            double ndist = Math.hypot(ndx, ndz);
            if (ndist >= 0.5 && Math.abs(ndist - p.radius) <= 0.35) {
                float radYaw = TrackNode.normalizeYaw(VecUtil.toYaw(new Vec3d(ndx, 0.0, ndz)));
                float cTan1 = TrackNode.normalizeYaw(radYaw + 90f);
                float cTan2 = TrackNode.normalizeYaw(radYaw - 90f);
                Vec3d originOnRim = new Vec3d(nodeX, p.center.y, nodeZ);
                Vec3d tEnd1 = originOnRim.add(VecUtil.fromYaw(sightLen, cTan1));
                Vec3d tEnd2 = originOnRim.add(VecUtil.fromYaw(sightLen, cTan2));
                float dc1 = GraphCompiler.angleDelta(rawYaw, cTan1);
                if (dc1 <= bestDiff) {
                    bestDiff = dc1;
                    best = new HandleGuideSnap(cTan1, "⊥ CIRCLE #" + p.id, originOnRim, tEnd1);
                }
                float dc2 = GraphCompiler.angleDelta(rawYaw, cTan2);
                if (dc2 <= bestDiff) {
                    bestDiff = dc2;
                    best = new HandleGuideSnap(cTan2, "⊥ CIRCLE #" + p.id, originOnRim, tEnd2);
                }
            }
        }
        if (best != null) {
            return best;
        }

        // Priority 3: Parallel to existing straight tracks (within 3.0°)
        float bestTrackDiff = 3.0f;
        HandleGuideSnap bestTrack = null;
        for (TrackEdge e : session.getEdges()) {
            if (e.kind != TrackEdge.EdgeKind.STRAIGHT) {
                continue;
            }
            TrackNode a = session.getNode(e.nodeAId);
            TrackNode b = session.getNode(e.nodeBId);
            if (a == null || b == null || Math.hypot(b.pos.x - a.pos.x, b.pos.z - a.pos.z) < 1.0) {
                continue;
            }
            float ty = TrackNode.normalizeYaw(VecUtil.toYaw(b.pos.subtract(a.pos)));
            float tyOpp = TrackNode.normalizeYaw(ty + 180f);
            float d1 = GraphCompiler.angleDelta(rawYaw, ty);
            if (d1 <= bestTrackDiff) {
                bestTrackDiff = d1;
                bestTrack = new HandleGuideSnap(ty, "∥ TRACK", a.pos, b.pos);
            }
            float d2 = GraphCompiler.angleDelta(rawYaw, tyOpp);
            if (d2 <= bestTrackDiff) {
                bestTrackDiff = d2;
                bestTrack = new HandleGuideSnap(tyOpp, "∥ TRACK", a.pos, b.pos);
            }
        }
        if (bestTrack != null) {
            return bestTrack;
        }

        // Priority 4: Shift = 15° increments, otherwise magnetic cardinals & 45° (within 3.0°)
        if (Screen.hasShiftDown()) {
            float snapped = TrackNode.normalizeYaw((float) (Math.round(rawYaw / 15.0) * 15.0));
            return new HandleGuideSnap(snapped, String.format("%.0f°", snapped), null, null);
        }
        float[] magAngles = {0f, 45f, 90f, 135f, 180f, 225f, 270f, 315f};
        float bestMagDiff = 3.0f;
        Float bestMag = null;
        for (float a : magAngles) {
            float d = GraphCompiler.angleDelta(rawYaw, a);
            if (d <= bestMagDiff) {
                bestMagDiff = d;
                bestMag = a;
            }
        }
        if (bestMag != null) {
            String lbl = (bestMag % 90f == 0f) ? "CARDINAL" : "45°";
            return new HandleGuideSnap(bestMag, lbl, null, null);
        }
        return null;
    }

    private void commitAndClose() {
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
        ElevationWarningInfo warn = analyzeElevationWarning(session);
        if (warn != null) {
            Minecraft.getInstance().setScreen(new ElevationWarningScreen(this, warn));
            return;
        }
        executeCommitAndClose();
    }

    @Override
    public void onClose() {
        if (isKeyRotatingHandle) {
            confirmKeyHandleRotate();
        }
        setCursorHiddenForRotate(false);
        StudioGuiScale.restoreVanillaScale(Minecraft.getInstance());
        super.onClose();
    }

    private void executeCommitAndClose() {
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

    private void levelAllAndReturn(double targetY) {
        TrackGraphSession.get().setAllNodesY(targetY);
        lastInspY = Double.NaN;
        lastMultiY = Double.NaN;
        showToast(String.format("Leveled all nodes to Y %.1f — review & Build", targetY));
        Minecraft.getInstance().setScreen(this);
    }

    static class ElevationWarningScreen extends Screen {
        private final TrackMapScreen parent;
        private final ElevationWarningInfo info;
        private int cardX0, cardY0, cardW, cardH;

        ElevationWarningScreen(TrackMapScreen parent, ElevationWarningInfo info) {
            super(Component.literal("Confirm Build"));
            this.parent = parent;
            this.info = info;
        }

        @Override
        public boolean isPauseScreen() {
            return false;
        }

        @Override
        public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            // Rendered directly over the live Track Studio screen in render().
        }

        @Override
        protected void init() {
            super.init();
            StudioGuiScale.applyForScreen(this);
            if (parent.width != this.width || parent.height != this.height) {
                parent.resize(Minecraft.getInstance(), this.width, this.height);
            }
            cardW = 356;
            cardH = 192;
            cardX0 = (this.width - cardW) / 2;
            cardY0 = (this.height - cardH) / 2;

            int btnY = cardY0 + cardH - 27;
            int gap = 6;
            String levelLabel = String.format("Level Y %.0f", info.levelTargetY());
            int wBuild = Math.max(92, this.font.width("Confirm Build") + 16);
            int wLevel = Math.max(88, this.font.width(levelLabel) + 16);
            int wCancel = Math.max(72, this.font.width("Cancel") + 16);
            int totalW = wBuild + gap + wLevel + gap + wCancel;
            int bx = cardX0 + (cardW - totalW) / 2;

            addRenderableWidget(Button.builder(Component.literal("Confirm Build"), b -> parent.executeCommitAndClose())
                    .bounds(bx, btnY, wBuild, 19).build());
            bx += wBuild + gap;
            addRenderableWidget(Button.builder(Component.literal(levelLabel), b -> parent.levelAllAndReturn(info.levelTargetY()))
                    .bounds(bx, btnY, wLevel, 19).build());
            bx += wLevel + gap;
            addRenderableWidget(Button.builder(Component.literal("Cancel"), b -> Minecraft.getInstance().setScreen(parent))
                    .bounds(bx, btnY, wCancel, 19).build());
        }

        @Override
        public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            // Draw live Track Studio underneath, then dim and raise modal layer above it
            parent.render(gg, -1000, -1000, partialTick);
            gg.flush();
            gg.pose().pushPose();
            gg.pose().translate(0, 0, 200.0f);
            gg.fill(0, 0, this.width, this.height, 0x99080B10);

            TrackMapScreen.drawMcPanel(gg, cardX0, cardY0, cardW, cardH);

            // Header
            gg.drawString(this.font, "CONFIRM BUILD", cardX0 + 8, cardY0 + 9, 0xFF55FFFF, false);
            String summary = String.format("Y %.0f → %.0f · %.1f%%", info.minY(), info.maxY(), info.maxGradePct());
            int sumCol = info.maxGradePct() > 4.5 ? 0xFFFF6666 : (info.maxGradePct() > 2.5 ? 0xFFFFB84D : 0xFF88FFAA);
            gg.drawString(this.font, summary, cardX0 + cardW - 8 - this.font.width(summary), cardY0 + 9, sumCol, false);
            TrackMapScreen.drawMcDividerH(gg, cardX0 + 8, cardY0 + 22, cardX0 + cardW - 8);

            // Height-map profile graph
            int plotX0 = cardX0 + 36;
            int plotY0 = cardY0 + 30;
            int plotW = cardW - 44;
            int plotH = 92;
            TrackMapScreen.drawMcSlot(gg, plotX0 - 1, plotY0 - 1, plotW + 2, plotH + 2);
            drawConfirmationProfile(gg, plotX0, plotY0, plotW, plotH);

            // Simple confirmation prompt
            String prompt = info.gradeMode() != TrackGraphSession.GradeMode.OFF
                    ? "Build with this elevation? (" + info.gradeMode().label + " will cut/fill terrain)"
                    : "Build track with this elevation profile?";
            int pCol = info.gradeMode() != TrackGraphSession.GradeMode.OFF ? 0xFFFFB84D : 0xFFD0D8E0;
            int cx = cardX0 + cardW / 2;
            gg.drawString(this.font, prompt, cx - this.font.width(prompt) / 2, cardY0 + 134, pCol, false);

            TrackMapScreen.drawMcDividerH(gg, cardX0 + 8, cardY0 + cardH - 34, cardX0 + cardW - 8);

            super.render(gg, mouseX, mouseY, partialTick);
            gg.pose().popPose();
        }

        private void drawConfirmationProfile(GuiGraphics gg, int plotX0, int plotY0, int plotW, int plotH) {
            List<Vec3d> pts = info.profilePts();
            int n = pts != null ? pts.size() : 0;
            if (n < 2) {
                return;
            }
            double[] cumLen = new double[n];
            double totalLen = 0.0;
            for (int i = 1; i < n; i++) {
                Vec3d a = pts.get(i - 1);
                Vec3d b = pts.get(i);
                totalLen += Math.hypot(b.x - a.x, b.z - a.z);
                cumLen[i] = totalLen;
            }
            if (totalLen < 1e-3) {
                totalLen = Math.max(1.0, info.totalLen());
            }

            MapRegionCache regionCache = MapRegionCache.get();
            int samples = 72;
            double[] trackYs = new double[samples];
            double[] groundYs = new double[samples];
            double minY = Double.POSITIVE_INFINITY;
            double maxY = Double.NEGATIVE_INFINITY;
            int seg = 0;
            for (int i = 0; i < samples; i++) {
                double targetS = (totalLen * i) / (samples - 1);
                while (seg < n - 2 && cumLen[seg + 1] < targetS) {
                    seg++;
                }
                double s0 = cumLen[seg];
                double s1 = cumLen[seg + 1];
                double f = (s1 - s0 > 1e-6) ? Math.max(0.0, Math.min(1.0, (targetS - s0) / (s1 - s0))) : 0.0;
                Vec3d a = pts.get(seg);
                Vec3d b = pts.get(seg + 1);
                double px = a.x + (b.x - a.x) * f;
                double py = a.y + (b.y - a.y) * f;
                double pz = a.z + (b.z - a.z) * f;
                double gy = regionCache.getTrackY((int) Math.floor(px), (int) Math.floor(pz), py);
                trackYs[i] = py;
                groundYs[i] = gy;
                minY = Math.min(minY, Math.min(py, gy));
                maxY = Math.max(maxY, Math.max(py, gy));
            }

            double lo = Math.floor(minY - 2.0);
            double hi = Math.ceil(maxY + 3.0);
            if (hi - lo < 8.0) {
                double mid = (lo + hi) * 0.5;
                lo = Math.floor(mid - 4.0);
                hi = Math.ceil(mid + 4.0);
            }
            double spanY = Math.max(1.0, hi - lo);
            int baseBottom = plotY0 + plotH;

            // Y-axis gridlines & tick labels
            int tickStep = spanY <= 12.0 ? 2 : (spanY <= 30.0 ? 5 : (spanY <= 60.0 ? 10 : 20));
            int firstTick = (int) Math.ceil(lo / tickStep) * tickStep;
            int lastTickY = Integer.MIN_VALUE;
            for (int ty = firstTick; ty <= (int) Math.floor(hi); ty += tickStep) {
                int gy = baseBottom - (int) Math.round(((ty - lo) / spanY) * plotH);
                if (gy < plotY0 || gy > baseBottom) {
                    continue;
                }
                gg.fill(plotX0, gy, plotX0 + plotW, gy + 1, 0x26FFFFFF);
                if (Math.abs(gy - lastTickY) >= 10) {
                    String lbl = String.valueOf(ty);
                    int tw = this.font.width(lbl);
                    int ly = Math.max(plotY0 - 1, Math.min(baseBottom - 7, gy - 3));
                    gg.drawString(this.font, lbl, plotX0 - tw - 3, ly, 0xFFAAAAAA, false);
                    lastTickY = gy;
                }
            }

            // Terrain, CUT (red), FILL (blue), ground line, and yellow track line
            int prevTPix = -1;
            int prevGPix = -1;
            for (int i = 0; i < samples; i++) {
                int sx0 = plotX0 + (i * plotW) / samples;
                int sx1 = Math.max(sx0 + 1, plotX0 + ((i + 1) * plotW) / samples);
                int gPix = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((groundYs[i] - lo) / spanY) * plotH)));
                int tPix = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((trackYs[i] - lo) / spanY) * plotH)));

                gg.fill(sx0, gPix, sx1, baseBottom, 0xFF2E542E);
                if (gPix < tPix) {
                    gg.fill(sx0, gPix, sx1, tPix, 0xAAEE4433);
                } else if (tPix < gPix) {
                    gg.fill(sx0, tPix, sx1, gPix, 0x993388FF);
                }
                gg.fill(sx0, gPix, sx1, Math.min(baseBottom, gPix + 1), 0xFF66BB66);
                if (prevGPix >= 0 && Math.abs(gPix - prevGPix) > 1) {
                    gg.fill(sx0, Math.min(prevGPix, gPix), sx0 + 1, Math.max(prevGPix, gPix), 0xFF66BB66);
                }
                gg.fill(sx0, Math.max(plotY0, tPix - 1), sx1, Math.min(baseBottom, tPix + 1), 0xFFFFEE55);
                if (prevTPix >= 0 && Math.abs(tPix - prevTPix) > 1) {
                    gg.fill(sx0, Math.min(prevTPix, tPix), sx0 + 1, Math.max(prevTPix, tPix), 0xFFFFEE55);
                }
                prevGPix = gPix;
                prevTPix = tPix;
            }

            // Station markers along the confirmed chain
            double[] cumS = info.nodeCumS();
            double[] nodeYs = info.nodeTrackYs();
            double chainLen = Math.max(1.0, info.totalLen());
            if (cumS != null && nodeYs != null) {
                for (int i = 0; i < Math.min(cumS.length, nodeYs.length); i++) {
                    int sx = Math.max(plotX0, Math.min(plotX0 + plotW, plotX0 + (int) Math.round((cumS[i] / chainLen) * plotW)));
                    int sy = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((nodeYs[i] - lo) / spanY) * plotH)));
                    for (int dy = plotY0; dy < baseBottom; dy += 4) {
                        gg.fill(sx, dy, sx + 1, Math.min(baseBottom, dy + 2), 0x44FFFFFF);
                    }
                    gg.fill(sx - 3, sy - 3, sx + 4, sy + 4, 0xFF000000);
                    gg.fill(sx - 2, sy - 2, sx + 3, sy + 3, 0xFF1AD9FF);
                    gg.fill(sx, sy, sx + 1, sy + 1, 0xFFFFFFFF);
                }
            }

            // Compact top-right CUT / FILL legend pill inside plot
            int lx = plotX0 + plotW - 58;
            int ly = plotY0 + 3;
            gg.fill(lx - 2, ly - 1, plotX0 + plotW - 2, ly + 9, 0xAA10141A);
            gg.fill(lx, ly + 1, lx + 5, ly + 6, 0xFFEE4433);
            gg.drawString(this.font, "CUT", lx + 7, ly, 0xFFFF9988, false);
            int lx2 = lx + 28;
            gg.fill(lx2, ly + 1, lx2 + 5, ly + 6, 0xFF3388FF);
            gg.drawString(this.font, "FILL", lx2 + 7, ly, 0xFF88CCFF, false);
        }

        @Override
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                Minecraft.getInstance().setScreen(parent);
                return true;
            }
            // Deliberately do NOT confirm on Enter so double-tapping Enter cannot bypass confirmation.
            return super.keyPressed(keyCode, scanCode, modifiers);
        }
    }

    private double resolvePlacementY(double wx, double wz, TrackGraphSession session) {
        return switch (elevationMode) {
            case FIXED -> getEffectiveFixedY();
            case CHAIN -> {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                yield (sel != null) ? sel.pos.y : sampleSurfaceTrackY(wx, wz);
            }
            case SURFACE -> sampleSurfaceTrackY(wx, wz);
        };
    }

    private double snap(double value) {
        if (gridStep <= 0.0) {
            return value;
        }
        if (gridStep == 1.0) {
            return Math.floor(value) + 0.5;
        }
        if (gridStep == 0.5) {
            return Math.round(value * 2.0) / 2.0;
        }
        return Math.round(value / gridStep) * gridStep + 0.5;
    }

    private double dirToScreenX(double dx, double dz) {
        return switch (mapQuarterTurns) {
            case 1 -> dz;
            case 2 -> -dx;
            case 3 -> -dz;
            default -> dx;
        };
    }

    private double dirToScreenY(double dx, double dz) {
        return switch (mapQuarterTurns) {
            case 1 -> -dx;
            case 2 -> -dz;
            case 3 -> dx;
            default -> dz;
        };
    }

    private double worldToScreenX(double wx, double wz) {
        double dx = wx - viewCenterX;
        double dz = wz - viewCenterZ;
        double midX = this.width / 2.0;
        return midX + dirToScreenX(dx, dz) * pixelsPerBlock;
    }

    private double worldToScreenY(double wx, double wz) {
        double dx = wx - viewCenterX;
        double dz = wz - viewCenterZ;
        double midY = TOP_BAR_H + (this.height - TOP_BAR_H - BOTTOM_BAR_H) / 2.0;
        return midY + dirToScreenY(dx, dz) * pixelsPerBlock;
    }

    private double screenToWorldX(double sx, double sy) {
        double midY = TOP_BAR_H + (this.height - TOP_BAR_H - BOTTOM_BAR_H) / 2.0;
        double px = (sx - this.width / 2.0) / pixelsPerBlock;
        double py = (sy - midY) / pixelsPerBlock;
        return switch (mapQuarterTurns) {
            case 1 -> viewCenterX - py;
            case 2 -> viewCenterX - px;
            case 3 -> viewCenterX + py;
            default -> viewCenterX + px;
        };
    }

    private double screenToWorldZ(double sx, double sy) {
        double midY = TOP_BAR_H + (this.height - TOP_BAR_H - BOTTOM_BAR_H) / 2.0;
        double px = (sx - this.width / 2.0) / pixelsPerBlock;
        double py = (sy - midY) / pixelsPerBlock;
        return switch (mapQuarterTurns) {
            case 1 -> viewCenterZ + px;
            case 2 -> viewCenterZ - py;
            case 3 -> viewCenterZ - px;
            default -> viewCenterZ + py;
        };
    }
}
