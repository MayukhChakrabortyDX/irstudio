package irstudio.core.editor.map.render;

import irstudio.core.editor.map.math.GuideSnapEngine;
import irstudio.core.editor.map.MapCamera;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.graph.TrackNode;

public final class MeasureGuideRenderer {
    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;

    public MeasureGuideRenderer(IMathAdapter math, MapCamera camera, MapDraw2D draw2d) {
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
    }

    public void drawPlacedGuides(
            IGraphicsContext gg, IFont font, IVec3d hoverWorld,
            GuideSnapEngine.ProtractorArmSnap previewArm,
            GuideSnapEngine.EdgeArcCenterPreview edgeCenterPreview,
            boolean showPreview,
            boolean isRulerMode, boolean isProtractorMode, boolean isEdgeArcMode,
            IVec3d pendingRulerStart,
            IVec3d pendingEdgeArcStart, Float pendingEdgeArcTrackYaw, IVec3d pendingEdgeArcRefCenter,
            IVec3d pendingProtCenter, Double pendingProtRadius, Float pendingProtBaseYaw
    ) {
        MeasureGuideStore store = MeasureGuideStore.get();
        Integer selRulerId = store.getSelectedRulerId();
        Integer selProtId = store.getSelectedProtractorId();

        for (MeasureGuideStore.MeasureRuler r : store.getRulers()) {
            boolean selected = (selRulerId != null && selRulerId == r.id);
            drawMeasureRuler(gg, font, r.a, r.b, selected, false);
            if (r.lockA) {
                draw2d.drawGuideLockBadge(gg, r.a);
            }
            if (r.lockB) {
                draw2d.drawGuideLockBadge(gg, r.b);
            }
        }
        for (MeasureGuideStore.MeasureProtractor p : store.getProtractors()) {
            boolean selected = (selProtId != null && selProtId == p.id);
            drawMeasureProtractor(gg, font, p.center, p.radius, p.baseYaw, p.rayYaw, selected, false, p.edgeArc);
            if (p.lockBase) {
                draw2d.drawGuideLockBadge(gg, p.baseTip());
            }
            if (p.lockRay) {
                draw2d.drawGuideLockBadge(gg, p.rayTip());
            }
        }

        if (!showPreview) {
            return;
        }
        if (isRulerMode && pendingRulerStart != null) {
            drawMeasureRuler(gg, font, pendingRulerStart, hoverWorld, true, true);
        } else if (isProtractorMode) {
            if (isEdgeArcMode && pendingEdgeArcStart != null && pendingProtCenter == null) {
                if (edgeCenterPreview != null) {
                    drawEdgeArcCenterPreview(gg, font, pendingEdgeArcStart, pendingEdgeArcTrackYaw, pendingEdgeArcRefCenter, edgeCenterPreview);
                }
            } else if (pendingProtCenter != null) {
                double rad;
                float hYaw;
                if (previewArm != null) {
                    rad = previewArm.radius();
                    hYaw = previewArm.yaw();
                } else {
                    IVec3d d = hoverWorld.subtract(pendingProtCenter);
                    double dist = Math.hypot(d.x(), d.z());
                    hYaw = dist > 0.25 ? math.toYaw(d) : 0f;
                    rad = Math.max(4.0, dist);
                }
                if (pendingProtRadius == null) {
                    drawMeasureProtractor(gg, font, pendingProtCenter, rad, hYaw, hYaw, true, true, isEdgeArcMode);
                } else {
                    drawMeasureProtractor(gg, font, pendingProtCenter, pendingProtRadius, pendingProtBaseYaw, hYaw, true, true, isEdgeArcMode);
                }
            }
        }
    }

