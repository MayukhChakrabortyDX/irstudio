package com.irtrackstudio.adapters.graphics;

import com.mojang.blaze3d.systems.RenderSystem;
import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsAdapter;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/**
 * NeoForge 1.21.1 implementation of {@link IGraphicsAdapter} backed by Blaze3D and Minecraft client APIs.
 */
public final class NeoForgeGraphicsAdapter implements IGraphicsAdapter {
    public static final NeoForgeGraphicsAdapter INSTANCE = new NeoForgeGraphicsAdapter();

    private NeoForgeGraphicsAdapter() {
    }

    @Override
    public IDynamicTexture createDynamicTexture(String name, int width, int height) {
        return new NeoForgeDynamicTexture(name, width, height);
    }

    @Override
    public boolean isOnRenderThread() {
        return RenderSystem.isOnRenderThread();
    }

    @Override
    public void executeOnRenderThread(Runnable task) {
        if (task == null) {
            return;
        }
        if (RenderSystem.isOnRenderThread()) {
            task.run();
        } else {
            Minecraft.getInstance().execute(task);
        }
    }

    @Override
    public void clearDepthBuffer() {
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }
}
