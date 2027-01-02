package irstudio.core.net;

import irstudio.core.adapters.math.IVec3i;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.graph.TrackGraphSession;

public final class BuildResultHandler {
    private BuildResultHandler() {
    }

    public static void onBuildResult(boolean success, IVec3i blockedPos) {
        TrackGraphSession session = TrackGraphSession.get();
        session.setCommitInFlight(false);
        if (success) {
            session.clear();
            MapRegionCache.get().markLoadedChunksForRefresh();
        } else {
            session.setLastBlockedOrigin(blockedPos);
        }
    }
}
