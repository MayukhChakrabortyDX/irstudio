package com.irtrackstudio.adapters.graphics;

import irstudio.core.adapters.graphics.IDynamicTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Forge 1.12.2 implementation of {@link IDynamicTexture} backed by {@link DynamicTexture}.
 */
public final class ForgeDynamicTexture implements IDynamicTexture {
    private final int width;
    private final int height;
    private DynamicTexture texture;
    private ResourceLocation textureId;
    private boolean linearFilter = false;

    public ForgeDynamicTexture(String name, int width, int height) {
        this.width = width;
        this.height = height;
        this.texture = new DynamicTexture(width, height);
        this.textureId = Minecraft.getMinecraft().getTextureManager().getDynamicTextureLocation(name, this.texture);
        applyFilter();
    }

    public static ResourceLocation unwrapId(IDynamicTexture texture) {
        if (texture instanceof ForgeDynamicTexture) {
            return ((ForgeDynamicTexture) texture).textureId;
        }
        throw new IllegalArgumentException("Unsupported IDynamicTexture implementation: " + texture.getClass().getName());
    }

    private void applyFilter() {
        if (texture == null) {
            return;
        }
        int glId = texture.getGlTextureId();
        if (glId < 0) {
            return;
        }
        int filter = linearFilter ? GL11.GL_LINEAR : GL11.GL_NEAREST;
        GlStateManager.bindTexture(glId);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, filter);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, filter);
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public void setPixelArgb(int x, int y, int argb) {
        if (texture == null || x < 0 || y < 0 || x >= width || y >= height) {
            return;
        }
        int[] data = texture.getTextureData();
        if (data != null) {
            data[y * width + x] = argb;
        }
    }

    @Override
    public void setLinearFilter(boolean linear) {
        if (linear != linearFilter) {
            linearFilter = linear;
            applyFilter();
        }
    }

    @Override
    public void upload() {
        if (texture != null) {
            texture.updateDynamicTexture();
            applyFilter();
        }
    }

    @Override
    public void close() {
        final ResourceLocation id = textureId;
        final DynamicTexture tex = texture;
        textureId = null;
        texture = null;
        if (id == null && tex == null) {
            return;
        }
        ForgeGraphicsAdapter.INSTANCE.executeOnRenderThread(() -> {
            if (id != null) {
                Minecraft.getMinecraft().getTextureManager().deleteTexture(id);
            } else if (tex != null) {
                tex.deleteGlTexture();
            }
        });
    }
}
