package irstudio.core.editor.map.render;

import irstudio.core.editor.map.MapCamera;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import org.joml.Matrix4f;

import java.util.List;

public final class MapDraw2D {
    private final MapCamera camera;
    private final IMathAdapter math;

    public MapDraw2D(MapCamera camera, IMathAdapter math) {
        this.camera = camera;
        this.math = math;
    }

    public void drawLine(GuiGraphics gg, double x0, double y0, double x1, double y1, int color, int thickness) {
        int a = (color >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        float half = Math.max(0.5f, thickness * 0.5f);

        Matrix4f mat = gg.pose().last().pose();
        VertexConsumer vc = gg.bufferSource().getBuffer(RenderType.gui());
        if (len < 1e-3) {
            float fx = (float) x0;
            float fy = (float) y0;
            vc.addVertex(mat, fx - half, fy - half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx - half, fy + half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx + half, fy + half, 0f).setColor(r, g, b, a);
            vc.addVertex(mat, fx + half, fy - half, 0f).setColor(r, g, b, a);
            return;
        }
        float nx = (float) (-dy / len) * half;
        float ny = (float) (dx / len) * half;
        float fx0 = (float) x0;
        float fy0 = (float) y0;
        float fx1 = (float) x1;
        float fy1 = (float) y1;
        vc.addVertex(mat, fx0 + nx, fy0 + ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx1 + nx, fy1 + ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx1 - nx, fy1 - ny, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, fx0 - nx, fy0 - ny, 0f).setColor(r, g, b, a);
    }

    public void drawDashedLine(GuiGraphics gg, double x0, double y0, double x1, double y1, int color, int thickness, double dashPx, double gapPx) {
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        if (len < 1e-3) {
            return;
        }
        double ux = dx / len;
        double uy = dy / len;
        double step = dashPx + gapPx;
        for (double d = 0.0; d < len; d += step) {
            double end = Math.min(len, d + dashPx);
            drawLine(gg, x0 + ux * d, y0 + uy * d, x0 + ux * end, y0 + uy * end, color, thickness);
        }
    }

    public void drawPoly(GuiGraphics gg, List<IVec3d> pts, int color, int thickness) {
        for (int i = 0; i < pts.size() - 1; i++) {
            IVec3d a = pts.get(i);
            IVec3d b = pts.get(i + 1);
            drawLine(gg,
                    camera.worldToScreenX(a.x(), a.z()),
                    camera.worldToScreenY(a.x(), a.z()),
                    camera.worldToScreenX(b.x(), b.z()),
                    camera.worldToScreenY(b.x(), b.z()),
                    color, thickness);
        }
    }

    public void drawTangentArrow(GuiGraphics gg, IVec3d pos, float yaw, int color) {
        IVec3d dir = math.fromYaw(1.0, yaw);
        double sx = camera.worldToScreenX(pos.x(), pos.z());
        double sy = camera.worldToScreenY(pos.x(), pos.z());
        double dx = camera.dirToScreenX(dir.x(), dir.z());
        double dy = camera.dirToScreenY(dir.x(), dir.z());
        double norm = Math.hypot(dx, dy);
        if (norm < 1e-4) {
            return;
        }
        dx /= norm;
        dy /= norm;
        double ex = sx + dx * 16.0;
        double ey = sy + dy * 16.0;
        double px = -dy;
        double py = dx;
        drawLine(gg, sx, sy, ex, ey, 0xCC000000, 3);
        drawLine(gg, sx, sy, ex, ey, color, 1);
        drawLine(gg, ex, ey, ex - dx * 5.0 + px * 3.5, ey - dy * 5.0 + py * 3.5, color, 1);
        drawLine(gg, ex, ey, ex - dx * 5.0 - px * 3.5, ey - dy * 5.0 - py * 3.5, color, 1);
    }

    public void drawDimensionPill(GuiGraphics gg, Font font, IVec3d worldPos, String text, int textColor) {
        int sx = (int) Math.round(camera.worldToScreenX(worldPos.x(), worldPos.z()));
        int sy = (int) Math.round(camera.worldToScreenY(worldPos.x(), worldPos.z()));
        int tw = font.width(text);
        int pad = 2;
        int x0 = sx - tw / 2 - pad;
        int y0 = sy - 5 - pad;
        gg.fill(x0, y0, x0 + tw + pad * 2, y0 + 10 + pad, 0xCC10141A);
        gg.drawString(font, text, sx - tw / 2, sy - 4, textColor, false);
    }

    public void drawGuideLockBadge(GuiGraphics gg, IVec3d pos) {
        int sx = (int) Math.round(camera.worldToScreenX(pos.x(), pos.z()));
        int sy = (int) Math.round(camera.worldToScreenY(pos.x(), pos.z()));
        int r = 5;
        gg.fill(sx - r - 1, sy - r - 1, sx + r + 2, sy - r, 0xCC000000);
        gg.fill(sx - r - 1, sy + r + 1, sx + r + 2, sy + r + 2, 0xCC000000);
        gg.fill(sx - r - 1, sy - r, sx - r, sy + r + 1, 0xCC000000);
        gg.fill(sx + r + 1, sy - r, sx + r + 2, sy + r + 1, 0xCC000000);
        gg.fill(sx - r, sy - r, sx + r + 1, sy - r + 1, 0xFFFF5555);
        gg.fill(sx - r, sy + r, sx + r + 1, sy + r + 1, 0xFFFF5555);
        gg.fill(sx - r, sy - r, sx - r + 1, sy + r + 1, 0xFFFF5555);
        gg.fill(sx + r, sy - r, sx + r + 1, sy + r + 1, 0xFFFF5555);
    }
}
