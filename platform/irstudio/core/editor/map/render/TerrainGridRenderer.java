package irstudio.core.editor.map.render;

import irstudio.core.editor.map.MapCamera;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;

public final class TerrainGridRenderer {
    private static final int COLOR_GRID_BLOCK = 0x22FFFFFF;
    private static final int COLOR_GRID_CHUNK = 0x5588AACC;

    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapDraw2D draw2d;

    public TerrainGridRenderer(IMathAdapter math, MapCamera camera, MapDraw2D draw2d) {
        this.math = math;
        this.camera = camera;
        this.draw2d = draw2d;
    }

    public void drawTerrainTiles(GuiGraphics gg, MapRegionCache regionCache, int refTrackY,
                          double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ) {
        regionCache.setReferenceY(refTrackY);
        regionCache.pumpViewport(viewMinX, viewMaxX, viewMinZ, viewMaxZ, 8);

        int minRX = Math.floorDiv((int) Math.floor(viewMinX), MapRegionCache.REGION_SIZE);
        int maxRX = Math.floorDiv((int) Math.ceil(viewMaxX), MapRegionCache.REGION_SIZE);
        int minRZ = Math.floorDiv((int) Math.floor(viewMinZ), MapRegionCache.REGION_SIZE);
        int maxRZ = Math.floorDiv((int) Math.ceil(viewMaxZ), MapRegionCache.REGION_SIZE);

        gg.flush();
        Matrix4f mat = gg.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        for (int rz = minRZ; rz <= maxRZ; rz++) {
            for (int rx = minRX; rx <= maxRX; rx++) {
                MapRegionCache.RegionTile tile = regionCache.getLoadedTile(rx, rz);
                if (tile == null || tile.textureId == null) {
                    continue;
                }
                float x00 = (float) camera.worldToScreenX(tile.minX, tile.minZ);
                float y00 = (float) camera.worldToScreenY(tile.minX, tile.minZ);
                float x01 = (float) camera.worldToScreenX(tile.minX, tile.minZ + MapRegionCache.REGION_SIZE);
                float y01 = (float) camera.worldToScreenY(tile.minX, tile.minZ + MapRegionCache.REGION_SIZE);
                float x11 = (float) camera.worldToScreenX(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ + MapRegionCache.REGION_SIZE);
                float y11 = (float) camera.worldToScreenY(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ + MapRegionCache.REGION_SIZE);
                float x10 = (float) camera.worldToScreenX(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ);
                float y10 = (float) camera.worldToScreenY(tile.minX + MapRegionCache.REGION_SIZE, tile.minZ);

                tile.setSmoothFilter(camera.pixelsPerBlock() < 1.0);
                RenderSystem.setShaderTexture(0, tile.textureId);
                BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
                buf.addVertex(mat, x00, y00, 0f).setUv(0f, 0f);
                buf.addVertex(mat, x01, y01, 0f).setUv(0f, 1f);
                buf.addVertex(mat, x11, y11, 0f).setUv(1f, 1f);
                buf.addVertex(mat, x10, y10, 0f).setUv(1f, 0f);
                BufferUploader.drawWithShader(buf.buildOrThrow());
            }
        }
        RenderSystem.enableCull();
    }

