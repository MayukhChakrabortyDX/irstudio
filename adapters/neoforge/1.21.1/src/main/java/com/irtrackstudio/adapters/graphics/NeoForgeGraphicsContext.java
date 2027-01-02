package com.irtrackstudio.adapters.graphics;

import com.irtrackstudio.adapters.gui.NeoForgeFont;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IFont;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IGraphicsContext} backed by {@link GuiGraphics}.
 */
public final class NeoForgeGraphicsContext implements IGraphicsContext {
    private final GuiGraphics delegate;

    public NeoForgeGraphicsContext(GuiGraphics delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static GuiGraphics unwrap(IGraphicsContext gg) {
        if (gg instanceof NeoForgeGraphicsContext nf) {
            return nf.delegate;
        }
        throw new IllegalArgumentException("Unsupported IGraphicsContext implementation: " + gg.getClass().getName());
    }

    public GuiGraphics internal() {
        return delegate;
    }

    @Override
    public void fill(int minX, int minY, int maxX, int maxY, int color) {
        delegate.fill(minX, minY, maxX, maxY, color);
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
        Matrix4f mat = delegate.pose().last().pose();
        VertexConsumer vc = delegate.bufferSource().getBuffer(RenderType.gui());
        vc.addVertex(mat, x0, y0, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, x1, y1, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, x2, y2, 0f).setColor(r, g, b, a);
        vc.addVertex(mat, x3, y3, 0f).setColor(r, g, b, a);
    }

    @Override
    public void blitTexturedQuad(IDynamicTexture texture, float x00, float y00, float x01, float y01, float x11, float y11, float x10, float y10) {
        if (texture == null) {
            return;
        }
        ResourceLocation tex = NeoForgeDynamicTexture.unwrapId(texture);
        if (tex == null) {
            return;
        }
        Matrix4f mat = delegate.pose().last().pose();
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.setShaderTexture(0, tex);
        BufferBuilder buf = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        buf.addVertex(mat, x00, y00, 0f).setUv(0f, 0f);
        buf.addVertex(mat, x01, y01, 0f).setUv(0f, 1f);
        buf.addVertex(mat, x11, y11, 0f).setUv(1f, 1f);
        buf.addVertex(mat, x10, y10, 0f).setUv(1f, 0f);
        BufferUploader.drawWithShader(buf.buildOrThrow());
        RenderSystem.enableCull();
    }

    @Override
    public void drawString(IFont font, String text, int x, int y, int color, boolean dropShadow) {
        delegate.drawString(NeoForgeFont.unwrap(font), text, x, y, color, dropShadow);
    }

    @Override
    public void enableScissor(int minX, int minY, int maxX, int maxY) {
        delegate.enableScissor(minX, minY, maxX, maxY);
    }

    @Override
    public void disableScissor() {
        delegate.disableScissor();
    }

    @Override
    public void flush() {
        delegate.flush();
    }

    @Override
    public void pushPose() {
        delegate.pose().pushPose();
    }

    @Override
    public void popPose() {
        delegate.pose().popPose();
    }

    @Override
    public void translate(float x, float y, float z) {
        delegate.pose().translate(x, y, z);
    }

    @Override
    public void clearDepthBuffer() {
        NeoForgeGraphicsAdapter.INSTANCE.clearDepthBuffer();
    }

    @Override
    public void renderItem(Object nativeItemStack, int x, int y) {
        if (nativeItemStack instanceof ItemStack stack) {
            delegate.renderItem(stack, x, y);
        }
    }

    public com.mojang.blaze3d.vertex.PoseStack nativePoseStack() {
        return delegate.pose();
    }
}
