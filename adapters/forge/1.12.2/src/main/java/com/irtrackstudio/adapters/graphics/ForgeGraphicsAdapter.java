package com.irtrackstudio.adapters.graphics;

import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsAdapter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.opengl.GL11;

/**
 * Forge 1.12.2 implementation of {@link IGraphicsAdapter} backed by GlStateManager and Minecraft client APIs.
 */
public final class ForgeGraphicsAdapter implements IGraphicsAdapter {
    public static final ForgeGraphicsAdapter INSTANCE = new ForgeGraphicsAdapter();

    private ForgeGraphicsAdapter() {
    }

    @Override
    public IDynamicTexture createDynamicTexture(String name, int width, int height) {
        return new ForgeDynamicTexture(name, width, height);
    }

    @Override
    public boolean isOnRenderThread() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.isCallingFromMinecraftThread();
    }

    @Override
    public void executeOnRenderThread(Runnable task) {
        if (task == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.isCallingFromMinecraftThread()) {
            task.run();
        } else {
            mc.addScheduledTask(task);
        }
    }

    @Override
    public void clearDepthBuffer() {
        GlStateManager.clear(GL11.GL_DEPTH_BUFFER_BIT);
    }
}
