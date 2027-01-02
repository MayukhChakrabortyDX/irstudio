package com.irtrackstudio.adapters.net;

import cam72cam.mod.net.Packet;
import cam72cam.mod.net.PacketDirection;
import com.irtrackstudio.adapters.server.ForgeServerPlayer;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.net.INetworkAdapter;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.List;

public final class ForgeNetworkAdapter implements INetworkAdapter {
    public static final ForgeNetworkAdapter INSTANCE = new ForgeNetworkAdapter();

    private ForgeNetworkAdapter() {
    }

    public void registerPackets() {
        Packet.register(ForgeCommitGraphPacket::new, PacketDirection.ClientToServer);
        Packet.register(ForgeBuildResultPacket::new, PacketDirection.ServerToClient);
    }

    @Override
    public void sendCommitBatch(
            long batchId,
            int batchIndex,
            int batchCount,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    ) {
        new ForgeCommitGraphPacket(pieces, batchId, batchIndex, batchCount, gradeMode).sendToServer();
    }

    @Override
    public void sendBuildResult(IServerPlayer targetPlayer, boolean success, IVec3i blockedPos) {
        new ForgeBuildResultPacket(success, blockedPos).sendToPlayer(((ForgeServerPlayer) targetPlayer).umcPlayer());
    }
}
