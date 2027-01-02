package com.irtrackstudio.adapters.net;

import cam72cam.mod.net.Packet;
import cam72cam.mod.net.PacketDirection;
import com.irtrackstudio.adapters.server.NeoForgeServerPlayer;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.net.INetworkAdapter;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.List;

public final class NeoForgeNetworkAdapter implements INetworkAdapter {
    public static final NeoForgeNetworkAdapter INSTANCE = new NeoForgeNetworkAdapter();

    private NeoForgeNetworkAdapter() {
    }

    public void registerPackets() {
        Packet.register(NeoForgeCommitGraphPacket::new, PacketDirection.ClientToServer);
        Packet.register(NeoForgeBuildResultPacket::new, PacketDirection.ServerToClient);
    }

    @Override
    public void sendCommitBatch(
            long batchId,
            int batchIndex,
            int batchCount,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    ) {
        new NeoForgeCommitGraphPacket(pieces, batchId, batchIndex, batchCount, gradeMode).sendToServer();
    }

    @Override
    public void sendBuildResult(IServerPlayer targetPlayer, boolean success, IVec3i blockedPos) {
        new NeoForgeBuildResultPacket(success, blockedPos).sendToPlayer(((NeoForgeServerPlayer) targetPlayer).umcPlayer());
    }
}