    public void drawAdaptiveGrid(GuiGraphics gg, int screenWidth, int mapTop, int mapBottom,
                          double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ) {
        int minWX = (int) Math.floor(viewMinX) - 1;
        int maxWX = (int) Math.ceil(viewMaxX) + 1;
        int minWZ = (int) Math.floor(viewMinZ) - 1;
        int maxWZ = (int) Math.ceil(viewMaxZ) + 1;

        boolean xIsVertical = camera.isXHorizontal();
        int minorStep;
        int majorStep;
        int minorCol;
        int majorCol;
        if (camera.pixelsPerBlock() >= 8.0) {
            minorStep = 1;
            majorStep = 16;
            minorCol = COLOR_GRID_BLOCK;
            majorCol = COLOR_GRID_CHUNK;
        } else if (camera.pixelsPerBlock() >= 2.0) {
            minorStep = 16;
            majorStep = 64;
            minorCol = 0x3388AACC;
            majorCol = COLOR_GRID_CHUNK;
        } else if (camera.pixelsPerBlock() >= 0.6) {
            minorStep = 64;
            majorStep = 256;
            minorCol = 0x2E88AACC;
            majorCol = 0x6699CCEE;
        } else {
            minorStep = 256;
            majorStep = 1024;
            minorCol = 0x3388AACC;
            majorCol = 0x77AADDFF;
        }
        int startWX = Math.floorDiv(minWX, minorStep) * minorStep;
        for (int wx = startWX; wx <= maxWX; wx += minorStep) {
            int col = (Math.floorMod(wx, majorStep) == 0) ? majorCol : minorCol;
            if (xIsVertical) {
                int sx = (int) Math.round(camera.worldToScreenX(wx, camera.centerZ()));
                gg.fill(sx, mapTop, sx + 1, mapBottom, col);
            } else {
                int sy = (int) Math.round(camera.worldToScreenY(wx, camera.centerZ()));
                gg.fill(0, sy, screenWidth, sy + 1, col);
            }
        }
        int startWZ = Math.floorDiv(minWZ, minorStep) * minorStep;
        for (int wz = startWZ; wz <= maxWZ; wz += minorStep) {
            int col = (Math.floorMod(wz, majorStep) == 0) ? majorCol : minorCol;
            if (xIsVertical) {
                int sy = (int) Math.round(camera.worldToScreenY(camera.centerX(), wz));
                gg.fill(0, sy, screenWidth, sy + 1, col);
            } else {
                int sx = (int) Math.round(camera.worldToScreenX(camera.centerX(), wz));
                gg.fill(sx, mapTop, sx + 1, mapBottom, col);
            }
        }
    }

