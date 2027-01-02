package irstudio.core.adapters.net;

import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.List;

public interface INetworkAdapter {
    int DEFAULT_MAX_PIECES_PER_PACKET = 128;
    void sendCommitBatch(
            long batchId,
            int batchIndex,
            int batchCount,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    );

    default void sendCommitAll(
            long batchId,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    ) {
        int total = pieces.size();
        int maxPerPacket = DEFAULT_MAX_PIECES_PER_PACKET;
        int batchCount = (total + maxPerPacket - 1) / maxPerPacket;
        for (int b = 0; b < batchCount; b++) {
            int start = b * maxPerPacket;
            int end = Math.min(total, start + maxPerPacket);
            sendCommitBatch(batchId, b, batchCount, pieces.subList(start, end), gradeMode);
        }
    }

    /**
     * Sends a build result packet to a server-side player.
     */
    void sendBuildResult(IServerPlayer targetPlayer, boolean success, IVec3i blockedPos);

    default void sendBuildResult(IServerPlayer targetPlayer, boolean success) {
        sendBuildResult(targetPlayer, success, null);
    }
}
