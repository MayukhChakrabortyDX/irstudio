package irstudio.core.editor.map.math;

import irstudio.core.editor.map.MapCamera;

import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.Objects;

public final class GuideSnapEngine {
    public static final class ProtractorArmSnap {
        private final double radius;
        private final float yaw;

        public ProtractorArmSnap(double radius, float yaw) {
            this.radius = radius;
            this.yaw = yaw;
        }

        public double radius() {
            return radius;
        }

        public float yaw() {
            return yaw;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ProtractorArmSnap)) return false;
            ProtractorArmSnap that = (ProtractorArmSnap) o;
            return Double.compare(that.radius, radius) == 0
                    && Float.compare(that.yaw, yaw) == 0;
        }

        @Override
        public int hashCode() {
            return Objects.hash(radius, yaw);
        }

        @Override
        public String toString() {
            return "ProtractorArmSnap[radius=" + radius + ", yaw=" + yaw + "]";
        }
    }

    public static final class EdgeArcCenterPreview {
        private final IVec3d center;
        private final double radius;
        private final float baseYaw;
        private final boolean tangentLocked;

        public EdgeArcCenterPreview(IVec3d center, double radius, float baseYaw, boolean tangentLocked) {
            this.center = center;
            this.radius = radius;
            this.baseYaw = baseYaw;
            this.tangentLocked = tangentLocked;
        }

        public IVec3d center() {
            return center;
        }

        public double radius() {
            return radius;
        }

        public float baseYaw() {
            return baseYaw;
        }

        public boolean tangentLocked() {
            return tangentLocked;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof EdgeArcCenterPreview)) return false;
            EdgeArcCenterPreview that = (EdgeArcCenterPreview) o;
            return Double.compare(that.radius, radius) == 0
                    && Float.compare(that.baseYaw, baseYaw) == 0
                    && tangentLocked == that.tangentLocked
                    && Objects.equals(center, that.center);
        }

        @Override
        public int hashCode() {
            return Objects.hash(center, radius, baseYaw, tangentLocked);
        }

        @Override
        public String toString() {
            return "EdgeArcCenterPreview[center=" + center
                    + ", radius=" + radius
                    + ", baseYaw=" + baseYaw
                    + ", tangentLocked=" + tangentLocked + "]";
        }
    }

    private final IMathAdapter math;
    private final IGuiAdapter gui;
    private final MapCamera camera;
    private final TrackSnapEngine trackSnap;

    public GuideSnapEngine(IMathAdapter math, IGuiAdapter gui, MapCamera camera, TrackSnapEngine trackSnap) {
        this.math = math;
        this.gui = gui;
        this.camera = camera;
        this.trackSnap = trackSnap;
    }

    public EdgeArcCenterPreview computeEdgeArcCenter(TrackGraphSession session, IVec3d edgeStart, Float trackYaw, double rawWX, double rawWZ, boolean preview, double gridStep) {
        if (trackYaw != null && !gui.hasAltDown()) {
            float normalYaw = TrackNode.normalizeYaw(trackYaw + 90f);
            IVec3d nDir = math.fromYaw(1.0, normalYaw);
            double proj = (rawWX - edgeStart.x()) * nDir.x() + (rawWZ - edgeStart.z()) * nDir.z();
            double sign = proj >= 0.0 ? 1.0 : -1.0;
            double absR = Math.max(3.0, Math.abs(proj));
            if (gridStep > 0.0) {
                absR = Math.max(3.0, Math.round(absR / gridStep) * gridStep);
            }
            IVec3d c = math.vec3d(edgeStart.x() + nDir.x() * sign * absR, edgeStart.y(), edgeStart.z() + nDir.z() * sign * absR);
            float baseYaw = TrackNode.normalizeYaw(normalYaw + (sign > 0.0 ? 180f : 0f));
            return new EdgeArcCenterPreview(c, absR, baseYaw, true);
        }
        IVec3d c = snapGuidePoint(session, rawWX, rawWZ, edgeStart.y(),
                new TrackNode(-1, edgeStart, 0f, TrackNode.NodeKind.ENDPOINT), null, preview, gridStep);
        double dist = Math.hypot(edgeStart.x() - c.x(), edgeStart.z() - c.z());
        float baseYaw = dist >= 1e-4 ? TrackNode.normalizeYaw(math.toYaw(edgeStart.subtract(c))) : 0f;
        double rad = Math.max(3.0, dist);
        if (dist < 3.0) {
            c = edgeStart.subtract(math.fromYaw(rad, baseYaw));
        }
        return new EdgeArcCenterPreview(c, rad, baseYaw, false);
    }

    public IVec3d snapGuidePoint(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            TrackNode angleAnchor, MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides, double gridStep
    ) {
        double pickR = Math.max(0.8, 9.0 / camera.pixelsPerBlock());
        IVec3d rawWorld = math.vec3d(rawWX, y, rawWZ);
        if (!gui.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearNode.pos;
                    trackSnap.guideSnapLabel = "[NODE]";
                    if (angleAnchor != null) {
                        if (Math.abs(nearNode.pos.x() - angleAnchor.pos.x()) < 0.05) {
                            trackSnap.alignGuideX = angleAnchor.pos.x();
                            trackSnap.alignSourceX = angleAnchor.pos;
                        }
                        if (Math.abs(nearNode.pos.z() - angleAnchor.pos.z()) < 0.05) {
                            trackSnap.alignGuideZ = angleAnchor.pos.z();
                            trackSnap.alignSourceZ = angleAnchor.pos;
                        }
                    }
                }
                return nearNode.pos;
            }
            IVec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearGuide;
                    trackSnap.guideSnapLabel = "[GUIDE]";
                }
                return nearGuide;
            }
            MeasureGuideStore.RimSnap rimSnap = MeasureGuideStore.get().findNearestProtractorRim(rawWorld, pickR * 0.75, excludeGuide);
            if (rimSnap != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = rimSnap.point();
                    trackSnap.guideSnapLabel = "[RIM]";
                }
                return rimSnap.point();
            }
            double trackR = pickR * 0.75;
            TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, trackR);
            if (edgeHit != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = edgeHit.projectedPos();
                    trackSnap.guideSnapLabel = "[TRACK]";
                }
                return edgeHit.projectedPos();
            }
            TrackGraphSession.CurveHit curveHit = session.findNearestCurveEdge(rawWorld, trackR);
            if (curveHit != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = curveHit.projectedPos();
                    trackSnap.guideSnapLabel = "[TRACK]";
                }
                return curveHit.projectedPos();
            }
        }
        return trackSnap.applySnaps(session, rawWX, rawWZ, y, -1, angleAnchor, recordGuides, excludeGuide,
                angleAnchor != null ? angleAnchor.pos : null, gridStep);
    }

    public IVec3d snapProtractorCenterPoint(
            TrackGraphSession session, double rawWX, double rawWZ, double y,
            MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides, double gridStep
    ) {
        double pickR = Math.max(0.8, 9.0 / camera.pixelsPerBlock());
        IVec3d rawWorld = math.vec3d(rawWX, y, rawWZ);
        if (!gui.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearNode.pos;
                    trackSnap.guideSnapLabel = "[NODE]";
                }
                return nearNode.pos;
            }
            IVec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearGuide;
                    trackSnap.guideSnapLabel = "[GUIDE]";
                }
                return nearGuide;
            }
            double trackR = pickR * 0.75;
            TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, trackR);
            if (edgeHit != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = edgeHit.projectedPos();
                    trackSnap.guideSnapLabel = "[TRACK]";
                }
                return edgeHit.projectedPos();
            }
            TrackGraphSession.CurveHit curveHit = session.findNearestCurveEdge(rawWorld, trackR);
            if (curveHit != null) {
                if (recordGuides) {
                    trackSnap.guideSnapPoint = curveHit.projectedPos();
                    trackSnap.guideSnapLabel = "[TRACK]";
                }
                return curveHit.projectedPos();
            }
            MeasureGuideStore.DiameterLineSnap dSnap = MeasureGuideStore.get().findNearestDiameterLine(rawWorld, pickR * 0.85, excludeGuide);
            if (dSnap != null) {
                IVec3d u = math.fromYaw(1.0, dSnap.axisYaw());
                double along = (dSnap.point().x() - dSnap.refCenter().x()) * u.x() + (dSnap.point().z() - dSnap.refCenter().z()) * u.z();
                if (gridStep > 0.0 && !gui.hasShiftDown()) {
                    double snappedAlong = Math.round(along / gridStep) * gridStep;
                    if (Math.abs(snappedAlong) >= 0.5) {
                        along = snappedAlong;
                    }
                }
                IVec3d pt = math.vec3d(dSnap.refCenter().x() + u.x() * along, y, dSnap.refCenter().z() + u.z() * along);
                if (recordGuides) {
                    trackSnap.guideAngleRayOrigin = dSnap.refCenter();
                    trackSnap.guideAngleRayYaw = dSnap.axisYaw();
                    trackSnap.guideSnapPoint = pt;
                    trackSnap.guideSnapLabel = "[DIAMETER]";
                }
                return pt;
            }
        }
        return trackSnap.applySnaps(session, rawWX, rawWZ, y, -1, null, recordGuides, excludeGuide, null, gridStep);
    }

    public ProtractorArmSnap snapProtractorArm(
            TrackGraphSession session, IVec3d center, double rawWX, double rawWZ,
            Float baseYaw, MeasureGuideStore.HandleHit excludeGuide, boolean recordGuides
    ) {
        double pickR = Math.max(0.8, 9.0 / camera.pixelsPerBlock());
        IVec3d rawWorld = math.vec3d(rawWX, center.y(), rawWZ);
        if (!gui.hasAltDown()) {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickR);
            if (nearNode != null && nearNode.pos.distanceTo(center) > 0.5) {
                IVec3d d = nearNode.pos.subtract(center);
                float yaw = TrackNode.normalizeYaw(math.toYaw(d));
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearNode.pos;
                    trackSnap.guideSnapLabel = "[NODE]";
                    trackSnap.guideAngleRayOrigin = center;
                    trackSnap.guideAngleRayYaw = yaw;
                }
                return new ProtractorArmSnap(Math.max(3.0, Math.hypot(d.x(), d.z())), yaw);
            }
            IVec3d nearGuide = MeasureGuideStore.get().findNearestSnapPointExcluding(rawWorld, pickR, excludeGuide);
            if (nearGuide != null && nearGuide.distanceTo(center) > 0.5) {
                IVec3d d = nearGuide.subtract(center);
                float yaw = TrackNode.normalizeYaw(math.toYaw(d));
                if (recordGuides) {
                    trackSnap.guideSnapPoint = nearGuide;
                    trackSnap.guideSnapLabel = "[GUIDE]";
                    trackSnap.guideAngleRayOrigin = center;
                    trackSnap.guideAngleRayYaw = yaw;
                }
                return new ProtractorArmSnap(Math.max(3.0, Math.hypot(d.x(), d.z())), yaw);
            }
        }

        double ddx = rawWX - center.x();
        double ddz = rawWZ - center.z();
        double dist = Math.hypot(ddx, ddz);
        double rad = Math.max(4.0, dist);
        float rawYaw = dist > 0.25 ? TrackNode.normalizeYaw(math.toYaw(math.vec3d(ddx, 0.0, ddz))) : (baseYaw != null ? baseYaw : 0f);
        float finalYaw = rawYaw;
        String snapLbl = null;

        if (gui.hasShiftDown()) {
            if (baseYaw != null) {
                double rel = ((rawYaw - baseYaw + 540.0) % 360.0) - 180.0;
                double snappedRel = Math.round(rel / 15.0) * 15.0;
                finalYaw = TrackNode.normalizeYaw((float) (baseYaw + snappedRel));
            } else {
                finalYaw = TrackNode.normalizeYaw((float) (Math.round(rawYaw / 15.0) * 15.0));
            }
            snapLbl = "[15°]";
        } else if (!gui.hasAltDown() && dist > 0.25) {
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

        if (!gui.hasAltDown()) {
            MeasureGuideStore.TangentRadiusSnap tan = MeasureGuideStore.get().findNearestTangentRadius(center, rad, pickR * 0.85, excludeGuide);
            if (tan != null) {
                rad = tan.radius();
                if (recordGuides) {
                    trackSnap.guideSnapPoint = tan.touchPoint();
                    trackSnap.guideSnapLabel = String.format("[TANGENT R%.1fm]", tan.radius());
                    if (snapLbl == null) {
                        trackSnap.guideAngleRayOrigin = tan.refCenter();
                        trackSnap.guideAngleRayYaw = TrackNode.normalizeYaw(math.toYaw(center.subtract(tan.refCenter())));
                    }
                    snapLbl = trackSnap.guideSnapLabel;
                }
            }
        }

        if (recordGuides && snapLbl != null && trackSnap.guideSnapPoint == null) {
            trackSnap.guideAngleRayOrigin = center;
            trackSnap.guideAngleRayYaw = finalYaw;
            trackSnap.guideSnapLabel = snapLbl;
        }
        return new ProtractorArmSnap(rad, finalYaw);
    }
}
