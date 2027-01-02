package irstudio.core.graph;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.rail.IRailAdapter;
import irstudio.core.adapters.rail.IRailSettings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Client-side session holding the active in-world track graph being edited.
 * Shared between the 3D wand mode and the 2D top-down Track Map mode.
 */
public class TrackGraphSession {
    public static final int MAX_EDGES = 256;
    private static final int MAX_UNDO = 50;

    private static TrackGraphSession instance;
    private static IMathAdapter defaultMath;
    private static IRailAdapter defaultRail;

    private final IMathAdapter math;
    private final IRailAdapter rail;

    public TrackGraphSession(IMathAdapter math, IRailAdapter rail) {
        this.math = Objects.requireNonNull(math, "math");
        this.rail = Objects.requireNonNull(rail, "rail");
        this.baseSettings = this.rail.defaultSettings();
    }

    public static void init(IMathAdapter math, IRailAdapter rail) {
        defaultMath = Objects.requireNonNull(math, "math");
        defaultRail = Objects.requireNonNull(rail, "rail");
    }

    public IMathAdapter math() {
        return math;
    }

    public IRailAdapter rail() {
        return rail;
    }

    private final Map<Integer, TrackNode> nodes = new LinkedHashMap<>();
    private final Map<Integer, TrackEdge> edges = new LinkedHashMap<>();
    private final ArrayDeque<SessionSnapshot> undoStack = new ArrayDeque<>();
    private final ArrayDeque<SessionSnapshot> redoStack = new ArrayDeque<>();

    private static final class NodeSnap {
        private final int id;
        private final IVec3d pos;
        private final float yaw;
        private final TrackNode.NodeKind kind;
        private final boolean yawManuallySet;

        private NodeSnap(int id, IVec3d pos, float yaw, TrackNode.NodeKind kind, boolean yawManuallySet) {
            this.id = id;
            this.pos = pos;
            this.yaw = yaw;
            this.kind = kind;
            this.yawManuallySet = yawManuallySet;
        }

        private int id() {
            return id;
        }

        private IVec3d pos() {
            return pos;
        }

        private float yaw() {
            return yaw;
        }

        private TrackNode.NodeKind kind() {
            return kind;
        }

