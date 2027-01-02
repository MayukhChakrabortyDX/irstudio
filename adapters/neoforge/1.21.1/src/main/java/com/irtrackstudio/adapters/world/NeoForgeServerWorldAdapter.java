package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IServerWorld;
import irstudio.core.adapters.world.IServerWorldAdapter;
import net.minecraft.server.level.ServerLevel;

/**
 * NeoForge 1.21.1 implementation of {@link IServerWorldAdapter}.
 */
public final class NeoForgeServerWorldAdapter implements IServerWorldAdapter {
    public static final NeoForgeServerWorldAdapter INSTANCE = new NeoForgeServerWorldAdapter();

    private NeoForgeServerWorldAdapter() {
    }

    @Override
    public IServerWorld wrap(Object nativeServerLevel) {
        return new NeoForgeServerWorld((ServerLevel) nativeServerLevel);
    }
}
