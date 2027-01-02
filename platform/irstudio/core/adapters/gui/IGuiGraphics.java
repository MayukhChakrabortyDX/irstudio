package irstudio.core.adapters.gui;

/**
 * Platform-agnostic 2D GUI rendering context mirroring modern Minecraft {@code GuiGraphics}.
 */
public interface IGuiGraphics {
    void fill(int minX, int minY, int maxX, int maxY, int color);

    void fillQuad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color);

    void blitTexturedQuad(Object textureId, float x00, float y00, float x01, float y01, float x11, float y11, float x10, float y10);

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
}