        private boolean yawManuallySet() {
            return yawManuallySet;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof NodeSnap)) return false;
            NodeSnap that = (NodeSnap) o;
            return id == that.id
                    && Float.compare(that.yaw, yaw) == 0
                    && yawManuallySet == that.yawManuallySet
                    && Objects.equals(pos, that.pos)
                    && Objects.equals(kind, that.kind);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, pos, yaw, kind, yawManuallySet);
        }

        @Override
        public String toString() {
            return "NodeSnap[id=" + id
                    + ", pos=" + pos
                    + ", yaw=" + yaw
                    + ", kind=" + kind
                    + ", yawManuallySet=" + yawManuallySet + "]";
        }
    }

    private static final class EdgeSnap {
        private final int id;
        private final int nodeAId;
        private final int nodeBId;
        private final double handleLenA;
        private final double handleLenB;
        private final TrackEdge.EdgeKind kind;
        private final boolean isSwitchMain;
        private final int portA;
        private final int portB;

        private EdgeSnap(int id, int nodeAId, int nodeBId, double handleLenA, double handleLenB,
                         TrackEdge.EdgeKind kind, boolean isSwitchMain, int portA, int portB) {
            this.id = id;
            this.nodeAId = nodeAId;
            this.nodeBId = nodeBId;
            this.handleLenA = handleLenA;
            this.handleLenB = handleLenB;
            this.kind = kind;
            this.isSwitchMain = isSwitchMain;
            this.portA = portA;
            this.portB = portB;
        }

        private int id() {
            return id;
        }

        private int nodeAId() {
            return nodeAId;
        }

        private int nodeBId() {
            return nodeBId;
        }

        private double handleLenA() {
            return handleLenA;
        }

        private double handleLenB() {
            return handleLenB;
        }

        private TrackEdge.EdgeKind kind() {
            return kind;
        }

        private boolean isSwitchMain() {
            return isSwitchMain;
        }

        private int portA() {
            return portA;
        }

        private int portB() {
            return portB;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EdgeSnap)) return false;
            EdgeSnap that = (EdgeSnap) o;
            return id == that.id
                    && nodeAId == that.nodeAId
                    && nodeBId == that.nodeBId
                    && Double.compare(that.handleLenA, handleLenA) == 0
                    && Double.compare(that.handleLenB, handleLenB) == 0
                    && isSwitchMain == that.isSwitchMain
                    && portA == that.portA
                    && portB == that.portB
                    && Objects.equals(kind, that.kind);
        }

        @Override
        public int hashCode() {
            return Objects.hash(id, nodeAId, nodeBId, handleLenA, handleLenB, kind, isSwitchMain, portA, portB);
        }

        @Override
        public String toString() {
            return "EdgeSnap[id=" + id
                    + ", nodeAId=" + nodeAId
                    + ", nodeBId=" + nodeBId
                    + ", handleLenA=" + handleLenA
                    + ", handleLenB=" + handleLenB
                    + ", kind=" + kind
                    + ", isSwitchMain=" + isSwitchMain
                    + ", portA=" + portA
                    + ", portB=" + portB + "]";
        }
    }

    private static final class SessionSnapshot {
        private final List<NodeSnap> nodes;
        private final List<EdgeSnap> edges;
        private final int nextNodeId;
        private final int nextEdgeId;
        private final Integer selectedNodeId;
        private final List<Integer> selectedNodeIds;
        private final boolean branchingFromSwitch;

        private SessionSnapshot(List<NodeSnap> nodes, List<EdgeSnap> edges,
                                int nextNodeId, int nextEdgeId,
                                Integer selectedNodeId, List<Integer> selectedNodeIds,
                                boolean branchingFromSwitch) {
            this.nodes = nodes;
            this.edges = edges;
            this.nextNodeId = nextNodeId;
            this.nextEdgeId = nextEdgeId;
            this.selectedNodeId = selectedNodeId;
            this.selectedNodeIds = selectedNodeIds;
            this.branchingFromSwitch = branchingFromSwitch;
        }

        private List<NodeSnap> nodes() {
            return nodes;
        }

        private List<EdgeSnap> edges() {
            return edges;
        }

        private int nextNodeId() {
            return nextNodeId;
        }

        private int nextEdgeId() {
            return nextEdgeId;
        }

        private Integer selectedNodeId() {
            return selectedNodeId;
        }

        private List<Integer> selectedNodeIds() {
            return selectedNodeIds;
        }

        private boolean branchingFromSwitch() {
            return branchingFromSwitch;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SessionSnapshot)) return false;
            SessionSnapshot that = (SessionSnapshot) o;
            return nextNodeId == that.nextNodeId
                    && nextEdgeId == that.nextEdgeId
                    && branchingFromSwitch == that.branchingFromSwitch
                    && Objects.equals(nodes, that.nodes)
                    && Objects.equals(edges, that.edges)
                    && Objects.equals(selectedNodeId, that.selectedNodeId)
                    && Objects.equals(selectedNodeIds, that.selectedNodeIds);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodes, edges, nextNodeId, nextEdgeId, selectedNodeId, selectedNodeIds, branchingFromSwitch);
        }

        @Override
        public String toString() {
            return "SessionSnapshot[nodes=" + nodes
                    + ", edges=" + edges
                    + ", nextNodeId=" + nextNodeId
                    + ", nextEdgeId=" + nextEdgeId
                    + ", selectedNodeId=" + selectedNodeId
                    + ", selectedNodeIds=" + selectedNodeIds
                    + ", branchingFromSwitch=" + branchingFromSwitch + "]";
        }
    }

    private static final class ClipboardNode {
        private final int origId;
        private final IVec3d relPos;
        private final float yaw;
        private final TrackNode.NodeKind kind;
        private final boolean yawManuallySet;

        private ClipboardNode(int origId, IVec3d relPos, float yaw, TrackNode.NodeKind kind, boolean yawManuallySet) {
            this.origId = origId;
            this.relPos = relPos;
            this.yaw = yaw;
            this.kind = kind;
            this.yawManuallySet = yawManuallySet;
        }

        private int origId() {
            return origId;
        }

        private IVec3d relPos() {
            return relPos;
        }

        private float yaw() {
            return yaw;
        }

        private TrackNode.NodeKind kind() {
            return kind;
        }

        private boolean yawManuallySet() {
            return yawManuallySet;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ClipboardNode)) return false;
            ClipboardNode that = (ClipboardNode) o;
            return origId == that.origId
                    && Float.compare(that.yaw, yaw) == 0
                    && yawManuallySet == that.yawManuallySet
                    && Objects.equals(relPos, that.relPos)
                    && Objects.equals(kind, that.kind);
        }

        @Override
        public int hashCode() {
            return Objects.hash(origId, relPos, yaw, kind, yawManuallySet);
        }

        @Override
        public String toString() {
            return "ClipboardNode[origId=" + origId
                    + ", relPos=" + relPos
                    + ", yaw=" + yaw
                    + ", kind=" + kind
                    + ", yawManuallySet=" + yawManuallySet + "]";
        }
    }

    private static final class ClipboardEdge {
        private final int origA;
        private final int origB;
        private final double handleLenA;
        private final double handleLenB;
        private final TrackEdge.EdgeKind kind;
        private final boolean isSwitchMain;
        private final int portA;
        private final int portB;

        private ClipboardEdge(int origA, int origB, double handleLenA, double handleLenB,
                              TrackEdge.EdgeKind kind, boolean isSwitchMain, int portA, int portB) {
            this.origA = origA;
            this.origB = origB;
            this.handleLenA = handleLenA;
            this.handleLenB = handleLenB;
            this.kind = kind;
            this.isSwitchMain = isSwitchMain;
            this.portA = portA;
            this.portB = portB;
        }

        private int origA() {
            return origA;
        }

        private int origB() {
            return origB;
        }

        private double handleLenA() {
            return handleLenA;
        }

        private double handleLenB() {
            return handleLenB;
        }

        private TrackEdge.EdgeKind kind() {
            return kind;
        }

        private boolean isSwitchMain() {
            return isSwitchMain;
        }

        private int portA() {
            return portA;
        }

        private int portB() {
            return portB;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ClipboardEdge)) return false;
            ClipboardEdge that = (ClipboardEdge) o;
            return origA == that.origA
                    && origB == that.origB
                    && Double.compare(that.handleLenA, handleLenA) == 0
                    && Double.compare(that.handleLenB, handleLenB) == 0
                    && isSwitchMain == that.isSwitchMain
                    && portA == that.portA
                    && portB == that.portB
                    && Objects.equals(kind, that.kind);
        }

        @Override
        public int hashCode() {
            return Objects.hash(origA, origB, handleLenA, handleLenB, kind, isSwitchMain, portA, portB);
        }

        @Override
        public String toString() {
            return "ClipboardEdge[origA=" + origA
                    + ", origB=" + origB
                    + ", handleLenA=" + handleLenA
                    + ", handleLenB=" + handleLenB
                    + ", kind=" + kind
                    + ", isSwitchMain=" + isSwitchMain
                    + ", portA=" + portA
                    + ", portB=" + portB + "]";
        }
    }

    private static final class GraphClipboard {
        private final List<ClipboardNode> nodes;
        private final List<ClipboardEdge> edges;
        private final IVec3d originCentroid;

        private GraphClipboard(List<ClipboardNode> nodes, List<ClipboardEdge> edges, IVec3d originCentroid) {
            this.nodes = nodes;
            this.edges = edges;
            this.originCentroid = originCentroid;
        }

        private List<ClipboardNode> nodes() {
            return nodes;
        }

        private List<ClipboardEdge> edges() {
            return edges;
        }

        private IVec3d originCentroid() {
            return originCentroid;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof GraphClipboard)) return false;
            GraphClipboard that = (GraphClipboard) o;
            return Objects.equals(nodes, that.nodes)
                    && Objects.equals(edges, that.edges)
                    && Objects.equals(originCentroid, that.originCentroid);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodes, edges, originCentroid);
        }

        @Override
        public String toString() {
            return "GraphClipboard[nodes=" + nodes
                    + ", edges=" + edges
                    + ", originCentroid=" + originCentroid + "]";
        }
    }

    public static final class PasteResult {
        private final int nodesPasted;
        private final int edgesPasted;
        private final boolean edgeLimitHit;

        public PasteResult(int nodesPasted, int edgesPasted, boolean edgeLimitHit) {
            this.nodesPasted = nodesPasted;
            this.edgesPasted = edgesPasted;
            this.edgeLimitHit = edgeLimitHit;
        }

        public int nodesPasted() {
            return nodesPasted;
        }

        public int edgesPasted() {
            return edgesPasted;
        }

        public boolean edgeLimitHit() {
            return edgeLimitHit;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PasteResult)) return false;
            PasteResult that = (PasteResult) o;
            return nodesPasted == that.nodesPasted
                    && edgesPasted == that.edgesPasted
                    && edgeLimitHit == that.edgeLimitHit;
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodesPasted, edgesPasted, edgeLimitHit);
        }

        @Override
        public String toString() {
            return "PasteResult[nodesPasted=" + nodesPasted
                    + ", edgesPasted=" + edgesPasted
                    + ", edgeLimitHit=" + edgeLimitHit + "]";
        }
    }

    private static GraphClipboard clipboard = null;

    private int nextNodeId = 1;
    private int nextEdgeId = 1;

    private Integer selectedNodeId = null;
    private final Set<Integer> selectedNodeIds = new LinkedHashSet<>();
    private Integer grabbedNodeId = null;
    private boolean branchingFromSwitch = false;
    private boolean arcAssist = true;
    private GradeMode gradeMode = GradeMode.OFF;
    private IRailSettings baseSettings;
    private long commitInFlightUntilMs = 0L;
    private IVec3i lastBlockedOrigin = null;

    public boolean isCommitInFlight() {
        return System.currentTimeMillis() < commitInFlightUntilMs;
    }

    public void setCommitInFlight(boolean inFlight) {
        this.commitInFlightUntilMs = inFlight ? (System.currentTimeMillis() + 30_000L) : 0L;
    }

    public IVec3i getLastBlockedOrigin() {
        return lastBlockedOrigin;
    }

    public void setLastBlockedOrigin(IVec3i pos) {
        this.lastBlockedOrigin = pos;
    }

    public enum GradeMode {
        OFF("Grade OFF", 0.0, 0),
        SLOPE_1_1("Grade 1:1", 1.0, 22),
        SLOPE_1_2("Grade 1:2", 2.0, 30);

        public final String label;
        public final double slopeRatio;
        public final int maxSlopeReach;

        GradeMode(String label, double slopeRatio, int maxSlopeReach) {
            this.label = label;
            this.slopeRatio = slopeRatio;
            this.maxSlopeReach = maxSlopeReach;
        }

        public GradeMode next() {
            GradeMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }

        public static GradeMode fromOrdinal(int ord) {
            GradeMode[] vals = values();
            return (ord >= 0 && ord < vals.length) ? vals[ord] : OFF;
        }
    }

    public GradeMode getGradeMode() {
        return gradeMode;
    }

    public void setGradeMode(GradeMode mode) {
        this.gradeMode = (mode != null) ? mode : GradeMode.OFF;
    }

    public GradeMode cycleGradeMode() {
        this.gradeMode = this.gradeMode.next();
        return this.gradeMode;
    }

    public static final class ArcSolution {
        private final float endYaw;
        private final double handleLen;
        private final double radius;
        private final double sweepDeg;
        private final IVec3d center;

        public ArcSolution(float endYaw, double handleLen, double radius, double sweepDeg, IVec3d center) {
            this.endYaw = endYaw;
            this.handleLen = handleLen;
            this.radius = radius;
            this.sweepDeg = sweepDeg;
            this.center = center;
        }

        public float endYaw() {
            return endYaw;
        }

        public double handleLen() {
            return handleLen;
        }

        public double radius() {
            return radius;
        }

        public double sweepDeg() {
            return sweepDeg;
        }

        public IVec3d center() {
            return center;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ArcSolution)) return false;
            ArcSolution that = (ArcSolution) o;
            return Float.compare(that.endYaw, endYaw) == 0
                    && Double.compare(that.handleLen, handleLen) == 0
                    && Double.compare(that.radius, radius) == 0
                    && Double.compare(that.sweepDeg, sweepDeg) == 0
                    && Objects.equals(center, that.center);
        }

        @Override
        public int hashCode() {
            return Objects.hash(endYaw, handleLen, radius, sweepDeg, center);
        }

        @Override
        public String toString() {
            return "ArcSolution[endYaw=" + endYaw
                    + ", handleLen=" + handleLen
                    + ", radius=" + radius
                    + ", sweepDeg=" + sweepDeg
                    + ", center=" + center + "]";
        }
    }

    public static final class ThreePointArcSolution {
        private final IVec3d center;
        private final double radius;
        private final double sweepDeg;
        private final float startYaw;
        private final float midYaw;
        private final float endYaw;
        private final IVec3d midPos;
        private final double singleHandleLen;
        private final double splitHandleLen;
        private final boolean needsSplit;

        public ThreePointArcSolution(
                IVec3d center, double radius, double sweepDeg,
                float startYaw, float midYaw, float endYaw,
                IVec3d midPos, double singleHandleLen, double splitHandleLen, boolean needsSplit
        ) {
            this.center = center;
            this.radius = radius;
            this.sweepDeg = sweepDeg;
            this.startYaw = startYaw;
            this.midYaw = midYaw;
            this.endYaw = endYaw;
            this.midPos = midPos;
            this.singleHandleLen = singleHandleLen;
            this.splitHandleLen = splitHandleLen;
            this.needsSplit = needsSplit;
        }

        public IVec3d center() {
            return center;
        }

        public double radius() {
            return radius;
        }

        public double sweepDeg() {
            return sweepDeg;
        }

        public float startYaw() {
            return startYaw;
        }

        public float midYaw() {
            return midYaw;
        }

        public float endYaw() {
            return endYaw;
        }

        public IVec3d midPos() {
            return midPos;
        }

        public double singleHandleLen() {
            return singleHandleLen;
        }

        public double splitHandleLen() {
            return splitHandleLen;
        }

        public boolean needsSplit() {
            return needsSplit;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ThreePointArcSolution)) return false;
            ThreePointArcSolution that = (ThreePointArcSolution) o;
            return Double.compare(that.radius, radius) == 0
                    && Double.compare(that.sweepDeg, sweepDeg) == 0
                    && Float.compare(that.startYaw, startYaw) == 0
                    && Float.compare(that.midYaw, midYaw) == 0
                    && Float.compare(that.endYaw, endYaw) == 0
                    && Double.compare(that.singleHandleLen, singleHandleLen) == 0
                    && Double.compare(that.splitHandleLen, splitHandleLen) == 0
                    && needsSplit == that.needsSplit
                    && Objects.equals(center, that.center)
                    && Objects.equals(midPos, that.midPos);
        }

        @Override
        public int hashCode() {
            return Objects.hash(center, radius, sweepDeg, startYaw, midYaw, endYaw, midPos, singleHandleLen, splitHandleLen, needsSplit);
        }

        @Override
        public String toString() {
            return "ThreePointArcSolution[center=" + center
                    + ", radius=" + radius
                    + ", sweepDeg=" + sweepDeg
                    + ", startYaw=" + startYaw
                    + ", midYaw=" + midYaw
                    + ", endYaw=" + endYaw
                    + ", midPos=" + midPos
                    + ", singleHandleLen=" + singleHandleLen
                    + ", splitHandleLen=" + splitHandleLen
                    + ", needsSplit=" + needsSplit + "]";
        }
    }

    private static double ccwDelta(double from, double to) {
        double twoPi = Math.PI * 2.0;
        return ((to - from) % twoPi + twoPi) % twoPi;
    }

    /**
     * Exact 3-point circular arc solver through start (a), bulge point (m), and end (b) in XZ.
     * Returns null when nearly collinear, degenerate, or outside valid radius/sweep bounds.
     */
    public static ThreePointArcSolution solveThreePointArc(IMathAdapter math, IVec3d a, IVec3d m, IVec3d b) {
        double x1 = a.x(), z1 = a.z();
        double x2 = m.x(), z2 = m.z();
        double x3 = b.x(), z3 = b.z();
        double d = 2.0 * (x1 * (z2 - z3) + x2 * (z3 - z1) + x3 * (z1 - z2));
        if (Math.abs(d) < 1e-4) {
            return null;
        }
        double s1 = x1 * x1 + z1 * z1;
        double s2 = x2 * x2 + z2 * z2;
        double s3 = x3 * x3 + z3 * z3;
        double cx = (s1 * (z2 - z3) + s2 * (z3 - z1) + s3 * (z1 - z2)) / d;
        double cz = (s1 * (x3 - x2) + s2 * (x1 - x3) + s3 * (x2 - x1)) / d;
        double radius = Math.hypot(x1 - cx, z1 - cz);
        if (!Double.isFinite(radius) || radius < 2.0 || radius > 5000.0) {
            return null;
        }

        double angA = Math.atan2(z1 - cz, x1 - cx);
        double angM = Math.atan2(z2 - cz, x2 - cx);
        double angB = Math.atan2(z3 - cz, x3 - cx);

        double sweepRad;
        double sign;
        if (ccwDelta(angA, angM) < ccwDelta(angA, angB)) {
            sweepRad = ccwDelta(angA, angB);
            sign = 1.0;
        } else {
            sweepRad = -ccwDelta(angB, angA);
            sign = -1.0;
        }

        double absDeg = Math.abs(Math.toDegrees(sweepRad));
        if (absDeg < 2.0 || absDeg > 300.0) {
            return null;
        }

        double midAng = angA + sweepRad * 0.5;
        double midX = cx + radius * Math.cos(midAng);
        double midZ = cz + radius * Math.sin(midAng);
        IVec3d midPos = math.vec3d(midX, (a.y() + b.y()) * 0.5, midZ);
        IVec3d center = math.vec3d(cx, (a.y() + b.y()) * 0.5, cz);

        float startYaw = math.toYaw(math.vec3d(-sign * (z1 - cz), 0.0, sign * (x1 - cx)));
        float midYaw = math.toYaw(math.vec3d(-sign * (midZ - cz), 0.0, sign * (midX - cx)));
        float endYaw = math.toYaw(math.vec3d(-sign * (z3 - cz), 0.0, sign * (x3 - cx)));

        double absRad = Math.abs(sweepRad);
        double singleHandleLen = Math.max(1.0, (4.0 / 3.0) * radius * Math.tan(absRad / 4.0));
        double splitHandleLen = Math.max(1.0, (4.0 / 3.0) * radius * Math.tan(absRad / 8.0));
        boolean needsSplit = absDeg > 120.0;

        return new ThreePointArcSolution(
                center, radius, absDeg, startYaw, midYaw, endYaw,
                midPos, singleHandleLen, splitHandleLen, needsSplit
        );
    }

    public boolean isArcAssist() {
        return arcAssist;
    }

    public void setArcAssist(boolean enabled) {
        this.arcAssist = enabled;
    }

    /**
     * Exact constant-radius circular arc solver from (startPos, startYaw) to endPos.
     * Returns null when nearly collinear or beyond a crisp semicircular sweep.
     */
    public static ArcSolution solveCircularArc(IMathAdapter math, IVec3d startPos, float startYaw, IVec3d endPos) {
        IVec3d delta = endPos.subtract(startPos);
        double dist = Math.hypot(delta.x(), delta.z());
        if (dist < 1.0) {
            return null;
        }
        float chordYaw = math.toYaw(delta);
        double alphaDeg = ((chordYaw - startYaw + 540.0) % 360.0) - 180.0;
        double absAlpha = Math.abs(alphaDeg);
        if (absAlpha < 1.5 || absAlpha > 82.0) {
            return null;
        }
        double alphaRad = Math.toRadians(absAlpha);
        double radius = dist / (2.0 * Math.sin(alphaRad));
        double thetaRad = 2.0 * alphaRad;
        double handleLen = (4.0 / 3.0) * radius * Math.tan(thetaRad / 4.0);
        float endYaw = TrackNode.normalizeYaw((float) (startYaw + 2.0 * alphaDeg));
        float perpYaw = TrackNode.normalizeYaw(startYaw + (alphaDeg > 0.0 ? 90f : -90f));
        IVec3d center = startPos.add(math.fromYaw(radius, perpYaw));
        IVec3d oppCenter = startPos.add(math.fromYaw(radius, TrackNode.normalizeYaw(perpYaw + 180f)));
        if (oppCenter.distanceTo(endPos) < center.distanceTo(endPos)) {
            center = oppCenter;
        }
        return new ArcSolution(endYaw, Math.max(1.0, handleLen), radius, 2.0 * absAlpha, center);
    }

    /**
     * Fits a constant-radius circular arc to the CUSTOM edge attached to selectedNodeId.
     */
    public boolean fitArcToSelectedEdge() {
        if (selectedNodeId == null) {
            return false;
        }
        TrackEdge target = null;
        for (TrackEdge e : edges.values()) {
            if (e.kind == TrackEdge.EdgeKind.CUSTOM && (e.nodeAId == selectedNodeId || e.nodeBId == selectedNodeId)) {
                target = e;
                break;
            }
        }
        if (target == null) {
            return false;
        }
        TrackNode a = nodes.get(target.nodeAId);
        TrackNode b = nodes.get(target.nodeBId);
        if (a == null || b == null) {
            return false;
        }
        float depYawA = target.departureYawAtA(a);
        ArcSolution arc = solveCircularArc(math, a.pos, depYawA, b.pos);
        if (arc == null) {
            return false;
        }
        pushUndoSnapshot();
        b.yaw = (target.portB < 0) ? arc.endYaw() : TrackNode.normalizeYaw(arc.endYaw() + 180f);
        b.yawManuallySet = true;
        target.handleLenA = arc.handleLen();
        target.handleLenB = arc.handleLen();
        markConnectedEdgesDirty(a.id);
        markConnectedEdgesDirty(b.id);
        return true;
    }

    private boolean cacheDirty = true;
    private long geometryVersion = 1L;
    private List<CompiledPiece> cachedCompiled = Collections.emptyList();

    public long getGeometryVersion() {
        return geometryVersion;
    }

    private void markDirty() {
        this.cacheDirty = true;
        this.geometryVersion++;
        this.lastBlockedOrigin = null;
    }

    public static TrackGraphSession get() {
        if (instance == null) {
            if (defaultMath == null || defaultRail == null) {
                throw new IllegalStateException("TrackGraphSession not initialized with IMathAdapter and IRailAdapter");
            }
            instance = new TrackGraphSession(defaultMath, defaultRail);
        }
        return instance;
    }

    public static final class EdgeHit {
        private final TrackEdge edge;
        private final IVec3d projectedPos;
        private final float edgeYaw;

        public EdgeHit(TrackEdge edge, IVec3d projectedPos, float edgeYaw) {
            this.edge = edge;
            this.projectedPos = projectedPos;
            this.edgeYaw = edgeYaw;
        }

        public TrackEdge edge() {
            return edge;
        }

        public IVec3d projectedPos() {
            return projectedPos;
        }

        public float edgeYaw() {
            return edgeYaw;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EdgeHit)) return false;
            EdgeHit that = (EdgeHit) o;
            return Float.compare(that.edgeYaw, edgeYaw) == 0
                    && Objects.equals(edge, that.edge)
                    && Objects.equals(projectedPos, that.projectedPos);
        }

        @Override
        public int hashCode() {
            return Objects.hash(edge, projectedPos, edgeYaw);
        }

        @Override
        public String toString() {
            return "EdgeHit[edge=" + edge
                    + ", projectedPos=" + projectedPos
                    + ", edgeYaw=" + edgeYaw + "]";
        }
    }

    public static final class CurveHit {
        private final TrackEdge edge;
        private final double t;
        private final IVec3d projectedPos;
        private final float tangentYaw;

        public CurveHit(TrackEdge edge, double t, IVec3d projectedPos, float tangentYaw) {
            this.edge = edge;
            this.t = t;
            this.projectedPos = projectedPos;
            this.tangentYaw = tangentYaw;
        }

        public TrackEdge edge() {
            return edge;
        }

        public double t() {
            return t;
        }

        public IVec3d projectedPos() {
            return projectedPos;
        }

        public float tangentYaw() {
            return tangentYaw;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CurveHit)) return false;
            CurveHit that = (CurveHit) o;
            return Double.compare(that.t, t) == 0
                    && Float.compare(that.tangentYaw, tangentYaw) == 0
                    && Objects.equals(edge, that.edge)
                    && Objects.equals(projectedPos, that.projectedPos);
        }

        @Override
        public int hashCode() {
            return Objects.hash(edge, t, projectedPos, tangentYaw);
        }

        @Override
        public String toString() {
            return "CurveHit[edge=" + edge
                    + ", t=" + t
                    + ", projectedPos=" + projectedPos
                    + ", tangentYaw=" + tangentYaw + "]";
        }
    }

    public static final class HandleHit {
        private final TrackEdge edge;
        private final boolean isStart;
        private final IVec3d handlePos;

        public HandleHit(TrackEdge edge, boolean isStart, IVec3d handlePos) {
            this.edge = edge;
            this.isStart = isStart;
            this.handlePos = handlePos;
        }

        public TrackEdge edge() {
            return edge;
        }

        public boolean isStart() {
            return isStart;
        }

        public IVec3d handlePos() {
            return handlePos;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HandleHit)) return false;
            HandleHit that = (HandleHit) o;
            return isStart == that.isStart
                    && Objects.equals(edge, that.edge)
                    && Objects.equals(handlePos, that.handlePos);
        }

        @Override
        public int hashCode() {
            return Objects.hash(edge, isStart, handlePos);
        }

        @Override
        public String toString() {
            return "HandleHit[edge=" + edge
                    + ", isStart=" + isStart
                    + ", handlePos=" + handlePos + "]";
        }
    }

    public IRailSettings getBaseSettings() {
        return baseSettings;
    }

    public void setBaseSettings(IRailSettings settings) {
        this.baseSettings = settings;
        markAllDirty();
    }

    public int getNodeCount() {
        return nodes.size();
    }

    public int getEdgeCount() {
        return edges.size();
    }

    public int getSwitchCount() {
        int count = 0;
        for (TrackNode node : nodes.values()) {
            if (node.kind == TrackNode.NodeKind.SWITCH_ROOT) {
                count++;
            }
        }
        return count;
    }

    public Collection<TrackNode> getNodes() {
        return Collections.unmodifiableCollection(nodes.values());
    }

    public Collection<TrackEdge> getEdges() {
        return Collections.unmodifiableCollection(edges.values());
    }

    public TrackNode getNode(Integer id) {
        return id == null ? null : nodes.get(id);
    }

    public Integer getSelectedNodeId() {
        return selectedNodeId;
    }

    private void setSingleSelection(Integer id) {
        selectedNodeIds.clear();
        if (id != null && nodes.containsKey(id)) {
            selectedNodeId = id;
            selectedNodeIds.add(id);
        } else {
            selectedNodeId = null;
        }
    }

    public void setSelectedNodeId(Integer id) {
        setSingleSelection(id);
        this.branchingFromSwitch = (selectedNodeId != null && nodes.get(selectedNodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
    }

    public Set<Integer> getSelectedNodeIds() {
        return Collections.unmodifiableSet(selectedNodeIds);
    }

    public boolean isNodeSelected(int nodeId) {
        return selectedNodeIds.contains(nodeId);
    }

    public int getSelectedCount() {
        return selectedNodeIds.size();
    }

    public boolean hasMultiSelection() {
        return selectedNodeIds.size() > 1;
    }

    public boolean hasClipboard() {
        return clipboard != null && !clipboard.nodes().isEmpty();
    }

    public int getClipboardNodeCount() {
        return clipboard == null ? 0 : clipboard.nodes().size();
    }

    public void setSelectedNodeIds(Collection<Integer> ids) {
        selectedNodeIds.clear();
        Integer last = null;
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null && nodes.containsKey(id)) {
                    selectedNodeIds.add(id);
                    last = id;
                }
            }
        }
        selectedNodeId = last;
        branchingFromSwitch = (selectedNodeIds.size() == 1 && selectedNodeId != null
                && nodes.get(selectedNodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
    }

    public void addSelectedNodeIds(Collection<Integer> ids) {
        Integer last = selectedNodeId;
        if (ids != null) {
            for (Integer id : ids) {
                if (id != null && nodes.containsKey(id)) {
                    if (selectedNodeIds.add(id)) {
                        last = id;
                    }
                }
            }
        }
        selectedNodeId = last;
        branchingFromSwitch = (selectedNodeIds.size() == 1 && selectedNodeId != null
                && nodes.get(selectedNodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
    }

    public void toggleNodeSelection(int id) {
        if (!nodes.containsKey(id)) {
            return;
        }
        if (selectedNodeIds.remove(id)) {
            Integer last = null;
            for (Integer remaining : selectedNodeIds) {
                last = remaining;
            }
            selectedNodeId = last;
        } else {
            selectedNodeIds.add(id);
            selectedNodeId = id;
        }
        branchingFromSwitch = (selectedNodeIds.size() == 1 && selectedNodeId != null
                && nodes.get(selectedNodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
    }

    public void selectAll() {
        setSelectedNodeIds(nodes.keySet());
    }

    public int selectConnectedComponent(int startNodeId) {
        if (!nodes.containsKey(startNodeId)) {
            return 0;
        }
        Set<Integer> comp = new LinkedHashSet<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(startNodeId);
        comp.add(startNodeId);
        while (!queue.isEmpty()) {
            int curr = queue.poll();
            for (TrackEdge e : edges.values()) {
                if (e.nodeAId == curr && comp.add(e.nodeBId)) {
                    queue.add(e.nodeBId);
                } else if (e.nodeBId == curr && comp.add(e.nodeAId)) {
                    queue.add(e.nodeAId);
                }
            }
        }
        setSelectedNodeIds(comp);
        selectedNodeId = startNodeId;
        branchingFromSwitch = (selectedNodeIds.size() == 1
                && nodes.get(startNodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
        return comp.size();
    }

    public int countSelectedInternalEdges() {
        if (selectedNodeIds.size() < 2) {
            return 0;
        }
        int count = 0;
        for (TrackEdge e : edges.values()) {
            if (selectedNodeIds.contains(e.nodeAId) && selectedNodeIds.contains(e.nodeBId)) {
                count++;
            }
        }
        return count;
    }

    public Map<Integer, IVec3d> captureSelectedPositions() {
        Map<Integer, IVec3d> map = new LinkedHashMap<>();
        for (int id : selectedNodeIds) {
            TrackNode n = nodes.get(id);
            if (n != null) {
                map.put(id, n.pos);
            }
        }
        return map;
    }

    public Map<Integer, double[]> captureSelectedInternalHandles() {
        Map<Integer, double[]> out = new HashMap<>();
        for (TrackEdge e : edges.values()) {
            if (selectedNodeIds.contains(e.nodeAId) && selectedNodeIds.contains(e.nodeBId)) {
                out.put(e.id, new double[]{e.handleLenA, e.handleLenB});
            }
        }
        return out;
    }

    public double scaleNodesFromSnapshot(
            Map<Integer, IVec3d> origPositions,
            Map<Integer, double[]> origHandles,
            IVec3d anchor,
            double requestedFactor
    ) {
        if (origPositions == null || origPositions.isEmpty() || anchor == null
                || Double.isNaN(requestedFactor) || Double.isInfinite(requestedFactor)) {
            return 1.0;
        }
        double factor = Math.max(0.2, Math.min(5.0, requestedFactor));
        if (factor < 1.0 && origHandles != null) {
            for (Integer edgeId : origHandles.keySet()) {
                TrackEdge e = edges.get(edgeId);
                if (e == null) {
                    continue;
                }
                IVec3d pa = origPositions.get(e.nodeAId);
                IVec3d pb = origPositions.get(e.nodeBId);
                if (pa != null && pb != null) {
                    double origLen = Math.hypot(pb.x() - pa.x(), pb.z() - pa.z());
                    if (origLen > 1e-4) {
                        double minSafe = Math.max(0.2, 1.5 / origLen);
                        if (factor < minSafe) {
                            factor = minSafe;
                        }
                    }
                }
            }
        }
        for (Map.Entry<Integer, IVec3d> entry : origPositions.entrySet()) {
            TrackNode n = nodes.get(entry.getKey());
            if (n != null) {
                IVec3d orig = entry.getValue();
                n.pos = math.vec3d(anchor.x() + (orig.x() - anchor.x()) * factor, orig.y(), anchor.z() + (orig.z() - anchor.z()) * factor);
            }
        }
        if (origHandles != null) {
            for (Map.Entry<Integer, double[]> entry : origHandles.entrySet()) {
                TrackEdge e = edges.get(entry.getKey());
                if (e == null) {
                    continue;
                }
                double[] h = entry.getValue();
                if (h[0] > 0.1) {
                    e.handleLenA = Math.max(1.0, Math.min(600.0, h[0] * factor));
                }
                if (h[1] > 0.1) {
                    e.handleLenB = Math.max(1.0, Math.min(600.0, h[1] * factor));
                }
            }
        }
        markAllDirty();
        return factor;
    }

    public void moveNodesFromSnapshot(Map<Integer, IVec3d> origPositions, IVec3d delta) {
        if (origPositions == null || delta == null) {
            return;
        }
        for (Map.Entry<Integer, IVec3d> entry : origPositions.entrySet()) {
            TrackNode n = nodes.get(entry.getKey());
            if (n != null) {
                IVec3d target = entry.getValue().add(delta);
                if (n.pos.distanceToSquared(target) >= 1e-6) {
                    n.pos = target;
                    markConnectedEdgesDirty(n.id);
                }
            }
        }
    }

    public int copySelected() {
        List<TrackNode> valid = new ArrayList<>();
        for (int id : selectedNodeIds) {
            TrackNode n = nodes.get(id);
            if (n != null) {
                valid.add(n);
            }
        }
        if (valid.isEmpty()) {
            return 0;
        }
        double sx = 0, sy = 0, sz = 0;
        for (TrackNode n : valid) {
            sx += n.pos.x();
            sy += n.pos.y();
            sz += n.pos.z();
        }
        int count = valid.size();
        IVec3d centroid = math.vec3d(sx / count, sy / count, sz / count);
        List<ClipboardNode> cNodes = new ArrayList<>(count);
        for (TrackNode n : valid) {
            cNodes.add(new ClipboardNode(n.id, n.pos.subtract(centroid), n.yaw, n.kind, n.yawManuallySet));
        }
        List<ClipboardEdge> cEdges = new ArrayList<>();
        for (TrackEdge e : edges.values()) {
            if (selectedNodeIds.contains(e.nodeAId) && selectedNodeIds.contains(e.nodeBId)) {
                cEdges.add(new ClipboardEdge(e.nodeAId, e.nodeBId, e.handleLenA, e.handleLenB, e.kind, e.isSwitchMain, e.portA, e.portB));
            }
        }
        clipboard = new GraphClipboard(cNodes, cEdges, centroid);
        return cNodes.size();
    }

    public PasteResult pasteAt(IVec3d targetCenter, double gridStep) {
        if (clipboard == null || clipboard.nodes().isEmpty()) {
            return new PasteResult(0, 0, false);
        }
        double step = gridStep > 0.0 ? gridStep : 1.0;
        double dx = Math.round((targetCenter.x() - clipboard.originCentroid().x()) / step) * step;
        double dz = Math.round((targetCenter.z() - clipboard.originCentroid().z()) / step) * step;
        double dy = Math.round(targetCenter.y() - clipboard.originCentroid().y());

        // Avoid landing directly on top of an existing node (e.g., repeated Ctrl+V in place)
        IVec3d firstBase = clipboard.originCentroid().add(clipboard.nodes().get(0).relPos());
        for (int attempt = 0; attempt < 8; attempt++) {
            IVec3d probe = firstBase.add(dx, dy, dz);
            if (findNearestNode(probe, 0.25) == null) {
                break;
            }
            dx += 4.0;
        }

        pushUndoSnapshot();
        Map<Integer, Integer> idMap = new LinkedHashMap<>();
        for (ClipboardNode cn : clipboard.nodes()) {
            IVec3d newPos = clipboard.originCentroid().add(cn.relPos()).add(dx, dy, dz);
            TrackNode created = createNodeRaw(newPos, cn.yaw(), cn.kind());
            created.yawManuallySet = cn.yawManuallySet();
            idMap.put(cn.origId(), created.id);
        }
        int edgesCreated = 0;
        boolean edgeLimitHit = false;
        for (ClipboardEdge ce : clipboard.edges()) {
            Integer newA = idMap.get(ce.origA());
            Integer newB = idMap.get(ce.origB());
            if (newA != null && newB != null) {
                TrackEdge createdEdge = createEdgeRaw(newA, newB, ce.handleLenA(), ce.handleLenB(), ce.kind(), ce.isSwitchMain(), ce.portA(), ce.portB());
                if (createdEdge != null) {
                    edgesCreated++;
                } else {
                    edgeLimitHit = true;
                }
            }
        }
        setSelectedNodeIds(idMap.values());
        markDirty();
        return new PasteResult(idMap.size(), edgesCreated, edgeLimitHit);
    }

    public PasteResult duplicateSelected(double offsetX, double offsetZ) {
        if (copySelected() == 0) {
            return new PasteResult(0, 0, false);
        }
        return pasteAt(clipboard.originCentroid().add(offsetX, 0.0, offsetZ), 0.5);
    }

    public boolean isBranchingFromSwitch() {
        return branchingFromSwitch && selectedNodeId != null && nodes.containsKey(selectedNodeId);
    }

    public Integer getGrabbedNodeId() {
        return grabbedNodeId;
    }

    public boolean isGrabbing() {
        return grabbedNodeId != null && nodes.containsKey(grabbedNodeId);
    }

    public void startNewChain() {
        setSingleSelection(null);
        grabbedNodeId = null;
        branchingFromSwitch = false;
    }

    public TrackNode createNodeRaw(IVec3d pos, float yaw, TrackNode.NodeKind kind) {
        TrackNode n = new TrackNode(nextNodeId++, pos, yaw, kind);
        nodes.put(n.id, n);
        markDirty();
        return n;
    }

    public static int portForDirection(IMathAdapter math, float nodeYaw, IVec3d dir) {
        if (dir.x() * dir.x() + dir.z() * dir.z() < 1e-8) {
            return 1;
        }
        return GraphCompiler.angleDelta(nodeYaw, math.toYaw(dir)) <= 90f ? 1 : -1;
    }

    public int countEdgesOnPort(int nodeId, int port) {
        int p = port >= 0 ? 1 : -1;
        int count = 0;
        for (TrackEdge e : edges.values()) {
            if ((e.nodeAId == nodeId && e.portA == p) || (e.nodeBId == nodeId && e.portB == p)) {
                count++;
            }
        }
        return count;
    }

    public TrackEdge createEdgeRaw(int nodeAId, int nodeBId, double handleLenA, double handleLenB, TrackEdge.EdgeKind kind, boolean isSwitchMain) {
        TrackNode a = nodes.get(nodeAId);
        TrackNode b = nodes.get(nodeBId);
        int portA = (a != null && b != null) ? portForDirection(math, a.yaw, b.pos.subtract(a.pos)) : 1;
        int portB = (a != null && b != null) ? portForDirection(math, b.yaw, a.pos.subtract(b.pos)) : -1;
        return createEdgeRaw(nodeAId, nodeBId, handleLenA, handleLenB, kind, isSwitchMain, portA, portB);
    }

    public TrackEdge createEdgeRaw(int nodeAId, int nodeBId, double handleLenA, double handleLenB, TrackEdge.EdgeKind kind, boolean isSwitchMain, int portA, int portB) {
        if (edges.size() >= MAX_EDGES) {
            return null;
        }
        TrackEdge e = new TrackEdge(nextEdgeId++, nodeAId, nodeBId, handleLenA, handleLenB, kind, portA, portB);
        e.isSwitchMain = isSwitchMain;
        edges.put(e.id, e);
        markDirty();
        return e;
    }

    private static double distSqXZ(IVec3d a, IVec3d b) {
        double dx = a.x() - b.x();
        double dz = a.z() - b.z();
        return dx * dx + dz * dz;
    }

    public TrackNode findNearestNode(IVec3d worldPos, double maxRadius) {
        return findNearestNodeExcluding(worldPos, maxRadius, -1);
    }

    public TrackNode findNearestNodeExcluding(IVec3d worldPos, double maxRadius, int excludeId) {
        TrackNode best = null;
        double bestDistSq = maxRadius * maxRadius;
        for (TrackNode node : nodes.values()) {
            if (node.id == excludeId) {
                continue;
            }
            double dSq = distSqXZ(node.pos, worldPos);
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = node;
            }
        }
        return best;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public void pushUndoSnapshot() {
        undoStack.push(captureSnapshot());
        while (undoStack.size() > MAX_UNDO) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) {
            return false;
        }
        redoStack.push(captureSnapshot());
        restoreSnapshot(undoStack.pop());
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) {
            return false;
        }
        undoStack.push(captureSnapshot());
        restoreSnapshot(redoStack.pop());
        return true;
    }

    private SessionSnapshot captureSnapshot() {
        List<NodeSnap> ns = new ArrayList<>(nodes.size());
        for (TrackNode n : nodes.values()) {
            ns.add(new NodeSnap(n.id, n.pos, n.yaw, n.kind, n.yawManuallySet));
        }
        List<EdgeSnap> es = new ArrayList<>(edges.size());
        for (TrackEdge e : edges.values()) {
            es.add(new EdgeSnap(e.id, e.nodeAId, e.nodeBId, e.handleLenA, e.handleLenB, e.kind, e.isSwitchMain, e.portA, e.portB));
        }
        return new SessionSnapshot(ns, es, nextNodeId, nextEdgeId, selectedNodeId, new ArrayList<>(selectedNodeIds), branchingFromSwitch);
    }

    private void restoreSnapshot(SessionSnapshot snap) {
        nodes.clear();
        edges.clear();
        for (NodeSnap ns : snap.nodes()) {
            TrackNode n = new TrackNode(ns.id(), ns.pos(), ns.yaw(), ns.kind());
            n.yawManuallySet = ns.yawManuallySet();
            nodes.put(n.id, n);
        }
        for (EdgeSnap es : snap.edges()) {
            TrackEdge e = new TrackEdge(es.id(), es.nodeAId(), es.nodeBId(), es.handleLenA(), es.handleLenB(), es.kind(), es.portA(), es.portB());
            e.isSwitchMain = es.isSwitchMain();
            edges.put(e.id, e);
        }
        nextNodeId = snap.nextNodeId();
        nextEdgeId = snap.nextEdgeId();
        selectedNodeId = snap.selectedNodeId();
        selectedNodeIds.clear();
        if (snap.selectedNodeIds() != null) {
            for (Integer id : snap.selectedNodeIds()) {
                if (id != null && nodes.containsKey(id)) {
                    selectedNodeIds.add(id);
                }
            }
        }
        if (selectedNodeIds.isEmpty() && selectedNodeId != null && nodes.containsKey(selectedNodeId)) {
            selectedNodeIds.add(selectedNodeId);
        }
        branchingFromSwitch = snap.branchingFromSwitch();
        grabbedNodeId = null;
        markDirty();
    }

    /**
     * Clones the connected non-switch track component containing the selected node
     * offset perpendicular to each node's heading by offsetDist (NIMBY Rails / AnyRail style).
     */
    public boolean duplicateSelectedParallel(double offsetDist) {
        if (selectedNodeId == null || !nodes.containsKey(selectedNodeId)) {
            return false;
        }
        int remaining = MAX_EDGES - edges.size();
        if (remaining <= 0) {
            return false;
        }

        Set<Integer> compNodes = new HashSet<>();
        List<TrackEdge> compEdges = new ArrayList<>();
        Set<Integer> visitedEdgeIds = new HashSet<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        queue.add(selectedNodeId);
        compNodes.add(selectedNodeId);

        while (!queue.isEmpty()) {
            int curr = queue.poll();
            for (TrackEdge e : edges.values()) {
                if (e.kind == TrackEdge.EdgeKind.SWITCH_DIVERGING || visitedEdgeIds.contains(e.id)) {
                    continue;
                }
                if (e.nodeAId == curr || e.nodeBId == curr) {
                    if (compEdges.size() >= remaining) {
                        continue;
                    }
                    visitedEdgeIds.add(e.id);
                    compEdges.add(e);
                    int other = (e.nodeAId == curr) ? e.nodeBId : e.nodeAId;
                    if (compNodes.add(other)) {
                        queue.add(other);
                    }
                }
            }
        }
        if (compEdges.isEmpty()) {
            return false;
        }

        pushUndoSnapshot();
        Map<Integer, Integer> idMap = new HashMap<>();
        for (int origId : compNodes) {
            TrackNode orig = nodes.get(origId);
            if (orig == null) {
                continue;
            }
            IVec3d offset = math.fromYaw(offsetDist, TrackNode.normalizeYaw(orig.yaw - 90f));
            TrackNode.NodeKind kind = (orig.kind == TrackNode.NodeKind.WAYPOINT)
                    ? TrackNode.NodeKind.WAYPOINT
                    : TrackNode.NodeKind.ENDPOINT;
            TrackNode copy = createNodeRaw(orig.pos.add(offset), orig.yaw, kind);
            copy.yawManuallySet = orig.yawManuallySet;
            idMap.put(origId, copy.id);
        }
        for (TrackEdge origEdge : compEdges) {
            Integer newA = idMap.get(origEdge.nodeAId);
            Integer newB = idMap.get(origEdge.nodeBId);
            if (newA != null && newB != null) {
                createEdgeRaw(newA, newB, origEdge.handleLenA, origEdge.handleLenB, origEdge.kind, false, origEdge.portA, origEdge.portB);
            }
        }
        Integer newSel = idMap.get(selectedNodeId);
        if (newSel != null) {
            setSingleSelection(newSel);
        }
        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    /**
     * Welds draggedId into targetId, rewiring all connected edges and removing any
     * resulting self-loops or duplicate edges.
     */
    public boolean mergeNodes(int draggedId, int targetId) {
        if (draggedId == targetId || !nodes.containsKey(draggedId) || !nodes.containsKey(targetId)) {
            return false;
        }
        pushUndoSnapshot();
        List<TrackEdge> toAdd = new ArrayList<>();
        Iterator<Map.Entry<Integer, TrackEdge>> it = edges.entrySet().iterator();
        while (it.hasNext()) {
            TrackEdge e = it.next().getValue();
            if (e.nodeAId == draggedId || e.nodeBId == draggedId) {
                int newA = (e.nodeAId == draggedId) ? targetId : e.nodeAId;
                int newB = (e.nodeBId == draggedId) ? targetId : e.nodeBId;
                it.remove();
                if (newA == newB) {
                    continue;
                }
                boolean duplicate = false;
                for (TrackEdge existing : edges.values()) {
                    if ((existing.nodeAId == newA && existing.nodeBId == newB)
                            || (existing.nodeAId == newB && existing.nodeBId == newA)) {
                        duplicate = true;
                        break;
                    }
                }
                if (!duplicate) {
                    TrackNode tNode = nodes.get(targetId);
                    TrackNode oNode = nodes.get(newA == targetId ? newB : newA);
                    int pA = (newA == targetId && oNode != null) ? portForDirection(math, tNode.yaw, oNode.pos.subtract(tNode.pos)) : e.portA;
                    int pB = (newB == targetId && oNode != null) ? portForDirection(math, tNode.yaw, oNode.pos.subtract(tNode.pos)) : e.portB;
                    TrackEdge rewired = new TrackEdge(nextEdgeId++, newA, newB, e.handleLenA, e.handleLenB, e.kind, pA, pB);
                    rewired.isSwitchMain = e.isSwitchMain;
                    toAdd.add(rewired);
                }
            }
        }
        for (TrackEdge rewired : toAdd) {
            edges.put(rewired.id, rewired);
        }
        nodes.remove(draggedId);
        grabbedNodeId = null;
        setSingleSelection(targetId);
        branchingFromSwitch = (nodes.get(targetId).kind == TrackNode.NodeKind.SWITCH_ROOT);
        markDirty();
        return true;
    }

    public EdgeHit findNearestStraightEdge(IVec3d worldPos, double maxDist) {
        EdgeHit best = null;
        double bestDist = maxDist;
        for (TrackEdge edge : edges.values()) {
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            if (edge.kind != TrackEdge.EdgeKind.STRAIGHT) {
                // Also accept visually straight/collinear CUSTOM edges so [S] Switch always works on them.
                if (edge.kind != TrackEdge.EdgeKind.CUSTOM) {
                    continue;
                }
                IVec3d d = b.pos.subtract(a.pos);
                if (Math.abs(d.y()) >= 0.05) {
                    continue;
                }
                float chord = math.toYaw(d);
                if (GraphCompiler.angleDelta(a.yaw, chord) >= 5.0f || GraphCompiler.angleDelta(b.yaw, chord) >= 5.0f) {
                    continue;
                }
            }

            IVec3d ab = b.pos.subtract(a.pos);
            double abLenSqXZ = ab.x() * ab.x() + ab.z() * ab.z();
            if (abLenSqXZ < 9.0) {
                continue;
            }
            double t = ((worldPos.x() - a.pos.x()) * ab.x() + (worldPos.z() - a.pos.z()) * ab.z()) / abLenSqXZ;
            if (t < 0.08 || t > 0.92) {
                continue;
            }
            IVec3d proj = a.pos.add(ab.scale(t));
            if (distSqXZ(proj, a.pos) < 2.25 || distSqXZ(proj, b.pos) < 2.25) {
                continue;
            }
            double d = Math.sqrt(distSqXZ(worldPos, proj));
            if (d <= bestDist) {
                bestDist = d;
                best = new EdgeHit(edge, proj, math.toYaw(ab));
            }
        }
        return best;
    }

    public CurveHit findNearestCurveEdge(IVec3d worldPos, double maxDist) {
        CurveHit best = null;
        double bestDist = maxDist;
        for (TrackEdge edge : edges.values()) {
            if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
                continue;
            }
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double[] lens = effectiveHandleLengths(edge, a, b);
            float yawA = edge.departureYawAtA(a);
            float yawBBack = edge.departureYawAtB(b);
            IVec3d p0 = a.pos;
            IVec3d p1 = a.pos.add(math.fromYaw(lens[0], yawA));
            IVec3d p2 = b.pos.add(math.fromYaw(lens[1], yawBBack));
            IVec3d p3 = b.pos;

            int samples = Math.max(32, Math.min(96, (int) Math.ceil(p0.distanceTo(p3) * 0.25)));
            double step = 1.0 / samples;
            double bestT = 0.5;
            double coarseBestDistSq = Double.MAX_VALUE;
            for (int i = 1; i < samples; i++) {
                double t = i * step;
                double dSq = distSqXZ(worldPos, evalCubic(math, p0, p1, p2, p3, t));
                if (dSq < coarseBestDistSq) {
                    coarseBestDistSq = dSq;
                    bestT = t;
                }
            }
            // Refine continuously along the curve with ternary search.
            double lo = Math.max(0.04, bestT - step);
            double hi = Math.min(0.96, bestT + step);
            for (int iter = 0; iter < 10; iter++) {
                double m1 = lo + (hi - lo) / 3.0;
                double m2 = hi - (hi - lo) / 3.0;
                double d1 = distSqXZ(worldPos, evalCubic(math, p0, p1, p2, p3, m1));
                double d2 = distSqXZ(worldPos, evalCubic(math, p0, p1, p2, p3, m2));
                if (d1 < d2) {
                    hi = m2;
                } else {
                    lo = m1;
                }
            }
            bestT = (lo + hi) * 0.5;
            IVec3d pt = evalCubic(math, p0, p1, p2, p3, bestT);
            if (distSqXZ(pt, p0) < 2.25 || distSqXZ(pt, p3) < 2.25) {
                continue;
            }
            double d = Math.sqrt(distSqXZ(worldPos, pt));
            if (d <= bestDist) {
                IVec3d tan = evalCubicDeriv(math, p0, p1, p2, p3, bestT);
                bestDist = d;
                best = new CurveHit(edge, bestT, pt, math.toYaw(tan));
            }
        }
        return best;
    }

    public List<HandleHit> getVisibleHandles() {
        Integer selId = selectedNodeId;
        if (selId == null || hasMultiSelection()) {
            return Collections.emptyList();
        }
        List<HandleHit> list = new ArrayList<>();
        for (TrackEdge edge : edges.values()) {
            if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
                continue;
            }
            if (edge.nodeAId != selId && edge.nodeBId != selId) {
                continue;
            }
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double[] lens = effectiveHandleLengths(edge, a, b);
            if (edge.nodeAId == selId) {
                IVec3d hPos = a.pos.add(math.fromYaw(lens[0], edge.departureYawAtA(a)));
                list.add(new HandleHit(edge, true, hPos));
            }
            if (edge.nodeBId == selId) {
                IVec3d hPos = b.pos.add(math.fromYaw(lens[1], edge.departureYawAtB(b)));
                list.add(new HandleHit(edge, false, hPos));
            }
        }
        return list;
    }

    public HandleHit findNearestHandle(IVec3d worldPos, double maxRadius) {
        HandleHit best = null;
        double bestDistSq = maxRadius * maxRadius;
        for (HandleHit h : getVisibleHandles()) {
            double dSq = distSqXZ(h.handlePos(), worldPos);
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = h;
            }
        }
        return best;
    }

    /**
     * Figma-style handle drag: updates handle length and (for non-switch nodes)
     * mirrors tangent yaw smoothly across the node.
     */
    public void updateEdgeHandle(TrackEdge edge, boolean isStart, IVec3d handleWorldPos) {
        TrackNode node = getNode(isStart ? edge.nodeAId : edge.nodeBId);
        if (node == null) {
            return;
        }
        TrackNode other = getNode(isStart ? edge.nodeBId : edge.nodeAId);
        double maxHandle = (other != null) ? Math.min(600.0, Math.max(48.0, node.pos.distanceTo(other.pos) * 0.9)) : 48.0;
        IVec3d delta = handleWorldPos.subtract(node.pos);
        double len = Math.max(1.0, Math.min(maxHandle, Math.hypot(delta.x(), delta.z())));
        if (isStart) {
            edge.handleLenA = len;
        } else {
            edge.handleLenB = len;
        }
        // Keep SWITCH_ROOT tangent strictly locked to its track axis!
        if (node.kind != TrackNode.NodeKind.SWITCH_ROOT && Math.hypot(delta.x(), delta.z()) > 0.25) {
            float handleYaw = math.toYaw(delta);
            int port = isStart ? edge.portA : edge.portB;
            node.yaw = (port >= 0) ? handleYaw : TrackNode.normalizeYaw(handleYaw + 180f);
            node.yawManuallySet = true;
        }
        markConnectedEdgesDirty(node.id);
    }

    /**
     * Exact De Casteljau subdivision that matches createSwitchOnEdge behavior:
     * places a SWITCH_ROOT on a curve/arc at t, preserves curve geometry cleanly,
     * and pairs with the previously selected SWITCH_ROOT when branching.
     */
    public boolean splitCurveEdge(CurveHit hit) {
        if (hit == null || edges.size() + 1 > MAX_EDGES) {
            return false;
        }
        TrackEdge target = hit.edge();
        TrackNode a = nodes.get(target.nodeAId);
        TrackNode b = nodes.get(target.nodeBId);
        if (a == null || b == null) {
            return false;
        }
        pushUndoSnapshot();
        double[] lens = effectiveHandleLengths(target, a, b);
        double t = hit.t();
        float yawA = target.departureYawAtA(a);
        float yawBBack = target.departureYawAtB(b);

        IVec3d p0 = a.pos;
        IVec3d p1 = a.pos.add(math.fromYaw(lens[0], yawA));
        IVec3d p2 = b.pos.add(math.fromYaw(lens[1], yawBBack));
        IVec3d p3 = b.pos;

        IVec3d q0 = lerp(p0, p1, t);
        IVec3d q1 = lerp(p1, p2, t);
        IVec3d q2 = lerp(p2, p3, t);
        IVec3d r0 = lerp(q0, q1, t);
        IVec3d r1 = lerp(q1, q2, t);
        IVec3d m = lerp(r0, r1, t);
        float tanYaw = math.toYaw(r1.subtract(r0));

        double h1A = Math.max(1.0, q0.distanceTo(p0));
        double h1B = Math.max(1.0, r0.distanceTo(m));
        double h2A = Math.max(1.0, r1.distanceTo(m));
        double h2B = Math.max(1.0, q2.distanceTo(p3));

        edges.remove(target.id);
        TrackNode sw = createNodeRaw(m, tanYaw, TrackNode.NodeKind.SWITCH_ROOT);
        sw.yawManuallySet = true;

        // Always keep split halves as plain CUSTOM edges with exact preserved ports
        // so splitting a switch curve never spawns conflicting extra switch roots!
        createEdgeRaw(a.id, sw.id, h1A, h1B, TrackEdge.EdgeKind.CUSTOM, false, target.portA, -1);
        createEdgeRaw(sw.id, b.id, h2A, h2B, TrackEdge.EdgeKind.CUSTOM, false, 1, target.portB);

        setSingleSelection(sw.id);
        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    private static IVec3d lerp(IVec3d a, IVec3d b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    /**
     * Connects two existing nodes (for loops, wyes, merges, or manual switch legs).
     */
    public boolean connectNodes(int fromId, int toId) {
        if (fromId == toId || edges.size() >= MAX_EDGES) {
            return false;
        }
        TrackNode from = nodes.get(fromId);
        TrackNode to = nodes.get(toId);
        if (from == null || to == null) {
            return false;
        }
        for (TrackEdge existing : edges.values()) {
            boolean same = (existing.nodeAId == fromId && existing.nodeBId == toId)
                    || (existing.nodeAId == toId && existing.nodeBId == fromId);
            if (same) {
                return false;
            }
        }
        pushUndoSnapshot();
        int portA = portForDirection(math, from.yaw, to.pos.subtract(from.pos));
        int portB = portForDirection(math, to.yaw, from.pos.subtract(to.pos));

        boolean fromTurns = countEdgesOnPort(from.id, portA) >= 1;
        boolean toTurns = countEdgesOnPort(to.id, portB) >= 1;

        // Promote visually without ever mutating node.yaw (preserving opposing ports!).
        if (fromTurns && from.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            from.kind = TrackNode.NodeKind.SWITCH_ROOT;
            markConnectedEdgesDirty(from.id);
        }
        if (toTurns && to.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            to.kind = TrackNode.NodeKind.SWITCH_ROOT;
            markConnectedEdgesDirty(to.id);
        }

        float depYawA = (portA >= 0) ? from.yaw : TrackNode.normalizeYaw(from.yaw + 180f);
        float depYawB = (portB >= 0) ? to.yaw : TrackNode.normalizeYaw(to.yaw + 180f);

        TrackEdge.EdgeKind kind;
        boolean fromIsSwitch = from.kind == TrackNode.NodeKind.SWITCH_ROOT;
        boolean toIsSwitch = to.kind == TrackNode.NodeKind.SWITCH_ROOT;
        if (fromTurns || toTurns || fromIsSwitch || toIsSwitch) {
            kind = TrackEdge.EdgeKind.SWITCH_DIVERGING;
        } else {
            boolean flat = Math.abs(to.pos.y() - from.pos.y()) < 0.05;
            float chordYaw = math.toYaw(to.pos.subtract(from.pos));
            float chordBack = TrackNode.normalizeYaw(chordYaw + 180f);
            boolean collinear = flat
                    && GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f
                    && GraphCompiler.angleDelta(depYawB, chordBack) < 1.5f;
            kind = collinear ? TrackEdge.EdgeKind.STRAIGHT : TrackEdge.EdgeKind.CUSTOM;
        }

        double hA = 0;
        double hB = 0;
        if (kind != TrackEdge.EdgeKind.STRAIGHT && arcAssist
                && to.kind == TrackNode.NodeKind.ENDPOINT && !to.yawManuallySet && countEdgesForNode(to.id) == 0) {
            ArcSolution arc = solveCircularArc(math, from.pos, depYawA, to.pos);
            if (arc != null) {
                to.yaw = arc.endYaw();
                to.yawManuallySet = true;
                portB = -1;
                hA = arc.handleLen();
                hB = arc.handleLen();
            }
        }

        createEdgeRaw(fromId, toId, hA, hB, kind, false, portA, portB);
        if (fromIsSwitch && toIsSwitch) {
            setSingleSelection(null);
        } else {
            setSingleSelection(toId);
        }
        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    /**
     * Swaps which end of a single-switch diverging edge is the SWITCH_ROOT.
     */
    public boolean flipSelectedSwitch() {
        if (selectedNodeId == null) {
            return false;
        }
        int selId = selectedNodeId;
        TrackEdge target = null;
        for (TrackEdge e : edges.values()) {
            if (e.kind == TrackEdge.EdgeKind.SWITCH_DIVERGING && (e.nodeAId == selId || e.nodeBId == selId)) {
                TrackNode a = nodes.get(e.nodeAId);
                TrackNode b = nodes.get(e.nodeBId);
                if (a != null && b != null && (a.kind == TrackNode.NodeKind.SWITCH_ROOT) != (b.kind == TrackNode.NodeKind.SWITCH_ROOT)) {
                    target = e;
                    break;
                }
            }
        }
        if (target == null) {
            return false;
        }

        TrackNode oldRoot = nodes.get(target.nodeAId);
        TrackNode oldEnd = nodes.get(target.nodeBId);
        if (oldRoot == null || oldEnd == null) {
            return false;
        }
        pushUndoSnapshot();

        edges.remove(target.id);
        oldRoot.kind = TrackNode.NodeKind.ENDPOINT;
        oldEnd.kind = TrackNode.NodeKind.SWITCH_ROOT;
        oldEnd.yaw = GraphCompiler.orientToward(math, oldEnd.yaw, oldRoot.pos.subtract(oldEnd.pos));

        for (TrackEdge e : edges.values()) {
            if (e.nodeAId == oldRoot.id) {
                e.isSwitchMain = false;
            }
            if (e.nodeAId == oldEnd.id && e.kind == TrackEdge.EdgeKind.STRAIGHT) {
                e.isSwitchMain = true;
            }
        }

        createEdgeRaw(oldEnd.id, oldRoot.id, target.handleLenB, target.handleLenA, TrackEdge.EdgeKind.SWITCH_DIVERGING, false, target.portB, target.portA);
        setSingleSelection(oldEnd.id);
        branchingFromSwitch = true;
        markDirty();
        return true;
    }

    public boolean createSwitchOnEdge(EdgeHit hit) {
        if (hit == null || edges.size() + 2 > MAX_EDGES) {
            return false;
        }
        TrackEdge targetEdge = hit.edge();
        TrackNode a = nodes.get(targetEdge.nodeAId);
        TrackNode b = nodes.get(targetEdge.nodeBId);
        if (a == null || b == null) {
            return false;
        }
        pushUndoSnapshot();

        edges.remove(targetEdge.id);
        boolean wasSwitchMain = targetEdge.isSwitchMain;

        float switchYaw = hit.edgeYaw();

        TrackNode sw = createNodeRaw(hit.projectedPos(), switchYaw, TrackNode.NodeKind.SWITCH_ROOT);

        TrackEdge firstHalf = createEdgeRaw(a.id, sw.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, wasSwitchMain, targetEdge.portA, -1);
        TrackEdge secondHalf = createEdgeRaw(sw.id, b.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true, 1, targetEdge.portB);
        if (firstHalf == null || secondHalf == null) {
            markDirty();
            return false;
        }

        setSingleSelection(sw.id);
        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    public boolean grabNode(int nodeId) {
        if (!nodes.containsKey(nodeId)) {
            return false;
        }
        grabbedNodeId = nodeId;
        setSingleSelection(nodeId);
        branchingFromSwitch = (nodes.get(nodeId).kind == TrackNode.NodeKind.SWITCH_ROOT);
        return true;
    }

    public void dropGrabbedNode() {
        grabbedNodeId = null;
    }

    public void moveGrabbedNode(IVec3d newPos) {
        TrackNode node = getNode(grabbedNodeId);
        if (node == null) {
            return;
        }
        if (node.pos.distanceToSquared(newPos) < 1e-4) {
            return;
        }
        node.pos = newPos;
        markConnectedEdgesDirty(node.id);
    }

    public boolean rotateSelectedNode(float deltaDegrees) {
        if (selectedNodeIds.size() > 1) {
            double sx = 0, sz = 0;
            int count = 0;
            for (int id : selectedNodeIds) {
                TrackNode n = nodes.get(id);
                if (n != null) {
                    sx += n.pos.x();
                    sz += n.pos.z();
                    count++;
                }
            }
            if (count == 0) {
                return false;
            }
            pushUndoSnapshot();
            double cx = sx / count;
            double cz = sz / count;
            double rad = Math.toRadians(deltaDegrees);
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);
            for (int id : selectedNodeIds) {
                TrackNode n = nodes.get(id);
                if (n == null) {
                    continue;
                }
                double dx = n.pos.x() - cx;
                double dz = n.pos.z() - cz;
                n.pos = math.vec3d(cx + dx * cos + dz * sin, n.pos.y(), cz - dx * sin + dz * cos);
                n.yaw = TrackNode.normalizeYaw(n.yaw + deltaDegrees);
                n.yawManuallySet = true;
                markConnectedEdgesDirty(id);
            }
            return true;
        }
        TrackNode node = getNode(selectedNodeId);
        if (node == null) {
            return false;
        }
        pushUndoSnapshot();
        node.yaw = TrackNode.normalizeYaw(node.yaw + deltaDegrees);
        node.yawManuallySet = true;
        markConnectedEdgesDirty(node.id);
        return true;
    }

    public boolean setSelectedNodeYaw(float degrees) {
        TrackNode node = getNode(selectedNodeId);
        if (node == null) {
            return false;
        }
        pushUndoSnapshot();
        node.yaw = TrackNode.normalizeYaw(degrees);
        node.yawManuallySet = true;
        markConnectedEdgesDirty(node.id);
        return true;
    }

    public void setNodeYawRaw(int nodeId, float degrees, boolean yawManual) {
        TrackNode node = nodes.get(nodeId);
        if (node == null) {
            return;
        }
        node.yaw = TrackNode.normalizeYaw(degrees);
        node.yawManuallySet = yawManual;
        markConnectedEdgesDirty(nodeId);
    }

    public Map<Integer, double[]> captureConnectedHandleLengths(int nodeId) {
        Map<Integer, double[]> saved = new HashMap<>();
        for (TrackEdge e : edges.values()) {
            if (e.nodeAId == nodeId || e.nodeBId == nodeId) {
                saved.put(e.id, new double[]{e.handleLenA, e.handleLenB});
            }
        }
        return saved;
    }

    public void restoreConnectedHandleLengths(Map<Integer, double[]> saved) {
        if (saved == null || saved.isEmpty()) {
            return;
        }
        for (Map.Entry<Integer, double[]> entry : saved.entrySet()) {
            TrackEdge e = edges.get(entry.getKey());
            if (e != null) {
                double[] v = entry.getValue();
                e.handleLenA = v[0];
                e.handleLenB = v[1];
            }
        }
        markDirty();
    }

    public boolean setNodeHandleLengthRaw(int nodeId, double targetLen) {
        TrackNode node = nodes.get(nodeId);
        if (node == null || !Double.isFinite(targetLen) || targetLen < 1.0) {
            return false;
        }
        boolean any = false;
        for (TrackEdge edge : edges.values()) {
            if (edge.kind == TrackEdge.EdgeKind.STRAIGHT || (edge.nodeAId != node.id && edge.nodeBId != node.id)) {
                continue;
            }
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double maxH = Math.min(600.0, Math.max(48.0, a.pos.distanceTo(b.pos) * 0.9));
            double clamped = Math.max(1.0, Math.min(maxH, targetLen));
            if (edge.nodeAId == node.id) {
                edge.handleLenA = clamped;
                any = true;
            }
            if (edge.nodeBId == node.id) {
                edge.handleLenB = clamped;
                any = true;
            }
        }
        if (any) {
            markDirty();
        }
        return any;
    }

    public boolean scaleSelectedHandles(double factor) {
        TrackNode node = getNode(selectedNodeId);
        if (node == null || factor <= 0.1 || Double.isNaN(factor) || Double.isInfinite(factor)) {
            return false;
        }
        List<TrackEdge> attached = new ArrayList<>();
        for (TrackEdge e : edges.values()) {
            if (e.kind != TrackEdge.EdgeKind.STRAIGHT && (e.nodeAId == node.id || e.nodeBId == node.id)) {
                attached.add(e);
            }
        }
        if (attached.isEmpty()) {
            return false;
        }
        pushUndoSnapshot();
        for (TrackEdge edge : attached) {
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double[] lens = effectiveHandleLengths(edge, a, b);
            double maxH = Math.min(600.0, Math.max(48.0, a.pos.distanceTo(b.pos) * 0.9));
            if (edge.nodeAId == node.id) {
                edge.handleLenA = Math.max(1.0, Math.min(maxH, lens[0] * factor));
            }
            if (edge.nodeBId == node.id) {
                edge.handleLenB = Math.max(1.0, Math.min(maxH, lens[1] * factor));
            }
        }
        markConnectedEdgesDirty(node.id);
        return true;
    }

    public boolean scaleSelected(double factor) {
        if (selectedNodeIds.size() < 2 || factor < 0.2 || factor > 5.0
                || Double.isNaN(factor) || Double.isInfinite(factor) || Math.abs(factor - 1.0) <= 1e-4) {
            return false;
        }
        double sx = 0.0;
        double sz = 0.0;
        int count = 0;
        for (int id : selectedNodeIds) {
            TrackNode n = nodes.get(id);
            if (n != null) {
                sx += n.pos.x();
                sz += n.pos.z();
                count++;
            }
        }
        if (count < 2) {
            return false;
        }
        double cx = sx / count;
        double cz = sz / count;
        // Safety check: prevent collapsing any internal edge below 1.5m.
        for (TrackEdge e : edges.values()) {
            if (selectedNodeIds.contains(e.nodeAId) && selectedNodeIds.contains(e.nodeBId)) {
                TrackNode a = nodes.get(e.nodeAId);
                TrackNode b = nodes.get(e.nodeBId);
                if (a != null && b != null) {
                    double dx = (b.pos.x() - a.pos.x()) * factor;
                    double dz = (b.pos.z() - a.pos.z()) * factor;
                    if (Math.hypot(dx, dz) < 1.5) {
                        return false;
                    }
                }
            }
        }
        pushUndoSnapshot();
        for (int id : selectedNodeIds) {
            TrackNode n = nodes.get(id);
            if (n != null) {
                n.pos = math.vec3d(cx + (n.pos.x() - cx) * factor, n.pos.y(), cz + (n.pos.z() - cz) * factor);
            }
        }
        for (TrackEdge e : edges.values()) {
            if (selectedNodeIds.contains(e.nodeAId) && selectedNodeIds.contains(e.nodeBId)) {
                if (e.handleLenA > 0.1) {
                    e.handleLenA = Math.max(1.0, Math.min(600.0, e.handleLenA * factor));
                }
                if (e.handleLenB > 0.1) {
                    e.handleLenB = Math.max(1.0, Math.min(600.0, e.handleLenB * factor));
                }
            }
        }
        markAllDirty();
        return true;
    }

    public boolean snapSelectedToGrid(double step) {
        if (selectedNodeIds.isEmpty() || step <= 0.0) {
            return false;
        }
        pushUndoSnapshot();
        boolean any = false;
        for (int id : selectedNodeIds) {
            TrackNode n = nodes.get(id);
            if (n == null) {
                continue;
            }
            double nx = snapCoord(n.pos.x(), step);
            double nz = snapCoord(n.pos.z(), step);
            n.pos = math.vec3d(nx, n.pos.y(), nz);
            markConnectedEdgesDirty(id);
            any = true;
        }
        return any;
    }

    private static double snapCoord(double v, double step) {
        if (step == 1.0) {
            return Math.floor(v) + 0.5;
        }
        if (step == 0.5) {
            return Math.round(v * 2.0) / 2.0;
        }
        return Math.round(v / step) * step + 0.5;
    }

    public double getSelectedHandleLength() {
        TrackNode node = getNode(selectedNodeId);
        if (node == null) {
            return Double.NaN;
        }
        double sum = 0.0;
        int count = 0;
        for (TrackEdge edge : edges.values()) {
            if (edge.kind == TrackEdge.EdgeKind.STRAIGHT || (edge.nodeAId != node.id && edge.nodeBId != node.id)) {
                continue;
            }
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double[] lens = effectiveHandleLengths(edge, a, b);
            if (edge.nodeAId == node.id) {
                sum += lens[0];
                count++;
            }
            if (edge.nodeBId == node.id) {
                sum += lens[1];
                count++;
            }
        }
        return count > 0 ? (sum / count) : Double.NaN;
    }

    public boolean setSelectedHandleLength(double targetLen) {
        TrackNode node = getNode(selectedNodeId);
        if (node == null || !Double.isFinite(targetLen) || targetLen < 1.0) {
            return false;
        }
        List<TrackEdge> attached = new ArrayList<>();
        for (TrackEdge e : edges.values()) {
            if (e.kind != TrackEdge.EdgeKind.STRAIGHT && (e.nodeAId == node.id || e.nodeBId == node.id)) {
                attached.add(e);
            }
        }
        if (attached.isEmpty()) {
            return false;
        }
        pushUndoSnapshot();
        for (TrackEdge edge : attached) {
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double maxH = Math.min(600.0, Math.max(48.0, a.pos.distanceTo(b.pos) * 0.9));
            double clamped = Math.max(1.0, Math.min(maxH, targetLen));
            if (edge.nodeAId == node.id) {
                edge.handleLenA = clamped;
            }
            if (edge.nodeBId == node.id) {
                edge.handleLenB = clamped;
            }
        }
        markDirty();
        return true;
    }

    public boolean setSelectedNodeY(double targetY) {
        if (selectedNodeIds.isEmpty() || !Double.isFinite(targetY)) {
            return false;
        }
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        pushUndoSnapshot();
        boolean any = false;
        for (int id : selectedNodeIds) {
            TrackNode node = nodes.get(id);
            if (node != null) {
                node.pos = math.vec3d(node.pos.x(), clamped, node.pos.z());
                markConnectedEdgesDirty(node.id);
                any = true;
            }
        }
        return any;
    }

    public boolean snapSelectedNodesToGround(java.util.function.ToDoubleBiFunction<Double, Double> groundLookup) {
        if (selectedNodeIds.isEmpty() || groundLookup == null) {
            return false;
        }
        pushUndoSnapshot();
        boolean any = false;
        for (int id : selectedNodeIds) {
            TrackNode node = nodes.get(id);
            if (node != null) {
                double gy = groundLookup.applyAsDouble(node.pos.x(), node.pos.z());
                if (Double.isFinite(gy)) {
                    node.pos = math.vec3d(node.pos.x(), Math.max(-64.0, Math.min(320.0, gy)), node.pos.z());
                    markConnectedEdgesDirty(node.id);
                    any = true;
                }
            }
        }
        return any;
    }

    public boolean snapAllNodesToGround(java.util.function.ToDoubleBiFunction<Double, Double> groundLookup) {
        if (nodes.isEmpty() || groundLookup == null) {
            return false;
        }
        pushUndoSnapshot();
        boolean any = false;
        for (TrackNode node : nodes.values()) {
            double gy = groundLookup.applyAsDouble(node.pos.x(), node.pos.z());
            if (Double.isFinite(gy)) {
                node.pos = math.vec3d(node.pos.x(), Math.max(-64.0, Math.min(320.0, gy)), node.pos.z());
                any = true;
            }
        }
        if (any) {
            markAllDirty();
        }
        return any;
    }

    public boolean setAllNodesY(double targetY) {
        if (nodes.isEmpty() || !Double.isFinite(targetY)) {
            return false;
        }
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        pushUndoSnapshot();
        for (TrackNode node : nodes.values()) {
            node.pos = math.vec3d(node.pos.x(), clamped, node.pos.z());
        }
        markAllDirty();
        return true;
    }

    public boolean setNodeYRaw(int nodeId, double targetY) {
        TrackNode node = nodes.get(nodeId);
        if (node == null || !Double.isFinite(targetY)) {
            return false;
        }
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        if (Math.abs(node.pos.y() - clamped) < 1e-4) {
            return false;
        }
        node.pos = math.vec3d(node.pos.x(), clamped, node.pos.z());
        markConnectedEdgesDirty(node.id);
        return true;
    }

    public boolean setNodeY(int nodeId, double targetY) {
        TrackNode node = nodes.get(nodeId);
        if (node == null || !Double.isFinite(targetY)) {
            return false;
        }
        double clamped = Math.max(-64.0, Math.min(320.0, targetY));
        if (Math.abs(node.pos.y() - clamped) < 1e-4) {
            return false;
        }
        pushUndoSnapshot();
        return setNodeYRaw(nodeId, clamped);
    }

    public boolean setNodesYMap(Map<Integer, Double> yByNodeId) {
        if (yByNodeId == null || yByNodeId.isEmpty()) {
            return false;
        }
        boolean anyChange = false;
        for (Map.Entry<Integer, Double> entry : yByNodeId.entrySet()) {
            TrackNode node = nodes.get(entry.getKey());
            Double rawY = entry.getValue();
            if (node == null || rawY == null || !Double.isFinite(rawY)) {
                continue;
            }
            double clamped = Math.max(-64.0, Math.min(320.0, rawY));
            if (Math.abs(node.pos.y() - clamped) >= 1e-4) {
                anyChange = true;
                break;
            }
        }
        if (!anyChange) {
            return false;
        }
        pushUndoSnapshot();
        for (Map.Entry<Integer, Double> entry : yByNodeId.entrySet()) {
            TrackNode node = nodes.get(entry.getKey());
            Double rawY = entry.getValue();
            if (node == null || rawY == null || !Double.isFinite(rawY)) {
                continue;
            }
            double clamped = Math.max(-64.0, Math.min(320.0, rawY));
            if (Math.abs(node.pos.y() - clamped) >= 1e-4) {
                node.pos = math.vec3d(node.pos.x(), clamped, node.pos.z());
                markConnectedEdgesDirty(node.id);
            }
        }
        return true;
    }

    public boolean nudgeSelectedNodeY(double deltaY) {
        if (selectedNodeIds.isEmpty()) {
            return false;
        }
        pushUndoSnapshot();
        boolean any = false;
        for (int id : selectedNodeIds) {
            TrackNode node = nodes.get(id);
            if (node != null) {
                node.pos = node.pos.add(0, deltaY, 0);
                markConnectedEdgesDirty(node.id);
                any = true;
            }
        }
        return any;
    }

    public boolean nudgeSelectedXZ(double dx, double dz) {
        if (selectedNodeIds.isEmpty() || (Math.abs(dx) < 1e-6 && Math.abs(dz) < 1e-6)) {
            return false;
        }
        pushUndoSnapshot();
        boolean any = false;
        for (int id : selectedNodeIds) {
            TrackNode node = nodes.get(id);
            if (node != null) {
                node.pos = node.pos.add(dx, 0.0, dz);
                markConnectedEdgesDirty(node.id);
                any = true;
            }
        }
        return any;
    }

    public TrackEdge findNearestEdge(IVec3d worldPos, double maxDist) {
        TrackEdge best = null;
        double bestDistSq = maxDist * maxDist;
        for (TrackEdge edge : edges.values()) {
            TrackNode a = nodes.get(edge.nodeAId);
            TrackNode b = nodes.get(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double dSq;
            if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
                dSq = distSqPointToSegmentXZ(worldPos.x(), worldPos.z(), a.pos.x(), a.pos.z(), b.pos.x(), b.pos.z());
            } else {
                double[] lens = effectiveHandleLengths(edge, a, b);
                IVec3d p0 = a.pos;
                IVec3d p1 = a.pos.add(math.fromYaw(lens[0], edge.departureYawAtA(a)));
                IVec3d p2 = b.pos.add(math.fromYaw(lens[1], edge.departureYawAtB(b)));
                IVec3d p3 = b.pos;
                dSq = Double.MAX_VALUE;
                int steps = Math.max(24, Math.min(96, (int) Math.ceil(p0.distanceTo(p3) * 0.25)));
                IVec3d prev = p0;
                for (int i = 1; i <= steps; i++) {
                    IVec3d curr = evalCubic(math, p0, p1, p2, p3, i / (double) steps);
                    double segDSq = distSqPointToSegmentXZ(worldPos.x(), worldPos.z(), prev.x(), prev.z(), curr.x(), curr.z());
                    if (segDSq < dSq) {
                        dSq = segDSq;
                    }
                    prev = curr;
                }
            }
            if (dSq <= bestDistSq) {
                bestDistSq = dSq;
                best = edge;
            }
        }
        return best;
    }

    private static double distSqPointToSegmentXZ(double px, double pz, double ax, double az, double bx, double bz) {
        double abx = bx - ax;
        double abz = bz - az;
        double lenSq = abx * abx + abz * abz;
        if (lenSq < 1e-8) {
            double dx = px - ax;
            double dz = pz - az;
            return dx * dx + dz * dz;
        }
        double t = ((px - ax) * abx + (pz - az) * abz) / lenSq;
        if (t < 0.0) t = 0.0;
        else if (t > 1.0) t = 1.0;
        double cx = ax + abx * t;
        double cz = az + abz * t;
        double dx = px - cx;
        double dz = pz - cz;
        return dx * dx + dz * dz;
    }

    public boolean deleteSelectedNode() {
        if (selectedNodeIds.isEmpty()) {
            return false;
        }
        pushUndoSnapshot();
        for (int id : selectedNodeIds) {
            nodes.remove(id);
        }
        Iterator<Map.Entry<Integer, TrackEdge>> it = edges.entrySet().iterator();
        while (it.hasNext()) {
            TrackEdge e = it.next().getValue();
            if (selectedNodeIds.contains(e.nodeAId) || selectedNodeIds.contains(e.nodeBId)) {
                it.remove();
            }
        }
        if (grabbedNodeId != null && selectedNodeIds.contains(grabbedNodeId)) {
            grabbedNodeId = null;
        }
        setSingleSelection(null);
        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    public boolean addOrConnectNode(IVec3d worldPos, float fallbackYaw) {
        TrackNode prev = getNode(selectedNodeId);
        if (prev != null && prev.pos.distanceTo(worldPos) < 1.0) {
            return false;
        }
        if (prev != null && edges.size() >= MAX_EDGES) {
            return false;
        }
        pushUndoSnapshot();

        // First segment of a new chain is naturally straight unless the user manually rotated start.
        if (prev != null && prev.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            int attached = countEdgesForNode(prev.id);
            if (attached == 0 && !prev.yawManuallySet) {
                prev.yaw = math.toYaw(worldPos.subtract(prev.pos));
            } else if (!arcAssist && countEdgesOnPort(prev.id, 1) == 0) {
                // Figma/Catmull-Rom auto-smoothing for continuing a single CUSTOM chain.
                TrackEdge incoming = findSingleIncomingCustomEdge(prev.id);
                if (incoming != null) {
                    TrackNode before = nodes.get(incoming.nodeAId);
                    if (before != null) {
                        prev.yaw = math.toYaw(worldPos.subtract(before.pos));
                        markConnectedEdgesDirty(prev.id);
                    }
                }
            }
        }

        float newYaw = (prev != null) ? math.toYaw(worldPos.subtract(prev.pos)) : fallbackYaw;
        TrackNode created = createNodeRaw(worldPos, newYaw, TrackNode.NodeKind.ENDPOINT);

        if (prev != null) {
            int portA = portForDirection(math, prev.yaw, worldPos.subtract(prev.pos));
            float depYawA = (portA >= 0) ? prev.yaw : TrackNode.normalizeYaw(prev.yaw + 180f);
            boolean createsTurnout = countEdgesOnPort(prev.id, portA) >= 1;
            if (createsTurnout && prev.kind != TrackNode.NodeKind.SWITCH_ROOT) {
                prev.kind = TrackNode.NodeKind.SWITCH_ROOT;
                markConnectedEdgesDirty(prev.id);
            }

            TrackEdge.EdgeKind kind;
            if (createsTurnout || (branchingFromSwitch && prev.kind == TrackNode.NodeKind.SWITCH_ROOT)) {
                kind = TrackEdge.EdgeKind.SWITCH_DIVERGING;
            } else {
                boolean flat = Math.abs(worldPos.y() - prev.pos.y()) < 0.05;
                float chordYaw = math.toYaw(worldPos.subtract(prev.pos));
                boolean collinear = flat && GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f;
                kind = collinear ? TrackEdge.EdgeKind.STRAIGHT : TrackEdge.EdgeKind.CUSTOM;
            }
            branchingFromSwitch = false;

            double hA = 0;
            double hB = 0;
            if (kind != TrackEdge.EdgeKind.STRAIGHT && arcAssist) {
                ArcSolution arc = solveCircularArc(math, prev.pos, depYawA, worldPos);
                if (arc != null) {
                    created.yaw = arc.endYaw();
                    created.yawManuallySet = true;
                    hA = arc.handleLen();
                    hB = arc.handleLen();
                }
            }
            createEdgeRaw(prev.id, created.id, hA, hB, kind, false, portA, -1);
        }

        setSingleSelection(created.id);
        markDirty();
        return true;
    }

    /**
     * Creates a standalone starting ENDPOINT node with explicit yaw state.
     */
    public boolean addStartNode(IVec3d pos, float yaw, boolean yawManuallySet) {
        pushUndoSnapshot();
        TrackNode created = createNodeRaw(pos, TrackNode.normalizeYaw(yaw), TrackNode.NodeKind.ENDPOINT);
        created.yawManuallySet = yawManuallySet;
        branchingFromSwitch = false;
        setSingleSelection(created.id);
        markDirty();
        return true;
    }

    /**
     * Pen Line mode: extends the selected node with a strict straight segment (or sloped straight).
     */
    public boolean addStraightSegment(IVec3d worldPos, float fallbackYaw) {
        TrackNode prev = getNode(selectedNodeId);
        if (prev == null) {
            return addStartNode(worldPos, fallbackYaw, false);
        }
        if (prev.pos.distanceTo(worldPos) < 1.0 || edges.size() >= MAX_EDGES) {
            return false;
        }
        pushUndoSnapshot();

        if (prev.kind != TrackNode.NodeKind.SWITCH_ROOT && countEdgesForNode(prev.id) == 0 && !prev.yawManuallySet) {
            prev.yaw = math.toYaw(worldPos.subtract(prev.pos));
        }

        IVec3d delta = worldPos.subtract(prev.pos);
        int portA = portForDirection(math, prev.yaw, delta);
        float depYawA = (portA >= 0) ? prev.yaw : TrackNode.normalizeYaw(prev.yaw + 180f);
        boolean createsTurnout = countEdgesOnPort(prev.id, portA) >= 1;
        if (createsTurnout && prev.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            prev.kind = TrackNode.NodeKind.SWITCH_ROOT;
            markConnectedEdgesDirty(prev.id);
        }

        TrackEdge.EdgeKind kind;
        if (createsTurnout || (branchingFromSwitch && prev.kind == TrackNode.NodeKind.SWITCH_ROOT)) {
            kind = TrackEdge.EdgeKind.SWITCH_DIVERGING;
        } else {
            boolean flat = Math.abs(worldPos.y() - prev.pos.y()) < 0.05;
            float chordYaw = math.toYaw(delta);
            boolean collinear = flat && GraphCompiler.angleDelta(depYawA, chordYaw) < 2.0f;
            kind = collinear ? TrackEdge.EdgeKind.STRAIGHT : TrackEdge.EdgeKind.CUSTOM;
        }
        branchingFromSwitch = false;

        TrackNode created = createNodeRaw(worldPos, depYawA, TrackNode.NodeKind.ENDPOINT);
        created.yawManuallySet = true;
        createEdgeRaw(prev.id, created.id, 0.0, 0.0, kind, false, portA, -1);

        setSingleSelection(created.id);
        markDirty();
        return true;
    }

    /**
     * Resolves which port an arc should depart from: prefers the single open port
     * on non-switch endpoints so dragging past 90° never flips onto occupied track.
     */
    public int resolveArcDeparturePort(TrackNode node, IVec3d delta) {
        if (node != null && node.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            int plus = countEdgesOnPort(node.id, 1);
            int minus = countEdgesOnPort(node.id, -1);
            if (plus == 0 && minus > 0) {
                return 1;
            }
            if (minus == 0 && plus > 0) {
                return -1;
            }
        }
        return portForDirection(math, node.yaw, delta);
    }

    /**
     * Computes an intuitive departure yaw for a fresh un-dragged curve start node:
     * aims toward the incoming control point (clamped within ±75° of the chord).
     */
    public static float computeAutoCurveStartYaw(IMathAdapter math, IVec3d startPos, IVec3d endPos, float endYaw, double handleLenB) {
        IVec3d delta = endPos.subtract(startPos);
        float chordYaw = math.toYaw(delta);
        if (handleLenB > 0.1) {
            IVec3d p2 = endPos.add(math.fromYaw(handleLenB, TrackNode.normalizeYaw(endYaw + 180f)));
            IVec3d toP2 = p2.subtract(startPos);
            if (toP2.x() * toP2.x() + toP2.z() * toP2.z() > 1.0) {
                float aimYaw = math.toYaw(toP2);
                double diff = ((aimYaw - chordYaw + 540.0) % 360.0) - 180.0;
                double clamped = Math.max(-75.0, Math.min(75.0, diff));
                return TrackNode.normalizeYaw((float) (chordYaw + clamped));
            }
        }
        return chordYaw;
    }

    /**
     * Pen Curve / S-Curve mode: extends the selected node with an explicit cubic Bézier edge.
     */
    public boolean addCustomCurveNode(IVec3d worldPos, float endYaw, double handleLenA, double handleLenB, boolean endYawManual) {
        TrackNode prev = getNode(selectedNodeId);
        if (prev == null || prev.pos.distanceTo(worldPos) < 1.0 || edges.size() >= MAX_EDGES) {
            return false;
        }
        pushUndoSnapshot();

        if (prev.kind != TrackNode.NodeKind.SWITCH_ROOT && countEdgesForNode(prev.id) == 0 && !prev.yawManuallySet) {
            prev.yaw = computeAutoCurveStartYaw(math, prev.pos, worldPos, endYaw, handleLenB);
        }

        IVec3d delta = worldPos.subtract(prev.pos);
        int portA = portForDirection(math, prev.yaw, delta);
        boolean createsTurnout = countEdgesOnPort(prev.id, portA) >= 1;
        if (createsTurnout && prev.kind != TrackNode.NodeKind.SWITCH_ROOT) {
            prev.kind = TrackNode.NodeKind.SWITCH_ROOT;
            markConnectedEdgesDirty(prev.id);
        }

        TrackEdge.EdgeKind kind = (createsTurnout || (branchingFromSwitch && prev.kind == TrackNode.NodeKind.SWITCH_ROOT))
                ? TrackEdge.EdgeKind.SWITCH_DIVERGING
                : TrackEdge.EdgeKind.CUSTOM;
        branchingFromSwitch = false;

        TrackNode created = createNodeRaw(worldPos, TrackNode.normalizeYaw(endYaw), TrackNode.NodeKind.ENDPOINT);
        created.yawManuallySet = endYawManual;
        createEdgeRaw(prev.id, created.id, Math.max(0.0, handleLenA), Math.max(0.0, handleLenB), kind, false, portA, -1);

        setSingleSelection(created.id);
        markDirty();
        return true;
    }

    /**
     * Pen Arc mode (tangent-continued): extends from selected node with an exact circular arc.
     * Falls back to straight if collinear; returns false if sweep is too sharp (> 82°).
     */
    public boolean addTangentArcNode(IVec3d worldPos) {
        TrackNode prev = getNode(selectedNodeId);
        if (prev == null || prev.pos.distanceTo(worldPos) < 1.0 || edges.size() >= MAX_EDGES) {
            return false;
        }
        IVec3d delta = worldPos.subtract(prev.pos);
        int portA = resolveArcDeparturePort(prev, delta);
        float depYawA = (portA >= 0) ? prev.yaw : TrackNode.normalizeYaw(prev.yaw + 180f);
        ArcSolution arc = solveCircularArc(math, prev.pos, depYawA, worldPos);
        if (arc != null) {
            prev.yawManuallySet = true;
            return addCustomCurveNode(worldPos, arc.endYaw(), arc.handleLen(), arc.handleLen(), true);
        }
        float chordYaw = math.toYaw(delta);
        if (GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f) {
            return addStraightSegment(worldPos, prev.yaw);
        }
        return false;
    }

    /**
     * Pen Arc mode (3-point from scratch): connects selected node to endPos using sol.
     * Automatically splits sweeps > 120° into two smooth circular segments.
     */
    public boolean addThreePointArc(IVec3d endPos, ThreePointArcSolution sol) {
        TrackNode prev = getNode(selectedNodeId);
        if (sol == null || prev == null || prev.pos.distanceTo(endPos) < 1.0) {
            return false;
        }
        int neededEdges = sol.needsSplit() ? 2 : 1;
        if (edges.size() + neededEdges > MAX_EDGES) {
            return false;
        }
        pushUndoSnapshot();

        prev.yaw = TrackNode.normalizeYaw(sol.startYaw());
        prev.yawManuallySet = true;
        markConnectedEdgesDirty(prev.id);

        if (!sol.needsSplit()) {
            TrackNode endNode = createNodeRaw(endPos, TrackNode.normalizeYaw(sol.endYaw()), TrackNode.NodeKind.ENDPOINT);
            endNode.yawManuallySet = true;
            createEdgeRaw(prev.id, endNode.id, sol.singleHandleLen(), sol.singleHandleLen(), TrackEdge.EdgeKind.CUSTOM, false, 1, -1);
            setSingleSelection(endNode.id);
        } else {
            TrackNode midNode = createNodeRaw(sol.midPos(), TrackNode.normalizeYaw(sol.midYaw()), TrackNode.NodeKind.WAYPOINT);
            midNode.yawManuallySet = true;
            TrackNode endNode = createNodeRaw(endPos, TrackNode.normalizeYaw(sol.endYaw()), TrackNode.NodeKind.ENDPOINT);
            endNode.yawManuallySet = true;
            createEdgeRaw(prev.id, midNode.id, sol.splitHandleLen(), sol.splitHandleLen(), TrackEdge.EdgeKind.CUSTOM, false, 1, -1);
            createEdgeRaw(midNode.id, endNode.id, sol.splitHandleLen(), sol.splitHandleLen(), TrackEdge.EdgeKind.CUSTOM, false, 1, -1);
            setSingleSelection(endNode.id);
        }

        branchingFromSwitch = false;
        markDirty();
        return true;
    }

    public int countEdgesForNode(int nodeId) {
        int count = 0;
        for (TrackEdge e : edges.values()) {
            if (e.nodeAId == nodeId || e.nodeBId == nodeId) {
                count++;
            }
        }
        return count;
    }

    /**
     * If branching a new edge off a non-switch node that already lies on a straight/collinear
     * track, auto-promote it into a genuine IR SWITCH_ROOT so the branch switches cleanly
     * without origin-block conflicts!
     */
    private boolean tryPromoteNodeToSwitch(TrackNode node, IVec3d branchTarget) {
        if (node.kind == TrackNode.NodeKind.SWITCH_ROOT) {
            return true;
        }
        // Only auto-promote when branching a 3rd edge off an existing interior node.
        // Extending a free endpoint (0 or 1 edge) must stay a continuous straight or curve!
        if (countEdgesForNode(node.id) < 2) {
            return false;
        }
        TrackEdge straightEdge = null;
        float mainYaw = node.yaw;
        for (TrackEdge e : edges.values()) {
            TrackNode other = null;
            if (e.nodeAId == node.id) {
                other = nodes.get(e.nodeBId);
            } else if (e.nodeBId == node.id) {
                other = nodes.get(e.nodeAId);
            }
            if (other == null) {
                continue;
            }
            IVec3d d = other.pos.subtract(node.pos);
            float chord = math.toYaw(d);
            if (e.kind == TrackEdge.EdgeKind.STRAIGHT
                    || (e.kind == TrackEdge.EdgeKind.CUSTOM && Math.abs(d.y()) < 0.05
                        && GraphCompiler.angleDelta(GraphCompiler.orientToward(math, node.yaw, d), chord) < 5.0f)) {
                straightEdge = e;
                mainYaw = chord;
                break;
            }
        }
        if (straightEdge == null) {
            // Promoting a waypoint on a curve / split switch curve: RailInfoMixin compiles it
            // directly into a true curved-to-curved switch with ZERO straight stubs!
            if (countEdgesForNode(node.id) >= 2) {
                node.kind = TrackNode.NodeKind.SWITCH_ROOT;
                node.yaw = GraphCompiler.orientToward(math, node.yaw, branchTarget.subtract(node.pos));
                markConnectedEdgesDirty(node.id);
                return true;
            }
            return false;
        }
        // Orient along whichever direction of the straight edge faces toward branchTarget
        // (works whether the straight edge was drawn North->South or South->North).
        float orientedMainYaw = GraphCompiler.orientToward(math, mainYaw, branchTarget.subtract(node.pos));
        node.kind = TrackNode.NodeKind.SWITCH_ROOT;
        node.yaw = orientedMainYaw;
        straightEdge.kind = TrackEdge.EdgeKind.STRAIGHT;
        if (straightEdge.nodeAId == node.id) {
            straightEdge.isSwitchMain = true;
        }
        markConnectedEdgesDirty(node.id);
        return true;
    }

    /**
     * When a SWITCH_ROOT sits on a curved edge, inserts a short straight stock leg ahead of the
     * switch along fwdYaw so IR's BuilderSwitch straight stock rail merges cleanly into the curve.
     */
    private void ensureStraightStockLeg(TrackNode node, float fwdYaw, IVec3d branchTarget) {
        IVec3d fwdDir = math.fromYaw(1.0, fwdYaw);
        TrackEdge aheadEdge = null;
        TrackNode aheadNode = null;
        double bestDot = 0.0;

        for (TrackEdge e : edges.values()) {
            TrackNode other = null;
            if (e.nodeAId == node.id) {
                other = nodes.get(e.nodeBId);
            } else if (e.nodeBId == node.id) {
                other = nodes.get(e.nodeAId);
            }
            if (other == null) {
                continue;
            }
            IVec3d d = other.pos.subtract(node.pos);
            double dot = d.x() * fwdDir.x() + d.z() * fwdDir.z();
            if (dot > bestDot) {
                bestDot = dot;
                aheadEdge = e;
                aheadNode = other;
            }
        }
        if (aheadEdge == null || aheadNode == null || aheadEdge.kind == TrackEdge.EdgeKind.STRAIGHT) {
            return;
        }
        double dist = aheadNode.pos.distanceTo(node.pos);
        if (dist < 6.5 || edges.size() + 1 > MAX_EDGES) {
            return;
        }

        double bDist = branchTarget.subtract(node.pos).length();
        double defaultH = Math.max(1.0, bDist / 2.0 * Math.max(0.1, baseSettings.curvosity()));
        IVec3d bCtrl1 = node.pos.add(math.fromYaw(defaultH, fwdYaw));
        float bBackYaw = GraphCompiler.orientToward(math, node.yaw, node.pos.subtract(branchTarget));
        IVec3d bCtrl2 = branchTarget.add(math.fromYaw(defaultH, bBackYaw));
        double requiredLen = GraphCompiler.estimateSwitchStraightLength(math, 
                node.pos, fwdYaw, bCtrl1, bCtrl2, branchTarget, baseSettings.gauge().scale());
        double stockLen = Math.max(4.0, Math.min(dist - 2.5, requiredLen));
        IVec3d exitPos = node.pos.add(math.fromYaw(stockLen, fwdYaw));
        TrackNode exitNode = createNodeRaw(exitPos, fwdYaw, TrackNode.NodeKind.WAYPOINT);
        exitNode.yawManuallySet = true;

        TrackEdge.EdgeKind origKind = aheadEdge.kind;
        double origHandleA = aheadEdge.handleLenA;
        edges.remove(aheadEdge.id);

        createEdgeRaw(node.id, exitNode.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);

        if (origKind == TrackEdge.EdgeKind.SWITCH_DIVERGING && aheadNode.kind == TrackNode.NodeKind.SWITCH_ROOT) {
            createEdgeRaw(aheadNode.id, exitNode.id, origHandleA, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
        } else {
            double hA = 0;
            double hB = 0;
            ArcSolution arc = solveCircularArc(math, exitPos, fwdYaw, aheadNode.pos);
            if (arc != null) {
                hA = arc.handleLen();
                hB = arc.handleLen();
            }
            createEdgeRaw(exitNode.id, aheadNode.id, hA, hB, TrackEdge.EdgeKind.CUSTOM, false);
        }
    }

    /**
     * Smooths the selected interior node's tangent along its two neighbors and resets incident curve handles.
     */
    public boolean smoothSelectedNode() {
        TrackNode node = getNode(selectedNodeId);
        if (node == null) {
            return false;
        }
        List<TrackNode> neighbors = new ArrayList<>();
        List<TrackEdge> incident = new ArrayList<>();
        for (TrackEdge e : edges.values()) {
            if (e.nodeAId == node.id) {
                TrackNode o = nodes.get(e.nodeBId);
                if (o != null) {
                    neighbors.add(o);
                    incident.add(e);
                }
            } else if (e.nodeBId == node.id) {
                TrackNode o = nodes.get(e.nodeAId);
                if (o != null) {
                    neighbors.add(o);
                    incident.add(e);
                }
            }
        }
        if (neighbors.size() != 2) {
            return false;
        }
        pushUndoSnapshot();
        float chordYaw = math.toYaw(neighbors.get(1).pos.subtract(neighbors.get(0).pos));
        node.yaw = GraphCompiler.orientToward(math, chordYaw, math.fromYaw(1.0, node.yaw));
        node.yawManuallySet = true;
        for (int i = 0; i < incident.size(); i++) {
            TrackEdge e = incident.get(i);
            TrackNode o = neighbors.get(i);
            e.setPortAt(node.id, portForDirection(math, node.yaw, o.pos.subtract(node.pos)));
            if (e.kind == TrackEdge.EdgeKind.CUSTOM) {
                e.handleLenA = 0;
                e.handleLenB = 0;
            }
        }
        markConnectedEdgesDirty(node.id);
        return true;
    }

    public static final class StraightenResult {
        private final boolean ok;
        private final int segmentsStraightened;
        private final String message;

        public StraightenResult(boolean ok, int segmentsStraightened, String message) {
            this.ok = ok;
            this.segmentsStraightened = segmentsStraightened;
            this.message = message;
        }

        public boolean ok() {
            return ok;
        }

        public int segmentsStraightened() {
            return segmentsStraightened;
        }

        public String message() {
            return message;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof StraightenResult)) return false;
            StraightenResult that = (StraightenResult) o;
            return ok == that.ok
                    && segmentsStraightened == that.segmentsStraightened
                    && Objects.equals(message, that.message);
        }

        @Override
        public int hashCode() {
            return Objects.hash(ok, segmentsStraightened, message);
        }

        @Override
        public String toString() {
            return "StraightenResult[ok=" + ok
                    + ", segmentsStraightened=" + segmentsStraightened
                    + ", message=" + message + "]";
        }
    }

    private static final class PathResult {
        private final List<Integer> nodes;
        private final List<TrackEdge> edges;

        private PathResult(List<Integer> nodes, List<TrackEdge> edges) {
            this.nodes = nodes;
            this.edges = edges;
        }

        private List<Integer> nodes() {
            return nodes;
        }

        private List<TrackEdge> edges() {
            return edges;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PathResult)) return false;
            PathResult that = (PathResult) o;
            return Objects.equals(nodes, that.nodes)
                    && Objects.equals(edges, that.edges);
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodes, edges);
        }

        @Override
        public String toString() {
            return "PathResult[nodes=" + nodes + ", edges=" + edges + "]";
        }
    }

    private PathResult findPathBetween(int startId, int endId, Set<Integer> allowedNodes) {
        if (!nodes.containsKey(startId) || !nodes.containsKey(endId) || startId == endId) {
            return null;
        }
        Map<Integer, Integer> parentNode = new HashMap<>();
        Map<Integer, TrackEdge> parentEdge = new HashMap<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        parentNode.put(startId, -1);
        queue.add(startId);

        while (!queue.isEmpty()) {
            int curr = queue.poll();
            if (curr == endId) {
                break;
            }
            List<TrackEdge> incident = new ArrayList<>();
            for (TrackEdge e : edges.values()) {
                if (e.nodeAId != curr && e.nodeBId != curr) {
                    continue;
                }
                int other = e.otherNodeId(curr);
                if (allowedNodes != null && !allowedNodes.contains(other)) {
                    continue;
                }
                incident.add(e);
            }
            incident.sort(Comparator
                    .comparingInt((TrackEdge e) -> e.isSwitchMain ? 0 : (e.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING ? 1 : 2))
                    .thenComparingInt(e -> e.id));
            for (TrackEdge e : incident) {
                int next = e.otherNodeId(curr);
                if (!parentNode.containsKey(next)) {
                    parentNode.put(next, curr);
                    parentEdge.put(next, e);
                    queue.add(next);
                }
            }
        }
        if (!parentNode.containsKey(endId)) {
            return null;
        }
        List<Integer> pathNodes = new ArrayList<>();
        List<TrackEdge> pathEdges = new ArrayList<>();
        int cur = endId;
        while (cur != -1) {
            pathNodes.add(cur);
            TrackEdge pe = parentEdge.get(cur);
            if (pe != null) {
                pathEdges.add(pe);
            }
            cur = parentNode.get(cur);
        }
        Collections.reverse(pathNodes);
        Collections.reverse(pathEdges);
        return new PathResult(pathNodes, pathEdges);
    }

    private int findFarthestInSubgraph(int startId, Set<Integer> allowed) {
        Map<Integer, Integer> dist = new HashMap<>();
        ArrayDeque<Integer> queue = new ArrayDeque<>();
        dist.put(startId, 0);
        queue.add(startId);
        int farthest = startId;
        int maxD = 0;
        while (!queue.isEmpty()) {
            int curr = queue.poll();
            int d = dist.get(curr);
            if (d > maxD) {
                maxD = d;
                farthest = curr;
            }
            for (TrackEdge e : edges.values()) {
                if (e.nodeAId != curr && e.nodeBId != curr) {
                    continue;
                }
                int next = e.otherNodeId(curr);
                if (allowed.contains(next) && !dist.containsKey(next)) {
                    dist.put(next, d + 1);
                    queue.add(next);
                }
            }
        }
        return farthest;
    }

    /**
     * Straightens the selected pair or connected chain (Option A):
     * projects intermediate nodes onto the horizontal line A → B (preserving Y),
     * aligns non-switch yaws to the chord, promotes kinked adjacent straight edges
     * to CUSTOM so outside tracks remain smooth, and converts path edges to STRAIGHT.
     */
    public StraightenResult straightenSelectedPath() {
        if (selectedNodeIds.size() < 2) {
            return new StraightenResult(false, 0, "Select 2 connected nodes or a track chain");
        }
        PathResult pathResult = null;
        if (selectedNodeIds.size() == 2) {
            Iterator<Integer> it = selectedNodeIds.iterator();
            int aId = it.next();
            int bId = it.next();
            pathResult = findPathBetween(aId, bId, null);
            if (pathResult == null) {
                return new StraightenResult(false, 0, "Selected nodes are not connected");
            }
        } else {
            Set<Integer> allowed = new HashSet<>(selectedNodeIds);
            int seed = allowed.iterator().next();
            int endA = findFarthestInSubgraph(seed, allowed);
            int endB = findFarthestInSubgraph(endA, allowed);
            pathResult = findPathBetween(endA, endB, allowed);
            if (pathResult == null || pathResult.nodes().size() < 2) {
                return new StraightenResult(false, 0, "Selected nodes must form a connected path");
            }
        }

        List<Integer> path = pathResult.nodes();
        List<TrackEdge> pathEdges = pathResult.edges();
        TrackNode first = nodes.get(path.get(0));
        TrackNode last = nodes.get(path.get(path.size() - 1));
        if (first == null || last == null) {
            return new StraightenResult(false, 0, "Selected nodes not found");
        }
        double dx = last.pos.x() - first.pos.x();
        double dz = last.pos.z() - first.pos.z();
        double chordLen = Math.hypot(dx, dz);
        if (chordLen < 0.5) {
            return new StraightenResult(false, 0, "Endpoints are too close to straighten");
        }
        double ux = dx / chordLen;
        double uz = dz / chordLen;
        float chordYaw = math.toYaw(math.vec3d(dx, 0.0, dz));

        pushUndoSnapshot();

        // 1. Project intermediate nodes strictly along A → B in XZ (preserving Y)
        double prevT = 0.0;
        int intermediateCount = path.size() - 2;
        for (int i = 1; i <= intermediateCount; i++) {
            TrackNode mid = nodes.get(path.get(i));
            if (mid == null) {
                continue;
            }
            double projT = (mid.pos.x() - first.pos.x()) * ux + (mid.pos.z() - first.pos.z()) * uz;
            double minT = Math.min(chordLen - 0.5, prevT + 0.5);
            double maxT = Math.max(minT, chordLen - 0.5 * (intermediateCount - i + 1));
            double clampedT = Math.max(minT, Math.min(maxT, projT));
            prevT = clampedT;
            mid.pos = math.vec3d(first.pos.x() + ux * clampedT, mid.pos.y(), first.pos.z() + uz * clampedT);
        }

        // 2. Align non-switch node yaws & protect outside straight edges from kinking
        Set<Integer> pathEdgeIds = new HashSet<>();
        for (TrackEdge pe : pathEdges) {
            pathEdgeIds.add(pe.id);
        }
        for (int id : path) {
            TrackNode n = nodes.get(id);
            if (n == null) {
                continue;
            }
            if (n.kind != TrackNode.NodeKind.SWITCH_ROOT) {
                n.yaw = GraphCompiler.orientToward(math, chordYaw, math.fromYaw(1.0, n.yaw));
                n.yawManuallySet = true;
            }
            for (TrackEdge e : edges.values()) {
                if (e.nodeAId != n.id && e.nodeBId != n.id) {
                    continue;
                }
                TrackNode other = nodes.get(e.otherNodeId(n.id));
                if (other == null) {
                    continue;
                }
                e.setPortAt(n.id, portForDirection(math, n.yaw, other.pos.subtract(n.pos)));
                if (!pathEdgeIds.contains(e.id) && e.kind == TrackEdge.EdgeKind.STRAIGHT) {
                    float depYaw = (e.nodeAId == n.id) ? e.departureYawAtA(n) : e.departureYawAtB(n);
                    float segYaw = math.toYaw(other.pos.subtract(n.pos));
                    if (GraphCompiler.angleDelta(depYaw, segYaw) > 2.0f) {
                        e.kind = TrackEdge.EdgeKind.CUSTOM;
                        e.handleLenA = 0.0;
                        e.handleLenB = 0.0;
                    }
                }
            }
        }

        // 3. Re-sync ports and flatten path edges to STRAIGHT (preserving misaligned switch roots)
        for (TrackEdge e : pathEdges) {
            TrackNode a = nodes.get(e.nodeAId);
            TrackNode b = nodes.get(e.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            e.portA = portForDirection(math, a.yaw, b.pos.subtract(a.pos));
            e.portB = portForDirection(math, b.yaw, a.pos.subtract(b.pos));
            e.handleLenA = 0.0;
            e.handleLenB = 0.0;
            boolean misalignedSwitchA = a.kind == TrackNode.NodeKind.SWITCH_ROOT
                    && GraphCompiler.angleDelta(a.yaw, chordYaw) > 5.0f
                    && GraphCompiler.angleDelta(TrackNode.normalizeYaw(a.yaw + 180f), chordYaw) > 5.0f;
            boolean misalignedSwitchB = b.kind == TrackNode.NodeKind.SWITCH_ROOT
                    && GraphCompiler.angleDelta(b.yaw, chordYaw) > 5.0f
                    && GraphCompiler.angleDelta(TrackNode.normalizeYaw(b.yaw + 180f), chordYaw) > 5.0f;
            if (e.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING && !misalignedSwitchA && !misalignedSwitchB) {
                e.kind = TrackEdge.EdgeKind.STRAIGHT;
            }
        }

        for (int id : path) {
            markConnectedEdgesDirty(id);
        }
        return new StraightenResult(true, pathEdges.size(),
                String.format("Straightened %d segment(s) (%.1f°)", pathEdges.size(), chordYaw));
    }
    public boolean snapSelectedNodeYaw(float stepDeg) {
        TrackNode node = getNode(selectedNodeId);
        if (node == null || stepDeg <= 0f) {
            return false;
        }
        pushUndoSnapshot();
        node.yaw = TrackNode.normalizeYaw(Math.round(node.yaw / stepDeg) * stepDeg);
        node.yawManuallySet = true;
        markConnectedEdgesDirty(node.id);
        return true;
    }

    /**
     * Explicitly promotes the selected interior node (>= 2 edges) into a SWITCH_ROOT,
     * inserting a clean straight stock leg if it sits on a curve.
     */
    public boolean promoteSelectedNodeToSwitch() {
        TrackNode node = getNode(selectedNodeId);
        if (node == null || node.kind == TrackNode.NodeKind.SWITCH_ROOT || countEdgesForNode(node.id) < 2) {
            return false;
        }
        pushUndoSnapshot();
        boolean ok = tryPromoteNodeToSwitch(node, node.pos.add(math.fromYaw(8.0, node.yaw)));
        if (ok) {
            branchingFromSwitch = true;
        }
        return ok;
    }

    public CompiledPiece previewRubberBand(IVec3d cursorPos) {
        if (isGrabbing()) {
            return null;
        }
        TrackNode start = getNode(selectedNodeId);
        if (start == null || start.pos.distanceTo(cursorPos) < 1.5) {
            return null;
        }
        float endYaw = math.toYaw(cursorPos.subtract(start.pos));
        TrackNode previewStart = start;
        if (branchingFromSwitch && start.kind == TrackNode.NodeKind.SWITCH_ROOT) {
            float oriented = GraphCompiler.orientToward(math, start.yaw, cursorPos.subtract(start.pos));
            previewStart = new TrackNode(start.id, start.pos, oriented, start.kind);
        } else if (start.kind != TrackNode.NodeKind.SWITCH_ROOT && !start.yawManuallySet && countEdgesForNode(start.id) == 0) {
            previewStart = new TrackNode(start.id, start.pos, endYaw, start.kind);
        }
        TrackNode tempEnd = new TrackNode(-1, cursorPos, endYaw, TrackNode.NodeKind.ENDPOINT);
        TrackEdge.EdgeKind kind = (branchingFromSwitch && start.kind == TrackNode.NodeKind.SWITCH_ROOT)
                ? TrackEdge.EdgeKind.SWITCH_DIVERGING
                : TrackEdge.EdgeKind.CUSTOM;
        return GraphCompiler.compileSingleEdge(math, rail, previewStart, tempEnd, 0, 0, baseSettings, kind, false);
    }

    public List<CompiledPiece> getCompiledPieces() {
        if (cacheDirty) {
            cachedCompiled = GraphCompiler.compileSession(this);
            cacheDirty = false;
        }
        return cachedCompiled;
    }

    public boolean hasOriginConflict() {
        return GraphCompiler.hasOriginConflict(math, getCompiledPieces());
    }

    public Set<IVec3i> getConflictOrigins() {
        return GraphCompiler.findConflictOrigins(math, getCompiledPieces());
    }

    public Set<Integer> getOverloadedSwitchNodes() {
        return GraphCompiler.findOverloadedSwitchNodes(this);
    }

    public void clear() {
        if (!nodes.isEmpty()) {
            pushUndoSnapshot();
        }
        nodes.clear();
        edges.clear();
        setSingleSelection(null);
        grabbedNodeId = null;
        branchingFromSwitch = false;
        commitInFlightUntilMs = 0L;
        lastBlockedOrigin = null;
        markDirty();
        cachedCompiled = Collections.emptyList();
    }

    public double[] effectiveHandleLengths(TrackEdge edge, TrackNode a, TrackNode b) {
        float yawA = edge.departureYawAtA(a);
        float yawBBack = edge.departureYawAtB(b);
        double[] defH = GraphCompiler.defaultHandles(math, a.pos, yawA, b.pos, yawBBack, baseSettings.curvosity());
        double hA = edge.handleLenA > 0.1 ? edge.handleLenA : defH[0];
        double hB = edge.handleLenB > 0.1 ? edge.handleLenB : defH[1];
        return new double[]{hA, hB};
    }

    public static IVec3d evalCubic(IMathAdapter math, IVec3d p0, IVec3d p1, IVec3d p2, IVec3d p3, double t) {
        double u = 1.0 - t;
        double uu = u * u;
        double tt = t * t;
        double uuu = uu * u;
        double ttt = tt * t;
        return math.vec3d(
                uuu * p0.x() + 3 * uu * t * p1.x() + 3 * u * tt * p2.x() + ttt * p3.x(),
                uuu * p0.y() + 3 * uu * t * p1.y() + 3 * u * tt * p2.y() + ttt * p3.y(),
                uuu * p0.z() + 3 * uu * t * p1.z() + 3 * u * tt * p2.z() + ttt * p3.z()
        );
    }

    public static IVec3d evalCubicDeriv(IMathAdapter math, IVec3d p0, IVec3d p1, IVec3d p2, IVec3d p3, double t) {
        double u = 1.0 - t;
        return math.vec3d(
                3 * u * u * (p1.x() - p0.x()) + 6 * u * t * (p2.x() - p1.x()) + 3 * t * t * (p3.x() - p2.x()),
                3 * u * u * (p1.y() - p0.y()) + 6 * u * t * (p2.y() - p1.y()) + 3 * t * t * (p3.y() - p2.y()),
                3 * u * u * (p1.z() - p0.z()) + 6 * u * t * (p2.z() - p1.z()) + 3 * t * t * (p3.z() - p2.z())
        );
    }

    private TrackEdge findSingleIncomingCustomEdge(int nodeId) {
        TrackEdge found = null;
        for (TrackEdge e : edges.values()) {
            if (e.nodeAId == nodeId || e.nodeBId == nodeId) {
                if (e.nodeBId == nodeId && e.kind == TrackEdge.EdgeKind.CUSTOM && found == null) {
                    found = e;
                } else {
                    return null;
                }
            }
        }
        return found;
    }

    private void markConnectedEdgesDirty(int nodeId) {
        for (TrackEdge edge : edges.values()) {
            if (edge.nodeAId == nodeId || edge.nodeBId == nodeId) {
                edge.dirty = true;
            }
        }
        markDirty();
    }

    private void markAllDirty() {
        for (TrackEdge edge : edges.values()) {
            edge.dirty = true;
        }
        markDirty();
    }
}
