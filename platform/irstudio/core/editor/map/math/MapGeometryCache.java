package irstudio.core.editor.map.math;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class MapGeometryCache {
    public static final int COLOR_EDGE_STRAIGHT = 0xFFF2F6FA;
    public static final int COLOR_EDGE_CUSTOM = 0xFF3CE0FF;
    public static final int COLOR_EDGE_SWITCH = 0xFFFF55DC;

    public static final class CachedEdge {
        private final TrackEdge edge;
        private final List<IVec3d> pts;
        private final List<IVec3d> leftRail;
        private final List<IVec3d> rightRail;
        private final List<IVec3d> leftBed;
        private final List<IVec3d> rightBed;
        private final double minX;
        private final double maxX;
        private final double minZ;
        private final double maxZ;
        private final TrackCurveMath.CurveMetrics metrics;
        private final int railColor;
        private final boolean isTurnout;

        public CachedEdge(
                TrackEdge edge,
                List<IVec3d> pts,
                List<IVec3d> leftRail,
                List<IVec3d> rightRail,
                List<IVec3d> leftBed,
                List<IVec3d> rightBed,
                double minX, double maxX, double minZ, double maxZ,
                TrackCurveMath.CurveMetrics metrics,
                int railColor,
                boolean isTurnout
        ) {
            this.edge = edge;
            this.pts = pts;
            this.leftRail = leftRail;
            this.rightRail = rightRail;
            this.leftBed = leftBed;
            this.rightBed = rightBed;
            this.minX = minX;
            this.maxX = maxX;
            this.minZ = minZ;
            this.maxZ = maxZ;
            this.metrics = metrics;
            this.railColor = railColor;
            this.isTurnout = isTurnout;
        }

        public TrackEdge edge() {
            return edge;
        }

        public List<IVec3d> pts() {
            return pts;
        }

        public List<IVec3d> leftRail() {
            return leftRail;
        }

        public List<IVec3d> rightRail() {
            return rightRail;
        }

        public List<IVec3d> leftBed() {
            return leftBed;
        }

        public List<IVec3d> rightBed() {
            return rightBed;
        }

        public double minX() {
            return minX;
        }

        public double maxX() {
            return maxX;
        }

        public double minZ() {
            return minZ;
        }

        public double maxZ() {
            return maxZ;
        }

        public TrackCurveMath.CurveMetrics metrics() {
            return metrics;
        }

        public int railColor() {
            return railColor;
        }

        public boolean isTurnout() {
            return isTurnout;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CachedEdge)) return false;
            CachedEdge that = (CachedEdge) o;
            return Double.compare(that.minX, minX) == 0
                    && Double.compare(that.maxX, maxX) == 0
                    && Double.compare(that.minZ, minZ) == 0
                    && Double.compare(that.maxZ, maxZ) == 0
                    && railColor == that.railColor
                    && isTurnout == that.isTurnout
                    && Objects.equals(edge, that.edge)
                    && Objects.equals(pts, that.pts)
                    && Objects.equals(leftRail, that.leftRail)
                    && Objects.equals(rightRail, that.rightRail)
                    && Objects.equals(leftBed, that.leftBed)
                    && Objects.equals(rightBed, that.rightBed)
                    && Objects.equals(metrics, that.metrics);
        }

        @Override
        public int hashCode() {
            return Objects.hash(edge, pts, leftRail, rightRail, leftBed, rightBed, minX, maxX, minZ, maxZ, metrics, railColor, isTurnout);
        }

        @Override
        public String toString() {
            return "CachedEdge[edge=" + edge
                    + ", pts=" + pts
                    + ", leftRail=" + leftRail
                    + ", rightRail=" + rightRail
                    + ", leftBed=" + leftBed
                    + ", rightBed=" + rightBed
                    + ", minX=" + minX
                    + ", maxX=" + maxX
                    + ", minZ=" + minZ
                    + ", maxZ=" + maxZ
                    + ", metrics=" + metrics
                    + ", railColor=" + railColor
                    + ", isTurnout=" + isTurnout + "]";
        }
    }

    private final IMathAdapter math;
    private final TrackCurveMath curveMath;
    private long cachedGeomVersion = -1L;
    private double cachedGauge = -1.0;
    private final List<CachedEdge> cachedEdges = new ArrayList<>();
    private final List<IVec3d> cachedCrossings = new ArrayList<>();

    public MapGeometryCache(IMathAdapter math, TrackCurveMath curveMath) {
        this.math = math;
        this.curveMath = curveMath;
    }

    public List<CachedEdge> edges() {
        return cachedEdges;
    }

    public List<IVec3d> crossings() {
        return cachedCrossings;
    }

    public void ensure(TrackGraphSession session, double gauge) {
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

            List<IVec3d> pts;
            boolean flatStraight = (edge.kind == TrackEdge.EdgeKind.STRAIGHT)
                    && Math.abs(b.pos.y() - a.pos.y()) < 0.05;
            if (flatStraight) {
                pts = Collections.unmodifiableList(Arrays.asList(a.pos, b.pos));
            } else {
                IVec3d[] cp = GraphCompiler.computeEdgeControlPoints(session, edge, nodeGrades);
                if (cp != null) {
                    double dist = b.pos.subtract(a.pos).length();
                    int steps = Math.max(16, Math.min(64, (int) Math.ceil(dist * 0.8)));
                    pts = new ArrayList<>(steps + 1);
                    for (int i = 0; i <= steps; i++) {
                        pts.add(TrackGraphSession.evalCubic(math, cp[0], cp[1], cp[2], cp[3], i / (double) steps));
                    }
                } else {
                    pts = curveMath.sampleCubic(
                            session,
                            a.pos, edge.departureYawAtA(a),
                            b.pos, edge.departureYawAtB(b),
                            edge.handleLenA, edge.handleLenB
                    );
                }
            }

            int n = pts.size();
            List<IVec3d> leftRail = new ArrayList<>(n);
            List<IVec3d> rightRail = new ArrayList<>(n);
            List<IVec3d> leftBed = new ArrayList<>(n);
            List<IVec3d> rightBed = new ArrayList<>(n);
            double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
            double minZ = Double.POSITIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;

            for (int i = 0; i < n; i++) {
                IVec3d prev = pts.get(Math.max(0, i - 1));
                IVec3d next = pts.get(Math.min(n - 1, i + 1));
                double tx = next.x() - prev.x();
                double tz = next.z() - prev.z();
                double tLen = Math.hypot(tx, tz);
                double nx = tLen > 1e-6 ? -tz / tLen : 1.0;
                double nz = tLen > 1e-6 ? tx / tLen : 0.0;

                IVec3d p = pts.get(i);
                leftRail.add(math.vec3d(p.x() + nx * railHalf, p.y(), p.z() + nz * railHalf));
                rightRail.add(math.vec3d(p.x() - nx * railHalf, p.y(), p.z() - nz * railHalf));
                leftBed.add(math.vec3d(p.x() + nx * tieHalf, p.y(), p.z() + nz * tieHalf));
                rightBed.add(math.vec3d(p.x() - nx * tieHalf, p.y(), p.z() - nz * tieHalf));

                if (p.x() < minX) minX = p.x();
                if (p.x() > maxX) maxX = p.x();
                if (p.z() < minZ) minZ = p.z();
                if (p.z() > maxZ) maxZ = p.z();
            }
            if (n == 0) {
                minX = maxX = minZ = maxZ = 0.0;
            } else {
                minX -= tieHalf;
                maxX += tieHalf;
                minZ -= tieHalf;
                maxZ += tieHalf;
            }
            TrackCurveMath.CurveMetrics metrics = curveMath.computeMetrics(pts);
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
                if (TrackCurveMath.sharesNode(e1.edge(), e2.edge())) {
                    continue;
                }
                List<IVec3d> p1s = e1.pts();
                List<IVec3d> p2s = e2.pts();
                for (int a = 0; a < p1s.size() - 1; a++) {
                    IVec3d p1 = p1s.get(a);
                    IVec3d p2 = p1s.get(a + 1);
                    for (int b = 0; b < p2s.size() - 1; b++) {
                        IVec3d q1 = p2s.get(b);
                        IVec3d q2 = p2s.get(b + 1);
                        IVec3d inter = curveMath.intersectXZ(p1, p2, q1, q2);
                        if (inter != null) {
                            cachedCrossings.add(inter);
                        }
                    }
                }
            }
        }
    }

    public List<IVec3d> getEdgePointsOrdered(TrackGraphSession session, int fromId, int toId) {
        for (CachedEdge ce : cachedEdges) {
            if (ce.edge().nodeAId == fromId && ce.edge().nodeBId == toId) {
                return ce.pts();
            }
            if (ce.edge().nodeAId == toId && ce.edge().nodeBId == fromId) {
                List<IVec3d> rev = new ArrayList<>(ce.pts().size());
                for (int i = ce.pts().size() - 1; i >= 0; i--) {
                    rev.add(ce.pts().get(i));
                }
                return rev;
            }
        }
        TrackNode a = session.getNode(fromId);
        TrackNode b = session.getNode(toId);
        if (a != null && b != null) {
            return Collections.unmodifiableList(Arrays.asList(a.pos, b.pos));
        }
        return Collections.emptyList();
    }

    public double[] computeGraphBounds(TrackGraphSession session, double gauge) {
        ensure(session, gauge);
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
                if (n.pos.x() < minX) minX = n.pos.x();
                if (n.pos.x() > maxX) maxX = n.pos.x();
                if (n.pos.z() < minZ) minZ = n.pos.z();
                if (n.pos.z() > maxZ) maxZ = n.pos.z();
            }
        }
        if (Double.isInfinite(minX)) {
            return null;
        }
        return new double[]{minX, maxX, minZ, maxZ};
    }
}
