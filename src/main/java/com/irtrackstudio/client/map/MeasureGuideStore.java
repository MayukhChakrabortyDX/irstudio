package com.irtrackstudio.client.map;

import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.math.Vec3d;
import com.irtrackstudio.graph.TrackNode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Persistent client-side store for placeable 2D Track Studio measurement guides
 * (Scales/Rulers and Protractors). Independent of track edits and Build commits.
 */
public final class MeasureGuideStore {
    private static final MeasureGuideStore INSTANCE = new MeasureGuideStore();

    public static MeasureGuideStore get() {
        return INSTANCE;
    }

    public static final class MeasureRuler {
        public final int id;
        public Vec3d a;
        public Vec3d b;
        public boolean lockA = false;
        public boolean lockB = false;

        MeasureRuler(int id, Vec3d a, Vec3d b) {
            this.id = id;
            this.a = a;
            this.b = b;
        }

        public double lengthXZ() {
            return Math.hypot(b.x - a.x, b.z - a.z);
        }

        public float yawDeg() {
            return TrackNode.normalizeYaw(VecUtil.toYaw(b.subtract(a)));
        }

        public Vec3d midpoint() {
            return new Vec3d((a.x + b.x) * 0.5, (a.y + b.y) * 0.5, (a.z + b.z) * 0.5);
        }

        public boolean setLengthXZ(double newLen) {
            if (lockA && lockB) {
                return false;
            }
            double clamped = Math.max(0.5, Math.min(2000.0, newLen));
            float yaw = lengthXZ() >= 1e-4 ? yawDeg() : 0f;
            if (lockB && !lockA) {
                a = b.subtract(VecUtil.fromYaw(clamped, yaw));
            } else {
                b = a.add(VecUtil.fromYaw(clamped, yaw));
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
                a = b.subtract(VecUtil.fromYaw(len, norm));
            } else {
                b = a.add(VecUtil.fromYaw(len, norm));
            }
            return true;
        }

        public boolean snapToGrid(double step) {
            if (step <= 0.0) {
                return false;
            }
            boolean moved = false;
            if (!lockA) {
                double sx = Math.round(a.x / step) * step;
                double sz = Math.round(a.z / step) * step;
                if (Math.abs(sx - a.x) > 1e-6 || Math.abs(sz - a.z) > 1e-6) {
                    a = new Vec3d(sx, a.y, sz);
                    moved = true;
                }
            }
            if (!lockB) {
                double sx = Math.round(b.x / step) * step;
                double sz = Math.round(b.z / step) * step;
                if (Math.abs(sx - b.x) > 1e-6 || Math.abs(sz - b.z) > 1e-6) {
                    b = new Vec3d(sx, b.y, sz);
                    moved = true;
                }
            }
            return moved;
        }
    }

    public static final class MeasureProtractor {
        public final int id;
        public Vec3d center;
        public double radius;
        public float baseYaw;
        public float rayYaw;
        public final boolean edgeArc;
        public boolean lockBase = false;
        public boolean lockRay = false;

        MeasureProtractor(int id, Vec3d center, double radius, float baseYaw, float rayYaw) {
            this(id, center, radius, baseYaw, rayYaw, false);
        }

        MeasureProtractor(int id, Vec3d center, double radius, float baseYaw, float rayYaw, boolean edgeArc) {
            this.id = id;
            this.center = center;
            this.radius = Math.max(3.0, radius);
            this.baseYaw = TrackNode.normalizeYaw(baseYaw);
            this.rayYaw = TrackNode.normalizeYaw(rayYaw);
            this.edgeArc = edgeArc;
        }

        public Vec3d baseTip() {
            return center.add(VecUtil.fromYaw(radius, baseYaw));
        }

        public Vec3d rayTip() {
            return center.add(VecUtil.fromYaw(radius, rayYaw));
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
                Vec3d pinned = baseTip();
                radius = clamped;
                center = pinned.subtract(VecUtil.fromYaw(radius, baseYaw));
            } else if (lockRay && !lockBase) {
                Vec3d pinned = rayTip();
                radius = clamped;
                center = pinned.subtract(VecUtil.fromYaw(radius, rayYaw));
            } else {
                radius = clamped;
            }
        }

        public boolean snapToGrid(double step) {
            if (step <= 0.0) {
                return false;
            }
            double sx = Math.round(center.x / step) * step;
            double sz = Math.round(center.z / step) * step;
            if (Math.abs(sx - center.x) > 1e-6 || Math.abs(sz - center.z) > 1e-6) {
                center = new Vec3d(sx, center.y, sz);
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

    public record HandleHit(HandleKind kind, int id, Vec3d hitPos) {
    }

    private final Map<Integer, MeasureRuler> rulers = new LinkedHashMap<>();
    private final Map<Integer, MeasureProtractor> protractors = new LinkedHashMap<>();
    private int nextRulerId = 1;
    private int nextProtractorId = 1;

    private Integer selectedRulerId = null;
    private Integer selectedProtractorId = null;

    private MeasureGuideStore() {
    }

    public MeasureRuler addRuler(Vec3d a, Vec3d b) {
        MeasureRuler r = new MeasureRuler(nextRulerId++, a, b);
        rulers.put(r.id, r);
        selectRuler(r.id);
        return r;
    }

    public MeasureProtractor addProtractor(Vec3d center, double radius, float baseYaw, float rayYaw) {
        return addProtractor(center, radius, baseYaw, rayYaw, false);
    }

    public MeasureProtractor addProtractor(Vec3d center, double radius, float baseYaw, float rayYaw, boolean edgeArc) {
        MeasureProtractor p = new MeasureProtractor(nextProtractorId++, center, radius, baseYaw, rayYaw, edgeArc);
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

    public HandleHit findHandleHit(Vec3d worldPos, double pickRadius) {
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
            Vec3d bTip = p.baseTip();
            double db = distSqXZ(worldPos, bTip);
            if (db <= bestDistSq) {
                bestDistSq = db;
                best = new HandleHit(HandleKind.PROTRACTOR_BASE, p.id, bTip);
            }
            Vec3d rTip = p.rayTip();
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
            double dSq = distSqPointToSegmentXZ(worldPos.x, worldPos.z, r.a.x, r.a.z, r.b.x, r.b.z);
            if (dSq <= bestBodySq) {
                bestBodySq = dSq;
                best = new HandleHit(HandleKind.RULER_BODY, r.id, worldPos);
            }
        }
        return best;
    }

    public List<Vec3d> getSnapPointsExcluding(HandleHit exclude) {
        List<Vec3d> pts = new ArrayList<>();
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

    public Vec3d findNearestSnapPoint(Vec3d worldPos, double tol) {
        return findNearestSnapPointExcluding(worldPos, tol, null);
    }

    public Vec3d findNearestSnapPointExcluding(Vec3d worldPos, double tol, HandleHit exclude) {
        double bestSq = tol * tol;
        Vec3d best = null;
        for (Vec3d pt : getSnapPointsExcluding(exclude)) {
            double dSq = distSqXZ(worldPos, pt);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = pt;
            }
        }
        return best;
    }

    private static double distSqXZ(Vec3d p, Vec3d q) {
        double dx = p.x - q.x;
        double dz = p.z - q.z;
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