    private void drawEdgeArcCenterPreview(IGraphicsContext gg, IFont font, IVec3d edgeStart, Float trackYaw,
                                          IVec3d pendingEdgeArcRefCenter, GuideSnapEngine.EdgeArcCenterPreview cp) {
        IVec3d c = cp.center();
        double rad = cp.radius();
        int col = cp.tangentLocked() ? 0xDD88FFEE : 0xDDFFEE88;
        int dimCol = 0x5588FFEE;

        // Ghosted reference circle centered at C passing through edgeStart
        int segs = 48;
        for (int i = 0; i < segs; i++) {
            float y0 = (i * 360f) / segs;
            float y1 = ((i + 1) * 360f) / segs;
            IVec3d p0 = c.add(math.fromYaw(rad, y0));
            IVec3d p1 = c.add(math.fromYaw(rad, y1));
            draw2d.drawLine(gg, camera.worldToScreenX(p0.x(), p0.z()), camera.worldToScreenY(p0.x(), p0.z()),
                    camera.worldToScreenX(p1.x(), p1.z()), camera.worldToScreenY(p1.x(), p1.z()), dimCol, 1);
        }
        for (int deg = 0; deg < 360; deg += 15) {
            float y = TrackNode.normalizeYaw(cp.baseYaw() + deg);
            IVec3d d = math.fromYaw(1.0, y);
            boolean major = (deg % 45 == 0);
            double rIn = Math.max(0.5, rad - (major ? 6.0 : 3.0) / camera.pixelsPerBlock());
            IVec3d pIn = c.add(d.scale(rIn));
            IVec3d pOut = c.add(d.scale(rad));
            draw2d.drawLine(gg, camera.worldToScreenX(pIn.x(), pIn.z()), camera.worldToScreenY(pIn.x(), pIn.z()),
                    camera.worldToScreenX(pOut.x(), pOut.z()), camera.worldToScreenY(pOut.x(), pOut.z()), major ? 0x9988FFEE : dimCol, 1);
        }

        double ex = camera.worldToScreenX(edgeStart.x(), edgeStart.z());
        double ey = camera.worldToScreenY(edgeStart.x(), edgeStart.z());
        double cx = camera.worldToScreenX(c.x(), c.z());
        double cy = camera.worldToScreenY(c.x(), c.z());

        // Tangent & perpendicular normal guidelines when anchored to a track node
        if (trackYaw != null) {
            IVec3d tDir = math.fromYaw(12.0, trackYaw);
            IVec3d tA = edgeStart.subtract(tDir);
            IVec3d tB = edgeStart.add(tDir);
            draw2d.drawDashedLine(gg,
                    camera.worldToScreenX(tA.x(), tA.z()), camera.worldToScreenY(tA.x(), tA.z()),
                    camera.worldToScreenX(tB.x(), tB.z()), camera.worldToScreenY(tB.x(), tB.z()),
                    0x8888FFEE, 1, 5.0, 4.0);

            double ext = Math.max(rad + 10.0, 24.0);
            IVec3d nDir = math.fromYaw(ext, TrackNode.normalizeYaw(trackYaw + 90f));
            IVec3d nA = edgeStart.subtract(nDir);
            IVec3d nB = edgeStart.add(nDir);
            draw2d.drawDashedLine(gg,
                    camera.worldToScreenX(nA.x(), nA.z()), camera.worldToScreenY(nA.x(), nA.z()),
                    camera.worldToScreenX(nB.x(), nB.z()), camera.worldToScreenY(nB.x(), nB.z()),
                    0x8855FFFF, 1, 4.0, 4.0);

            if (cp.tangentLocked()) {
                double tsx = camera.dirToScreenX(tDir.x(), tDir.z());
                double tsy = camera.dirToScreenY(tDir.x(), tDir.z());
                double tn = Math.hypot(tsx, tsy);
                double rsx = cx - ex;
                double rsy = cy - ey;
                double rn = Math.hypot(rsx, rsy);
                if (tn > 1e-4 && rn > 1e-4) {
                    double s = 7.0;
                    double tx = (tsx / tn) * s;
                    double ty = (tsy / tn) * s;
                    double rx = (rsx / rn) * s;
                    double ry = (rsy / rn) * s;
                    draw2d.drawLine(gg, ex + tx, ey + ty, ex + tx + rx, ey + ty + ry, 0xCC55FFFF, 1);
                    draw2d.drawLine(gg, ex + rx, ey + ry, ex + tx + rx, ey + ty + ry, 0xCC55FFFF, 1);
                }
            }
        }

        // Collinear diameter line when anchored on an existing circle's rim/tip
        if (pendingEdgeArcRefCenter != null && cp.tangentLocked()) {
            double rx = camera.worldToScreenX(pendingEdgeArcRefCenter.x(), pendingEdgeArcRefCenter.z());
            double ry = camera.worldToScreenY(pendingEdgeArcRefCenter.x(), pendingEdgeArcRefCenter.z());
            draw2d.drawDashedLine(gg, rx, ry, cx, cy, 0xCC55FFFF, 1, 5.0, 3.0);
            int irx = (int) Math.round(rx), iry = (int) Math.round(ry);
            gg.fill(irx - 3, iry - 3, irx + 4, iry + 4, 0xFF000000);
            gg.fill(irx - 2, iry - 2, irx + 3, iry + 3, 0xFF55FFFF);
        }

        // Dashed radius spoke E <-> C + pill
        draw2d.drawDashedLine(gg, ex, ey, cx, cy, 0xDDFFEE88, 2, 5.0, 4.0);
        IVec3d mid = math.vec3d((edgeStart.x() + c.x()) * 0.5, edgeStart.y(), (edgeStart.z() + c.z()) * 0.5);
        String pill = cp.tangentLocked()
                ? String.format(pendingEdgeArcRefCenter != null ? "R%.1fm · Collinear ✓" : "R%.1fm · Tangent ✓", rad)
                : String.format("R%.1fm", rad);
        draw2d.drawDimensionPill(gg, font, mid, pill, col);

        // Anchor & center handles
        int iex = (int) Math.round(ex), iey = (int) Math.round(ey);
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        gg.fill(iex - 4, iey - 4, iex + 5, iey + 5, 0xFF000000);
        gg.fill(iex - 3, iey - 3, iex + 4, iey + 4, 0xFFFFEE88);
        gg.fill(icx - 4, icy - 4, icx + 5, icy + 5, 0xFF000000);
        gg.fill(icx - 3, icy - 3, icx + 4, icy + 4, col);
    }

