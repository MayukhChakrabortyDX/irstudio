package irstudio.core.editor.map.math;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class TrackCurveMath {
    public static final class CurveMetrics {
        private final double arcLength;
        private final double minRadius;
        private final IVec3d midPoint;

        public CurveMetrics(double arcLength, double minRadius, IVec3d midPoint) {
            this.arcLength = arcLength;
            this.minRadius = minRadius;
            this.midPoint = midPoint;
        }

        public double arcLength() {
            return arcLength;
        }

        public double minRadius() {
            return minRadius;
        }

        public IVec3d midPoint() {
            return midPoint;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof CurveMetrics)) return false;
            CurveMetrics that = (CurveMetrics) o;
            return Double.compare(that.arcLength, arcLength) == 0
                    && Double.compare(that.minRadius, minRadius) == 0
                    && Objects.equals(midPoint, that.midPoint);
        }

        @Override
        public int hashCode() {
            return Objects.hash(arcLength, minRadius, midPoint);
        }

        @Override
        public String toString() {
            return "CurveMetrics[arcLength=" + arcLength
                    + ", minRadius=" + minRadius
                    + ", midPoint=" + midPoint + "]";
        }
    }

    public static final class SCurveParams {
        private final float depYaw;
        private final double handleLen;
        private final double lateralOffset;

        public SCurveParams(float depYaw, double handleLen, double lateralOffset) {
            this.depYaw = depYaw;
            this.handleLen = handleLen;
            this.lateralOffset = lateralOffset;
        }

        public float depYaw() {
            return depYaw;
        }

        public double handleLen() {
            return handleLen;
        }

        public double lateralOffset() {
            return lateralOffset;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof SCurveParams)) return false;
            SCurveParams that = (SCurveParams) o;
            return Float.compare(that.depYaw, depYaw) == 0
                    && Double.compare(that.handleLen, handleLen) == 0
                    && Double.compare(that.lateralOffset, lateralOffset) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(depYaw, handleLen, lateralOffset);
        }

        @Override
        public String toString() {
            return "SCurveParams[depYaw=" + depYaw
                    + ", handleLen=" + handleLen
                    + ", lateralOffset=" + lateralOffset + "]";
        }
    }

    private final IMathAdapter math;

    public TrackCurveMath(IMathAdapter math) {
        this.math = math;
    }

    public static boolean sharesNode(TrackEdge a, TrackEdge b) {
        return a.nodeAId == b.nodeAId || a.nodeAId == b.nodeBId
                || a.nodeBId == b.nodeAId || a.nodeBId == b.nodeBId;
    }

    public IVec3d intersectXZ(IVec3d p1, IVec3d p2, IVec3d q1, IVec3d q2) {
        double d1x = p2.x() - p1.x();
        double d1z = p2.z() - p1.z();
        double d2x = q2.x() - q1.x();
        double d2z = q2.z() - q1.z();
        double denom = d1x * d2z - d1z * d2x;
        if (Math.abs(denom) < 1e-6) {
            return null;
        }
        double t = ((q1.x() - p1.x()) * d2z - (q1.z() - p1.z()) * d2x) / denom;
        double u = ((q1.x() - p1.x()) * d1z - (q1.z() - p1.z()) * d1x) / denom;
        if (t > 0.01 && t < 0.99 && u > 0.01 && u < 0.99) {
            return math.vec3d(p1.x() + t * d1x, p1.y(), p1.z() + t * d1z);
        }
        return null;
    }

    public List<IVec3d> sampleCubic(TrackGraphSession session, TrackNode a, TrackNode b, double handleLenA, double handleLenB) {
        return sampleCubic(session, a.pos, a.yaw, b.pos, TrackNode.normalizeYaw(b.yaw + 180f), handleLenA, handleLenB);
    }

    public List<IVec3d> sampleCubic(TrackGraphSession session, IVec3d p0, float yawA, IVec3d p3, float yawBBack, double handleLenA, double handleLenB) {
        double dist = p3.subtract(p0).length();
        double[] defH = GraphCompiler.defaultHandles(math, p0, yawA, p3, yawBBack, session.getBaseSettings().curvosity());
        double hA = handleLenA > 0.1 ? handleLenA : defH[0];
        double hB = handleLenB > 0.1 ? handleLenB : defH[1];

        IVec3d p1 = p0.add(math.fromYaw(hA, yawA));
        IVec3d p2 = p3.add(math.fromYaw(hB, yawBBack));

        int steps = Math.max(12, Math.min(64, (int) Math.ceil(dist * 0.8)));
        List<IVec3d> pts = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            pts.add(TrackGraphSession.evalCubic(math, p0, p1, p2, p3, i / (double) steps));
        }
        return pts;
    }

    public CurveMetrics computeMetrics(List<IVec3d> pts) {
        int n = pts.size();
        if (n < 2) {
            return new CurveMetrics(0.0, Double.POSITIVE_INFINITY, pts.isEmpty() ? math.vec3dZero() : pts.get(0));
        }
        double total = 0.0;
        double[] segLen = new double[n - 1];
        for (int i = 0; i < n - 1; i++) {
            IVec3d a = pts.get(i);
            IVec3d b = pts.get(i + 1);
            double l = Math.hypot(b.x() - a.x(), b.z() - a.z());
            segLen[i] = l;
            total += l;
        }
        double half = total * 0.5;
        double walked = 0.0;
        IVec3d mid = pts.get(n / 2);
        for (int i = 0; i < n - 1; i++) {
            if (walked + segLen[i] >= half && segLen[i] > 1e-6) {
                double t = (half - walked) / segLen[i];
                IVec3d a = pts.get(i);
                IVec3d b = pts.get(i + 1);
                mid = math.vec3d(a.x() + (b.x() - a.x()) * t, a.y() + (b.y() - a.y()) * t, a.z() + (b.z() - a.z()) * t);
                break;
            }
            walked += segLen[i];
        }
        double minR = Double.POSITIVE_INFINITY;
        for (int i = 0; i < n - 2; i++) {
            IVec3d a = pts.get(i);
            IVec3d b = pts.get(i + 1);
            IVec3d c = pts.get(i + 2);
            double d1x = b.x() - a.x();
            double d1z = b.z() - a.z();
            double d2x = c.x() - b.x();
            double d2z = c.z() - b.z();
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

    public SCurveParams computeSCurveParams(TrackNode sel, IVec3d target, TrackGraphSession session) {
        IVec3d d = target.subtract(sel.pos);
        float depYaw;
        if (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && !sel.yawManuallySet && session.countEdgesForNode(sel.id) == 0) {
            depYaw = (float) (Math.round(math.toYaw(d) / 45.0) * 45.0);
        } else {
            int portA = TrackGraphSession.portForDirection(math, sel.yaw, d);
            depYaw = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
        }
        depYaw = TrackNode.normalizeYaw(depYaw);
        IVec3d fwdDir = math.fromYaw(1.0, depYaw);
        IVec3d sideDir = math.fromYaw(1.0, TrackNode.normalizeYaw(depYaw + 90f));
        double fwd = d.x() * fwdDir.x() + d.z() * fwdDir.z();
        double lat = d.x() * sideDir.x() + d.z() * sideDir.z();
        double dist = Math.hypot(d.x(), d.z());
        double h = Math.max(2.0, Math.max(Math.abs(fwd) * 0.5, dist * 0.42));
        return new SCurveParams(depYaw, h, Math.abs(lat));
    }

    public List<IVec3d> sampleThreePointArcPts(IVec3d startPos, IVec3d endPos, TrackGraphSession.ThreePointArcSolution sol, TrackGraphSession session) {
        if (!sol.needsSplit()) {
            return sampleCubic(session, startPos, sol.startYaw(), endPos,
                    TrackNode.normalizeYaw(sol.endYaw() + 180f), sol.singleHandleLen(), sol.singleHandleLen());
        }
        List<IVec3d> first = sampleCubic(session, startPos, sol.startYaw(), sol.midPos(),
                TrackNode.normalizeYaw(sol.midYaw() + 180f), sol.splitHandleLen(), sol.splitHandleLen());
        List<IVec3d> second = sampleCubic(session, sol.midPos(), sol.midYaw(), endPos,
                TrackNode.normalizeYaw(sol.endYaw() + 180f), sol.splitHandleLen(), sol.splitHandleLen());
        List<IVec3d> out = new ArrayList<>(first.size() + second.size());
        out.addAll(first);
        if (!second.isEmpty()) {
            out.addAll(second.subList(1, second.size()));
        }
        return out;
    }

    public static float inferGuideStartYaw(MeasureGuideStore store, IVec3d pos, float fallbackYaw) {
        final double threshSq = 0.35 * 0.35;
        for (MeasureGuideStore.MeasureProtractor p : store.getProtractors()) {
            IVec3d bTip = p.baseTip();
            double dbx = pos.x() - bTip.x(), dbz = pos.z() - bTip.z();
            if (dbx * dbx + dbz * dbz <= threshSq) {
                return p.edgeArc ? p.startTangentYaw() : p.baseYaw;
            }
            IVec3d rTip = p.rayTip();
            double drx = pos.x() - rTip.x(), drz = pos.z() - rTip.z();
            if (drx * drx + drz * drz <= threshSq) {
                return p.edgeArc ? p.exitTangentYaw() : p.rayYaw;
            }
            double dcx = pos.x() - p.center.x(), dcz = pos.z() - p.center.z();
            if (dcx * dcx + dcz * dcz <= threshSq) {
                return p.baseYaw;
            }
        }
        for (MeasureGuideStore.MeasureRuler r : store.getRulers()) {
            double dax = pos.x() - r.a.x(), daz = pos.z() - r.a.z();
            if (dax * dax + daz * daz <= threshSq) {
                return r.yawDeg();
            }
            double dbx = pos.x() - r.b.x(), dbz = pos.z() - r.b.z();
            if (dbx * dbx + dbz * dbz <= threshSq) {
                return r.yawDeg();
            }
        }
        return TrackNode.normalizeYaw((float) (Math.round(fallbackYaw / 15.0) * 15.0));
    }
}
