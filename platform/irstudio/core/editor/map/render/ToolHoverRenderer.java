package irstudio.core.editor.map.render;

import irstudio.core.editor.map.math.GuideSnapEngine;
import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.TrackCurveMath;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.GraphCompiler;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public final class ToolHoverRenderer {
    private static final int COLOR_RUBBER_BAND = 0xDDFFE066;
    private static final int COLOR_NODE_SELECTED = 0xFF1AD9FF;
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;
    private static final int COLOR_HANDLE = 0xFFFFAA22;
    private static final int COLOR_WELD = 0xFF44FF88;

    public static final class HoverResult {
        private final List<IVec3d> activeProfilePts;
        private final IVec3d guidePreviewWorld;
        private final GuideSnapEngine.ProtractorArmSnap guidePreviewArm;
        private final GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview;

        public HoverResult(
                List<IVec3d> activeProfilePts,
                IVec3d guidePreviewWorld,
                GuideSnapEngine.ProtractorArmSnap guidePreviewArm,
                GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview
        ) {
            this.activeProfilePts = activeProfilePts;
            this.guidePreviewWorld = guidePreviewWorld;
            this.guidePreviewArm = guidePreviewArm;
            this.edgeCenterPreview = edgeCenterPreview;
        }

        public List<IVec3d> activeProfilePts() {
            return activeProfilePts;
        }

        public IVec3d guidePreviewWorld() {
            return guidePreviewWorld;
        }

        public GuideSnapEngine.ProtractorArmSnap guidePreviewArm() {
            return guidePreviewArm;
        }

        public GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview() {
            return edgeCenterPreview;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HoverResult)) return false;
            HoverResult that = (HoverResult) o;
            return Objects.equals(activeProfilePts, that.activeProfilePts)
                    && Objects.equals(guidePreviewWorld, that.guidePreviewWorld)
                    && Objects.equals(guidePreviewArm, that.guidePreviewArm)
                    && Objects.equals(edgeCenterPreview, that.edgeCenterPreview);
        }

        @Override
        public int hashCode() {
            return Objects.hash(activeProfilePts, guidePreviewWorld, guidePreviewArm, edgeCenterPreview);
        }

        @Override
        public String toString() {
            return "HoverResult[activeProfilePts=" + activeProfilePts
                    + ", guidePreviewWorld=" + guidePreviewWorld
                    + ", guidePreviewArm=" + guidePreviewArm
                    + ", edgeCenterPreview=" + edgeCenterPreview + "]";
        }
    }

    private final TrackMapScreen screen;
    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;
    private final TrackCurveMath curveMath;
    private final TrackSnapEngine trackSnap;
    private final GuideSnapEngine guideSnap;
    private final TrackLayerRenderer trackLayerRenderer;

    public ToolHoverRenderer(TrackMapScreen screen, IMathAdapter math, MapCamera camera, MapDraw2D draw2d,
                      TrackCurveMath curveMath, TrackSnapEngine trackSnap, GuideSnapEngine guideSnap,
                      TrackLayerRenderer trackLayerRenderer) {
        this.screen = screen;
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
        this.curveMath = curveMath;
        this.trackSnap = trackSnap;
        this.guideSnap = guideSnap;
        this.trackLayerRenderer = trackLayerRenderer;
    }

    public HoverResult renderHoverCues(
            IGraphicsContext gg, IFont font, TrackGraphSession session,
            int screenWidth, int mapTop, int mapBottom,
            double rawWX, double rawWZ, double baseY,
            IVec3d hoverWorld, IVec3d rawWorld,
            double gauge, double gaugeScale,
            boolean showDimensions, boolean canHover, double gridStep
    ) {
        double hoverWX = hoverWorld.x();
        double hoverWZ = hoverWorld.z();
        List<IVec3d> activeProfilePts = null;

        if (canHover) {
            double pickRadius = Math.max(1.0, 12.0 / camera.pixelsPerBlock());

            if (screen.selectTool.draggingNodeId != null) {
                TrackNode dragged = session.getNode(screen.selectTool.draggingNodeId);
                if (dragged != null) {
                    trackSnap.applySnaps(session, rawWX, rawWZ, dragged.pos.y(), dragged.id, null, true, gridStep);
                    if (showDimensions && camera.pixelsPerBlock() >= 3.0) {
                        trackLayerRenderer.drawTrackSpacingGuide(gg, font, session, dragged.pos, dragged.id, gauge);
                    }
                }
                if (screen.selectTool.weldTarget != null) {
                    int wx = (int) Math.round(camera.worldToScreenX(screen.selectTool.weldTarget.pos.x(), screen.selectTool.weldTarget.pos.z()));
                    int wz = (int) Math.round(camera.worldToScreenY(screen.selectTool.weldTarget.pos.x(), screen.selectTool.weldTarget.pos.z()));
                    gg.fill(wx - 7, wz - 7, wx + 8, wz + 8, 0xFF000000);
                    gg.fill(wx - 6, wz - 6, wx + 7, wz + 7, COLOR_WELD);
                    gg.drawString(font, "[WELD]", wx + 10, wz - 4, COLOR_WELD, true);
                }
            } else if (screen.selectTool.draggingHandle == null) {
                if (screen.toolMode == TrackMapScreen.ToolMode.SELECT) {
                    TrackGraphSession.HandleHit nearHandle = session.findNearestHandle(rawWorld, pickRadius);
                    if (nearHandle != null) {
                        int hx = (int) Math.round(camera.worldToScreenX(nearHandle.handlePos().x(), nearHandle.handlePos().z()));
                        int hz = (int) Math.round(camera.worldToScreenY(nearHandle.handlePos().x(), nearHandle.handlePos().z()));
                        gg.drawString(font, "HANDLE", hx + 8, hz - 4, COLOR_HANDLE, true);
                    } else if (!screen.selectTool.isGroupDragging && !screen.selectTool.isBoxSelecting) {
                        TrackNode hoverNode = session.findNearestNode(rawWorld, pickRadius);
                        if (hoverNode != null) {
                            int hx = (int) Math.round(camera.worldToScreenX(hoverNode.pos.x(), hoverNode.pos.z()));
                            int hz = (int) Math.round(camera.worldToScreenY(hoverNode.pos.x(), hoverNode.pos.z()));
                            int ringCol = 0xEE55FFFF;
                            gg.fill(hx - 7, hz - 7, hx + 8, hz - 6, ringCol);
                            gg.fill(hx - 7, hz + 7, hx + 8, hz + 8, ringCol);
                            gg.fill(hx - 7, hz - 6, hx - 6, hz + 7, ringCol);
                            gg.fill(hx + 7, hz - 6, hx + 8, hz + 7, ringCol);
                        }
                    }
                } else if (screen.toolMode == TrackMapScreen.ToolMode.PEN) {
                    activeProfilePts = renderPenHover(gg, font, session, screenWidth, mapTop, mapBottom,
                            rawWX, rawWZ, baseY, hoverWorld, hoverWX, hoverWZ, rawWorld, pickRadius, gauge, gaugeScale, showDimensions);
                } else if (screen.toolMode == TrackMapScreen.ToolMode.SWITCH) {
                    double switchPick = Math.max(1.2, 12.0 / camera.pixelsPerBlock());
                    TrackGraphSession.EdgeHit edgeHit = session.findNearestStraightEdge(rawWorld, switchPick);
                    TrackGraphSession.CurveHit curveHit = (edgeHit == null)
                            ? session.findNearestCurveEdge(rawWorld, switchPick)
                            : null;
                    IVec3d badgePos = (edgeHit != null) ? edgeHit.projectedPos()
                            : (curveHit != null) ? curveHit.projectedPos() : null;
                    if (badgePos != null) {
                        int hx = (int) Math.round(camera.worldToScreenX(badgePos.x(), badgePos.z()));
                        int hz = (int) Math.round(camera.worldToScreenY(badgePos.x(), badgePos.z()));
                        gg.fill(hx - 6, hz - 6, hx + 7, hz + 7, 0xFF000000);
                        gg.fill(hx - 5, hz - 5, hx + 6, hz + 6, COLOR_NODE_SWITCH);
                        gg.drawString(font, "[+SWITCH]", hx + 9, hz - 4, 0xFFFF88EE, true);
                    }
                }
            }
        }

        // Live snap & alignment cues for Scale / Angle placement and dragging
        IVec3d guidePreviewWorld = hoverWorld;
        GuideSnapEngine.ProtractorArmSnap guidePreviewArm = null;
        GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview = null;
        if (canHover) {
            if (screen.guideTool.draggingGuide != null) {
                MeasureGuideStore store = MeasureGuideStore.get();
                switch (screen.guideTool.draggingGuide.kind()) {
                    case RULER_A: {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(screen.guideTool.draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.a.y(),
                                    new TrackNode(-1, r.b, 0f, TrackNode.NodeKind.ENDPOINT), screen.guideTool.draggingGuide, true, gridStep);
                        }
                        break;
                    }
                    case RULER_B: {
                        MeasureGuideStore.MeasureRuler r = store.getRuler(screen.guideTool.draggingGuide.id());
                        if (r != null) {
                            guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, r.b.y(),
                                    new TrackNode(-1, r.a, 0f, TrackNode.NodeKind.ENDPOINT), screen.guideTool.draggingGuide, true, gridStep);
                        }
                        break;
                    }
                    case PROTRACTOR_CENTER: {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(screen.guideTool.draggingGuide.id());
                        if (p != null && !p.lockBase && !p.lockRay) {
                            guidePreviewWorld = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, p.center.y(), screen.guideTool.draggingGuide, true, gridStep);
                        }
                        break;
                    }
                    case PROTRACTOR_BASE: {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(screen.guideTool.draggingGuide.id());
                        if (p != null) {
                            guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, null, screen.guideTool.draggingGuide, true);
                        }
                        break;
                    }
                    case PROTRACTOR_RAY: {
                        MeasureGuideStore.MeasureProtractor p = store.getProtractor(screen.guideTool.draggingGuide.id());
                        if (p != null) {
                            guideSnap.snapProtractorArm(session, p.center, rawWX, rawWZ, p.baseYaw, screen.guideTool.draggingGuide, true);
                        }
                        break;
                    }
                    default: {
                        break;
                    }
                }
            } else if (screen.toolMode == TrackMapScreen.ToolMode.RULER) {
                TrackNode anchor = (screen.guideTool.pendingRulerStart != null)
                        ? new TrackNode(-1, screen.guideTool.pendingRulerStart, 0f, TrackNode.NodeKind.ENDPOINT)
                        : null;
                guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, baseY, anchor, null, true, gridStep);
                int gsx = (int) Math.round(camera.worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                int gsy = (int) Math.round(camera.worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFEE88);
                gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFEE88);
            } else if (screen.toolMode == TrackMapScreen.ToolMode.PROTRACTOR) {
                if (screen.angleMode == TrackMapScreen.AngleMode.EDGE_ARC && screen.guideTool.pendingProtCenter == null) {
                    if (screen.guideTool.pendingEdgeArcStart == null) {
                        guidePreviewWorld = guideSnap.snapGuidePoint(session, rawWX, rawWZ, baseY, null, null, true, gridStep);
                        int gsx = (int) Math.round(camera.worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                        int gsy = (int) Math.round(camera.worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                        gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCCFFFF88);
                        gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCCFFFF88);
                    } else {
                        edgeCenterPreview = guideSnap.computeEdgeArcCenter(session, screen.guideTool.pendingEdgeArcStart, screen.guideTool.pendingEdgeArcTrackYaw, rawWX, rawWZ, true, gridStep);
                        guidePreviewWorld = edgeCenterPreview.center();
                    }
                } else if (screen.guideTool.pendingProtCenter == null) {
                    guidePreviewWorld = guideSnap.snapProtractorCenterPoint(session, rawWX, rawWZ, baseY, null, true, gridStep);
                    int gsx = (int) Math.round(camera.worldToScreenX(guidePreviewWorld.x(), guidePreviewWorld.z()));
                    int gsy = (int) Math.round(camera.worldToScreenY(guidePreviewWorld.x(), guidePreviewWorld.z()));
                    gg.fill(gsx - 5, gsy, gsx + 6, gsy + 1, 0xCC88FFEE);
                    gg.fill(gsx, gsy - 5, gsx + 1, gsy + 6, 0xCC88FFEE);
                } else {
                    guidePreviewArm = guideSnap.snapProtractorArm(session, screen.guideTool.pendingProtCenter, rawWX, rawWZ, screen.guideTool.pendingProtBaseYaw, null, true);
                    guidePreviewWorld = screen.guideTool.pendingProtCenter.add(math.fromYaw(guidePreviewArm.radius(), guidePreviewArm.yaw()));
                }
            }
        }

        return new HoverResult(activeProfilePts, guidePreviewWorld, guidePreviewArm, edgeCenterPreview);
    }

    private List<IVec3d> renderPenHover(
            IGraphicsContext gg, IFont font, TrackGraphSession session,
            int screenWidth, int mapTop, int mapBottom,
            double rawWX, double rawWZ, double baseY,
            IVec3d hoverWorld, double hoverWX, double hoverWZ, IVec3d rawWorld,
            double pickRadius, double gauge, double gaugeScale, boolean showDimensions
    ) {
        List<IVec3d> activeProfilePts = null;
        if (screen.penTool.penDraggingCurve && screen.penTool.penCurveTargetPos != null) {
            if (screen.penTool.penDragIsNewStart) {
                int sx = (int) Math.round(camera.worldToScreenX(screen.penTool.penCurveTargetPos.x(), screen.penTool.penCurveTargetPos.z()));
                int sz = (int) Math.round(camera.worldToScreenY(screen.penTool.penCurveTargetPos.x(), screen.penTool.penCurveTargetPos.z()));
                if (screen.penTool.penCurveDragged && screen.penTool.penCurveDragHandleLen >= 0.5) {
                    IVec3d hFwd = screen.penTool.penCurveTargetPos.add(math.fromYaw(screen.penTool.penCurveDragHandleLen, screen.penTool.penCurveDragYaw));
                    IVec3d hBack = screen.penTool.penCurveTargetPos.add(math.fromYaw(screen.penTool.penCurveDragHandleLen, TrackNode.normalizeYaw(screen.penTool.penCurveDragYaw + 180f)));
                    double hx = camera.worldToScreenX(hFwd.x(), hFwd.z());
                    double hz = camera.worldToScreenY(hFwd.x(), hFwd.z());
                    double bx = camera.worldToScreenX(hBack.x(), hBack.z());
                    double bz = camera.worldToScreenY(hBack.x(), hBack.z());
                    draw2d.drawLine(gg, bx, bz, hx, hz, 0xCCFFFFFF, 1);
                    int ihx = (int) Math.round(hx), ihz = (int) Math.round(hz);
                    int ibx = (int) Math.round(bx), ibz = (int) Math.round(bz);
                    gg.fill(ihx - 4, ihz - 4, ihx + 5, ihz + 5, 0xFF000000);
                    gg.fill(ihx - 3, ihz - 3, ihx + 4, ihz + 4, COLOR_HANDLE);
                    gg.fill(ibx - 3, ibz - 3, ibx + 4, ibz + 4, COLOR_HANDLE);
                }
                gg.fill(sx - 5, sz - 5, sx + 6, sz + 6, 0xFF000000);
                gg.fill(sx - 3, sz - 3, sx + 4, sz + 4, COLOR_NODE_SELECTED);
                if (showDimensions) {
                    draw2d.drawDimensionPill(gg, font, screen.penTool.penCurveTargetPos,
                            String.format("START ∠%.0f° H:%.1fm", screen.penTool.penCurveDragYaw, screen.penTool.penCurveDragHandleLen),
                            COLOR_RUBBER_BAND);
                }
            } else {
                TrackNode sel = session.getNode(session.getSelectedNodeId());
                if (sel != null && sel.pos.distanceTo(screen.penTool.penCurveTargetPos) >= 1.0) {
                    int portA = TrackGraphSession.portForDirection(math, sel.yaw, screen.penTool.penCurveTargetPos.subtract(sel.pos));
                    float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                    float endYaw = screen.penTool.penCurveDragged ? screen.penTool.penCurveDragYaw : math.toYaw(screen.penTool.penCurveTargetPos.subtract(sel.pos));
                    float endBack = TrackNode.normalizeYaw(endYaw + 180f);
                    double hA = screen.penTool.penStartCustomHandleLen;
                    double hB = screen.penTool.penCurveDragged ? screen.penTool.penCurveDragHandleLen : 0.0;
                    List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, screen.penTool.penCurveTargetPos, endBack, hA, hB);
                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    activeProfilePts = previewPts;

                    if (screen.penTool.penCurveDragged && screen.penTool.penCurveDragHandleLen >= 0.5) {
                        IVec3d hOut = screen.penTool.penCurveTargetPos.add(math.fromYaw(screen.penTool.penCurveDragHandleLen, endYaw));
                        IVec3d hIn = screen.penTool.penCurveTargetPos.add(math.fromYaw(screen.penTool.penCurveDragHandleLen, endBack));
                        double ox = camera.worldToScreenX(hOut.x(), hOut.z()), oy = camera.worldToScreenY(hOut.x(), hOut.z());
                        double ix = camera.worldToScreenX(hIn.x(), hIn.z()), iy = camera.worldToScreenY(hIn.x(), hIn.z());
                        draw2d.drawLine(gg, ix, iy, ox, oy, 0xCCFFFFFF, 1);
                        int iox = (int) Math.round(ox), ioy = (int) Math.round(oy);
                        int iix = (int) Math.round(ix), iiy = (int) Math.round(iy);
                        gg.fill(iox - 4, ioy - 4, iox + 5, ioy + 5, 0xFF000000);
                        gg.fill(iox - 3, ioy - 3, iox + 4, ioy + 4, COLOR_HANDLE);
                        gg.fill(iix - 4, iiy - 4, iix + 5, iiy + 5, 0xFF000000);
                        gg.fill(iix - 3, iiy - 3, iix + 4, iiy + 4, COLOR_HANDLE);
                    }
                    if (showDimensions) {
                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                        String label = pm.minRadius() < 500.0
                                ? String.format("CURVE L:%.1fm R%.0f H:%.1f", pm.arcLength(), pm.minRadius(), hB)
                                : String.format("CURVE L:%.1fm H:%.1f", pm.arcLength(), hB);
                        int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                        draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                    }
                }
            }
        } else if (screen.penMode == TrackMapScreen.PenMode.ARC && screen.penTool.penArcEndPos != null && session.getSelectedNodeId() != null) {
            TrackNode sel = session.getNode(session.getSelectedNodeId());
            if (sel != null) {
                TrackGraphSession.ThreePointArcSolution sol = TrackGraphSession.solveThreePointArc(math, sel.pos, hoverWorld, screen.penTool.penArcEndPos);
                if (sol != null) {
                    List<IVec3d> previewPts = curveMath.sampleThreePointArcPts(sel.pos, screen.penTool.penArcEndPos, sol, session);
                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    activeProfilePts = previewPts;

                    if (showDimensions) {
                        double cx = camera.worldToScreenX(sol.center().x(), sol.center().z());
                        double cy = camera.worldToScreenY(sol.center().x(), sol.center().z());
                        draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(sel.pos.x(), sel.pos.z()), camera.worldToScreenY(sel.pos.x(), sel.pos.z()), 0x77FFE066, 1);
                        draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(screen.penTool.penArcEndPos.x(), screen.penTool.penArcEndPos.z()), camera.worldToScreenY(screen.penTool.penArcEndPos.x(), screen.penTool.penArcEndPos.z()), 0x77FFE066, 1);
                        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
                        gg.fill(icx - 4, icy, icx + 5, icy + 1, 0xDDFFE066);
                        gg.fill(icx, icy - 4, icx + 1, icy + 5, 0xDDFFE066);
                        draw2d.drawDimensionPill(gg, font, sol.center(), String.format("R%.0fm", sol.radius()), COLOR_RUBBER_BAND);

                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                        String label = String.format("ARC R%.0f (%.0f°) L:%.1fm%s",
                                sol.radius(), sol.sweepDeg(), pm.arcLength(), sol.needsSplit() ? " [2 segs]" : "");
                        int col = sol.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                        draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                    }
                } else {
                    List<IVec3d> chordPts = Collections.unmodifiableList(Arrays.asList(sel.pos, screen.penTool.penArcEndPos));
                    trackLayerRenderer.drawRealisticTrack(gg, chordPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    if (showDimensions) {
                        IVec3d mid = sel.pos.add(screen.penTool.penArcEndPos).scale(0.5);
                        draw2d.drawDimensionPill(gg, font, mid, "Move off chord to bend arc", COLOR_RUBBER_BAND);
                    }
                }
                int ex = (int) Math.round(camera.worldToScreenX(screen.penTool.penArcEndPos.x(), screen.penTool.penArcEndPos.z()));
                int ez = (int) Math.round(camera.worldToScreenY(screen.penTool.penArcEndPos.x(), screen.penTool.penArcEndPos.z()));
                gg.fill(ex - 4, ez - 4, ex + 5, ez + 5, 0xFF000000);
                gg.fill(ex - 2, ez - 2, ex + 3, ez + 3, COLOR_RUBBER_BAND);
            }
        } else {
            TrackNode nearNode = session.findNearestNode(rawWorld, pickRadius);
            if (nearNode != null) {
                int nx = (int) Math.round(camera.worldToScreenX(nearNode.pos.x(), nearNode.pos.z()));
                int nz = (int) Math.round(camera.worldToScreenY(nearNode.pos.x(), nearNode.pos.z()));
                if (session.getSelectedNodeId() != null && session.getSelectedNodeId() != nearNode.id) {
                    gg.drawString(font, "[CONNECT]", nx + 8, nz - 14, COLOR_WELD, true);
                } else if (session.getSelectedNodeId() == null) {
                    gg.drawString(font, "[START]", nx + 8, nz - 14, COLOR_NODE_SELECTED, true);
                }
            } else {
                if (showDimensions && camera.pixelsPerBlock() >= 3.0) {
                    int excludeId = session.getSelectedNodeId() != null ? session.getSelectedNodeId() : -1;
                    trackLayerRenderer.drawTrackSpacingGuide(gg, font, session, hoverWorld, excludeId, gauge);
                }
                if (session.getSelectedNodeId() != null) {
                    TrackNode sel = session.getNode(session.getSelectedNodeId());
                    if (sel != null) {
                        activeProfilePts = renderPenModePreview(gg, font, session, sel, screenWidth, mapTop, mapBottom,
                                rawWX, rawWZ, baseY, hoverWorld, gauge, gaugeScale, showDimensions);
                    }
                }
            }
        }
        int cx = (int) Math.round(camera.worldToScreenX(hoverWX, hoverWZ));
        int cz = (int) Math.round(camera.worldToScreenY(hoverWX, hoverWZ));
        gg.fill(cx - 2, cz - 2, cx + 3, cz + 3, 0xCCFFFFFF);
        return activeProfilePts;
    }

    private List<IVec3d> renderPenModePreview(
            IGraphicsContext gg, IFont font, TrackGraphSession session, TrackNode sel,
            int screenWidth, int mapTop, int mapBottom,
            double rawWX, double rawWZ, double baseY, IVec3d hoverWorld,
            double gauge, double gaugeScale, boolean showDimensions
    ) {
        switch (screen.penMode) {
            case STRAIGHT: {
                IVec3d target = screen.penTool.computeStraightTarget(sel, rawWX, rawWZ, baseY, session);
                if (sel.pos.distanceTo(target) >= 1.0) {
                    List<IVec3d> previewPts = Collections.unmodifiableList(Arrays.asList(sel.pos, target));
                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    if (showDimensions) {
                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                        float cYaw = math.toYaw(target.subtract(sel.pos));
                        String label = String.format("STRAIGHT L:%.1fm ∠%.0f°", pm.arcLength(), cYaw);
                        int col = COLOR_RUBBER_BAND;
                        if (Math.abs(target.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                            double gPct = ((target.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                            label += String.format(" %+.1f%%", gPct);
                            if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                            else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                        }
                        draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                    }
                    return previewPts;
                }
                break;
            }
            case ARC: {
                if (sel.pos.distanceTo(hoverWorld) >= 1.2) {
                    int portA = TrackGraphSession.portForDirection(math, sel.yaw, hoverWorld.subtract(sel.pos));
                    float depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                    TrackGraphSession.ArcSolution previewArc = TrackGraphSession.solveCircularArc(math, sel.pos, depYawA, hoverWorld);
                    if (previewArc != null) {
                        List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, hoverWorld,
                                TrackNode.normalizeYaw(previewArc.endYaw() + 180f),
                                previewArc.handleLen(), previewArc.handleLen());
                        trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                        if (showDimensions) {
                            trackLayerRenderer.drawArcRadiusGuide(gg, font, previewArc, sel.pos, hoverWorld);
                            TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                            String label = String.format("ARC L:%.1fm R%.0f (%.0f°)",
                                    pm.arcLength(), previewArc.radius(), previewArc.sweepDeg());
                            int col = previewArc.radius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                            if (Math.abs(hoverWorld.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                                double gPct = ((hoverWorld.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                                label += String.format(" %+.1f%%", gPct);
                                if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                                else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                            }
                            draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                        }
                        return previewPts;
                    } else {
                        float chordYaw = math.toYaw(hoverWorld.subtract(sel.pos));
                        boolean collinear = GraphCompiler.angleDelta(depYawA, chordYaw) < 1.5f;
                        List<IVec3d> chordPts = Collections.unmodifiableList(Arrays.asList(sel.pos, hoverWorld));
                        trackLayerRenderer.drawRealisticTrack(gg, chordPts, collinear ? COLOR_RUBBER_BAND : 0xCCFFAA22, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                        if (showDimensions) {
                            TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(chordPts);
                            String msg = collinear
                                    ? String.format("STRAIGHT L:%.1fm", pm.arcLength())
                                    : "Sweep too sharp — shorten or split";
                            draw2d.drawDimensionPill(gg, font, pm.midPoint(), msg, collinear ? COLOR_RUBBER_BAND : 0xFFFFB84D);
                        }
                        return chordPts;
                    }
                }
                break;
            }
            case CURVE: {
                if (sel.pos.distanceTo(hoverWorld) >= 1.2) {
                    float depYawA;
                    if (sel.kind != TrackNode.NodeKind.SWITCH_ROOT && !sel.yawManuallySet && session.countEdgesForNode(sel.id) == 0) {
                        depYawA = sel.yaw;
                    } else {
                        int portA = TrackGraphSession.portForDirection(math, sel.yaw, hoverWorld.subtract(sel.pos));
                        depYawA = (portA >= 0) ? sel.yaw : TrackNode.normalizeYaw(sel.yaw + 180f);
                    }
                    float endYaw = math.toYaw(hoverWorld.subtract(sel.pos));
                    List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, depYawA, hoverWorld,
                            TrackNode.normalizeYaw(endYaw + 180f), screen.penTool.penStartCustomHandleLen, 0.0);
                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    if (showDimensions) {
                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                        String label = pm.minRadius() < 500.0
                                ? String.format("CURVE L:%.1fm R%.0f (drag to bend)", pm.arcLength(), pm.minRadius())
                                : String.format("CURVE L:%.1fm (drag to bend)", pm.arcLength());
                        int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                        if (Math.abs(hoverWorld.y() - sel.pos.y()) >= 0.25 && pm.arcLength() >= 1.0) {
                            double gPct = ((hoverWorld.y() - sel.pos.y()) / pm.arcLength()) * 100.0;
                            label += String.format(" %+.1f%%", gPct);
                            if (Math.abs(gPct) > 4.5) col = 0xFFFF6666;
                            else if (Math.abs(gPct) > 2.5) col = 0xFFFFB84D;
                        }
                        draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                    }
                    return previewPts;
                }
                break;
            }
            case S_CURVE: {
                if (sel.pos.distanceTo(hoverWorld) >= 1.5) {
                    TrackCurveMath.SCurveParams sp = curveMath.computeSCurveParams(sel, hoverWorld, session);
                    List<IVec3d> previewPts = curveMath.sampleCubic(session, sel.pos, sp.depYaw(), hoverWorld,
                            TrackNode.normalizeYaw(sp.depYaw() + 180f), sp.handleLen(), sp.handleLen());
                    trackLayerRenderer.drawRealisticTrack(gg, previewPts, COLOR_RUBBER_BAND, gauge, gaugeScale, screenWidth, mapTop, mapBottom, true);
                    if (showDimensions) {
                        TrackCurveMath.CurveMetrics pm = curveMath.computeMetrics(previewPts);
                        String label = pm.minRadius() < 500.0
                                ? String.format("S-CURVE L:%.1fm Δ%.1fm R%.0f", pm.arcLength(), sp.lateralOffset(), pm.minRadius())
                                : String.format("S-CURVE L:%.1fm Δ%.1fm", pm.arcLength(), sp.lateralOffset());
                        int col = pm.minRadius() < 12.0 ? 0xFFFFB84D : COLOR_RUBBER_BAND;
                        draw2d.drawDimensionPill(gg, font, pm.midPoint(), label, col);
                    }
                    return previewPts;
                }
                break;
            }
        }
        return null;
    }
}