    private void drawMeasureRuler(IGraphicsContext gg, IFont font, IVec3d a, IVec3d b, boolean selected, boolean preview) {
        double ax = camera.worldToScreenX(a.x(), a.z());
        double ay = camera.worldToScreenY(a.x(), a.z());
        double bx = camera.worldToScreenX(b.x(), b.z());
        double by = camera.worldToScreenY(b.x(), b.z());
        double len = Math.hypot(b.x() - a.x(), b.z() - a.z());
        int mainCol = preview ? 0xDDFFEE88 : (selected ? 0xFFFFEE88 : 0xFFE6B84C);

        draw2d.drawLine(gg, ax, ay, bx, by, 0xCC000000, 4);
        draw2d.drawLine(gg, ax, ay, bx, by, mainCol, 2);

        if (len >= 0.5) {
            double ux = (b.x() - a.x()) / len;
            double uz = (b.z() - a.z()) / len;
            double px = -uz;
            double pz = ux;
            double sPerpX = camera.dirToScreenX(px, pz);
            double sPerpY = camera.dirToScreenY(px, pz);

            // End caps
            draw2d.drawLine(gg, ax - sPerpX * 7, ay - sPerpY * 7, ax + sPerpX * 7, ay + sPerpY * 7, 0xCC000000, 3);
            draw2d.drawLine(gg, ax - sPerpX * 7, ay - sPerpY * 7, ax + sPerpX * 7, ay + sPerpY * 7, mainCol, 1);
            draw2d.drawLine(gg, bx - sPerpX * 7, by - sPerpY * 7, bx + sPerpX * 7, by + sPerpY * 7, 0xCC000000, 3);
            draw2d.drawLine(gg, bx - sPerpX * 7, by - sPerpY * 7, bx + sPerpX * 7, by + sPerpY * 7, mainCol, 1);

            // Zoom-adaptive tick marks
            int tickStep;
            if (camera.pixelsPerBlock() >= 10.0) {
                tickStep = 1;
            } else if (camera.pixelsPerBlock() >= 4.0) {
                tickStep = 5;
            } else if (camera.pixelsPerBlock() >= 2.0) {
                tickStep = 10;
            } else if (camera.pixelsPerBlock() >= 0.8) {
                tickStep = 25;
            } else {
                tickStep = 100;
            }
            int labelEvery = (tickStep == 1) ? 5 : tickStep * 2;
            for (int d = tickStep; d < len - 0.1; d += tickStep) {
                double wx = a.x() + ux * d;
                double wz = a.z() + uz * d;
                double tx = camera.worldToScreenX(wx, wz);
                double ty = camera.worldToScreenY(wx, wz);
                boolean major = (d % labelEvery == 0);
                double tl = major ? 5.5 : 3.0;
                draw2d.drawLine(gg, tx - sPerpX * tl, ty - sPerpY * tl, tx + sPerpX * tl, ty + sPerpY * tl, mainCol, 1);
                if (major && camera.pixelsPerBlock() >= 0.6) {
                    String lbl = d + "m";
                    gg.drawString(font, lbl, (int) Math.round(tx + sPerpX * 7) + 1, (int) Math.round(ty + sPerpY * 7) - 3, mainCol, true);
                }
            }

            float yaw = TrackNode.normalizeYaw(math.toYaw(b.subtract(a)));
            IVec3d mid = math.vec3d((a.x() + b.x()) * 0.5, a.y(), (a.z() + b.z()) * 0.5);
            draw2d.drawDimensionPill(gg, font, mid, String.format("%.1fm ∠%.1f°", len, yaw), mainCol);
        }

        // Draggable endpoint handles
        int iax = (int) Math.round(ax), iay = (int) Math.round(ay);
        int ibx = (int) Math.round(bx), iby = (int) Math.round(by);
        gg.fill(iax - 4, iay - 4, iax + 5, iay + 5, 0xFF000000);
        gg.fill(iax - 3, iay - 3, iax + 4, iay + 4, mainCol);
        gg.fill(ibx - 4, iby - 4, ibx + 5, iby + 5, 0xFF000000);
        gg.fill(ibx - 3, iby - 3, ibx + 4, iby + 4, mainCol);
    }