    public void drawRulers(GuiGraphics gg, Font font, int screenWidth, int mapTop, int mapBottom, int rulerSize,
                    double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ,
                    double hoverWX, double hoverWZ, TrackGraphSession session) {
        boolean xIsHoriz = camera.isXHorizontal();
        int bgCol = 0xDD10141A;
        int tickCol = 0x88AAB8CC;
        int labelCol = 0xFFD0DCE8;

        gg.fill(rulerSize, mapTop, screenWidth, mapTop + rulerSize, bgCol);
        gg.fill(0, mapTop + rulerSize, rulerSize, mapBottom, bgCol);
        gg.fill(0, mapTop, rulerSize, mapTop + rulerSize, 0xEE18202B);
        gg.fill(rulerSize, mapTop + rulerSize, screenWidth, mapTop + rulerSize + 1, 0xFF3A4656);
        gg.fill(rulerSize, mapTop + rulerSize, rulerSize + 1, mapBottom, 0xFF3A4656);

        String corner = xIsHoriz ? "XZ" : "ZX";
        gg.drawString(font, corner, 1, mapTop + 2, 0xFF88AACC, false);

        int majorStep;
        int minorStep;
        if (camera.pixelsPerBlock() >= 12.0) {
            majorStep = 5; minorStep = 1;
        } else if (camera.pixelsPerBlock() >= 5.0) {
            majorStep = 10; minorStep = 2;
        } else if (camera.pixelsPerBlock() >= 2.0) {
            majorStep = 25; minorStep = 5;
        } else if (camera.pixelsPerBlock() >= 0.8) {
            majorStep = 100; minorStep = 20;
        } else {
            majorStep = 250; minorStep = 50;
        }

        // Selection span bars on top and left rulers
        if (!session.getSelectedNodeIds().isEmpty()) {
            double hMin = Double.POSITIVE_INFINITY, hMax = Double.NEGATIVE_INFINITY;
            double vMin = Double.POSITIVE_INFINITY, vMax = Double.NEGATIVE_INFINITY;
            for (int id : session.getSelectedNodeIds()) {
                TrackNode n = session.getNode(id);
                if (n == null) continue;
                double sx = camera.worldToScreenX(n.pos.x(), n.pos.z());
                double sy = camera.worldToScreenY(n.pos.x(), n.pos.z());
                hMin = Math.min(hMin, sx);
                hMax = Math.max(hMax, sx);
                vMin = Math.min(vMin, sy);
                vMax = Math.max(vMax, sy);
            }
            if (!Double.isInfinite(hMin)) {
                int x0 = Math.max(rulerSize, (int) Math.floor(hMin));
                int x1 = Math.min(screenWidth, (int) Math.ceil(hMax) + 1);
                if (x1 > x0) {
                    gg.fill(x0, mapTop + rulerSize - 2, x1, mapTop + rulerSize, 0xAA1AD9FF);
                }
                int y0 = Math.max(mapTop + rulerSize, (int) Math.floor(vMin));
                int y1 = Math.min(mapBottom, (int) Math.ceil(vMax) + 1);
                if (y1 > y0) {
                    gg.fill(rulerSize - 2, y0, rulerSize, y1, 0xAA1AD9FF);
                }
            }
        }

        // Horizontal (top) ruler ticks & labels
        double hWorldMin = xIsHoriz ? viewMinX : viewMinZ;
        double hWorldMax = xIsHoriz ? viewMaxX : viewMaxZ;
        int hStart = Math.floorDiv((int) Math.floor(hWorldMin), minorStep) * minorStep;
        int hEnd = (int) Math.ceil(hWorldMax);
        for (int w = hStart; w <= hEnd; w += minorStep) {
            int sx = (int) Math.round(xIsHoriz ? camera.worldToScreenX(w, camera.centerZ()) : camera.worldToScreenX(camera.centerX(), w));
            if (sx < rulerSize || sx >= screenWidth) continue;
            boolean isMajor = (Math.floorMod(w, majorStep) == 0);
            gg.fill(sx, mapTop + (isMajor ? 2 : rulerSize - 4), sx + 1, mapTop + rulerSize, isMajor ? 0xFFD0DCE8 : tickCol);
            if (isMajor) {
                String lbl = formatRulerCoord(w);
                int tw = font.width(lbl);
                if (sx + 2 + tw < screenWidth - 2) {
                    gg.drawString(font, lbl, sx + 2, mapTop + 2, labelCol, false);
                }
            }
        }

        // Vertical (left) ruler ticks & labels
        double vWorldMin = xIsHoriz ? viewMinZ : viewMinX;
        double vWorldMax = xIsHoriz ? viewMaxZ : viewMaxX;
        int vStart = Math.floorDiv((int) Math.floor(vWorldMin), minorStep) * minorStep;
        int vEnd = (int) Math.ceil(vWorldMax);
        for (int w = vStart; w <= vEnd; w += minorStep) {
            int sy = (int) Math.round(xIsHoriz ? camera.worldToScreenY(camera.centerX(), w) : camera.worldToScreenY(w, camera.centerZ()));
            if (sy < mapTop + rulerSize || sy >= mapBottom) continue;
            boolean isMajor = (Math.floorMod(w, majorStep) == 0);
            gg.fill(isMajor ? 2 : rulerSize - 4, sy, rulerSize, sy + 1, isMajor ? 0xFFD0DCE8 : tickCol);
            if (isMajor && sy + 10 < mapBottom - 26) {
                String lbl = formatRulerCoord(w);
                int tw = font.width(lbl);
                gg.fill(rulerSize + 2, sy - 4, rulerSize + 4 + tw, sy + 5, 0xAA10141A);
                gg.drawString(font, lbl, rulerSize + 3, sy - 3, labelCol, false);
            }
        }

        // Live cursor ticks
        int csx = (int) Math.round(camera.worldToScreenX(hoverWX, hoverWZ));
        int csy = (int) Math.round(camera.worldToScreenY(hoverWX, hoverWZ));
        if (csx >= rulerSize && csx < screenWidth) {
            gg.fill(csx, mapTop, csx + 1, mapTop + rulerSize, 0xFF1AD9FF);
        }
        if (csy >= mapTop + rulerSize && csy < mapBottom) {
            gg.fill(0, csy, rulerSize, csy + 1, 0xFF1AD9FF);
        }
    }

