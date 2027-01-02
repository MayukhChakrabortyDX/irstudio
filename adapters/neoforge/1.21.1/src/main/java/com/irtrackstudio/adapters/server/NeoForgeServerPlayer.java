package com.irtrackstudio.adapters.server;

import cam72cam.mod.entity.Player;
import cam72cam.mod.text.PlayerMessage;
import irstudio.core.adapters.server.IServerPlayer;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IServerPlayer} wrapping UMC's {@link Player}.
 */
public final class NeoForgeServerPlayer implements IServerPlayer {
    private final Player player;

    public NeoForgeServerPlayer(Player player) {
        this.player = Objects.requireNonNull(player, "player");
    }

    public Player umcPlayer() {
        return player;
    }

    @Override
    public String getUuidString() {
        return player.internal.getUUID().toString();
    }

    @Override
    public boolean isCreative() {
        return player.isCreative();
    }

    @Override
    public void sendMessage(String message) {
        player.sendMessage(PlayerMessage.direct(message));
    }

    @Override
    public void sendActionBarMessage(String message) {
        player.sendActionBarMessage(PlayerMessage.direct(message));
    }
}
