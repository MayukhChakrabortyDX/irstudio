package irstudio.core.adapters.net;

import irstudio.core.adapters.math.IVec3i;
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
     * Sends a build result packet to a server-side player handle.
     * {@code targetPlayer} will be narrowed to {@code IServerPlayer} in the {@code server} pass.
     */
    void sendBuildResult(Object targetPlayer, boolean success, IVec3i blockedPos);

    default void sendBuildResult(Object targetPlayer, boolean success) {
        sendBuildResult(targetPlayer, success, null);
    }
}
