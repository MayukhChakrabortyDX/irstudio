package irstudio.core.editor;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Persistent client-side store for placeable 2D Track Studio measurement guides
 * (Scales/Rulers and Protractors). Independent of track edits and Build commits.
 */
public final class MeasureGuideStore {
    private static MeasureGuideStore instance;

    private final IMathAdapter math;

    public MeasureGuideStore(IMathAdapter math) {
        this.math = Objects.requireNonNull(math, "math");
    }

    public static MeasureGuideStore init(IMathAdapter math) {
        instance = new MeasureGuideStore(math);
        return instance;
    }

    public static MeasureGuideStore get() {
        if (instance == null) {
            throw new IllegalStateException("MeasureGuideStore not initialized with IMathAdapter");
        }
        return instance;
    }

    public IMathAdapter math() {
        return math;
    }

    public static final class MeasureRuler {
        private final IMathAdapter math;
        public final int id;
        public IVec3d a;
        public IVec3d b;
        public boolean lockA = false;
        public boolean lockB = false;

        MeasureRuler(IMathAdapter math, int id, IVec3d a, IVec3d b) {
            this.math = math;
            this.id = id;
            this.a = a;
            this.b = b;
        }

        public double lengthXZ() {
            return Math.hypot(b.x() - a.x(), b.z() - a.z());
        }

        public float yawDeg() {
            return TrackNode.normalizeYaw(math.toYaw(b.subtract(a)));
        }

        public IVec3d midpoint() {
            return math.vec3d((a.x() + b.x()) * 0.5, (a.y() + b.y()) * 0.5, (a.z() + b.z()) * 0.5);
        }

        public boolean setLengthXZ(double newLen) {
            if (lockA && lockB) {
                return false;
            }
            double clamped = Math.max(0.5, Math.min(2000.0, newLen));
            float yaw = lengthXZ() >= 1e-4 ? yawDeg() : 0f;
            if (lockB && !lockA) {
                a = b.subtract(math.fromYaw(clamped, yaw));
            } else {
                b = a.add(math.fromYaw(clamped, yaw));
            }
            return true;
        }

        public boolean setBearingYaw(float newYaw) {
            if (lockA && lockB) {
                return false;
            }
            float norm = TrackNode.normalizeYaw(newYaw);
            double len = Math.max(0.5, lengthXZ());
            if (lockB && !lockA) {
                a = b.subtract(math.fromYaw(len, norm));
            } else {
                b = a.add(math.fromYaw(len, norm));
            }
            return true;
        }

        public boolean snapToGrid(double step) {
            if (step <= 0.0) {
                return false;
            }
            boolean moved = false;
            if (!lockA) {
                double sx = Math.round(a.x() / step) * step;
                double sz = Math.round(a.z() / step) * step;
                if (Math.abs(sx - a.x()) > 1e-6 || Math.abs(sz - a.z()) > 1e-6) {
                    a = math.vec3d(sx, a.y(), sz);
                    moved = true;
                }
            }
            if (!lockB) {
                double sx = Math.round(b.x() / step) * step;
                double sz = Math.round(b.z() / step) * step;
                if (Math.abs(sx - b.x()) > 1e-6 || Math.abs(sz - b.z()) > 1e-6) {
                    b = math.vec3d(sx, b.y(), sz);
                    moved = true;
                }
            }
            return moved;
        }
    }

    public static final class MeasureProtractor {
        private final IMathAdapter math;
        public final int id;
        public IVec3d center;
        public double radius;
        public float baseYaw;
        public float rayYaw;
        public final boolean edgeArc;
        public boolean lockBase = false;
        public boolean lockRay = false;

        MeasureProtractor(IMathAdapter math, int id, IVec3d center, double radius, float baseYaw, float rayYaw) {
            this(math, id, center, radius, baseYaw, rayYaw, false);
        }

        MeasureProtractor(IMathAdapter math, int id, IVec3d center, double radius, float baseYaw, float rayYaw, boolean edgeArc) {
            this.math = math;
            this.id = id;
            this.center = center;
            this.radius = Math.max(3.0, radius);
            this.baseYaw = TrackNode.normalizeYaw(baseYaw);
            this.rayYaw = TrackNode.normalizeYaw(rayYaw);
            this.edgeArc = edgeArc;
        }

