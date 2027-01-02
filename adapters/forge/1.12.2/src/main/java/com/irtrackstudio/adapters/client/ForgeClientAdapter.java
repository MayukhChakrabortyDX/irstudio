package com.irtrackstudio.adapters.client;

import cam72cam.mod.MinecraftClient;
import cam72cam.mod.entity.Player;
import cam72cam.mod.text.PlayerMessage;
import irstudio.core.adapters.client.IClientAdapter;
import net.minecraft.client.Minecraft;

/**
 * Forge 1.12.2 implementation of {@link IClientAdapter}.
 */
public final class ForgeClientAdapter implements IClientAdapter {
    public static final ForgeClientAdapter INSTANCE = new ForgeClientAdapter();

    private ForgeClientAdapter() {
    }

    @Override
    public boolean hasPlayer() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.player != null;
    }

    @Override
    public double getPlayerX() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.player != null ? mc.player.posX : 0.0;
    }

    @Override
    public double getPlayerY() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.player != null ? mc.player.posY : 64.0;
    }

    @Override
    public double getPlayerZ() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.player != null ? mc.player.posZ : 0.0;
    }

    @Override
    public float getPlayerYRot() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.player != null ? mc.player.rotationYaw : 0f;
    }

    @Override
    public void sendPlayerMessage(String message) {
        if (message == null) {
            return;
        }
        Player player = MinecraftClient.getPlayer();
        if (player != null) {
            player.sendMessage(PlayerMessage.direct(message));
        }
    }
}
