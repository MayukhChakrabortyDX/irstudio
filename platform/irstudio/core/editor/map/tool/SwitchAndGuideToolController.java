package irstudio.core.editor.map.tool;

import irstudio.core.editor.map.math.GuideSnapEngine;
import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

/**
 * Handles Switch/Split clicks, Ruler & Protractor placement, and dragging placed measurement guides.
 */
public final class SwitchAndGuideToolController {
    private final TrackMapScreen screen;
    private final IMathAdapter math;
    private final MapCamera camera;
    private final GuideSnapEngine guideSnap;

    public IVec3d pendingRulerStart = null;
    public IVec3d pendingEdgeArcStart = null;
    public Float pendingEdgeArcTrackYaw = null;
    public IVec3d pendingEdgeArcRefCenter = null;
    public IVec3d pendingProtCenter = null;
    public Double pendingProtRadius = null;
    public Float pendingProtBaseYaw = null;
    public MeasureGuideStore.HandleHit draggingGuide = null;
    private IVec3d guideDragLastWorld = null;

    public SwitchAndGuideToolController(
            TrackMapScreen screen,
            IMathAdapter math,
            MapCamera camera,
            GuideSnapEngine guideSnap
    ) {
        this.screen = screen;
        this.math = math;
        this.camera = camera;
        this.guideSnap = guideSnap;
    }

    public void resetPendingPlacement() {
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

    public void clearPendingRuler() {
        this.pendingRulerStart = null;
    }

    public void clearPendingProtractors() {
        this.pendingEdgeArcStart = null;
        this.pendingEdgeArcTrackYaw = null;
        this.pendingEdgeArcRefCenter = null;
        this.pendingProtCenter = null;
        this.pendingProtRadius = null;
        this.pendingProtBaseYaw = null;
    }

    public boolean handleEscape() {
        if (pendingRulerStart != null || pendingEdgeArcStart != null || pendingProtCenter != null) {
            resetPendingPlacement();
            return true;
        }
        return false;
    }

    public void startGuideDrag(MeasureGuideStore.HandleHit hit, IVec3d rawWorld) {
        this.draggingGuide = hit;
        this.guideDragLastWorld = rawWorld;
    }

    public boolean handleSwitchClick(TrackGraphSession session, IVec3d rawWorld, double pickRadius) {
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

    public boolean handleRulerClick(TrackGraphSession session, double rawWX, double rawWZ, double y) {
        TrackNode anchor = pendingRulerStart != null ? new TrackNode(-1, pendingRulerStart, 0f, TrackNode.NodeKind.ENDPOINT) : null;
        IVec3d pt = guideSnap.snapGuidePoint(session, rawWX, rawWZ, y, anchor, null, false, screen.gridStep());
        if (pendingRulerStart == null) {
            pendingRulerStart = pt;
            screen.showToast("Scale start set — click end point");
        } else {
            if (pt.distanceTo(pendingRulerStart) >= 0.5) {
                MeasureGuideStore.MeasureRuler r = MeasureGuideStore.get().addRuler(pendingRulerStart, pt);
                screen.showToast(String.format("Placed %.1fm scale", r.lengthXZ()));
            }
            pendingRulerStart = null;
        }
        return true;
    }

    public boolean handleProtractorClick(TrackGraphSession session, double rawWX, double rawWZ, double y) {
        double gridStep = screen.gridStep();
        if (screen.angleMode == TrackMapScreen.AngleMode.EDGE_ARC) {
            if (pendingEdgeArcStart == null && pendingProtCenter == null) {
                IVec3d snapped = guideSnap.snapGuidePoint(session, rawWX, rawWZ, y, null, null, false, gridStep);
                TrackNode nearNode = session.findNearestNode(snapped, 0.25);
                pendingEdgeArcStart = snapped;
                if (nearNode != null) {
                    pendingEdgeArcTrackYaw = nearNode.yaw;
                    pendingEdgeArcRefCenter = null;
                    screen.showToast("Arc edge anchored (tangent locked) — pull center");
                } else {
                    MeasureGuideStore.RimSnap rim = MeasureGuideStore.get().findNearestProtractorRim(snapped, 0.35, null);
                    if (rim != null) {
                        pendingEdgeArcTrackYaw = rim.tangentYaw();
                        pendingEdgeArcRefCenter = rim.center();
                        screen.showToast("Arc edge locked to circle surface — pull center along diameter");
                    } else {
                        pendingEdgeArcTrackYaw = null;
                        pendingEdgeArcRefCenter = null;
                        screen.showToast("Arc edge set — pull center for radius");
                    }
                }
            } else if (pendingProtCenter == null) {
                GuideSnapEngine.EdgeArcCenterPreview cp = guideSnap.computeEdgeArcCenter(session, pendingEdgeArcStart, pendingEdgeArcTrackYaw, rawWX, rawWZ, false, gridStep);
                pendingProtCenter = cp.center();
                pendingProtRadius = cp.radius();
                pendingProtBaseYaw = cp.baseYaw();
                screen.showToast(String.format("Center set (R %.1fm) — click to sweep arc", cp.radius()));
            } else {
                GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
                MeasureGuideStore.MeasureProtractor p = MeasureGuideStore.get().addProtractor(
                        pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, arm.yaw(), true);
                screen.showToast(String.format("Placed arc R%.1fm · Δ%.1f° · L%.1fm", p.radius, p.absSweepDeg(), p.arcLength()));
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
                screen.showToast("Protractor center set — click base arm");
            } else if (pendingProtRadius == null) {
                GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, null, null, false);
                pendingProtRadius = arm.radius();
                pendingProtBaseYaw = arm.yaw();
                screen.showToast("Base arm set — click measured ray");
            } else {
                GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, pendingProtCenter, rawWX, rawWZ, pendingProtBaseYaw, null, false);
                MeasureGuideStore.MeasureProtractor p = MeasureGuideStore.get().addProtractor(pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, arm.yaw());
                screen.showToast(String.format("Placed protractor Δ%.1f°", p.absSweepDeg()));
                pendingProtCenter = null;
                pendingProtRadius = null;
                pendingProtBaseYaw = null;
            }
        }
        return true;
    }