        public IVec3d baseTip() {
            return center.add(math.fromYaw(radius, baseYaw));
        }

        public IVec3d rayTip() {
            return center.add(math.fromYaw(radius, rayYaw));
        }

        public double signedSweepDeg() {
            return ((rayYaw - baseYaw + 540.0) % 360.0) - 180.0;
        }

        public double absSweepDeg() {
            return Math.abs(signedSweepDeg());
        }

        public double arcLength() {
            return radius * Math.toRadians(absSweepDeg());
        }

        public float startTangentYaw() {
            return TrackNode.normalizeYaw(baseYaw + (signedSweepDeg() >= 0.0 ? 90f : -90f));
        }

        public float exitTangentYaw() {
            return TrackNode.normalizeYaw(rayYaw + (signedSweepDeg() >= 0.0 ? 90f : -90f));
        }

        public boolean setSweepDeg(double sweepDeg) {
            if (lockBase && lockRay) {
                return false;
            }
            double clamped = Math.max(-180.0, Math.min(180.0, sweepDeg));
            if (lockRay && !lockBase) {
                baseYaw = TrackNode.normalizeYaw((float) (rayYaw - clamped));
            } else {
                rayYaw = TrackNode.normalizeYaw((float) (baseYaw + clamped));
            }
            return true;
        }

        public void setRadius(double newRadius) {
            double clamped = Math.max(3.0, Math.min(500.0, newRadius));
            if (lockBase && !lockRay) {
                IVec3d pinned = baseTip();
                radius = clamped;
                center = pinned.subtract(math.fromYaw(radius, baseYaw));
            } else if (lockRay && !lockBase) {
                IVec3d pinned = rayTip();
                radius = clamped;
                center = pinned.subtract(math.fromYaw(radius, rayYaw));
            } else {
                radius = clamped;
            }
        }

        public boolean snapToGrid(double step) {
            if (step <= 0.0) {
                return false;
            }
            double sx = Math.round(center.x() / step) * step;
            double sz = Math.round(center.z() / step) * step;
            if (Math.abs(sx - center.x()) > 1e-6 || Math.abs(sz - center.z()) > 1e-6) {
                center = math.vec3d(sx, center.y(), sz);
                return true;
            }
            return false;
        }
    }

    public enum HandleKind {
        RULER_A,
        RULER_B,
        RULER_BODY,
        PROTRACTOR_CENTER,
        PROTRACTOR_BASE,
        PROTRACTOR_RAY
    }

    public static final class HandleHit {
        private final HandleKind kind;
        private final int id;
        private final IVec3d hitPos;

        public HandleHit(HandleKind kind, int id, IVec3d hitPos) {
            this.kind = kind;
            this.id = id;
            this.hitPos = hitPos;
        }

        public HandleKind kind() {
            return kind;
        }

        public int id() {
            return id;
        }

