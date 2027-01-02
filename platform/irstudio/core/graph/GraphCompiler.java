package irstudio.core.graph;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.rail.IRailAdapter;
import irstudio.core.adapters.rail.IRailInfo;
import irstudio.core.adapters.rail.IRailSettings;
import irstudio.core.adapters.rail.RailDirection;
import irstudio.core.adapters.rail.RailSmoothing;
import irstudio.core.adapters.rail.RailTrackType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic two-pass bidirected port-graph compiler for IR Track Studio.
 *
 * Every TrackNode defines an axial tangent (node.yaw) with two independent ports:
 *   - port +1: departs along node.yaw
 *   - port -1: departs along node.yaw + 180°
 *
 * Switches are derived purely from port incidence (degree >= 2 on a port),
 * never from insertion order or chord-sign guessing:
 *   - Pass 1: emits all turnout ports (parent strictly before child).
 *   - Pass 2: emits every remaining unhandled edge exactly once.
 */
public final class GraphCompiler {
    public static final double MAX_PIECE_LENGTH = 96.0;
    private static final float COLLINEAR_DEG_THRESHOLD = 1.5f;
    private static final double INTEGER_LEN_EPSILON = 0.05;

    private GraphCompiler() {
    }

    private static final class PortKey {
        private final int nodeId;
        private final int side;

        private PortKey(int nodeId, int side) {
            this.nodeId = nodeId;
            this.side = side;
        }

        private int nodeId() {
            return nodeId;
        }

