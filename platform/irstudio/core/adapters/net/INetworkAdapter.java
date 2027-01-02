package irstudio.core.adapters.net;

import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.List;

public interface INetworkAdapter {
    void sendCommitBatch(
            long batchId,
            int batchIndex,
            int batchCount,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    );

    /**
     * Sends a build result packet to a server-side player.
     */
    void sendBuildResult(IServerPlayer targetPlayer, boolean success, IVec3i blockedPos);

    default void sendBuildResult(IServerPlayer targetPlayer, boolean success) {
        sendBuildResult(targetPlayer, success, null);
    }
}
