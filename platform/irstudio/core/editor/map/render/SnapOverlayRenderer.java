package irstudio.core.editor.map.render;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.TrackNode;

public final class SnapOverlayRenderer {
    private static final int COLOR_WELD = 0xFF44FF88;
    private static final int COLOR_NODE_SELECTED = 0xFF1AD9FF;

    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;
    private final TrackSnapEngine trackSnap;

    public SnapOverlayRenderer(IMathAdapter math, MapCamera camera, MapDraw2D draw2d, TrackSnapEngine trackSnap) {
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
        this.trackSnap = trackSnap;
    }

    public void drawSnapGuides(IGraphicsContext gg, IFont font, double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ) {
        if (trackSnap.alignGuideX != null || trackSnap.alignGuideZ != null) {
            int guideCol = 0xCCFF5577;
            if (trackSnap.alignGuideX != null) {
                double sx0 = camera.worldToScreenX(trackSnap.alignGuideX, viewMinZ);
                double sy0 = camera.worldToScreenY(trackSnap.alignGuideX, viewMinZ);
                double sx1 = camera.worldToScreenX(trackSnap.alignGuideX, viewMaxZ);
                double sy1 = camera.worldToScreenY(trackSnap.alignGuideX, viewMaxZ);
                draw2d.drawLine(gg, sx0, sy0, sx1, sy1, guideCol, 1);
                if (trackSnap.alignSourceX != null) {
                    int ax = (int) Math.round(camera.worldToScreenX(trackSnap.alignSourceX.x(), trackSnap.alignSourceX.z()));
                    int ay = (int) Math.round(camera.worldToScreenY(trackSnap.alignSourceX.x(), trackSnap.alignSourceX.z()));
                    gg.fill(ax - 3, ay - 3, ax + 4, ay + 4, guideCol);
                }
            }
            if (trackSnap.alignGuideZ != null) {
                double sx0 = camera.worldToScreenX(viewMinX, trackSnap.alignGuideZ);
                double sy0 = camera.worldToScreenY(viewMinX, trackSnap.alignGuideZ);
                double sx1 = camera.worldToScreenX(viewMaxX, trackSnap.alignGuideZ);
                double sy1 = camera.worldToScreenY(viewMaxX, trackSnap.alignGuideZ);
                draw2d.drawLine(gg, sx0, sy0, sx1, sy1, guideCol, 1);
                if (trackSnap.alignSourceZ != null) {
                    int az = (int) Math.round(camera.worldToScreenX(trackSnap.alignSourceZ.x(), trackSnap.alignSourceZ.z()));
                    int azy = (int) Math.round(camera.worldToScreenY(trackSnap.alignSourceZ.x(), trackSnap.alignSourceZ.z()));
                    gg.fill(az - 3, azy - 3, az + 4, azy + 4, guideCol);
                }
            }
        }
        if (trackSnap.guideAngleRayOrigin != null && trackSnap.guideAngleRayYaw != null) {
            double span = Math.max(viewMaxX - viewMinX, viewMaxZ - viewMinZ) * 1.5;
            IVec3d d = math.fromYaw(span, trackSnap.guideAngleRayYaw);
            IVec3d r0 = trackSnap.guideAngleRayOrigin.subtract(d);
            IVec3d r1 = trackSnap.guideAngleRayOrigin.add(d);
            draw2d.drawLine(gg,
                    camera.worldToScreenX(r0.x(), r0.z()), camera.worldToScreenY(r0.x(), r0.z()),
                    camera.worldToScreenX(r1.x(), r1.z()), camera.worldToScreenY(r1.x(), r1.z()),
                    0x8844E6B8, 1);
        }
        if (trackSnap.guideSnapPoint != null) {
            int spx = (int) Math.round(camera.worldToScreenX(trackSnap.guideSnapPoint.x(), trackSnap.guideSnapPoint.z()));
            int spy = (int) Math.round(camera.worldToScreenY(trackSnap.guideSnapPoint.x(), trackSnap.guideSnapPoint.z()));
            int spCol = "[TRACK]".equals(trackSnap.guideSnapLabel) ? 0xFF3CE0FF
                    : ("[GUIDE]".equals(trackSnap.guideSnapLabel) ? 0xFFFFEE88 : COLOR_WELD);
            gg.fill(spx - 5, spy - 5, spx + 6, spy + 6, 0xFF000000);
            gg.fill(spx - 4, spy - 4, spx + 5, spy + 5, spCol);
            gg.fill(spx - 2, spy - 2, spx + 3, spy + 3, 0xFF10141A);
            if (trackSnap.guideSnapLabel != null) {
                gg.drawString(font, trackSnap.guideSnapLabel, spx + 8, spy - 4, spCol, true);
            }
        } else if (trackSnap.guideSnapLabel != null && trackSnap.guideAngleRayOrigin != null && trackSnap.guideAngleRayYaw != null) {
            IVec3d lblPos = trackSnap.guideAngleRayOrigin.add(math.fromYaw(Math.max(3.0, 26.0 / camera.pixelsPerBlock()), trackSnap.guideAngleRayYaw));
            int lx = (int) Math.round(camera.worldToScreenX(lblPos.x(), lblPos.z()));
            int ly = (int) Math.round(camera.worldToScreenY(lblPos.x(), lblPos.z()));
            gg.drawString(font, trackSnap.guideSnapLabel, lx + 4, ly - 4, 0xFF88FFEE, true);
        }
    }

