package com.irtrackstudio.adapters.graphics;

import com.irtrackstudio.adapters.gui.ForgeFont;
import com.mojang.blaze3d.matrix.MatrixStack;
import com.mojang.blaze3d.systems.RenderSystem;
import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IFont;
import net.minecraft.client.MainWindow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.vector.Matrix4f;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Forge 1.16.5 implementation of {@link IGraphicsContext} backed by {@link MatrixStack},
 * {@link Tessellator}, {@link BufferBuilder}, and {@link RenderSystem}.
 */
public final class ForgeGraphicsContext implements IGraphicsContext {
    private final MatrixStack poseStack;
    private final Deque<int[]> scissorStack = new ArrayDeque<>();
    private boolean batchingQuads = false;

    public ForgeGraphicsContext(MatrixStack poseStack) {
        this.poseStack = Objects.requireNonNull(poseStack, "poseStack");
    }

    public MatrixStack nativePoseStack() {
        return poseStack;
    }

    private void beginQuadBatch() {
        if (!batchingQuads) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableTexture();
            RenderSystem.disableAlphaTest();
            RenderSystem.disableCull();
            Tessellator.getInstance().getBuilder().begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
            batchingQuads = true;
        }
    }

    @Override
    public void fill(int minX, int minY, int maxX, int maxY, int color) {
        if (minX > maxX) {
            int tmp = minX;
            minX = maxX;
            maxX = tmp;
        }
        if (minY > maxY) {
            int tmp = minY;
            minY = maxY;
            maxY = tmp;
        }
        int a = (color >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        beginQuadBatch();
        Matrix4f mat = poseStack.last().pose();
        BufferBuilder buf = Tessellator.getInstance().getBuilder();
        buf.vertex(mat, minX, maxY, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, maxY, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, maxX, minY, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, minX, minY, 0f).color(r, g, b, a).endVertex();
    }

    @Override
    public void fillQuad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int color) {
        int a = (color >>> 24) & 0xFF;
        if (a == 0) {
            return;
        }
        int r = (color >>> 16) & 0xFF;
        int g = (color >>> 8) & 0xFF;
        int b = color & 0xFF;

        beginQuadBatch();
        Matrix4f mat = poseStack.last().pose();
        BufferBuilder buf = Tessellator.getInstance().getBuilder();
        buf.vertex(mat, x0, y0, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x1, y1, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x2, y2, 0f).color(r, g, b, a).endVertex();
        buf.vertex(mat, x3, y3, 0f).color(r, g, b, a).endVertex();
    }

    @Override
    public void blitTexturedQuad(IDynamicTexture texture, float x00, float y00, float x01, float y01, float x11, float y11, float x10, float y10) {
        flush();
        if (texture == null) {
            return;
        }
        ResourceLocation tex = ForgeDynamicTexture.unwrapId(texture);
        if (tex == null) {
            return;
        }
        Minecraft.getInstance().getTextureManager().bind(tex);
        RenderSystem.enableTexture();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableAlphaTest();
        RenderSystem.disableCull();
        RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);

        Matrix4f mat = poseStack.last().pose();
        Tessellator tess = Tessellator.getInstance();
        BufferBuilder buf = tess.getBuilder();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buf.vertex(mat, x00, y00, 0f).uv(0f, 0f).endVertex();
        buf.vertex(mat, x01, y01, 0f).uv(0f, 1f).endVertex();
        buf.vertex(mat, x11, y11, 0f).uv(1f, 1f).endVertex();
        buf.vertex(mat, x10, y10, 0f).uv(1f, 0f).endVertex();
        tess.end();

        RenderSystem.enableCull();
        RenderSystem.enableAlphaTest();
    }

    @Override
    public void drawString(IFont font, String text, int x, int y, int color, boolean dropShadow) {
        flush();
        FontRenderer fr = ForgeFont.unwrap(font);
        if (fr == null || text == null) {
            return;
        }
        if (dropShadow) {
            fr.drawShadow(poseStack, text, (float) x, (float) y, color);
        } else {
            fr.draw(poseStack, text, (float) x, (float) y, color);
        }
        RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
        flush();
        int[] rect = new int[]{minX, minY, maxX, maxY};
        int[] top = scissorStack.peek();
        if (top != null) {
            rect[0] = Math.max(rect[0], top[0]);
            rect[1] = Math.max(rect[1], top[1]);
            rect[2] = Math.min(rect[2], top[2]);
            rect[3] = Math.min(rect[3], top[3]);
        }
        scissorStack.push(rect);
        applyScissor(rect);
    }

    @Override
    public void disableScissor() {
        flush();
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
        int[] top = scissorStack.peek();
        if (top == null) {
            RenderSystem.disableScissor();
        } else {
            applyScissor(top);
        }
    }

    private static void applyScissor(int[] rect) {
        MainWindow win = Minecraft.getInstance().getWindow();
        double scale = win.getGuiScale();
        int glX = (int) Math.floor(rect[0] * scale);
        int glY = (int) Math.floor(win.getHeight() - rect[3] * scale);
        int glW = Math.max(0, (int) Math.ceil((rect[2] - rect[0]) * scale));
        int glH = Math.max(0, (int) Math.ceil((rect[3] - rect[1]) * scale));
        RenderSystem.enableScissor(glX, glY, glW, glH);
    }

    @Override
    public void flush() {
        if (!batchingQuads) {
            return;
        }
        batchingQuads = false;
        Tessellator.getInstance().end();
        RenderSystem.enableCull();
        RenderSystem.enableAlphaTest();
        RenderSystem.enableTexture();
        RenderSystem.color4f(1.0f, 1.0f, 1.0f, 1.0f);
    }

    public void endFrame() {
        flush();
        if (!scissorStack.isEmpty()) {
            scissorStack.clear();
            RenderSystem.disableScissor();
        }
    }

    @Override
    public void pushPose() {
        flush();
        poseStack.pushPose();
    }

    @Override
    public void popPose() {
        flush();
        poseStack.popPose();
    }

    @Override
    public void translate(float x, float y, float z) {
        flush();
        poseStack.translate(x, y, z);
    }

    @Override
    public void clearDepthBuffer() {
        flush();
        ForgeGraphicsAdapter.INSTANCE.clearDepthBuffer();
    }

    @Override
    public void renderItem(Object nativeItemStack, int x, int y) {
        flush();
        if (nativeItemStack instanceof ItemStack) {
            Minecraft.getInstance().getItemRenderer().renderAndDecorateItem((ItemStack) nativeItemStack, x, y);
        }
    }
}
