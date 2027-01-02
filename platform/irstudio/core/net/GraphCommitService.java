package irstudio.core.net;

import irstudio.core.adapters.net.INetworkAdapter;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

public final class GraphCommitService {
    public static final int MAX_PIECES_PER_PACKET = INetworkAdapter.DEFAULT_MAX_PIECES_PER_PACKET;
    private static final AtomicLong NEXT_BATCH_ID = new AtomicLong(1L);
    private static INetworkAdapter network;

    private GraphCommitService() {
    }

    public static void init(INetworkAdapter adapter) {
        network = Objects.requireNonNull(adapter, "adapter");
    }

    private static INetworkAdapter requireNetwork() {
        if (network == null) {
            throw new IllegalStateException("GraphCommitService not initialized; call init(INetworkAdapter) first.");
        }
        return network;
    }

    public static void sendAll(List<CompiledPiece> pieces) {
        sendAll(pieces, TrackGraphSession.GradeMode.OFF);
    }

    public static void sendAll(List<CompiledPiece> pieces, TrackGraphSession.GradeMode gradeMode) {
        if (pieces == null || pieces.isEmpty()) {
            return;
        }
        long batchId = NEXT_BATCH_ID.getAndIncrement();
        requireNetwork().sendCommitAll(batchId, pieces, gradeMode);
    }
}