    public void drawNodeProtractorGuide(IGraphicsContext gg, IFont font, TrackNode selGuide, boolean showDimensions) {
        double cx = camera.worldToScreenX(selGuide.pos.x(), selGuide.pos.z());
        double cy = camera.worldToScreenY(selGuide.pos.x(), selGuide.pos.z());

        // Graduated extended tangent ruler
        int span;
        int tickStep;
        if (camera.pixelsPerBlock() >= 6.0) {
            span = 30; tickStep = 5;
        } else if (camera.pixelsPerBlock() >= 1.5) {
            span = 100; tickStep = 20;
        } else {
            span = 400; tickStep = 100;
        }
        IVec3d fwd = math.fromYaw(span, selGuide.yaw);
        IVec3d side = math.fromYaw(Math.max(0.4, 5.0 / camera.pixelsPerBlock()), TrackNode.normalizeYaw(selGuide.yaw + 90f));
        IVec3d pBack = selGuide.pos.subtract(fwd);
        IVec3d pFwd = selGuide.pos.add(fwd);
        draw2d.drawLine(gg,
                camera.worldToScreenX(pBack.x(), pBack.z()), camera.worldToScreenY(pBack.x(), pBack.z()),
                camera.worldToScreenX(pFwd.x(), pFwd.z()), camera.worldToScreenY(pFwd.x(), pFwd.z()),
                0x661AD9FF, 1);
        for (int tick = -span; tick <= span; tick += tickStep) {
            if (tick == 0) continue;
            IVec3d c = selGuide.pos.add(math.fromYaw(tick, selGuide.yaw));
            draw2d.drawLine(gg,
                    camera.worldToScreenX(c.x() - side.x(), c.z() - side.z()), camera.worldToScreenY(c.x() - side.x(), c.z() - side.z()),
                    camera.worldToScreenX(c.x() + side.x(), c.z() + side.z()), camera.worldToScreenY(c.x() + side.x(), c.z() + side.z()),
                    0x881AD9FF, 1);
            if (showDimensions && Math.abs(tick) % (tickStep * 2) == 0) {
                int lx = (int) Math.round(camera.worldToScreenX(c.x() + side.x() * 1.4, c.z() + side.z() * 1.4));
                int ly = (int) Math.round(camera.worldToScreenY(c.x() + side.x() * 1.4, c.z() + side.z() * 1.4));
                gg.drawString(font, Math.abs(tick) + "m", lx + 2, ly - 3, 0xAA88EEFF, false);
            }
        }

        if (!showDimensions) {
            return;
        }

        // 42px screen-space protractor ring with 15°/45° ticks & exact yaw readout
        double ringR = 42.0;
        int segs = 36;
        for (int i = 0; i < segs; i++) {
            double a0 = (i * 2.0 * Math.PI) / segs;
            double a1 = ((i + 1) * 2.0 * Math.PI) / segs;
            draw2d.drawLine(gg,
                    cx + Math.cos(a0) * ringR, cy + Math.sin(a0) * ringR,
                    cx + Math.cos(a1) * ringR, cy + Math.sin(a1) * ringR,
                    0x441AD9FF, 1);
        }
        for (int deg = 0; deg < 360; deg += 15) {
            IVec3d d = math.fromYaw(1.0, deg);
            double ux = camera.dirToScreenX(d.x(), d.z());
            double uy = camera.dirToScreenY(d.x(), d.z());
            boolean major = (deg % 45 == 0);
            double rIn = ringR - (major ? 6.0 : 3.0);
            draw2d.drawLine(gg,
                    cx + ux * rIn, cy + uy * rIn,
                    cx + ux * ringR, cy + uy * ringR,
                    major ? 0xAA1AD9FF : 0x551AD9FF, 1);
        }
        IVec3d hDir = math.fromYaw(1.0, selGuide.yaw);
        double hx = camera.dirToScreenX(hDir.x(), hDir.z());
        double hy = camera.dirToScreenY(hDir.x(), hDir.z());
        draw2d.drawLine(gg, cx, cy, cx + hx * (ringR + 8.0), cy + hy * (ringR + 8.0), 0xDD1AD9FF, 2);
        String yawTxt = String.format("%.1f°", selGuide.yaw);
        int yw = font.width(yawTxt);
        int lx = (int) Math.round(cx + hx * (ringR + 18.0)) - yw / 2;
        int ly = (int) Math.round(cy + hy * (ringR + 18.0)) - 4;
        gg.fill(lx - 2, ly - 1, lx + yw + 2, ly + 9, 0xCC10141A);
        gg.drawString(font, yawTxt, lx, ly, COLOR_NODE_SELECTED, false);
    }
}