    private static String formatRulerCoord(int v) {
        if (Math.abs(v) >= 1000 && v % 1000 == 0) {
            return (v / 1000) + "k";
        }
        if (Math.abs(v) >= 1000 && v % 500 == 0) {
            return String.format("%.1fk", v / 1000.0);
        }
        return String.valueOf(v);
    }

    public void drawCompass(GuiGraphics gg, Font font, int screenWidth, int mapTop, int mapBottom,
                     boolean showDimensions, int rulerSize) {
        int midX = screenWidth / 2;
        int midY = (mapTop + mapBottom) / 2;
        int topOff = showDimensions ? rulerSize + 10 : 10;
        int leftOff = showDimensions ? rulerSize + 12 : 12;
        drawCompassBadge(gg, font, MapCamera.DIRS[camera.quarterTurns()], midX, mapTop + topOff);
        drawCompassBadge(gg, font, MapCamera.DIRS[(camera.quarterTurns() + 1) & 3], screenWidth - 12, midY);
        drawCompassBadge(gg, font, MapCamera.DIRS[(camera.quarterTurns() + 2) & 3], midX, mapBottom - 10);
        drawCompassBadge(gg, font, MapCamera.DIRS[(camera.quarterTurns() + 3) & 3], leftOff, midY);
    }

    private void drawCompassBadge(GuiGraphics gg, Font font, String dir, int cx, int cy) {
        gg.fill(cx - 7, cy - 6, cx + 7, cy + 7, 0xCC10141A);
        int col = "N".equals(dir) ? 0xFFFF5555 : 0xFFE8F0FA;
        int tw = font.width(dir);
        gg.drawString(font, dir, cx - tw / 2, cy - 3, col, false);
    }

