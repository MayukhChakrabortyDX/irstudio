package irstudio.core.editor.map.render;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.MapGeometryCache;
import irstudio.core.editor.map.math.TrackCurveMath;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class TrackLayerRenderer {
    private static final int COLOR_CROSSING = 0xFFFFC833;
    private static final int COLOR_RUBBER_BAND = 0xDDFFE066;

    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;
    private final MapGeometryCache geomCache;

    public TrackLayerRenderer(IMathAdapter math, MapCamera camera, MapDraw2D draw2d, MapGeometryCache geomCache) {
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
        this.geomCache = geomCache;
    }

    public void drawEdgesAndDimensions(
            IGraphicsContext gg, IFont font, TrackGraphSession session, TrackEdge hoveredEdge,
            double cullMinX, double cullMaxX, double cullMinZ, double cullMaxZ,
            double gauge, double gaugeScale, int screenWidth, int mapTop, int mapBottom,
            boolean showDimensions
    ) {
        double tieHalf = gauge * 0.875;

        for (MapGeometryCache.CachedEdge ce : geomCache.edges()) {
            if (ce.maxX() < cullMinX || ce.minX() > cullMaxX || ce.maxZ() < cullMinZ || ce.minZ() > cullMaxZ) {
                continue;
            }
            TrackEdge edge = ce.edge();
            int hlThick = camera.pixelsPerBlock() >= 2.5
                    ? Math.max(4, (int) Math.round(camera.pixelsPerBlock() * 0.45))
                    : 6;
            if (hoveredEdge != null && hoveredEdge.id == edge.id) {
                draw2d.drawPoly(gg, ce.pts(), 0x77FFFFFF, hlThick);
            }
            if (session.hasMultiSelection() && session.isNodeSelected(edge.nodeAId) && session.isNodeSelected(edge.nodeBId)) {
                draw2d.drawPoly(gg, ce.pts(), 0x551AD9FF, hlThick);
            }
            if (camera.pixelsPerBlock() >= 6.0) {
                // Tier 1: Full realistic gauge rails, clearance bed, sleepers, centerline
                if (session.getGradeMode() != TrackGraphSession.GradeMode.OFF) {
                    int bandThick = Math.max(8, (int) Math.round(camera.pixelsPerBlock() * (tieHalf * 2.0 + 2.0)));
                    draw2d.drawPoly(gg, ce.pts(), 0x2855CC66, bandThick);
                }
                draw2d.drawPoly(gg, ce.leftBed(), 0x7714181E, 1);
                draw2d.drawPoly(gg, ce.rightBed(), 0x7714181E, 1);
                drawSleepers(gg, ce.pts(), tieHalf, gaugeScale, screenWidth, mapTop, mapBottom);
                int railThick = Math.max(1, (int) Math.round(camera.pixelsPerBlock() * 0.11));
                draw2d.drawPoly(gg, ce.leftRail(), 0xCC000000, railThick + 2);
                draw2d.drawPoly(gg, ce.rightRail(), 0xCC000000, railThick + 2);
                draw2d.drawPoly(gg, ce.leftRail(), ce.railColor(), railThick);
                draw2d.drawPoly(gg, ce.rightRail(), ce.railColor(), railThick);
                draw2d.drawPoly(gg, ce.pts(), 0x44FFFFFF, 1);
            } else if (camera.pixelsPerBlock() >= 2.5) {
                // Tier 2: Dual rails with dark outline (no sleepers/bed/centerline)
                if (session.getGradeMode() != TrackGraphSession.GradeMode.OFF) {
                    int bandThick = Math.max(6, (int) Math.round(camera.pixelsPerBlock() * (tieHalf * 2.0 + 2.0)));
                    draw2d.drawPoly(gg, ce.pts(), 0x2855CC66, bandThick);
                }
                int railThick = Math.max(1, (int) Math.round(camera.pixelsPerBlock() * 0.14));
                draw2d.drawPoly(gg, ce.leftRail(), 0xCC000000, railThick + 2);
                draw2d.drawPoly(gg, ce.rightRail(), 0xCC000000, railThick + 2);
                draw2d.drawPoly(gg, ce.leftRail(), ce.railColor(), railThick);
                draw2d.drawPoly(gg, ce.rightRail(), ce.railColor(), railThick);
            } else if (camera.pixelsPerBlock() >= 0.8) {
                // Tier 3: Macro corridor stroke
                draw2d.drawPoly(gg, ce.pts(), 0xCC000000, 5);
                draw2d.drawPoly(gg, ce.pts(), ce.railColor(), 3);
            } else {
                // Tier 4: Strategic schematic stroke
                draw2d.drawPoly(gg, ce.pts(), 0xCC000000, 4);
                draw2d.drawPoly(gg, ce.pts(), ce.railColor(), 2);
            }
        }

        // CAD per-edge dimensions (length + min curve radius + grade %) — cached & viewport-culled
        if (showDimensions && camera.pixelsPerBlock() >= 6.5) {
            for (MapGeometryCache.CachedEdge ce : geomCache.edges()) {
                if (ce.maxX() < cullMinX || ce.minX() > cullMaxX || ce.maxZ() < cullMinZ || ce.minZ() > cullMaxZ) {
                    continue;
                }
                TrackCurveMath.CurveMetrics m = ce.metrics();
                String text;
                int textCol = 0xFFEAF2FA;
                if (ce.edge().kind != TrackEdge.EdgeKind.STRAIGHT && m.minRadius() < 500.0) {
                    text = String.format("%.1fm R%.0f", m.arcLength(), m.minRadius());
                    if (m.minRadius() < 12.0) {
                        textCol = 0xFFFFB84D;
                    }
                } else {
                    text = String.format("%.1fm", m.arcLength());
                }
                TrackNode ea = session.getNode(ce.edge().nodeAId);
                TrackNode eb = session.getNode(ce.edge().nodeBId);
                if (ea != null && eb != null && Math.abs(eb.pos.y() - ea.pos.y()) >= 0.25 && m.arcLength() >= 1.0) {
                    double gradePct = ((eb.pos.y() - ea.pos.y()) / m.arcLength()) * 100.0;
                    text += String.format(" %+.1f%%", gradePct);
                    if (Math.abs(gradePct) > 4.5) {
                        textCol = 0xFFFF6666;
                    } else if (Math.abs(gradePct) > 2.5) {
                        textCol = 0xFFFFB84D;
                    }
                }
                draw2d.drawDimensionPill(gg, font, m.midPoint(), text, textCol);
            }
        }

        // Cached crossing intersection diamonds (viewport-culled & zoom LOD)
        if (camera.pixelsPerBlock() >= 0.8) {
            for (IVec3d inter : geomCache.crossings()) {
                if (inter.x() < cullMinX || inter.x() > cullMaxX || inter.z() < cullMinZ || inter.z() > cullMaxZ) {
                    continue;
                }
                int ix = (int) Math.round(camera.worldToScreenX(inter.x(), inter.z()));
                int iz = (int) Math.round(camera.worldToScreenY(inter.x(), inter.z()));
                if (camera.pixelsPerBlock() >= 2.5) {
                    gg.fill(ix - 5, iz - 1, ix + 6, iz + 2, 0xFF000000);
                    gg.fill(ix - 1, iz - 5, ix + 2, iz + 6, 0xFF000000);
                    gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, COLOR_CROSSING);
                } else {
                    gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, 0xFF000000);
                    gg.fill(ix - 2, iz - 2, ix + 3, iz + 3, COLOR_CROSSING);
                }
            }
        }
    }

    public void drawConflictMarkers(IGraphicsContext gg, IFont font, TrackGraphSession session,
                             double cullMinX, double cullMaxX, double cullMinZ, double cullMaxZ) {
        for (IVec3i conflict : session.getConflictOrigins()) {
            if (conflict.x() + 0.5 < cullMinX || conflict.x() + 0.5 > cullMaxX
                    || conflict.z() + 0.5 < cullMinZ || conflict.z() + 0.5 > cullMaxZ) {
                continue;
            }
            int cx = (int) Math.round(camera.worldToScreenX(conflict.x() + 0.5, conflict.z() + 0.5));
            int cz = (int) Math.round(camera.worldToScreenY(conflict.x() + 0.5, conflict.z() + 0.5));
            int r = Math.max(8, (int) Math.round(camera.pixelsPerBlock() * 0.65));
            gg.fill(cx - r, cz - r, cx + r + 1, cz + r + 1, 0x66FF2222);
            gg.fill(cx - r, cz - r, cx + r + 1, cz - r + 1, 0xFFFF4444);
            gg.fill(cx - r, cz + r, cx + r + 1, cz + r + 1, 0xFFFF4444);
            gg.fill(cx - r, cz - r, cx - r + 1, cz + r + 1, 0xFFFF4444);
            gg.fill(cx + r, cz - r, cx + r + 1, cz + r + 1, 0xFFFF4444);
            gg.drawString(font, "[ORIGIN OVERLAP]", cx + r + 4, cz - 4, 0xFFFF6666, true);
        }
        IVec3i blocked = session.getLastBlockedOrigin();
        if (blocked != null
                && blocked.x() + 0.5 >= cullMinX && blocked.x() + 0.5 <= cullMaxX
                && blocked.z() + 0.5 >= cullMinZ && blocked.z() + 0.5 <= cullMaxZ) {
            int bx = (int) Math.round(camera.worldToScreenX(blocked.x() + 0.5, blocked.z() + 0.5));
            int bz = (int) Math.round(camera.worldToScreenY(blocked.x() + 0.5, blocked.z() + 0.5));
            int r = Math.max(9, (int) Math.round(camera.pixelsPerBlock() * 0.7));
            int fillCol = ((System.currentTimeMillis() / 350L) & 1L) == 0L ? 0x88FF2222 : 0x55CC1111;
            gg.fill(bx - r, bz - r, bx + r + 1, bz + r + 1, fillCol);
            gg.fill(bx - r, bz - r, bx + r + 1, bz - r + 1, 0xFFFF4444);
            gg.fill(bx - r, bz + r, bx + r + 1, bz + r + 1, 0xFFFF4444);
            gg.fill(bx - r, bz - r, bx - r + 1, bz + r + 1, 0xFFFF4444);
            gg.fill(bx + r, bz - r, bx + r + 1, bz + r + 1, 0xFFFF4444);
            gg.drawString(font, "[BLOCKED — FIX & RETRY]", bx + r + 4, bz - 4, 0xFFFF6666, true);
        }
        Set<Integer> overloadedNodes = session.getOverloadedSwitchNodes();
        for (int ovId : overloadedNodes) {
            TrackNode ov = session.getNode(ovId);
            if (ov == null || ov.pos.x() < cullMinX || ov.pos.x() > cullMaxX
                    || ov.pos.z() < cullMinZ || ov.pos.z() > cullMaxZ) {
                continue;
            }
            int ox = (int) Math.round(camera.worldToScreenX(ov.pos.x(), ov.pos.z()));
            int oz = (int) Math.round(camera.worldToScreenY(ov.pos.x(), ov.pos.z()));
            int r = 9;
            gg.fill(ox - r, oz - r, ox + r + 1, oz + r + 1, 0x44FF9900);
            gg.fill(ox - r, oz - r, ox + r + 1, oz - r + 1, 0xFFFFAA00);
            gg.fill(ox - r, oz + r, ox + r + 1, oz + r + 1, 0xFFFFAA00);
            gg.fill(ox - r, oz - r, ox - r + 1, oz + r + 1, 0xFFFFAA00);
            gg.fill(ox + r, oz - r, ox + r + 1, oz + r + 1, 0xFFFFAA00);
            gg.drawString(font, "[3-WAY LIMIT]", ox + r + 4, oz - 12, 0xFFFFB84D, true);
        }
    }

    public void drawRealisticTrack(
            IGraphicsContext gg, List<IVec3d> pts, int railColor,
            double gauge, double gaugeScale, int screenWidth, int mapTop, int mapBottom, boolean ghost
    ) {
        int n = pts.size();
        if (n < 2) {
            return;
        }
        if (ghost && camera.pixelsPerBlock() < 2.5) {
            draw2d.drawPoly(gg, pts, 0xCC000000, 5);
            draw2d.drawPoly(gg, pts, railColor, 3);
            return;
        }
        double railHalf = gauge * 0.5;
        double tieHalf = gauge * 0.875;

        List<IVec3d> leftRail = new ArrayList<>(n);
        List<IVec3d> rightRail = new ArrayList<>(n);
        List<IVec3d> leftBed = new ArrayList<>(n);
        List<IVec3d> rightBed = new ArrayList<>(n);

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
        }

        // 1. Clearance corridor edges
        int bedCol = ghost ? 0x55FFE066 : 0x7714181E;
        draw2d.drawPoly(gg, leftBed, bedCol, 1);
        draw2d.drawPoly(gg, rightBed, bedCol, 1);

        // 2. Crossties (sleepers) spaced by gauge scale
        if (!ghost && camera.pixelsPerBlock() >= 5.5) {
            drawSleepers(gg, pts, tieHalf, gaugeScale, screenWidth, mapTop, mapBottom);
        }

        // 3. Dual rails with dark outline
        int railThick = Math.max(1, (int) Math.round(camera.pixelsPerBlock() * 0.11));
        int outlineCol = ghost ? 0x88000000 : 0xCC000000;
        draw2d.drawPoly(gg, leftRail, outlineCol, railThick + 2);
        draw2d.drawPoly(gg, rightRail, outlineCol, railThick + 2);
        draw2d.drawPoly(gg, leftRail, railColor, railThick);
        draw2d.drawPoly(gg, rightRail, railColor, railThick);

        // 4. Faint centerline
        draw2d.drawPoly(gg, pts, ghost ? 0x44FFE066 : 0x44FFFFFF, 1);
    }

    private void drawSleepers(IGraphicsContext gg, List<IVec3d> pts, double tieHalf, double gaugeScale,
                              int screenWidth, int mapTop, int mapBottom) {
        int n = pts.size();
        double tieStep = Math.max(0.65, 0.55 * gaugeScale);
        double nextTieDist = tieStep * 0.5;
        double walked = 0.0;
        int tieThick = Math.max(1, (int) Math.round(camera.pixelsPerBlock() * 0.16));
        int tieColor = 0xFF5A3E28;

        for (int i = 0; i < n - 1; i++) {
            IVec3d a = pts.get(i);
            IVec3d b = pts.get(i + 1);
            double segDx = b.x() - a.x();
            double segDz = b.z() - a.z();
            double segLen = Math.hypot(segDx, segDz);
            if (segLen < 1e-5) {
                continue;
            }
            double nx = -segDz / segLen;
            double nz = segDx / segLen;

            while (nextTieDist <= walked + segLen) {
                double frac = (nextTieDist - walked) / segLen;
                double cx = a.x() + segDx * frac;
                double cz = a.z() + segDz * frac;
                double scx = camera.worldToScreenX(cx, cz);
                double scy = camera.worldToScreenY(cx, cz);
                if (scx >= -40 && scx <= screenWidth + 40 && scy >= mapTop - 40 && scy <= mapBottom + 40) {
                    double lx = camera.worldToScreenX(cx + nx * tieHalf, cz + nz * tieHalf);
                    double ly = camera.worldToScreenY(cx + nx * tieHalf, cz + nz * tieHalf);
                    double rx = camera.worldToScreenX(cx - nx * tieHalf, cz - nz * tieHalf);
                    double ry = camera.worldToScreenY(cx - nx * tieHalf, cz - nz * tieHalf);
                    draw2d.drawLine(gg, lx, ly, rx, ry, tieColor, tieThick);
                }
                nextTieDist += tieStep;
            }
            walked += segLen;
        }
    }

    public void drawTrackSpacingGuide(IGraphicsContext gg, IFont font, TrackGraphSession session, IVec3d activePos, int excludeNodeId, double gauge) {
        IVec3d bestProj = null;
        double bestDist = 20.0;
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
            double t = ((activePos.x() - a.pos.x()) * abx + (activePos.z() - a.pos.z()) * abz) / lenSq;
            if (t < 0.0 || t > 1.0) {
                continue;
            }
            double px = a.pos.x() + abx * t;
            double pz = a.pos.z() + abz * t;
            double d = Math.hypot(activePos.x() - px, activePos.z() - pz);
            if (d > 0.25 && d < bestDist) {
                bestDist = d;
                bestProj = math.vec3d(px, a.pos.y(), pz);
            }
        }
        if (bestProj == null) {
            return;
        }
        int col = bestDist < gauge * 1.9 ? 0xFFFF6666 : 0xFF66FF99;
        draw2d.drawLine(gg,
                camera.worldToScreenX(activePos.x(), activePos.z()), camera.worldToScreenY(activePos.x(), activePos.z()),
                camera.worldToScreenX(bestProj.x(), bestProj.z()), camera.worldToScreenY(bestProj.x(), bestProj.z()),
                col, 1);
        IVec3d mid = math.vec3d((activePos.x() + bestProj.x()) * 0.5, activePos.y(), (activePos.z() + bestProj.z()) * 0.5);
        draw2d.drawDimensionPill(gg, font, mid, String.format("Δ %.1fm", bestDist), col);
    }

    public void drawArcRadiusGuide(IGraphicsContext gg, IFont font, TrackGraphSession.ArcSolution arc, IVec3d startPos, IVec3d endPos) {
        IVec3d center = arc.center();
        if (center == null) {
            return;
        }
        double cx = camera.worldToScreenX(center.x(), center.z());
        double cy = camera.worldToScreenY(center.x(), center.z());
        draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(startPos.x(), startPos.z()), camera.worldToScreenY(startPos.x(), startPos.z()), 0x77FFE066, 1);
        draw2d.drawLine(gg, cx, cy, camera.worldToScreenX(endPos.x(), endPos.z()), camera.worldToScreenY(endPos.x(), endPos.z()), 0x77FFE066, 1);
        int icx = (int) Math.round(cx);
        int icy = (int) Math.round(cy);
        gg.fill(icx - 4, icy, icx + 5, icy + 1, 0xDDFFE066);
        gg.fill(icx, icy - 4, icx + 1, icy + 5, 0xDDFFE066);
        draw2d.drawDimensionPill(gg, font, center, String.format("R%.0fm", arc.radius()), COLOR_RUBBER_BAND);
    }
}
