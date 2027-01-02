package com.irtrackstudio.adapters.client;

import cam72cam.mod.MinecraftClient;
import cam72cam.mod.entity.Player;
import cam72cam.mod.text.PlayerMessage;
import irstudio.core.adapters.client.IClientAdapter;
import net.minecraft.client.Minecraft;

/**
 * NeoForge 1.21.1 implementation of {@link IClientAdapter}.
 */
public final class NeoForgeClientAdapter implements IClientAdapter {
    public static final NeoForgeClientAdapter INSTANCE = new NeoForgeClientAdapter();

    private NeoForgeClientAdapter() {
    }

    @Override
    public boolean hasPlayer() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null;
    }

    @Override
    public double getPlayerX() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null ? mc.player.getX() : 0.0;
    }

    @Override
    public double getPlayerY() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null ? mc.player.getY() : 64.0;
    }

    @Override
    public double getPlayerZ() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null ? mc.player.getZ() : 0.0;
    }

    @Override
    public float getPlayerYRot() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.player != null ? mc.player.getYRot() : 0f;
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
