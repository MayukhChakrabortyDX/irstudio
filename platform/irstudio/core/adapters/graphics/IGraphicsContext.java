package irstudio.core.adapters.graphics;

import irstudio.core.adapters.gui.IFont;

/**
 * Platform-agnostic 2D drawing primitive and rendering context mirroring modern Minecraft {@code GuiGraphics}.
 */
public interface IGraphicsContext {
    void fill(int minX, int minY, int maxX, int maxY, int color);

    void fillQuad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color);

    void blitTexturedQuad(IDynamicTexture texture, float x00, float y00, float x01, float y01, float x11, float y11, float x10, float y10);

    void drawString(IFont font, String text, int x, int y, int color, boolean dropShadow);

    void enableScissor(int minX, int minY, int maxX, int maxY);

    void disableScissor();

    void flush();

    void pushPose();

    void popPose();

    void translate(float x, float y, float z);

    void clearDepthBuffer();

    void renderItem(Object nativeItemStack, int x, int y);

    Object nativePoseStack();

    default void drawRectOutline(int x, int y, int width, int height, int color) {
        fill(x, y, x + width, y + 1, color);
        fill(x, y + height - 1, x + width, y + height, color);
        fill(x, y, x + 1, y + height, color);
        fill(x + width - 1, y, x + width, y + height, color);
    }

    default void drawLine(double x0, double y0, double x1, double y1, int color, int thickness) {
        int a = (color >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        double dx = x1 - x0;
        double dy = y1 - y0;
        double len = Math.hypot(dx, dy);
        float half = Math.max(0.5f, thickness * 0.5f);

        if (len < 1e-3) {
            float fx = (float) x0;
            float fy = (float) y0;
            fillQuad(
                    fx - half, fy - half,
                    fx - half, fy + half,
                    fx + half, fy + half,
                    fx + half, fy - half,
                    color);
            return;
        }
        float nx = (float) (-dy / len) * half;
        float ny = (float) (dx / len) * half;
        float fx0 = (float) x0;
        float fy0 = (float) y0;
        float fx1 = (float) x1;
        float fy1 = (float) y1;
        fillQuad(
                fx0 + nx, fy0 + ny,
                fx1 + nx, fy1 + ny,
                fx1 - nx, fy1 - ny,
                fx0 - nx, fy0 - ny,
                color);
    }

    default void drawDashedLine(double x0, double y0, double x1, double y1, int color, int thickness, double dashPx, double gapPx) {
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
            drawLine(x0 + ux * d, y0 + uy * d, x0 + ux * end, y0 + uy * end, color, thickness);
        }
    }
}
