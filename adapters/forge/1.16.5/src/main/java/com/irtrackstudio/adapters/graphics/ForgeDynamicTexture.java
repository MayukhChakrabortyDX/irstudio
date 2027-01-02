package com.irtrackstudio.adapters.graphics;

import irstudio.core.adapters.graphics.IDynamicTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.NativeImage;
import net.minecraft.util.ResourceLocation;

/**
 * Forge 1.16.5 implementation of {@link IDynamicTexture} backed by {@link DynamicTexture} and {@link NativeImage}.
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
        NativeImage img = new NativeImage(width, height, true);
        this.texture = new DynamicTexture(img);
        this.texture.setFilter(false, false);
        this.textureId = Minecraft.getInstance().getTextureManager().register(name, this.texture);
    }

    public static ResourceLocation unwrapId(IDynamicTexture texture) {
        if (texture instanceof ForgeDynamicTexture) {
            return ((ForgeDynamicTexture) texture).textureId;
        }
        throw new IllegalArgumentException("Unsupported IDynamicTexture implementation: " + texture.getClass().getName());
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
        if (texture == null) {
            return;
        }
        NativeImage img = texture.getPixels();
        if (img == null) {
            return;
        }
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        img.setPixelRGBA(x, y, (a << 24) | (b << 16) | (g << 8) | r);
    }

    @Override
    public void setLinearFilter(boolean linear) {
        if (texture != null && linear != linearFilter) {
            texture.setFilter(linear, false);
            linearFilter = linear;
        }
    }

    @Override
    public void upload() {
        if (texture != null) {
            texture.upload();
        }
    }

    @Override
    public void close() {
        ResourceLocation id = textureId;
        DynamicTexture tex = texture;
        textureId = null;
        texture = null;
        if (id == null && tex == null) {
            return;
        }
        ForgeGraphicsAdapter.INSTANCE.executeOnRenderThread(() -> {
            if (id != null) {
                Minecraft.getInstance().getTextureManager().release(id);
            }
            if (tex != null) {
                tex.close();
            }
        });
    }
}