    private void drawMeasureProtractor(IGraphicsContext gg, IFont font, IVec3d center, double radius,
                                       float baseYaw, float rayYaw, boolean selected, boolean preview, boolean edgeArc) {
        double cx = camera.worldToScreenX(center.x(), center.z());
        double cy = camera.worldToScreenY(center.x(), center.z());
        int col = preview ? 0xDD88FFEE : (selected ? 0xFF88FFEE : 0xFF44E6B8);
        int dimCol = preview ? 0x5588FFEE : (selected ? 0x8888FFEE : 0x5544E6B8);

        // Ring at world radius
        int segs = 48;
        for (int i = 0; i < segs; i++) {
            float y0 = (i * 360f) / segs;
            float y1 = ((i + 1) * 360f) / segs;
            IVec3d p0 = center.add(math.fromYaw(radius, y0));
            IVec3d p1 = center.add(math.fromYaw(radius, y1));
            draw2d.drawLine(gg, camera.worldToScreenX(p0.x(), p0.z()), camera.worldToScreenY(p0.x(), p0.z()),
                    camera.worldToScreenX(p1.x(), p1.z()), camera.worldToScreenY(p1.x(), p1.z()), dimCol, 1);
        }

        // Degree ticks relative to baseYaw
        for (int deg = 0; deg < 360; deg += 15) {
            float y = TrackNode.normalizeYaw(baseYaw + deg);
            IVec3d d = math.fromYaw(1.0, y);
            boolean major = (deg % 45 == 0);
            double rIn = Math.max(0.5, radius - (major ? 6.0 : 3.0) / camera.pixelsPerBlock());
            IVec3d pIn = center.add(d.scale(rIn));
            IVec3d pOut = center.add(d.scale(radius));
            draw2d.drawLine(gg, camera.worldToScreenX(pIn.x(), pIn.z()), camera.worldToScreenY(pIn.x(), pIn.z()),
                    camera.worldToScreenX(pOut.x(), pOut.z()), camera.worldToScreenY(pOut.x(), pOut.z()), major ? col : dimCol, 1);
        }

        double sweep = ((rayYaw - baseYaw + 540.0) % 360.0) - 180.0;
        double absSweep = Math.abs(sweep);
        IVec3d bTip = center.add(math.fromYaw(radius, baseYaw));
        IVec3d rTip = center.add(math.fromYaw(radius, rayYaw));

        if (edgeArc) {
            // Subtle radial spokes so the center stays readable without cluttering the outer curve
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(bTip.x(), bTip.z()), camera.worldToScreenY(bTip.x(), bTip.z()), dimCol, 1);
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(rTip.x(), rTip.z()), camera.worldToScreenY(rTip.x(), rTip.z()), dimCol, 1);

