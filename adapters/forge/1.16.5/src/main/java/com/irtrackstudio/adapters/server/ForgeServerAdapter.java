package com.irtrackstudio.adapters.server;

import cam72cam.mod.ModCore;
import com.irtrackstudio.adapters.world.ForgeServerWorld;
import irstudio.core.adapters.server.IRailBuildSession;
import irstudio.core.adapters.server.IServerAdapter;
import irstudio.core.adapters.world.IServerWorld;

/**
 * Forge 1.12.2 singleton implementation of {@link IServerAdapter}.
 */
public final class ForgeServerAdapter implements IServerAdapter {
    public static final ForgeServerAdapter INSTANCE = new ForgeServerAdapter();

    private ForgeServerAdapter() {
    }

    @Override
    public IRailBuildSession createBuildSession(IServerWorld world, boolean creative) {
        return new ForgeRailBuildSession(((ForgeServerWorld) world).umcWorld(), creative);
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
