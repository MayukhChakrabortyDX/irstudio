package com.irtrackstudio.adapters.server;

import cam72cam.mod.ModCore;
import com.irtrackstudio.adapters.world.NeoForgeServerWorld;
import irstudio.core.adapters.server.IRailBuildSession;
import irstudio.core.adapters.server.IServerAdapter;
import irstudio.core.adapters.world.IServerWorld;

/**
 * NeoForge 1.21.1 singleton implementation of {@link IServerAdapter}.
 */
public final class NeoForgeServerAdapter implements IServerAdapter {
    public static final NeoForgeServerAdapter INSTANCE = new NeoForgeServerAdapter();

    private NeoForgeServerAdapter() {
    }

    @Override
    public IRailBuildSession createBuildSession(IServerWorld world, boolean creative) {
        return new NeoForgeRailBuildSession(((NeoForgeServerWorld) world).umcWorld(), creative);
    }

    @Override
    public void logInfo(String message) {
        ModCore.info("%s", message);
    }

    @Override
    public void logError(String message) {
        ModCore.error("%s", message);
    }
}