            if (absSweep > 0.5) {
                int arcSegs = Math.max(10, (int) Math.ceil(absSweep / 4.0));
                for (int i = 0; i < arcSegs; i++) {
                    float y0 = (float) (baseYaw + (sweep * i) / arcSegs);
                    float y1 = (float) (baseYaw + (sweep * (i + 1)) / arcSegs);
                    IVec3d p0 = center.add(math.fromYaw(radius, y0));
                    IVec3d p1 = center.add(math.fromYaw(radius, y1));
                    draw2d.drawLine(gg, camera.worldToScreenX(p0.x(), p0.z()), camera.worldToScreenY(p0.x(), p0.z()),
                            camera.worldToScreenX(p1.x(), p1.z()), camera.worldToScreenY(p1.x(), p1.z()), 0xCC000000, 4);
                    draw2d.drawLine(gg, camera.worldToScreenX(p0.x(), p0.z()), camera.worldToScreenY(p0.x(), p0.z()),
                            camera.worldToScreenX(p1.x(), p1.z()), camera.worldToScreenY(p1.x(), p1.z()), 0xFFFFEE88, 2);
                }
                float midYaw = (float) (baseYaw + sweep * 0.5);
                IVec3d pillPos = center.add(math.fromYaw(radius + 14.0 / camera.pixelsPerBlock(), midYaw));
                double arcLen = radius * Math.toRadians(absSweep);
                draw2d.drawDimensionPill(gg, font, pillPos, String.format("R%.1fm · Δ%.1f° · L%.1fm", radius, absSweep, arcLen), 0xFFFFEE88);
            } else {
                IVec3d pillPos = center.add(math.fromYaw(radius * 0.5, baseYaw));
                draw2d.drawDimensionPill(gg, font, pillPos, String.format("R%.1fm · Sweep arc", radius), col);
            }

            float tanOffset = sweep >= 0.0 ? 90f : -90f;
            draw2d.drawTangentArrow(gg, bTip, TrackNode.normalizeYaw(baseYaw + tanOffset), col);
            draw2d.drawTangentArrow(gg, rTip, TrackNode.normalizeYaw(rayYaw + tanOffset), 0xFFFFEE88);
        } else {
            // Swept arc between baseYaw and rayYaw (classic inner wedge)
            if (absSweep > 0.5) {
                int arcSegs = Math.max(8, (int) Math.ceil(absSweep / 5.0));
                double arcR = radius * 0.7;
                for (int i = 0; i < arcSegs; i++) {
                    float y0 = (float) (baseYaw + (sweep * i) / arcSegs);
                    float y1 = (float) (baseYaw + (sweep * (i + 1)) / arcSegs);
                    IVec3d p0 = center.add(math.fromYaw(arcR, y0));
                    IVec3d p1 = center.add(math.fromYaw(arcR, y1));
                    draw2d.drawLine(gg, camera.worldToScreenX(p0.x(), p0.z()), camera.worldToScreenY(p0.x(), p0.z()),
                            camera.worldToScreenX(p1.x(), p1.z()), camera.worldToScreenY(p1.x(), p1.z()), col, 2);
                }
                float midYaw = (float) (baseYaw + sweep * 0.5);
                IVec3d pillPos = center.add(math.fromYaw(arcR * 1.15, midYaw));
                draw2d.drawDimensionPill(gg, font, pillPos, String.format("Δ%.1f°  R%.1fm", absSweep, radius), col);
            } else {
                IVec3d pillPos = center.add(math.fromYaw(radius * 0.5, baseYaw));
                draw2d.drawDimensionPill(gg, font, pillPos, String.format("∠%.1f°  R%.1fm", baseYaw, radius), col);
            }

            // Base reference arm & measured arm
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(bTip.x(), bTip.z()), camera.worldToScreenY(bTip.x(), bTip.z()), 0xCC000000, 4);
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(bTip.x(), bTip.z()), camera.worldToScreenY(bTip.x(), bTip.z()), col, 2);
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(rTip.x(), rTip.z()), camera.worldToScreenY(rTip.x(), rTip.z()), 0xCC000000, 4);
            draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(rTip.x(), rTip.z()), camera.worldToScreenY(rTip.x(), rTip.z()), 0xFFFFEE88, 2);
        }

        // Draggable center & arm tip handles
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        int ibx = (int) Math.round(camera.worldToScreenX(bTip.x(), bTip.z())), iby = (int) Math.round(camera.worldToScreenY(bTip.x(), bTip.z()));
        int irx = (int) Math.round(camera.worldToScreenX(rTip.x(), rTip.z())), iry = (int) Math.round(camera.worldToScreenY(rTip.x(), rTip.z()));
        gg.fill(icx - 4, icy - 4, icx + 5, icy + 5, 0xFF000000);
        gg.fill(icx - 3, icy - 3, icx + 4, icy + 4, col);
        gg.fill(ibx - 4, iby - 4, ibx + 5, iby + 5, 0xFF000000);
        gg.fill(ibx - 3, iby - 3, ibx + 4, iby + 4, col);
        gg.fill(irx - 4, iry - 4, irx + 5, iry + 5, 0xFF000000);
        gg.fill(irx - 3, iry - 3, irx + 4, iry + 4, 0xFFFFEE88);
    }
}
