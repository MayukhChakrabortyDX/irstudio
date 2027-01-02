package com.irtrackstudio.adapters.graphics;

import com.irtrackstudio.adapters.gui.ForgeFont;
import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IFont;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Forge 1.12.2 implementation of {@link IGraphicsContext} backed by Tessellator, BufferBuilder, and GlStateManager.
 */
public final class ForgeGraphicsContext implements IGraphicsContext {
    private final Deque<int[]> scissorStack = new ArrayDeque<int[]>();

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

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.tryBlendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO
        );
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(minX, maxY, 0.0).color(r, g, b, a).endVertex();
        buf.pos(maxX, maxY, 0.0).color(r, g, b, a).endVertex();
        buf.pos(maxX, minY, 0.0).color(r, g, b, a).endVertex();
        buf.pos(minX, minY, 0.0).color(r, g, b, a).endVertex();
        tessellator.draw();
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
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

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();
        GlStateManager.enableBlend();
        GlStateManager.disableTexture2D();
        GlStateManager.disableCull();
        GlStateManager.tryBlendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO
        );
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        buf.pos(x0, y0, 0.0).color(r, g, b, a).endVertex();
        buf.pos(x1, y1, 0.0).color(r, g, b, a).endVertex();
        buf.pos(x2, y2, 0.0).color(r, g, b, a).endVertex();
        buf.pos(x3, y3, 0.0).color(r, g, b, a).endVertex();
        tessellator.draw();
        GlStateManager.enableCull();
        GlStateManager.enableTexture2D();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    @Override
    public void blitTexturedQuad(IDynamicTexture texture, float x00, float y00, float x01, float y01, float x11, float y11, float x10, float y10) {
        if (texture == null) {
            return;
        }
        ResourceLocation tex = ForgeDynamicTexture.unwrapId(texture);
        if (tex == null) {
            return;
        }
        Minecraft.getMinecraft().getTextureManager().bindTexture(tex);
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO
        );
        GlStateManager.disableCull();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);

        Tessellator tessellator = Tessellator.getInstance();
        BufferBuilder buf = tessellator.getBuffer();
        buf.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        buf.pos(x00, y00, 0.0).tex(0.0, 0.0).endVertex();
        buf.pos(x01, y01, 0.0).tex(0.0, 1.0).endVertex();
        buf.pos(x11, y11, 0.0).tex(1.0, 1.0).endVertex();
        buf.pos(x10, y10, 0.0).tex(1.0, 0.0).endVertex();
        tessellator.draw();

        GlStateManager.enableCull();
    }

    @Override
    public void drawString(IFont font, String text, int x, int y, int color, boolean dropShadow) {
        FontRenderer fr = ForgeFont.unwrap(font);
        if (fr == null || text == null) {
            return;
        }
        fr.drawString(text, (float) x, (float) y, color, dropShadow);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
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
        if (!scissorStack.isEmpty()) {
            scissorStack.pop();
        }
        int[] top = scissorStack.peek();
        if (top == null) {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
        } else {
            applyScissor(top);
        }
    }

    private static void applyScissor(int[] rect) {
        Minecraft mc = Minecraft.getMinecraft();
        ScaledResolution sr = new ScaledResolution(mc);
        int scale = sr.getScaleFactor();
        int x0 = rect[0];
        int y0 = rect[1];
        int x1 = rect[2];
        int y1 = rect[3];
        int glX = x0 * scale;
        int glY = mc.displayHeight - y1 * scale;
        int glW = Math.max(0, (x1 - x0) * scale);
        int glH = Math.max(0, (y1 - y0) * scale);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(glX, glY, glW, glH);
    }

    @Override
    public void flush() {
        // Immediate mode in 1.12.2
    }

    @Override
    public void pushPose() {
        GlStateManager.pushMatrix();
    }

    @Override
    public void popPose() {
        GlStateManager.popMatrix();
    }

    @Override
    public void translate(float x, float y, float z) {
        GlStateManager.translate(x, y, z);
    }

    @Override
    public void clearDepthBuffer() {
        ForgeGraphicsAdapter.INSTANCE.clearDepthBuffer();
    }

    @Override
    public void renderItem(Object nativeItemStack, int x, int y) {
        if (nativeItemStack instanceof ItemStack) {
            Minecraft mc = Minecraft.getMinecraft();
            GlStateManager.enableDepth();
            RenderHelper.enableGUIStandardItemLighting();
            mc.getRenderItem().renderItemAndEffectIntoGUI((ItemStack) nativeItemStack, x, y);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableLighting();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        }
    }
}
