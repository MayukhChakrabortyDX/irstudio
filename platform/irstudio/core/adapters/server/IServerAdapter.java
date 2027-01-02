package irstudio.core.adapters.server;

import irstudio.core.adapters.world.IServerWorld;

/**
 * Platform entry point for server-side build sessions and logging.
 */
public interface IServerAdapter {
    IRailBuildSession createBuildSession(IServerWorld world, boolean creative);

    void logInfo(String message);

    void logError(String message);
}
