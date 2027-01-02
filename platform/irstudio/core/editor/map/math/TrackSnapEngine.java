package irstudio.core.editor.map.math;

import irstudio.core.editor.map.MapCamera;

import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.Objects;

public final class TrackSnapEngine {
    public static final class HandleGuideSnap {
        private final float yaw;
        private final String badge;
        private final IVec3d guideSegA;
        private final IVec3d guideSegB;

        public HandleGuideSnap(float yaw, String badge, IVec3d guideSegA, IVec3d guideSegB) {
            this.yaw = yaw;
            this.badge = badge;
            this.guideSegA = guideSegA;
            this.guideSegB = guideSegB;
        }

        public float yaw() {
            return yaw;
        }

        public String badge() {
            return badge;
        }

        public IVec3d guideSegA() {
            return guideSegA;
        }

        public IVec3d guideSegB() {
            return guideSegB;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HandleGuideSnap)) return false;
            HandleGuideSnap that = (HandleGuideSnap) o;
            return Float.compare(that.yaw, yaw) == 0
                    && Objects.equals(badge, that.badge)
                    && Objects.equals(guideSegA, that.guideSegA)
                    && Objects.equals(guideSegB, that.guideSegB);
        }

        @Override
        public int hashCode() {
            return Objects.hash(yaw, badge, guideSegA, guideSegB);
        }

        @Override
        public String toString() {
            return "HandleGuideSnap[yaw=" + yaw
                    + ", badge=" + badge
                    + ", guideSegA=" + guideSegA
                    + ", guideSegB=" + guideSegB + "]";
        }
    }

    private final IMathAdapter math;
    private final IGuiAdapter gui;
    private final MapCamera camera;

    public Double alignGuideX = null;
    public Double alignGuideZ = null;
    public IVec3d alignSourceX = null;
    public IVec3d alignSourceZ = null;
    public IVec3d guideSnapPoint = null;
    public String guideSnapLabel = null;
    public IVec3d guideAngleRayOrigin = null;
    public Float guideAngleRayYaw = null;

    public TrackSnapEngine(IMathAdapter math, IGuiAdapter gui, MapCamera camera) {
        this.math = math;
        this.gui = gui;
        this.camera = camera;
    }

    public void clearGuides() {
        alignGuideX = null;
        alignGuideZ = null;
        alignSourceX = null;
        alignSourceZ = null;
        guideSnapPoint = null;
        guideSnapLabel = null;
        guideAngleRayOrigin = null;
        guideAngleRayYaw = null;
    }

    public static double snap(double value, double gridStep) {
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

    public IVec3d applySnaps(TrackGraphSession session, double rawWX, double rawWZ, double y, int excludeNodeId, TrackNode angleAnchor, double gridStep) {
        return applySnaps(session, rawWX, rawWZ, y, excludeNodeId, angleAnchor, false, null, null, gridStep);
    }

    public IVec3d applySnaps(TrackGraphSession session, double rawWX, double rawWZ, double y, int excludeNodeId, TrackNode angleAnchor, boolean recordGuides, double gridStep) {
        return applySnaps(session, rawWX, rawWZ, y, excludeNodeId, angleAnchor, recordGuides, null, null, gridStep);
    }

    public IVec3d applySnaps(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            int excludeNodeId, TrackNode angleAnchor, boolean recordGuides,
            MeasureGuideStore.HandleHit excludeGuide, IVec3d extraAlignAnchor, double gridStep
    ) {
        double sx = snap(rawWX, gridStep);
        double sz = snap(rawWZ, gridStep);

        // Shift: 15° angle snap relative to anchor node (AnyRail style)
        if (gui.hasShiftDown() && angleAnchor != null) {
            double dx = rawWX - angleAnchor.pos.x();
            double dz = rawWZ - angleAnchor.pos.z();
            double dist = Math.hypot(dx, dz);
            if (dist >= 1.0) {
                double rDist = Math.round(dist);
                double yawDeg = math.toYaw(math.vec3d(dx, 0, dz));
                float snappedYaw = (float) (Math.round(yawDeg / 15.0) * 15.0);
                IVec3d v = math.fromYaw(rDist, snappedYaw);
                if (recordGuides) {
                    alignGuideX = null;
                    alignGuideZ = null;
                    alignSourceX = null;
                    alignSourceZ = null;
                    guideAngleRayOrigin = angleAnchor.pos;
                    guideAngleRayYaw = snappedYaw;
                    guideSnapLabel = "[15°]";
                }
                return math.vec3d(angleAnchor.pos.x() + v.x(), y, angleAnchor.pos.z() + v.z());
            }
        }

        // Figma-style orthogonal endpoint alignment snap (X / Z guides to existing nodes, guides, & active anchor)
        if (!gui.hasAltDown()) {
            MeasureGuideStore store = MeasureGuideStore.get();
            IVec3d guidePt = store.findNearestSnapPointExcluding(math.vec3d(rawWX, y, rawWZ), Math.max(0.6, 8.0 / camera.pixelsPerBlock()), excludeGuide);
            if (guidePt != null) {
                sx = guidePt.x();
                sz = guidePt.z();
                if (recordGuides) {
                    guideSnapPoint = guidePt;
                    guideSnapLabel = "[GUIDE]";
                }
            }
            double alignTol = Math.max(0.35, 7.0 / camera.pixelsPerBlock());
            double bestDX = alignTol;
            double bestDZ = alignTol;
            IVec3d matchX = null;
            IVec3d matchZ = null;
            for (TrackNode n : session.getNodes()) {
                if (n.id == excludeNodeId) {
                    continue;
                }
                double dx = Math.abs(rawWX - n.pos.x());
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = n.pos;
                }
                double dz = Math.abs(rawWZ - n.pos.z());
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = n.pos;
                }
            }
            for (IVec3d gp : store.getSnapPointsExcluding(excludeGuide)) {
                double dx = Math.abs(rawWX - gp.x());
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = gp;
                }
                double dz = Math.abs(rawWZ - gp.z());
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = gp;
                }
            }
            if (extraAlignAnchor != null) {
                double dx = Math.abs(rawWX - extraAlignAnchor.x());
                if (dx < bestDX) {
                    bestDX = dx;
                    matchX = extraAlignAnchor;
                }
                double dz = Math.abs(rawWZ - extraAlignAnchor.z());
                if (dz < bestDZ) {
                    bestDZ = dz;
                    matchZ = extraAlignAnchor;
                }
            }
            if (matchX != null) {
                sx = matchX.x();
                if (recordGuides) {
                    alignGuideX = matchX.x();
                    alignSourceX = matchX;
                }
            }
            if (matchZ != null) {
                sz = matchZ.z();
                if (recordGuides) {
                    alignGuideZ = matchZ.z();
                    alignSourceZ = matchZ;
                }
            }
        }

        // Magnetic parallel snap to integer center-to-center spacing (Transport Fever 2 style)
        if (!gui.hasAltDown() && camera.pixelsPerBlock() >= 2.0) {
            IVec3d bestSnap = null;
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
                double abx = b.pos.x() - a.pos.x();
                double abz = b.pos.z() - a.pos.z();
                double lenSq = abx * abx + abz * abz;
                if (lenSq < 1e-4) {
                    continue;
                }
                double t = ((rawWX - a.pos.x()) * abx + (rawWZ - a.pos.z()) * abz) / lenSq;
                if (t < 0.0 || t > 1.0) {
                    continue;
                }
                double px = a.pos.x() + abx * t;
                double pz = a.pos.z() + abz * t;
                double ox = rawWX - px;
                double oz = rawWZ - pz;
                double d = Math.hypot(ox, oz);
                if (d >= 2.5 && d <= 20.0) {
                    double target = Math.round(d);
                    double diff = Math.abs(d - target);
                    if (diff < bestDiff) {
                        bestDiff = diff;
                        bestSnap = math.vec3d(px + (ox / d) * target, y, pz + (oz / d) * target);
                    }
                }
            }
            if (bestSnap != null) {
                return bestSnap;
            }
        }

        return math.vec3d(sx, y, sz);
    }

    public HandleGuideSnap snapHandleBearing(double nodeX, double nodeZ, double rawWX, double rawWZ) {
        return snapHandleBearing(nodeX, nodeZ, rawWX, rawWZ, true);
    }

    public HandleGuideSnap snapHandleBearing(double nodeX, double nodeZ, double rawWX, double rawWZ, boolean allowPointAim) {
        if (gui.hasAltDown()) {
            return null;
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (allowPointAim) {
            double pickR = Math.max(0.8, 9.0 / camera.pixelsPerBlock());
            IVec3d cursorWorld = math.vec3d(rawWX, 0.0, rawWZ);

            // Priority 1: Direct point aim at another node or guide point
            TrackNode nearNode = session.findNearestNode(cursorWorld, pickR);
            if (nearNode != null && Math.hypot(nearNode.pos.x() - nodeX, nearNode.pos.z() - nodeZ) > 0.5) {
                float yaw = TrackNode.normalizeYaw(math.toYaw(math.vec3d(nearNode.pos.x() - nodeX, 0.0, nearNode.pos.z() - nodeZ)));
                return new HandleGuideSnap(yaw, "→ NODE #" + nearNode.id, math.vec3d(nodeX, nearNode.pos.y(), nodeZ), nearNode.pos);
            }
            IVec3d nearGuide = MeasureGuideStore.get().findNearestSnapPoint(cursorWorld, pickR);
            if (nearGuide != null && Math.hypot(nearGuide.x() - nodeX, nearGuide.z() - nodeZ) > 0.5) {
                float yaw = TrackNode.normalizeYaw(math.toYaw(math.vec3d(nearGuide.x() - nodeX, 0.0, nearGuide.z() - nodeZ)));
                return new HandleGuideSnap(yaw, "→ GUIDE", math.vec3d(nodeX, nearGuide.y(), nodeZ), nearGuide);
            }
        }

        // Priority 2: Parallel to Scale / Angle / Edge Arc arms & tangents (within 4.0°)
        float rawYaw = TrackNode.normalizeYaw(math.toYaw(math.vec3d(rawWX - nodeX, 0.0, rawWZ - nodeZ)));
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
            IVec3d bTip = p.baseTip();
            IVec3d rTip = p.rayTip();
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
            IVec3d stEnd = bTip.add(math.fromYaw(sightLen, st));
            IVec3d etEnd = rTip.add(math.fromYaw(sightLen, et));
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
            double ndx = nodeX - p.center.x();
            double ndz = nodeZ - p.center.z();
            double ndist = Math.hypot(ndx, ndz);
            if (ndist >= 0.5 && Math.abs(ndist - p.radius) <= 0.35) {
                float radYaw = TrackNode.normalizeYaw(math.toYaw(math.vec3d(ndx, 0.0, ndz)));
                float cTan1 = TrackNode.normalizeYaw(radYaw + 90f);
                float cTan2 = TrackNode.normalizeYaw(radYaw - 90f);
                IVec3d originOnRim = math.vec3d(nodeX, p.center.y(), nodeZ);
                IVec3d tEnd1 = originOnRim.add(math.fromYaw(sightLen, cTan1));
                IVec3d tEnd2 = originOnRim.add(math.fromYaw(sightLen, cTan2));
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
            if (a == null || b == null || Math.hypot(b.pos.x() - a.pos.x(), b.pos.z() - a.pos.z()) < 1.0) {
                continue;
            }
            float ty = TrackNode.normalizeYaw(math.toYaw(b.pos.subtract(a.pos)));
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
        if (gui.hasShiftDown()) {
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
}