    public boolean handleGuideDrag(TrackGraphSession session, double mx, double my) {
        if (draggingGuide == null) {
            return false;
        }
        double rawWX = camera.screenToWorldX(mx, my);
        double rawWZ = camera.screenToWorldZ(mx, my);
        double y = guideDragLastWorld != null ? guideDragLastWorld.y() : 64.0;
        double gridStep = screen.gridStep();
        MeasureGuideStore store = MeasureGuideStore.get();
        switch (draggingGuide.kind()) {
            case RULER_A: {
                MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                if (r != null && !r.lockA) {
                    r.a = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.a.y(), new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false, gridStep);
                }
                break;
            }
            case RULER_B: {
                MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                if (r != null && !r.lockB) {
                    r.b = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.b.y(), new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), draggingGuide, false, gridStep);
                }
                break;
            }
            case RULER_BODY: {
                MeasureGuideStore.MeasureRuler r = store.getRuler(draggingGuide.id());
                if (r != null && !r.lockA && !r.lockB && guideDragLastWorld != null) {
                    double ddx = rawWX - guideDragLastWorld.x();
                    double ddz = rawWZ - guideDragLastWorld.z();
                    r.a = r.a.add(ddx, 0.0, ddz);
                    r.b = r.b.add(ddx, 0.0, ddz);
                }
                break;
            }
            case PROTRACTOR_CENTER: {
                MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                if (p != null) {
                    if (p.lockBase && p.lockRay) {
                        // Both endpoints/arms locked — center cannot move
                    } else if (p.lockBase && !p.lockRay) {
                        IVec3d pinned = p.baseTip();
                        if (!screen.gui().hasAltDown()) {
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
                        if (!screen.gui().hasAltDown()) {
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
                break;
            }
            case PROTRACTOR_BASE: {
                MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                if (p != null && !p.lockBase) {
                    GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, null, draggingGuide, false);
                    p.baseYaw = arm.yaw();
                    p.radius = Math.max(3.0, arm.radius());
                }
                break;
            }
            case PROTRACTOR_RAY: {
                MeasureGuideStore.MeasureProtractor p = store.getProtractor(draggingGuide.id());
                if (p != null && !p.lockRay) {
                    GuideSnapEngine.ProtractorArmSnap arm = guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, draggingGuide, false);
                    p.rayYaw = arm.yaw();
                    p.radius = Math.max(3.0, arm.radius());
                }
                break;
            }
        }
        guideDragLastWorld = math.vec3d(rawWX, y, rawWZ);
        return true;
    }

    public boolean handleGuideRelease() {
        if (draggingGuide == null) {
            return false;
        }
        draggingGuide = null;
        guideDragLastWorld = null;
        return true;
    }
}