        public IVec3d hitPos() {
            return hitPos;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HandleHit)) return false;
            HandleHit that = (HandleHit) o;
            return id == that.id
                    && Objects.equals(kind, that.kind)
                    && Objects.equals(hitPos, that.hitPos);
        }

        @Override
        public int hashCode() {
            return Objects.hash(kind, id, hitPos);
        }

        @Override
        public String toString() {
            return "HandleHit[kind=" + kind + ", id=" + id + ", hitPos=" + hitPos + "]";
        }
    }

    public static final class RimSnap {
        private final IVec3d point;
        private final IVec3d center;
        private final double radius;
        private final float radialYaw;
        private final float tangentYaw;
        private final int protractorId;

        public RimSnap(IVec3d point, IVec3d center, double radius, float radialYaw, float tangentYaw, int protractorId) {
            this.point = point;
            this.center = center;
            this.radius = radius;
            this.radialYaw = radialYaw;
            this.tangentYaw = tangentYaw;
            this.protractorId = protractorId;
        }

        public IVec3d point() {
            return point;
        }

        public IVec3d center() {
            return center;
        }

        public double radius() {
            return radius;
        }

        public float radialYaw() {
            return radialYaw;
        }

        public float tangentYaw() {
            return tangentYaw;
        }

        public int protractorId() {
            return protractorId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof RimSnap)) return false;
            RimSnap that = (RimSnap) o;
            return Double.compare(that.radius, radius) == 0
                    && Float.compare(that.radialYaw, radialYaw) == 0
                    && Float.compare(that.tangentYaw, tangentYaw) == 0
                    && protractorId == that.protractorId
                    && Objects.equals(point, that.point)
                    && Objects.equals(center, that.center);
        }

        @Override
        public int hashCode() {
            return Objects.hash(point, center, radius, radialYaw, tangentYaw, protractorId);
        }

        @Override
        public String toString() {
            return "RimSnap[point=" + point
                    + ", center=" + center
                    + ", radius=" + radius
                    + ", radialYaw=" + radialYaw
                    + ", tangentYaw=" + tangentYaw
                    + ", protractorId=" + protractorId + "]";
        }
    }

    public static final class DiameterLineSnap {
        private final IVec3d point;
        private final IVec3d refCenter;
        private final float axisYaw;
        private final int protractorId;

        public DiameterLineSnap(IVec3d point, IVec3d refCenter, float axisYaw, int protractorId) {
            this.point = point;
            this.refCenter = refCenter;
            this.axisYaw = axisYaw;
            this.protractorId = protractorId;
        }

        public IVec3d point() {
            return point;
        }

        public IVec3d refCenter() {
            return refCenter;
        }

        public float axisYaw() {
            return axisYaw;
        }

        public int protractorId() {
            return protractorId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof DiameterLineSnap)) return false;
            DiameterLineSnap that = (DiameterLineSnap) o;
            return Float.compare(that.axisYaw, axisYaw) == 0
                    && protractorId == that.protractorId
                    && Objects.equals(point, that.point)
                    && Objects.equals(refCenter, that.refCenter);
        }

        @Override
        public int hashCode() {
            return Objects.hash(point, refCenter, axisYaw, protractorId);
        }

        @Override
        public String toString() {
            return "DiameterLineSnap[point=" + point
                    + ", refCenter=" + refCenter
                    + ", axisYaw=" + axisYaw
                    + ", protractorId=" + protractorId + "]";
        }
    }

    public static final class TangentRadiusSnap {
        private final double radius;
        private final IVec3d touchPoint;
        private final IVec3d refCenter;
        private final boolean external;
        private final int protractorId;

        public TangentRadiusSnap(double radius, IVec3d touchPoint, IVec3d refCenter, boolean external, int protractorId) {
            this.radius = radius;
            this.touchPoint = touchPoint;
            this.refCenter = refCenter;
            this.external = external;
            this.protractorId = protractorId;
        }

        public double radius() {
            return radius;
        }

        public IVec3d touchPoint() {
            return touchPoint;
        }

        public IVec3d refCenter() {
            return refCenter;
        }

        public boolean external() {
            return external;
        }

        public int protractorId() {
            return protractorId;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TangentRadiusSnap)) return false;
            TangentRadiusSnap that = (TangentRadiusSnap) o;
            return Double.compare(that.radius, radius) == 0
                    && external == that.external
                    && protractorId == that.protractorId
                    && Objects.equals(touchPoint, that.touchPoint)
                    && Objects.equals(refCenter, that.refCenter);
        }

        @Override
        public int hashCode() {
            return Objects.hash(radius, touchPoint, refCenter, external, protractorId);
        }

        @Override
        public String toString() {
            return "TangentRadiusSnap[radius=" + radius
                    + ", touchPoint=" + touchPoint
                    + ", refCenter=" + refCenter
                    + ", external=" + external
                    + ", protractorId=" + protractorId + "]";
        }
    }

    private final Map<Integer, MeasureRuler> rulers = new LinkedHashMap<>();
    private final Map<Integer, MeasureProtractor> protractors = new LinkedHashMap<>();
    private int nextRulerId = 1;
    private int nextProtractorId = 1;

    private Integer selectedRulerId = null;
    private Integer selectedProtractorId = null;

    public MeasureRuler addRuler(IVec3d a, IVec3d b) {
        MeasureRuler r = new MeasureRuler(math, nextRulerId++, a, b);
        rulers.put(r.id, r);
        selectRuler(r.id);
        return r;
    }

    public MeasureProtractor addProtractor(IVec3d center, double radius, float baseYaw, float rayYaw) {
        return addProtractor(center, radius, baseYaw, rayYaw, false);
    }

    public MeasureProtractor addProtractor(IVec3d center, double radius, float baseYaw, float rayYaw, boolean edgeArc) {
        MeasureProtractor p = new MeasureProtractor(math, nextProtractorId++, center, radius, baseYaw, rayYaw, edgeArc);
        protractors.put(p.id, p);
        selectProtractor(p.id);
        return p;
    }

    public Collection<MeasureRuler> getRulers() {
        return rulers.values();
    }

    public Collection<MeasureProtractor> getProtractors() {
        return protractors.values();
    }

    public MeasureRuler getRuler(int id) {
        return rulers.get(id);
    }

    public MeasureProtractor getProtractor(int id) {
        return protractors.get(id);
    }

    public Integer getSelectedRulerId() {
        return selectedRulerId;
    }

    public Integer getSelectedProtractorId() {
        return selectedProtractorId;
    }

    public void selectRuler(Integer id) {
        this.selectedRulerId = (id != null && rulers.containsKey(id)) ? id : null;
        this.selectedProtractorId = null;
    }

    public void selectProtractor(Integer id) {
        this.selectedProtractorId = (id != null && protractors.containsKey(id)) ? id : null;
        this.selectedRulerId = null;
    }

    public void clearSelection() {
        this.selectedRulerId = null;
        this.selectedProtractorId = null;
    }

    public boolean hasSelection() {
        return selectedRulerId != null || selectedProtractorId != null;
    }

    public boolean hasRulers() {
        return !rulers.isEmpty();
    }

    public boolean hasProtractors() {
        return !protractors.isEmpty();
    }

    public MeasureRuler getSelectedRuler() {
        return selectedRulerId != null ? rulers.get(selectedRulerId) : null;
    }

    public MeasureProtractor getSelectedProtractor() {
        return selectedProtractorId != null ? protractors.get(selectedProtractorId) : null;
    }

    public boolean removeRuler(int id) {
        boolean removed = rulers.remove(id) != null;
        if (selectedRulerId != null && selectedRulerId == id) {
            selectedRulerId = null;
        }
        return removed;
    }

    public boolean removeProtractor(int id) {
        boolean removed = protractors.remove(id) != null;
        if (selectedProtractorId != null && selectedProtractorId == id) {
            selectedProtractorId = null;
        }
        return removed;
    }

    public int clearRulers() {
        int count = rulers.size();
        rulers.clear();
        selectedRulerId = null;
        return count;
    }

    public int clearProtractors() {
        int count = protractors.size();
        protractors.clear();
        selectedProtractorId = null;
        return count;
    }

    public boolean deleteSelected() {
        if (selectedRulerId != null) {
            boolean removed = rulers.remove(selectedRulerId) != null;
            selectedRulerId = null;
            return removed;
        }
        if (selectedProtractorId != null) {
            boolean removed = protractors.remove(selectedProtractorId) != null;
            selectedProtractorId = null;
            return removed;
        }
        return false;
    }

    public void clearAll() {
        rulers.clear();
        protractors.clear();
        clearSelection();
    }

    public boolean isEmpty() {
        return rulers.isEmpty() && protractors.isEmpty();
    }

    public HandleHit findHandleHit(IVec3d worldPos, double pickRadius) {
        double bestDistSq = pickRadius * pickRadius;
        HandleHit best = null;

        // Priority 1: endpoint / center / arm-tip handles
        for (MeasureRuler r : rulers.values()) {
            double da = distSqXZ(worldPos, r.a);
            if (da <= bestDistSq) {
                bestDistSq = da;
                best = new HandleHit(HandleKind.RULER_A, r.id, r.a);
            }
            double db = distSqXZ(worldPos, r.b);
            if (db <= bestDistSq) {
                bestDistSq = db;
                best = new HandleHit(HandleKind.RULER_B, r.id, r.b);
            }
        }
        for (MeasureProtractor p : protractors.values()) {
            IVec3d bTip = p.baseTip();
            double db = distSqXZ(worldPos, bTip);
            if (db <= bestDistSq) {
                bestDistSq = db;
                best = new HandleHit(HandleKind.PROTRACTOR_BASE, p.id, bTip);
            }
            IVec3d rTip = p.rayTip();
            double dr = distSqXZ(worldPos, rTip);
            if (dr <= bestDistSq) {
                bestDistSq = dr;
                best = new HandleHit(HandleKind.PROTRACTOR_RAY, p.id, rTip);
            }
            double dc = distSqXZ(worldPos, p.center);
            if (dc <= bestDistSq) {
                bestDistSq = dc;
                best = new HandleHit(HandleKind.PROTRACTOR_CENTER, p.id, p.center);
            }
        }
        if (best != null) {
            return best;
        }

        // Priority 2: ruler line body
        double bodyR = pickRadius * 0.75;
        double bestBodySq = bodyR * bodyR;
        for (MeasureRuler r : rulers.values()) {
            double dSq = distSqPointToSegmentXZ(worldPos.x(), worldPos.z(), r.a.x(), r.a.z(), r.b.x(), r.b.z());
            if (dSq <= bestBodySq) {
                bestBodySq = dSq;
                best = new HandleHit(HandleKind.RULER_BODY, r.id, worldPos);
            }
        }
        return best;
    }

    public List<IVec3d> getSnapPointsExcluding(HandleHit exclude) {
        List<IVec3d> pts = new ArrayList<>();
        for (MeasureRuler r : rulers.values()) {
            if (exclude == null || exclude.id() != r.id || exclude.kind() != HandleKind.RULER_A) {
                pts.add(r.a);
            }
            if (exclude == null || exclude.id() != r.id || exclude.kind() != HandleKind.RULER_B) {
                pts.add(r.b);
            }
        }
        for (MeasureProtractor p : protractors.values()) {
            if (exclude == null || exclude.id() != p.id || exclude.kind() != HandleKind.PROTRACTOR_CENTER) {
                pts.add(p.center);
            }
            if (exclude == null || exclude.id() != p.id || exclude.kind() != HandleKind.PROTRACTOR_BASE) {
                pts.add(p.baseTip());
            }
            if (exclude == null || exclude.id() != p.id || exclude.kind() != HandleKind.PROTRACTOR_RAY) {
                pts.add(p.rayTip());
            }
        }
        return pts;
    }

    public IVec3d findNearestSnapPoint(IVec3d worldPos, double tol) {
        return findNearestSnapPointExcluding(worldPos, tol, null);
    }

    public IVec3d findNearestSnapPointExcluding(IVec3d worldPos, double tol, HandleHit exclude) {
        double bestSq = tol * tol;
        IVec3d best = null;
        for (IVec3d pt : getSnapPointsExcluding(exclude)) {
            double dSq = distSqXZ(worldPos, pt);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = pt;
            }
        }
        return best;
    }

    private static boolean isExcludedProtractor(HandleHit exclude, int protId) {
        return exclude != null
                && exclude.id() == protId
                && (exclude.kind() == HandleKind.PROTRACTOR_CENTER
                || exclude.kind() == HandleKind.PROTRACTOR_BASE
                || exclude.kind() == HandleKind.PROTRACTOR_RAY);
    }

    public RimSnap findNearestProtractorRim(IVec3d worldPos, double tolerance, HandleHit exclude) {
        double bestErr = tolerance;
        RimSnap best = null;
        for (MeasureProtractor p : protractors.values()) {
            if (isExcludedProtractor(exclude, p.id)) {
                continue;
            }
            double dx = worldPos.x() - p.center.x();
            double dz = worldPos.z() - p.center.z();
            double dist = Math.hypot(dx, dz);
            if (dist < 0.5) {
                continue;
            }
            double err = Math.abs(dist - p.radius);
            if (err <= bestErr) {
                bestErr = err;
                double s = p.radius / dist;
                IVec3d pt = math.vec3d(p.center.x() + dx * s, worldPos.y(), p.center.z() + dz * s);
                float radialYaw = TrackNode.normalizeYaw(math.toYaw(math.vec3d(dx, 0.0, dz)));
                float tangentYaw = TrackNode.normalizeYaw(radialYaw + 90f);
                best = new RimSnap(pt, p.center, p.radius, radialYaw, tangentYaw, p.id);
            }
        }
        return best;
    }

    public DiameterLineSnap findNearestDiameterLine(IVec3d worldPos, double tolerance, HandleHit exclude) {
        double bestPerp = tolerance;
        DiameterLineSnap best = null;
        for (MeasureProtractor p : protractors.values()) {
            if (isExcludedProtractor(exclude, p.id)) {
                continue;
            }
            double diff = Math.abs(((p.rayYaw - p.baseYaw + 540.0) % 360.0) - 180.0);
            boolean checkRay = diff > 0.5 && Math.abs(diff - 180.0) > 0.5;
            int count = checkRay ? 2 : 1;
            for (int i = 0; i < count; i++) {
                float axisYaw = (i == 0) ? p.baseYaw : p.rayYaw;
                IVec3d u = math.fromYaw(1.0, axisYaw);
                double rx = worldPos.x() - p.center.x();
                double rz = worldPos.z() - p.center.z();
                double along = rx * u.x() + rz * u.z();
                double perp = Math.abs(rx * (-u.z()) + rz * u.x());
                if (Math.abs(along) >= 0.5 && perp <= bestPerp) {
                    bestPerp = perp;
                    IVec3d pt = math.vec3d(p.center.x() + u.x() * along, worldPos.y(), p.center.z() + u.z() * along);
                    best = new DiameterLineSnap(pt, p.center, axisYaw, p.id);
                }
            }
        }
        return best;
    }

    public TangentRadiusSnap findNearestTangentRadius(IVec3d center2, double rawRadius, double tolerance, HandleHit exclude) {
        double bestErr = tolerance;
        TangentRadiusSnap best = null;
        for (MeasureProtractor p : protractors.values()) {
            if (isExcludedProtractor(exclude, p.id)) {
                continue;
            }
            double dx = center2.x() - p.center.x();
            double dz = center2.z() - p.center.z();
            double d = Math.hypot(dx, dz);
            if (d < 0.5) {
                continue;
            }
            double ux = dx / d;
            double uz = dz / d;

            // External touch (d > R1)
            if (d > p.radius + 0.5) {
                double rExt = d - p.radius;
                if (rExt >= 3.0 && rExt <= 500.0) {
                    double err = Math.abs(rawRadius - rExt);
                    if (err <= bestErr) {
                        bestErr = err;
                        IVec3d touch = math.vec3d(p.center.x() + ux * p.radius, center2.y(), p.center.z() + uz * p.radius);
                        best = new TangentRadiusSnap(rExt, touch, p.center, true, p.id);
                    }
                }
            }
            // Internal touch (d < R1)
            if (d < p.radius - 0.5) {
                double rInt = p.radius - d;
                if (rInt >= 3.0 && rInt <= 500.0) {
                    double err = Math.abs(rawRadius - rInt);
                    if (err <= bestErr) {
                        bestErr = err;
                        IVec3d touch = math.vec3d(p.center.x() + ux * p.radius, center2.y(), p.center.z() + uz * p.radius);
                        best = new TangentRadiusSnap(rInt, touch, p.center, false, p.id);
                    }
                }
            }
            // Enclosing touch on far side (R2 = d + R1)
            double rEnc = d + p.radius;
            if (rEnc >= 3.0 && rEnc <= 500.0) {
                double err = Math.abs(rawRadius - rEnc);
                if (err <= bestErr) {
                    bestErr = err;
                    IVec3d touch = math.vec3d(p.center.x() - ux * p.radius, center2.y(), p.center.z() - uz * p.radius);
                    best = new TangentRadiusSnap(rEnc, touch, p.center, false, p.id);
                }
            }
        }
        return best;
    }

    private static double distSqXZ(IVec3d p, IVec3d q) {
        double dx = p.x() - q.x();
        double dz = p.z() - q.z();
        return dx * dx + dz * dz;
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
        t = Math.max(0.0, Math.min(1.0, t));
        double cx = ax + t * abx;
        double cz = az + t * abz;
        double dx = px - cx;
        double dz = pz - cz;
        return dx * dx + dz * dz;
    }
}