    public void drawCutFillLegend(GuiGraphics gg, Font font, int screenWidth, int mapBottom, int refY,
                           boolean guideCardVisible, int guideCardY0) {
        String txt = "Ref Y:" + (refY - 1) + "  CUT  LVL  FILL";
        int w = font.width(txt) + 34;
        int x0 = screenWidth - w - 8;
        int y0 = guideCardVisible ? (guideCardY0 - 17) : (mapBottom - 20);
        StudioGuiChrome.drawMcSlot(gg, x0, y0, w, 13);
        int cx = x0 + 4;
        String p1 = "Ref Y:" + (refY - 1) + " ";
        gg.drawString(font, p1, cx, y0 + 3, 0xFFEAF2FA, false);
        cx += font.width(p1) + 2;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFFE13237);
        cx += 8;
        gg.drawString(font, "CUT", cx, y0 + 3, 0xFFFF9988, false);
        cx += font.width("CUT") + 5;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFF38DC6E);
        cx += 8;
        gg.drawString(font, "LVL", cx, y0 + 3, 0xFF88FFAA, false);
        cx += font.width("LVL") + 5;
        gg.fill(cx, y0 + 3, cx + 6, y0 + 9, 0xFF2D7DF5);
        cx += 8;
        gg.drawString(font, "FILL", cx, y0 + 3, 0xFF88CCFF, false);
    }

    public void drawScaleBar(GuiGraphics gg, Font font, int botTop, int bottomToolsX0, double gauge) {
        int maxW = bottomToolsX0 - 14;
        if (maxW < 60) {
            return;
        }
        int[] candidates = {2, 5, 10, 20, 50, 100, 200, 500, 1000, 2000};
        int chosen = 10;
        double bestDiff = Double.MAX_VALUE;
        for (int c : candidates) {
            double diff = Math.abs(c * camera.pixelsPerBlock() - 68.0);
            if (diff < bestDiff) {
                bestDiff = diff;
                chosen = c;
            }
        }
        int barPx = Math.max(16, Math.min(Math.max(16, maxW - 12), (int) Math.round(chosen * camera.pixelsPerBlock())));
        String distStr = chosen >= 1000 ? (chosen / 1000) + "km" : chosen + "m";
        String zoomStr = camera.pixelsPerBlock() >= 1.0
                ? String.format("%.1f px/m", camera.pixelsPerBlock())
                : String.format("%.2f px/m", camera.pixelsPerBlock());
        String label = String.format("%s · %s · %.2fm", distStr, zoomStr, gauge);
        if (font.width(label) + 12 > maxW) {
            label = String.format("%s · %s", distStr, zoomStr);
        }
        if (font.width(label) + 12 > maxW) {
            label = distStr;
        }
        int tw = font.width(label);
        int boxW = Math.min(maxW, Math.max(barPx, tw) + 12);
        int x0 = 6;
        int y0 = botTop + 3;

        StudioGuiChrome.drawMcSlot(gg, x0, y0, boxW, 20);
        int bx = x0 + 6;
        int by = y0 + 3;
        gg.fill(bx, by + 2, bx + barPx, by + 3, 0xFFEAF2FA);
        gg.fill(bx, by, bx + 1, by + 5, 0xFFEAF2FA);
        gg.fill(bx + barPx - 1, by, bx + barPx, by + 5, 0xFFEAF2FA);
        gg.drawString(font, label, bx, by + 6, 0xFFD8D8D8, false);
    }

    public void drawPlayerMarker(GuiGraphics gg, Font font) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        double px = camera.worldToScreenX(mc.player.getX(), mc.player.getZ());
        double pz = camera.worldToScreenY(mc.player.getX(), mc.player.getZ());
        float pYaw = TrackNode.normalizeYaw(-mc.player.getYRot());

        IVec3d fwd = math.fromYaw(1.0, pYaw);
        IVec3d right = math.fromYaw(1.0, TrackNode.normalizeYaw(pYaw + 90f));
        double fwdSX = camera.dirToScreenX(fwd.x(), fwd.z());
        double fwdSY = camera.dirToScreenY(fwd.x(), fwd.z());
        double rightSX = camera.dirToScreenX(right.x(), right.z());
        double rightSY = camera.dirToScreenY(right.x(), right.z());

        double tipX = px + fwdSX * 11.0;
        double tipZ = pz + fwdSY * 11.0;
        double leftX = px - fwdSX * 6.0 - rightSX * 6.0;
        double leftZ = pz - fwdSY * 6.0 - rightSY * 6.0;
        double rightX = px - fwdSX * 6.0 + rightSX * 6.0;
        double rightZ = pz - fwdSY * 6.0 + rightSY * 6.0;

        draw2d.drawLine(gg, leftX, leftZ, tipX, tipZ, 0xFF000000, 4);
        draw2d.drawLine(gg, rightX, rightZ, tipX, tipZ, 0xFF000000, 4);
        draw2d.drawLine(gg, leftX, leftZ, rightX, rightZ, 0xFF000000, 4);
        draw2d.drawLine(gg, leftX, leftZ, tipX, tipZ, 0xFFFFFFFF, 2);
        draw2d.drawLine(gg, rightX, rightZ, tipX, tipZ, 0xFFFFFFFF, 2);
        draw2d.drawLine(gg, leftX, leftZ, rightX, rightZ, 0xFFFFFFFF, 2);

        int ix = (int) Math.round(px);
        int iz = (int) Math.round(pz);
        gg.fill(ix - 4, iz - 4, ix + 5, iz + 5, 0xFF000000);
        gg.fill(ix - 3, iz - 3, ix + 4, iz + 4, 0xFFFF4433);
        gg.fill(ix - 1, iz - 1, ix + 2, iz + 2, 0xFFFFFFFF);
        gg.drawString(font, "YOU", ix + 8, iz - 4, 0xFFFFEEAA, true);
    }
}