        private int side() {
            return side;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof PortKey)) return false;
            PortKey that = (PortKey) o;
            return nodeId == that.nodeId && side == that.side;
        }

        @Override
        public int hashCode() {
            return Objects.hash(nodeId, side);
        }

        @Override
        public String toString() {
            return "PortKey[nodeId=" + nodeId + ", side=" + side + "]";
        }
    }

    private static final class CubicGeom {
        private final IVec3d p0;
        private final IVec3d p1;
        private final IVec3d p2;
        private final IVec3d p3;
        private final float startYaw;
        private final float endYawBack;

        private CubicGeom(IVec3d p0, IVec3d p1, IVec3d p2, IVec3d p3, float startYaw, float endYawBack) {
            this.p0 = p0;
            this.p1 = p1;
            this.p2 = p2;
            this.p3 = p3;
            this.startYaw = startYaw;
            this.endYawBack = endYawBack;
        }

        private IVec3d p0() {
            return p0;
        }

        private IVec3d p1() {
            return p1;
        }

        private IVec3d p2() {
            return p2;
        }

        private IVec3d p3() {
            return p3;
        }

        private float startYaw() {
            return startYaw;
        }

        private float endYawBack() {
            return endYawBack;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CubicGeom)) return false;
            CubicGeom that = (CubicGeom) o;
            return Float.compare(that.startYaw, startYaw) == 0
                    && Float.compare(that.endYawBack, endYawBack) == 0
                    && Objects.equals(p0, that.p0)
                    && Objects.equals(p1, that.p1)
                    && Objects.equals(p2, that.p2)
                    && Objects.equals(p3, that.p3);
        }

        @Override
        public int hashCode() {
            return Objects.hash(p0, p1, p2, p3, startYaw, endYawBack);
        }

        @Override
        public String toString() {
            return "CubicGeom[p0=" + p0
                    + ", p1=" + p1
                    + ", p2=" + p2
                    + ", p3=" + p3
                    + ", startYaw=" + startYaw
                    + ", endYawBack=" + endYawBack + "]";
        }
    }

    private static final class TurnoutPlan {
        private final PortKey portKey;
        private final TrackNode root;
        private final float fwdYaw;
        private final TrackEdge mainEdge;
        private final TrackEdge divEdge;

        private TurnoutPlan(PortKey portKey, TrackNode root, float fwdYaw, TrackEdge mainEdge, TrackEdge divEdge) {
            this.portKey = portKey;
            this.root = root;
            this.fwdYaw = fwdYaw;
            this.mainEdge = mainEdge;
            this.divEdge = divEdge;
        }

        private PortKey portKey() {
            return portKey;
        }

        private TrackNode root() {
            return root;
        }

        private float fwdYaw() {
            return fwdYaw;
        }

        private TrackEdge mainEdge() {
            return mainEdge;
        }

        private TrackEdge divEdge() {
            return divEdge;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TurnoutPlan)) return false;
            TurnoutPlan that = (TurnoutPlan) o;
            return Float.compare(that.fwdYaw, fwdYaw) == 0
                    && Objects.equals(portKey, that.portKey)
                    && Objects.equals(root, that.root)
                    && Objects.equals(mainEdge, that.mainEdge)
                    && Objects.equals(divEdge, that.divEdge);
        }

        @Override
        public int hashCode() {
            return Objects.hash(portKey, root, fwdYaw, mainEdge, divEdge);
        }

        @Override
        public String toString() {
            return "TurnoutPlan[portKey=" + portKey
                    + ", root=" + root
                    + ", fwdYaw=" + fwdYaw
                    + ", mainEdge=" + mainEdge
                    + ", divEdge=" + divEdge + "]";
        }
    }

    /**
     * Returns all node IDs that have 3 or more edges sharing a single port
     * (exceeding native IR's 2-way switch limit per TileRail parent).
     */
    public static Set<Integer> findOverloadedSwitchNodes(TrackGraphSession session) {
        Map<PortKey, List<TrackEdge>> portEdges = buildPortMap(session);
        Set<Integer> overloaded = new LinkedHashSet<>();
        for (Map.Entry<PortKey, List<TrackEdge>> entry : portEdges.entrySet()) {
            if (entry.getValue().size() >= 3) {
                overloaded.add(entry.getKey().nodeId());
            }
        }
        return overloaded;
    }

    private static Map<PortKey, List<TrackEdge>> buildPortMap(TrackGraphSession session) {
        Map<PortKey, List<TrackEdge>> portEdges = new LinkedHashMap<>();
        for (TrackEdge edge : session.getEdges()) {
            TrackNode a = session.getNode(edge.nodeAId);
            TrackNode b = session.getNode(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            if (b.pos.subtract(a.pos).lengthSquared() < 1.0) {
                continue;
            }
            portEdges.computeIfAbsent(new PortKey(a.id, edge.portA), k -> new ArrayList<>()).add(edge);
            portEdges.computeIfAbsent(new PortKey(b.id, edge.portB), k -> new ArrayList<>()).add(edge);
        }
        return portEdges;
    }

    public static List<CompiledPiece> compileSession(TrackGraphSession session) {
        IMathAdapter math = session.math();
        IRailAdapter rail = session.rail();
        List<CompiledPiece> pieces = new ArrayList<>();
        Set<IVec3i> usedOrigins = new HashSet<>();
        Set<Integer> handledEdgeIds = new HashSet<>();
        IRailSettings baseSettings = session.getBaseSettings();
        double curvosity = baseSettings.curvosity();

        // Step A: Build port incidence map across all valid edges.
        Map<PortKey, List<TrackEdge>> portEdges = buildPortMap(session);
        Map<Integer, Double> nodeGrades = computeNodeVerticalGrades(math, session, portEdges);
        RailSmoothing smoothing = baseSettings.smoothing() != null ? baseSettings.smoothing() : RailSmoothing.BOTH;

        // Step B: Analyze every turnout port (degree >= 2) deterministically.
        List<PortKey> turnoutKeys = new ArrayList<>();
        for (Map.Entry<PortKey, List<TrackEdge>> entry : portEdges.entrySet()) {
            if (entry.getValue().size() >= 2) {
                turnoutKeys.add(entry.getKey());
            }
        }
        turnoutKeys.sort(Comparator.comparingInt(PortKey::nodeId).thenComparingInt(PortKey::side));

        List<TurnoutPlan> plans = new ArrayList<>(turnoutKeys.size());
        Map<Integer, Set<PortKey>> edgeConsumers = new HashMap<>();
        Set<Integer> turnoutNodeIds = new HashSet<>();

        for (PortKey pk : turnoutKeys) {
            TrackNode root = session.getNode(pk.nodeId());
            if (root == null) {
                continue;
            }
            float fwdYaw = pk.side() >= 0 ? root.yaw : TrackNode.normalizeYaw(root.yaw + 180f);
            List<TrackEdge> incident = portEdges.get(pk);
            if (incident == null || incident.size() < 2) {
                continue;
            }

            TrackEdge mainEdge = selectMainEdge(math, session, root, incident, curvosity);
            TrackEdge divEdge = selectDivergingEdge(incident, mainEdge);
            if (mainEdge == null || divEdge == null) {
                continue;
            }

            plans.add(new TurnoutPlan(pk, root, fwdYaw, mainEdge, divEdge));
            turnoutNodeIds.add(root.id);

            // Unified stub-free turnout model: ALWAYS consume both mainEdge and divEdge
            // so no vanilla BuilderSwitch straight stock spears ever overshoot close switches.
            edgeConsumers.computeIfAbsent(mainEdge.id, k -> new HashSet<>()).add(pk);
            edgeConsumers.computeIfAbsent(divEdge.id, k -> new HashSet<>()).add(pk);
        }

        // Step C (Pass 1): Emit every turnout port in strict parent-before-child order
        // through our unified RailInfoMixin path (exact length, zero overshoot spears).
        for (TurnoutPlan tp : plans) {
            TrackNode mainOther = session.getNode(tp.mainEdge().otherNodeId(tp.root().id));
            TrackNode divOther = session.getNode(tp.divEdge().otherNodeId(tp.root().id));
            if (mainOther == null || divOther == null) {
                continue;
            }
            CubicGeom mainG = resolveLeg(math, tp.mainEdge(), tp.root(), mainOther, curvosity, edgeConsumers, smoothing, nodeGrades);
            CubicGeom divG = resolveLeg(math, tp.divEdge(), tp.root(), divOther, curvosity, edgeConsumers, smoothing, nodeGrades);
            handledEdgeIds.add(tp.mainEdge().id);
            handledEdgeIds.add(tp.divEdge().id);

            double mainArcLen = approximateArcLength(math, mainG);
            List<CubicGeom> mainTail = java.util.Collections.emptyList();
            if (mainArcLen > MAX_PIECE_LENGTH) {
                int mainSegs = (int) Math.ceil(mainArcLen / MAX_PIECE_LENGTH);
                List<CubicGeom> mainSubs = subdivideCubic(math, mainG, mainSegs);
                mainG = mainSubs.get(0);
                mainTail = mainSubs.subList(1, mainSubs.size());
            }

            double divArcLen = approximateArcLength(math, divG);
            List<CubicGeom> divTail = java.util.Collections.emptyList();
            if (divArcLen > MAX_PIECE_LENGTH) {
                int divSegs = (int) Math.ceil(divArcLen / MAX_PIECE_LENGTH);
                List<CubicGeom> divSubs = subdivideCubic(math, divG, divSegs);
                divG = divSubs.get(0);
                divTail = divSubs.subList(1, divSubs.size());
            }

            IVec3i originPos = floorVec(math, tp.root().pos);
            IVec3d rel0 = tp.root().pos.subtract(originPos);

            // Parent main route: SWITCH + customInfo.direction = LEFT triggers RailInfoMixin -> BuilderCubicCurve!
            double mainDist = mainG.p3().subtract(mainG.p0()).length();
            int parentLen = Math.max(2, (int) Math.ceil(mainDist) + 1);
            IRailInfo parentInfo = rail.createCurveInfo(
                    baseSettings,
                    RailTrackType.SWITCH,
                    parentLen,
                    rel0,
                    RailDirection.NONE,
                    mainG.startYaw(),
                    mainG.p1().subtract(originPos),
                    mainG.p3().subtract(originPos),
                    RailDirection.LEFT,
                    mainG.endYawBack(),
                    mainG.p2().subtract(originPos)
            );
            CompiledPiece parentPiece = new CompiledPiece(parentInfo, originPos, false);

            // Child diverging leg: exact curvature-difference handedness, attaches onto parent immediately after!
            double divDist = divG.p3().subtract(divG.p0()).length();
            RailDirection brDir = computeDirectionByCurvature(math, divG, mainG, mainG.startYaw());
            int childLen = Math.max(2, (int) Math.ceil(divDist) + 1);
            IRailInfo childInfo = rail.createCurveInfo(
                    baseSettings,
                    RailTrackType.CUSTOM,
                    childLen,
                    rel0,
                    brDir,
                    divG.startYaw(),
                    divG.p1().subtract(originPos),
                    divG.p3().subtract(originPos),
                    RailDirection.NONE,
                    divG.endYawBack(),
                    divG.p2().subtract(originPos)
            );
            CompiledPiece childPiece = new CompiledPiece(childInfo, originPos, true);

            usedOrigins.add(originPos);
            pieces.add(parentPiece);
            pieces.add(childPiece);

            for (CubicGeom tail : mainTail) {
                CompiledPiece p = compileCubicPiece(math, rail, tail, baseSettings);
                if (p != null) {
                    usedOrigins.add(p.originPos());
                    pieces.add(p);
                }
            }
            for (CubicGeom tail : divTail) {
                CompiledPiece p = compileCubicPiece(math, rail, tail, baseSettings);
                if (p != null) {
                    usedOrigins.add(p.originPos());
                    pieces.add(p);
                }
            }
        }

        // Step D (Pass 2): Emit every remaining unhandled edge exactly once.
        for (TrackEdge edge : session.getEdges()) {
            if (handledEdgeIds.contains(edge.id)) {
                continue;
            }
            handledEdgeIds.add(edge.id);
            TrackNode a = session.getNode(edge.nodeAId);
            TrackNode b = session.getNode(edge.nodeBId);
            if (a == null || b == null) {
                continue;
            }

            boolean preferReverse = turnoutNodeIds.contains(a.id) && !turnoutNodeIds.contains(b.id);
            List<CompiledPiece> emitted = preferReverse
                    ? compilePlainEdgeSubdivided(math, rail, edge, b, a, false, baseSettings, nodeGrades)
                    : compilePlainEdgeSubdivided(math, rail, edge, a, b, true, baseSettings, nodeGrades);

            if (emitted.size() == 1) {
                CompiledPiece piece = emitted.get(0);
                if (usedOrigins.contains(piece.originPos())) {
                    CompiledPiece flipped = preferReverse
                            ? compilePlainEdge(math, rail, edge, a, b, true, baseSettings, nodeGrades)
                            : compilePlainEdge(math, rail, edge, b, a, false, baseSettings, nodeGrades);
                    if (flipped != null && !usedOrigins.contains(flipped.originPos())) {
                        piece = flipped;
                    }
                }
                usedOrigins.add(piece.originPos());
                pieces.add(piece);
            } else {
                for (CompiledPiece piece : emitted) {
                    usedOrigins.add(piece.originPos());
                    pieces.add(piece);
                }
            }
        }

        return pieces;
    }

    private static TrackEdge selectMainEdge(IMathAdapter math, TrackGraphSession session, TrackNode root, List<TrackEdge> incident, double curvosity) {
        List<TrackEdge> sorted = new ArrayList<>(incident);
        sorted.sort(Comparator.comparingInt(e -> e.id));

        // 1. Prefer any geometrically straight edge (isSwitchMain first, then longest).
        TrackEdge bestStraight = null;
        double bestStraightLen = -1.0;
        for (TrackEdge e : sorted) {
            TrackNode other = session.getNode(e.otherNodeId(root.id));
            if (other == null || !isGeometricallyStraight(math, e, root, other)) {
                continue;
            }
            double len = other.pos.subtract(root.pos).lengthSquared();
            boolean better = (bestStraight == null)
                    || (e.isSwitchMain && !bestStraight.isSwitchMain)
                    || (e.isSwitchMain == bestStraight.isSwitchMain && len > bestStraightLen);
            if (better) {
                bestStraight = e;
                bestStraightLen = len;
            }
        }
        if (bestStraight != null) {
            return bestStraight;
        }

        // 2. Curved turnout: prefer non-SWITCH_DIVERGING, then isSwitchMain, then lowest |kappa(0)|.
        TrackEdge bestCurve = null;
        double bestAbsK = Double.POSITIVE_INFINITY;
        for (TrackEdge e : sorted) {
            TrackNode other = session.getNode(e.otherNodeId(root.id));
            if (other == null) {
                continue;
            }
            CubicGeom g = edgeCubicFrom(math, e, root, other, curvosity);
            double absK = Math.abs(signedInitialCurvature(math, g.p0(), g.p1(), g.p2(), g.startYaw()));
            if (bestCurve == null) {
                bestCurve = e;
                bestAbsK = absK;
                continue;
            }
            boolean eNonDiv = e.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING;
            boolean bNonDiv = bestCurve.kind != TrackEdge.EdgeKind.SWITCH_DIVERGING;
            if (eNonDiv != bNonDiv) {
                if (eNonDiv) {
                    bestCurve = e;
                    bestAbsK = absK;
                }
                continue;
            }
            if (e.isSwitchMain != bestCurve.isSwitchMain) {
                if (e.isSwitchMain) {
                    bestCurve = e;
                    bestAbsK = absK;
                }
                continue;
            }
            if (absK < bestAbsK - 1e-6) {
                bestCurve = e;
                bestAbsK = absK;
            }
        }
        return bestCurve;
    }

    private static TrackEdge selectDivergingEdge(List<TrackEdge> incident, TrackEdge mainEdge) {
        TrackEdge best = null;
        for (TrackEdge e : incident) {
            if (mainEdge != null && e.id == mainEdge.id) {
                continue;
            }
            if (best == null || e.id < best.id) {
                best = e;
            }
        }
        return best;
    }

    /**
     * Computes a C1-continuous axial vertical grade (dy / dxz) for every node along +node.yaw
     * (port -1 -> node -> port +1) using Fritsch-Carlson monotone harmonic means and clamping.
     */
    public static Map<Integer, Double> computeNodeVerticalGrades(TrackGraphSession session) {
        IMathAdapter math = session.math();
        return computeNodeVerticalGrades(math, session, buildPortMap(session));
    }

    private static Map<Integer, Double> computeNodeVerticalGrades(
            IMathAdapter math,
            TrackGraphSession session,
            Map<PortKey, List<TrackEdge>> portEdges
    ) {
        double curvosity = session.getBaseSettings().curvosity();
        Map<Integer, Double> grades = new HashMap<>();
        for (TrackNode node : session.getNodes()) {
            List<TrackEdge> plusEdges = portEdges.get(new PortKey(node.id, 1));
            List<TrackEdge> minusEdges = portEdges.get(new PortKey(node.id, -1));
            if (plusEdges == null || plusEdges.isEmpty() || minusEdges == null || minusEdges.isEmpty()) {
                grades.put(node.id, 0.0);
                continue;
            }

            Double gPlus = representativePortGrade(math, session, node, plusEdges, 1, curvosity);
            Double gMinus = representativePortGrade(math, session, node, minusEdges, -1, curvosity);
            if (gPlus == null || gMinus == null
                    || Math.abs(gMinus) < 1e-4
                    || Math.abs(gPlus) < 1e-4
                    || gMinus * gPlus <= 0.0) {
                grades.put(node.id, 0.0);
                continue;
            }

            double m = (2.0 * gMinus * gPlus) / (gMinus + gPlus);
            double maxAbsM = Double.POSITIVE_INFINITY;
            for (TrackEdge e : plusEdges) {
                maxAbsM = Math.min(maxAbsM, maxNodeGradeForEdge(math, session, node, e, curvosity));
            }
            for (TrackEdge e : minusEdges) {
                maxAbsM = Math.min(maxAbsM, maxNodeGradeForEdge(math, session, node, e, curvosity));
            }
            if (m > maxAbsM) {
                m = maxAbsM;
            } else if (m < -maxAbsM) {
                m = -maxAbsM;
            }
            grades.put(node.id, m);
        }
        return grades;
    }

    private static Double representativePortGrade(
            IMathAdapter math,
            TrackGraphSession session,
            TrackNode node,
            List<TrackEdge> edges,
            int portSign,
            double curvosity
    ) {
        Double best = null;
        for (TrackEdge e : edges) {
            TrackNode other = session.getNode(e.otherNodeId(node.id));
            if (other == null) {
                continue;
            }
            double lenXZ = approximateHorizontalArcLength(math, e, node, other, curvosity);
            double g = portSign >= 0
                    ? (other.pos.y() - node.pos.y()) / lenXZ
                    : (node.pos.y() - other.pos.y()) / lenXZ;
            if (best == null || Math.abs(g) < Math.abs(best)) {
                best = g;
            }
        }
        return best;
    }

    private static double maxNodeGradeForEdge(
            IMathAdapter math,
            TrackGraphSession session,
            TrackNode node,
            TrackEdge e,
            double curvosity
    ) {
        TrackNode other = session.getNode(e.otherNodeId(node.id));
        if (other == null) {
            return Double.POSITIVE_INFINITY;
        }
        double absDy = Math.abs(other.pos.y() - node.pos.y());
        if (absDy < 0.05) {
            return 0.0;
        }
        boolean forward = (e.nodeAId == node.id);
        double hN;
        if (e.kind == TrackEdge.EdgeKind.STRAIGHT) {
            double distXZ = Math.hypot(other.pos.x() - node.pos.x(), other.pos.z() - node.pos.z());
            hN = Math.max(1.0, distXZ / 3.0);
        } else {
            double rawH = forward ? e.handleLenA : e.handleLenB;
            if (rawH > 0.1) {
                hN = rawH;
            } else {
                float yawFrom = forward ? e.departureYawAtA(node) : e.departureYawAtB(node);
                float yawToBack = forward ? e.departureYawAtB(other) : e.departureYawAtA(other);
                hN = defaultHandles(math, node.pos, yawFrom, other.pos, yawToBack, curvosity)[0];
            }
        }
        return (0.65 * absDy) / Math.max(0.5, hN);
    }

    private static double approximateHorizontalArcLength(IMathAdapter math, TrackEdge e, TrackNode from, TrackNode to, double curvosity) {
        if (e.kind == TrackEdge.EdgeKind.STRAIGHT) {
            return Math.max(1.0, Math.hypot(to.pos.x() - from.pos.x(), to.pos.z() - from.pos.z()));
        }
        CubicGeom g = edgeCubicFrom(math, e, from, to, curvosity);
        double len = 0.0;
        IVec3d prev = g.p0();
        int steps = 24;
        for (int i = 1; i <= steps; i++) {
            IVec3d curr = TrackGraphSession.evalCubic(math, g.p0(), g.p1(), g.p2(), g.p3(), i / (double) steps);
            len += Math.hypot(curr.x() - prev.x(), curr.z() - prev.z());
            prev = curr;
        }
        return Math.max(1.0, len);
    }

    /**
     * Returns the exact compiled cubic Bézier control points {p0, p1, p2, p3} for an edge
     * so previews and elevation profile charts match server-side track geometry identically.
     */
    public static IVec3d[] computeEdgeControlPoints(
            TrackGraphSession session,
            TrackEdge edge,
            Map<Integer, Double> nodeGrades
    ) {
        TrackNode a = session.getNode(edge.nodeAId);
        TrackNode b = session.getNode(edge.nodeBId);
        if (a == null || b == null) {
            return null;
        }
        IRailSettings settings = session.getBaseSettings();
        RailSmoothing smoothing = settings.smoothing() != null ? settings.smoothing() : RailSmoothing.BOTH;
        IMathAdapter math = session.math();
        CubicGeom g = edgeCubicFrom(math, edge, a, b, settings.curvosity(), smoothing, nodeGrades);
        return new IVec3d[]{g.p0(), g.p1(), g.p2(), g.p3()};
    }

    private static CubicGeom applyVerticalProfile(
            CubicGeom flatGeom,
            TrackEdge e,
            TrackNode from,
            TrackNode to,
            RailSmoothing smoothing,
            Map<Integer, Double> nodeGrades
    ) {
        IVec3d p0 = flatGeom.p0();
        IVec3d p1 = flatGeom.p1();
        IVec3d p2 = flatGeom.p2();
        IVec3d p3 = flatGeom.p3();
        double dy = p3.y() - p0.y();
        if (Math.abs(dy) < 0.05) {
            return flatGeom;
        }

        double d1 = Math.hypot(p1.x() - p0.x(), p1.z() - p0.z());
        double d2 = Math.hypot(p2.x() - p1.x(), p2.z() - p1.z());
        double d3 = Math.hypot(p3.x() - p2.x(), p3.z() - p2.z());
        double total = d1 + d2 + d3;

        RailSmoothing mode = smoothing != null ? smoothing : RailSmoothing.BOTH;
        double dy1;
        double dy2;
        switch (mode) {
            case NEITHER: {
                dy1 = (total > 1e-6) ? (d1 / total) * dy : dy / 3.0;
                dy2 = (total > 1e-6) ? -(d3 / total) * dy : -dy / 3.0;
                break;
            }
            case NEAR: {
                dy1 = 0.0;
                dy2 = (d2 + d3 > 1e-6) ? -(d3 / (d2 + d3)) * dy : 0.0;
                break;
            }
            case FAR: {
                dy1 = (d1 + d2 > 1e-6) ? (d1 / (d1 + d2)) * dy : 0.0;
                dy2 = 0.0;
                break;
            }
            case BOTH: {
                boolean forward = (e != null && e.nodeAId == from.id);
                int portFrom = (e != null) ? (forward ? e.portA : e.portB) : 1;
                int portTo = (e != null) ? (forward ? e.portB : e.portA) : -1;
                double mFromNode = (nodeGrades != null && from != null) ? nodeGrades.getOrDefault(from.id, 0.0) : 0.0;
                double mToNode = (nodeGrades != null && to != null) ? nodeGrades.getOrDefault(to.id, 0.0) : 0.0;
                double mStart = portFrom >= 0 ? mFromNode : -mFromNode;
                double mEnd = portTo < 0 ? mToNode : -mToNode;
                dy1 = mStart * d1;
                dy2 = -mEnd * d3;
                if (dy1 * dy < 0.0) {
                    dy1 = 0.0;
                }
                if ((-dy2) * dy < 0.0) {
                    dy2 = 0.0;
                }
                break;
            }
            default: {
                dy1 = 0.0;
                dy2 = 0.0;
                break;
            }
        }

        return new CubicGeom(p0, p1.add(0, dy1, 0), p2.add(0, dy2, 0), p3, flatGeom.startYaw(), flatGeom.endYawBack());
    }

    private static CubicGeom resolveLeg(
            IMathAdapter math,
            TrackEdge e,
            TrackNode from,
            TrackNode to,
            double curvosity,
            Map<Integer, Set<PortKey>> edgeConsumers,
            RailSmoothing smoothing,
            Map<Integer, Double> nodeGrades
    ) {
        CubicGeom g = edgeCubicFrom(math, e, from, to, curvosity, smoothing, nodeGrades);
        Set<PortKey> consumers = edgeConsumers.get(e.id);
        if (consumers != null && consumers.size() >= 2) {
            return splitHalfFromStart(math, g);
        }
        return g;
    }

    private static CubicGeom edgeCubicFrom(IMathAdapter math, TrackEdge e, TrackNode from, TrackNode to, double curvosity) {
        return edgeCubicFrom(math, e, from, to, curvosity, RailSmoothing.BOTH, java.util.Collections.emptyMap());
    }

    private static CubicGeom edgeCubicFrom(
            IMathAdapter math,
            TrackEdge e,
            TrackNode from,
            TrackNode to,
            double curvosity,
            RailSmoothing smoothing,
            Map<Integer, Double> nodeGrades
    ) {
        boolean forward = (e.nodeAId == from.id);
        IVec3d delta = to.pos.subtract(from.pos);
        float yawFrom;
        float yawToBack;
        double hFrom;
        double hTo;
        if (e.kind == TrackEdge.EdgeKind.STRAIGHT) {
            yawFrom = math.toYaw(delta);
            yawToBack = TrackNode.normalizeYaw(yawFrom + 180f);
            double distXZ = Math.hypot(delta.x(), delta.z());
            hFrom = Math.max(1.0, distXZ / 3.0);
            hTo = hFrom;
        } else {
            yawFrom = forward ? e.departureYawAtA(from) : e.departureYawAtB(from);
            yawToBack = forward ? e.departureYawAtB(to) : e.departureYawAtA(to);
            double rawHFrom = forward ? e.handleLenA : e.handleLenB;
            double rawHTo = forward ? e.handleLenB : e.handleLenA;
            double[] defH = defaultHandles(math, from.pos, yawFrom, to.pos, yawToBack, curvosity);
            hFrom = rawHFrom > 0.1 ? rawHFrom : defH[0];
            hTo = rawHTo > 0.1 ? rawHTo : defH[1];
        }
        IVec3d p1 = from.pos.add(math.fromYaw(hFrom, yawFrom));
        IVec3d p2 = to.pos.add(math.fromYaw(hTo, yawToBack));
        CubicGeom flatGeom = new CubicGeom(from.pos, p1, p2, to.pos, yawFrom, yawToBack);
        return applyVerticalProfile(flatGeom, e, from, to, smoothing, nodeGrades);
    }

    private static CubicGeom splitHalfFromStart(IMathAdapter math, CubicGeom g) {
        IVec3d p0 = g.p0();
        IVec3d p1 = g.p1();
        IVec3d p2 = g.p2();
        IVec3d p3 = g.p3();
        IVec3d q0 = p0.add(p1).scale(0.5);
        IVec3d q1 = p1.add(p2).scale(0.5);
        IVec3d q2 = p2.add(p3).scale(0.5);
        IVec3d r0 = q0.add(q1).scale(0.5);
        IVec3d r1 = q1.add(q2).scale(0.5);
        IVec3d m = r0.add(r1).scale(0.5);
        IVec3d backVec = r0.subtract(m);
        float endYawBack = backVec.lengthSquared() > 1e-6
                ? math.toYaw(backVec)
                : TrackNode.normalizeYaw(math.toYaw(m.subtract(p0)) + 180f);
        return new CubicGeom(p0, q0, r0, m, g.startYaw(), endYawBack);
    }

    private static boolean isGeometricallyStraight(IMathAdapter math, TrackEdge e, TrackNode from, TrackNode to) {
        if (e.kind == TrackEdge.EdgeKind.STRAIGHT) {
            return true;
        }
        IVec3d delta = to.pos.subtract(from.pos);
        if (Math.abs(delta.y()) >= 0.05) {
            return false;
        }
        boolean forward = (e.nodeAId == from.id);
        float yawFrom = forward ? e.departureYawAtA(from) : e.departureYawAtB(from);
        float yawToBack = forward ? e.departureYawAtB(to) : e.departureYawAtA(to);
        float chordYaw = math.toYaw(delta);
        float chordBack = TrackNode.normalizeYaw(chordYaw + 180f);
        return angleDelta(yawFrom, chordYaw) < COLLINEAR_DEG_THRESHOLD
                && angleDelta(yawToBack, chordBack) < COLLINEAR_DEG_THRESHOLD;
    }

    private static IVec3d lerp(IVec3d a, IVec3d b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    private static CubicGeom[] splitCubicAt(IMathAdapter math, CubicGeom g, double t) {
        IVec3d p0 = g.p0();
        IVec3d p1 = g.p1();
        IVec3d p2 = g.p2();
        IVec3d p3 = g.p3();
        IVec3d q0 = lerp(p0, p1, t);
        IVec3d q1 = lerp(p1, p2, t);
        IVec3d q2 = lerp(p2, p3, t);
        IVec3d r0 = lerp(q0, q1, t);
        IVec3d r1 = lerp(q1, q2, t);
        IVec3d m = lerp(r0, r1, t);
        IVec3d tanFwd = r1.subtract(r0);
        float midFwdYaw = tanFwd.lengthSquared() > 1e-6
                ? math.toYaw(tanFwd)
                : math.toYaw(p3.subtract(p0));
        float midBackYaw = TrackNode.normalizeYaw(midFwdYaw + 180f);
        return new CubicGeom[]{
                new CubicGeom(p0, q0, r0, m, g.startYaw(), midBackYaw),
                new CubicGeom(m, r1, q2, p3, midFwdYaw, g.endYawBack())
        };
    }

    private static List<CubicGeom> subdivideCubic(IMathAdapter math, CubicGeom g, int segments) {
        if (segments <= 1) {
            return Collections.singletonList(g);
        }
        List<CubicGeom> result = new ArrayList<>(segments);
        CubicGeom cur = g;
        for (int remaining = segments; remaining >= 2; remaining--) {
            double t = 1.0 / remaining;
            CubicGeom[] pair = splitCubicAt(math, cur, t);
            result.add(pair[0]);
            cur = pair[1];
        }
        result.add(cur);
        return result;
    }

    private static CompiledPiece compileCubicPiece(IMathAdapter math, IRailAdapter rail, CubicGeom g, IRailSettings baseSettings) {
        double chord = g.p3().subtract(g.p0()).length();
        if (chord < 0.5) {
            return null;
        }
        IVec3i originPos = floorVec(math, g.p0());
        IVec3d rel0 = g.p0().subtract(originPos);
        IVec3d rel3 = g.p3().subtract(originPos);
        double len = Math.max(chord, approximateArcLength(math, g));
        int pieceLen = Math.max(2, (int) Math.ceil(len) + 1);
        IRailInfo info = rail.createCurveInfo(
                baseSettings,
                RailTrackType.CUSTOM,
                pieceLen,
                rel0,
                RailDirection.NONE,
                g.startYaw(),
                g.p1().subtract(originPos),
                rel3,
                RailDirection.NONE,
                g.endYawBack(),
                g.p2().subtract(originPos)
        );
        return new CompiledPiece(info, originPos);
    }

    private static List<CompiledPiece> compilePlainEdgeSubdivided(
            IMathAdapter math,
            IRailAdapter rail,
            TrackEdge edge,
            TrackNode from,
            TrackNode to,
            boolean forward,
            IRailSettings baseSettings,
            Map<Integer, Double> nodeGrades
    ) {
        IVec3d delta = to.pos.subtract(from.pos);
        double dist = delta.length();
        if (dist < 1.0) {
            return java.util.Collections.emptyList();
        }
        RailSmoothing smoothing = baseSettings.smoothing() != null ? baseSettings.smoothing() : RailSmoothing.BOTH;

        if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
            if (dist <= MAX_PIECE_LENGTH) {
                CompiledPiece single = compilePlainEdge(math, rail, edge, from, to, forward, baseSettings, nodeGrades);
                return single == null ? Collections.emptyList() : Collections.singletonList(single);
            }
            int segments = (int) Math.ceil(dist / MAX_PIECE_LENGTH);
            float yawA = math.toYaw(delta);
            boolean flat = Math.abs(delta.y()) < 0.05;
            boolean integerLength = Math.abs(dist - Math.round(dist)) < INTEGER_LEN_EPSILON;
            List<CompiledPiece> out = new ArrayList<>(segments);

            if (flat && integerLength) {
                int totalInt = (int) Math.round(dist);
                int base = totalInt / segments;
                int rem = totalInt % segments;
                IVec3d unit = delta.scale(1.0 / dist);
                IVec3d curPos = from.pos;
                for (int i = 0; i < segments; i++) {
                    int segDist = base + (i < rem ? 1 : 0);
                    IVec3i originPos = floorVec(math, curPos);
                    IVec3d relA = curPos.subtract(originPos);
                    int length = Math.max(2, segDist + 1);
                    IRailInfo info = rail.createStraightInfo(baseSettings, length, relA, yawA);
                    out.add(new CompiledPiece(info, originPos));
                    curPos = curPos.add(unit.scale(segDist));
                }
            } else {
                CubicGeom g = edgeCubicFrom(math, edge, from, to, baseSettings.curvosity(), smoothing, nodeGrades);
                List<CubicGeom> subs = subdivideCubic(math, g, segments);
                for (CubicGeom sub : subs) {
                    CompiledPiece p = compileCubicPiece(math, rail, sub, baseSettings);
                    if (p != null) {
                        out.add(p);
                    }
                }
            }
            return out;
        }

        CubicGeom g = edgeCubicFrom(math, edge, from, to, baseSettings.curvosity(), smoothing, nodeGrades);
        double arcLen = approximateArcLength(math, g);
        if (arcLen <= MAX_PIECE_LENGTH) {
            CompiledPiece single = compilePlainEdge(math, rail, edge, from, to, forward, baseSettings, nodeGrades);
            return single == null ? Collections.emptyList() : Collections.singletonList(single);
        }
        int segments = (int) Math.ceil(arcLen / MAX_PIECE_LENGTH);
        List<CubicGeom> subs = subdivideCubic(math, g, segments);
        List<CompiledPiece> out = new ArrayList<>(subs.size());
        for (CubicGeom sub : subs) {
            CompiledPiece p = compileCubicPiece(math, rail, sub, baseSettings);
            if (p != null) {
                out.add(p);
            }
        }
        return out;
    }

    private static CompiledPiece compilePlainEdge(
            IMathAdapter math,
            IRailAdapter rail,
            TrackEdge edge,
            TrackNode from,
            TrackNode to,
            boolean forward,
            IRailSettings baseSettings,
            Map<Integer, Double> nodeGrades
    ) {
        IVec3d delta = to.pos.subtract(from.pos);
        double dist = delta.length();
        if (dist < 1.0) {
            return null;
        }

        float yawA;
        float yawBBack;
        if (edge.kind == TrackEdge.EdgeKind.STRAIGHT) {
            yawA = math.toYaw(delta);
            yawBBack = TrackNode.normalizeYaw(yawA + 180f);
        } else {
            yawA = forward ? edge.departureYawAtA(from) : edge.departureYawAtB(from);
            yawBBack = forward ? edge.departureYawAtB(to) : edge.departureYawAtA(to);
        }

        IVec3i originPos = floorVec(math, from.pos);
        IVec3d relA = from.pos.subtract(originPos);

        float chordYaw = math.toYaw(delta);
        float chordBack = TrackNode.normalizeYaw(chordYaw + 180f);
        boolean flat = Math.abs(delta.y()) < 0.05;
        boolean collinear = flat
                && (edge.kind == TrackEdge.EdgeKind.STRAIGHT
                    || (angleDelta(yawA, chordYaw) < COLLINEAR_DEG_THRESHOLD
                        && angleDelta(yawBBack, chordBack) < COLLINEAR_DEG_THRESHOLD));
        boolean integerLength = Math.abs(dist - Math.round(dist)) < INTEGER_LEN_EPSILON;

        if (collinear && integerLength) {
            int length = Math.max(2, (int) Math.round(dist) + 1);
            IRailInfo info = rail.createStraightInfo(baseSettings, length, relA, yawA);
            return new CompiledPiece(info, originPos);
        }

        RailSmoothing smoothing = baseSettings.smoothing() != null ? baseSettings.smoothing() : RailSmoothing.BOTH;
        CubicGeom g = edgeCubicFrom(math, edge, from, to, baseSettings.curvosity(), smoothing, nodeGrades);
        return compileCubicPiece(math, rail, g, baseSettings);
    }

    public static CompiledPiece compileEdge(IMathAdapter math, IRailAdapter rail, TrackNode nodeA, TrackNode nodeB, double handleLenA, double handleLenB, IRailSettings baseSettings) {
        return compileSingleEdge(math, rail, nodeA, nodeB, handleLenA, handleLenB, baseSettings, TrackEdge.EdgeKind.CUSTOM, false);
    }

    /**
     * Compiles a single standalone edge (used by the 3D rubber-band preview).
     * Uses math.fromYaw / toYaw matching IR's BuilderCubicCurve tangent convention.
     */
    public static CompiledPiece compileSingleEdge(
            IMathAdapter math,
            IRailAdapter rail,
            TrackNode nodeA,
            TrackNode nodeB,
            double handleLenA,
            double handleLenB,
            IRailSettings baseSettings,
            TrackEdge.EdgeKind edgeKind,
            boolean isSwitchMain
    ) {
        IVec3d startPos = nodeA.pos;
        IVec3d delta = nodeB.pos.subtract(startPos);
        double dist = delta.length();
        if (dist < 1.0) {
            return null;
        }

        float yawA = (edgeKind == TrackEdge.EdgeKind.STRAIGHT) ? math.toYaw(delta) : nodeA.yaw;
        IVec3i originPos = floorVec(math, startPos);
        IVec3d relA = startPos.subtract(originPos);
        IVec3d relB = nodeB.pos.subtract(originPos);

        float chordYaw = math.toYaw(delta);
        float yawBBack = (edgeKind == TrackEdge.EdgeKind.STRAIGHT)
                ? TrackNode.normalizeYaw(chordYaw + 180f)
                : TrackNode.normalizeYaw(nodeB.yaw + 180f);

        boolean flat = Math.abs(delta.y()) < 0.05;
        boolean collinear = flat
                && (edgeKind == TrackEdge.EdgeKind.STRAIGHT
                    || (angleDelta(yawA, chordYaw) < COLLINEAR_DEG_THRESHOLD
                        && angleDelta(nodeB.yaw, chordYaw) < COLLINEAR_DEG_THRESHOLD));
        boolean integerLength = Math.abs(dist - Math.round(dist)) < INTEGER_LEN_EPSILON;

        if (edgeKind != TrackEdge.EdgeKind.SWITCH_DIVERGING && collinear && integerLength) {
            int length = Math.max(2, (int) Math.round(dist) + 1);
            IRailInfo info = rail.createStraightInfo(baseSettings, length, relA, yawA);
            return new CompiledPiece(info, originPos);
        }

        double hA;
        double hB;
        if (edgeKind == TrackEdge.EdgeKind.STRAIGHT) {
            double distXZ = Math.hypot(delta.x(), delta.z());
            hA = Math.max(1.0, distXZ / 3.0);
            hB = hA;
        } else {
            double[] defH = defaultHandles(math, relA, yawA, relB, yawBBack, baseSettings.curvosity());
            hA = handleLenA > 0.1 ? handleLenA : defH[0];
            hB = handleLenB > 0.1 ? handleLenB : defH[1];
        }

        IVec3d rawCtrlA = relA.add(math.fromYaw(hA, yawA));
        IVec3d rawCtrlB = relB.add(math.fromYaw(hB, yawBBack));
        CubicGeom shaped = applyVerticalProfile(
                new CubicGeom(relA, rawCtrlA, rawCtrlB, relB, yawA, yawBBack),
                null,
                nodeA,
                nodeB,
                baseSettings.smoothing(),
                java.util.Collections.emptyMap()
        );
        IVec3d ctrlA = shaped.p1();
        IVec3d ctrlB = shaped.p2();

        RailTrackType targetType = (edgeKind == TrackEdge.EdgeKind.SWITCH_DIVERGING)
                ? RailTrackType.SWITCH
                : RailTrackType.CUSTOM;

        int pieceLen = Math.max(2, (int) Math.ceil(dist) + 1);
        RailDirection dir = RailDirection.NONE;
        if (edgeKind == TrackEdge.EdgeKind.SWITCH_DIVERGING) {
            dir = computeDirectionByCurvature(math, shaped, null, yawA);
        }

        IRailInfo info = rail.createCurveInfo(
                baseSettings,
                targetType,
                pieceLen,
                relA,
                dir,
                yawA,
                ctrlA,
                relB,
                RailDirection.NONE,
                yawBBack,
                ctrlB
        );
        return new CompiledPiece(info, originPos);
    }

    public static boolean hasOriginConflict(IMathAdapter math, List<CompiledPiece> pieces) {
        return !findConflictOrigins(math, pieces).isEmpty();
    }

    public static Set<IVec3i> findConflictOrigins(IMathAdapter math, List<CompiledPiece> pieces) {
        // Shared origins are stacked natively via IR's overrideFlexible + replaced TileRail NBT.
        return java.util.Collections.emptySet();
    }

    /**
     * Exact length-invariant initial signed curvature at t = 0 for a cubic Bézier leaving p0 along startYaw.
     * Positive = curving LEFT (+leftVec), negative = curving RIGHT (-leftVec).
     */
    public static double signedInitialCurvature(IMathAdapter math, IVec3d p0, IVec3d p1, IVec3d p2, float startYaw) {
        double hSq = p1.subtract(p0).lengthSquared();
        if (hSq < 1e-6) {
            return 0.0;
        }
        IVec3d leftVec = math.fromYaw(1.0, TrackNode.normalizeYaw(startYaw + 90f));
        IVec3d d2 = p2.subtract(p0);
        return (2.0 / 3.0) * (d2.x() * leftVec.x() + d2.z() * leftVec.z()) / hSq;
    }

    private static double approximateArcLength(IMathAdapter math, CubicGeom g) {
        double len = 0.0;
        IVec3d prev = g.p0();
        int steps = 32;
        for (int i = 1; i <= steps; i++) {
            IVec3d curr = TrackGraphSession.evalCubic(math, g.p0(), g.p1(), g.p2(), g.p3(), i / (double) steps);
            len += curr.subtract(prev).length();
            prev = curr;
        }
        return len;
    }

    private static IVec3d evalCubicAtArcLength(IMathAdapter math, CubicGeom g, double targetDist) {
        if (targetDist <= 0.0) {
            return g.p0();
        }
        double walked = 0.0;
        IVec3d prev = g.p0();
        int steps = 32;
        for (int i = 1; i <= steps; i++) {
            IVec3d curr = TrackGraphSession.evalCubic(math, g.p0(), g.p1(), g.p2(), g.p3(), i / (double) steps);
            double seg = curr.subtract(prev).length();
            if (walked + seg >= targetDist && seg > 1e-6) {
                double f = (targetDist - walked) / seg;
                return prev.add(curr.subtract(prev).scale(f));
            }
            walked += seg;
            prev = curr;
        }
        return g.p3();
    }

    /**
     * Exact curvature-difference turnout handedness:
     * IR's TrackDirection.RIGHT shifts the blade LEFT (+leftVec), TrackDirection.LEFT shifts RIGHT (-leftVec).
     * Compares kappa(0) first (invariant to leg length), falling back to equal physical arc lengths.
     */
    private static RailDirection computeDirectionByCurvature(IMathAdapter math, CubicGeom divG, CubicGeom mainG, float startYaw) {
        double kBr = signedInitialCurvature(math, divG.p0(), divG.p1(), divG.p2(), startYaw);
        double kMain = (mainG == null) ? 0.0 : signedInitialCurvature(math, mainG.p0(), mainG.p1(), mainG.p2(), startYaw);
        double dk = kBr - kMain;
        if (Math.abs(dk) > 1e-4) {
            return dk > 0.0 ? RailDirection.RIGHT : RailDirection.LEFT;
        }

        IVec3d leftVec = math.fromYaw(1.0, TrackNode.normalizeYaw(startYaw + 90f));
        double brLen = approximateArcLength(math, divG);
        double maxS = (mainG == null) ? brLen : Math.min(brLen, approximateArcLength(math, mainG));
        for (double s : new double[]{2.0, 4.0, 8.0}) {
            double sampleS = Math.min(s, maxS);
            if (sampleS < 0.25) {
                break;
            }
            IVec3d brPt = evalCubicAtArcLength(math, divG, sampleS);
            IVec3d mainPt = (mainG == null)
                    ? divG.p0().add(math.fromYaw(sampleS, startYaw))
                    : evalCubicAtArcLength(math, mainG, sampleS);
            double diff = (brPt.x() - mainPt.x()) * leftVec.x() + (brPt.z() - mainPt.z()) * leftVec.z();
            if (Math.abs(diff) > 1e-4) {
                return diff > 0.0 ? RailDirection.RIGHT : RailDirection.LEFT;
            }
        }

        IVec3d dEnd = divG.p3().subtract(divG.p0());
        double sideEnd = dEnd.x() * leftVec.x() + dEnd.z() * leftVec.z();
        return sideEnd >= 0.0 ? RailDirection.RIGHT : RailDirection.LEFT;
    }

    /**
     * Computes tangent-intersection-aware default Bézier handle lengths for a cubic between
     * p0 (departing along yawA) and p3 (with back-tangent yawBBack pointing toward p0).
     * Prevents handle overshoot, S-wobbles, and crossing blades on angled curved-to-straight switches.
     */
    public static double[] defaultHandles(IMathAdapter math, IVec3d p0, float yawA, IVec3d p3, float yawBBack, double curvosity) {
        IVec3d delta = p3.subtract(p0);
        double dist = delta.length();
        double c = Math.max(0.1, curvosity);
        double fallback = Math.max(1.0, dist / 2.0 * c);
        if (dist < 1.0) {
            return new double[]{fallback, fallback};
        }

        IVec3d dirA = math.fromYaw(1.0, yawA);
        IVec3d dirB = math.fromYaw(1.0, yawBBack);
        double det = dirA.z() * dirB.x() - dirA.x() * dirB.z();
        if (Math.abs(det) > 1e-4) {
            double u = (delta.z() * dirB.x() - delta.x() * dirB.z()) / det;
            double v = (dirA.x() * delta.z() - dirA.z() * delta.x()) / det;
            if (u >= 1.0 && v >= 1.0 && u < 2.0 * dist && v < 2.0 * dist) {
                double cosTheta = Math.max(-1.0, Math.min(1.0, -(dirA.x() * dirB.x() + dirA.z() * dirB.z())));
                double theta = Math.acos(cosTheta);
                double k = (theta < 0.05)
                        ? (2.0 / 3.0)
                        : (4.0 / 3.0) * Math.tan(theta / 4.0) / Math.tan(theta / 2.0);
                double hA = Math.max(1.0, Math.min(0.9 * u, k * u * c));
                double hB = Math.max(1.0, Math.min(0.9 * v, k * v * c));
                return new double[]{hA, hB};
            }
        }
        return new double[]{fallback, fallback};
    }

    public static float angleDelta(float a, float b) {
        float diff = Math.abs(a - b) % 360f;
        return diff > 180f ? 360f - diff : diff;
    }

    public static float orientToward(IMathAdapter math, float baseYaw, IVec3d dirToTarget) {
        float targetYaw = math.toYaw(dirToTarget);
        float opposite = TrackNode.normalizeYaw(baseYaw + 180f);
        return angleDelta(baseYaw, targetYaw) <= angleDelta(opposite, targetYaw) ? baseYaw : opposite;
    }

    /**
     * Estimates the exact straight stock-rail length that IR's BuilderSwitch will generate
     * (matching BuilderSwitch.lambda$new$1: ceil(maxOverlapDist * 1.2) + 3).
     */
    public static double estimateSwitchStraightLength(
            IMathAdapter math,
            IVec3d p0, float yawA, IVec3d ctrl1, IVec3d ctrl2, IVec3d p3, double gaugeScale
    ) {
        IVec3d fwd = math.fromYaw(1.0, yawA);
        IVec3d left = math.fromYaw(1.0, TrackNode.normalizeYaw(yawA + 90f));
        double overlapWidth = 2.2 * gaugeScale + 0.35;
        double maxAlong = 0.0;
        int samples = 32;
        for (int i = 0; i <= samples; i++) {
            IVec3d pt = TrackGraphSession.evalCubic(math, p0, ctrl1, ctrl2, p3, i / (double) samples);
            IVec3d d = pt.subtract(p0);
            double along = d.x() * fwd.x() + d.z() * fwd.z();
            double lat = Math.abs(d.x() * left.x() + d.z() * left.z());
            if (along >= 0.0 && lat <= overlapWidth) {
                maxAlong = Math.max(maxAlong, along);
            }
        }
        return Math.ceil(maxAlong * 1.2) + 3.0;
    }

    private static IVec3i floorVec(IMathAdapter math, IVec3d pos) {
        return math.vec3i(
                (int) Math.floor(pos.x()),
                (int) Math.floor(pos.y()),
                (int) Math.floor(pos.z())
        );
    }
}
