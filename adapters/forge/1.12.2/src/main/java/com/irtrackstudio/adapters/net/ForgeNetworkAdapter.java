package com.irtrackstudio.adapters.net;

import cam72cam.mod.net.Packet;
import cam72cam.mod.net.PacketDirection;
import cam72cam.mod.serialization.TagCompound;
import com.irtrackstudio.adapters.server.ForgeServerPlayer;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.net.INetworkAdapter;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;
import net.minecraftforge.fml.common.network.ByteBufUtils;

import java.util.ArrayList;
import java.util.List;

public final class ForgeNetworkAdapter implements INetworkAdapter {
    // Forge 1.12.2 CPacketCustomPayload enforces a hard 32,767-byte client->server limit.
    // Leave generous headroom for the UMC packet wrapper, class id, and FML discriminator byte.
    private static final int MAX_PAYLOAD_BYTES = 28_000;
    private static final int ENVELOPE_OVERHEAD_BYTES = 512;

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
    public void sendCommitAll(
            long batchId,
            List<CompiledPiece> pieces,
            TrackGraphSession.GradeMode gradeMode
    ) {
        List<List<TagCompound>> batches = new ArrayList<List<TagCompound>>();
        List<TagCompound> currentBatch = new ArrayList<TagCompound>();
        int currentBytes = ENVELOPE_OVERHEAD_BYTES;

        ByteBuf buf = Unpooled.buffer();
        try {
            for (int i = 0; i < pieces.size(); i++) {
                TagCompound entry = ForgeCommitGraphPacket.serializePiece(pieces.get(i));
                int nbtBytes = measureEntryBytes(buf, entry);
                int entryBytes = nbtBytes + 3 + ("p_" + currentBatch.size()).length();
                if (!currentBatch.isEmpty()
                        && (currentBatch.size() >= DEFAULT_MAX_PIECES_PER_PACKET
                        || currentBytes + entryBytes > MAX_PAYLOAD_BYTES)) {
                    batches.add(currentBatch);
                    currentBatch = new ArrayList<TagCompound>();
                    currentBytes = ENVELOPE_OVERHEAD_BYTES;
                    entryBytes = nbtBytes + 3 + "p_0".length();
                }
                currentBatch.add(entry);
                currentBytes += entryBytes;
            }
        } finally {
            buf.release();
        }
        if (!currentBatch.isEmpty()) {
            batches.add(currentBatch);
        }

        int batchCount = batches.size();
        for (int b = 0; b < batchCount; b++) {
            ForgeCommitGraphPacket.fromSerializedEntries(batches.get(b), batchId, b, batchCount, gradeMode).sendToServer();
        }
    }

    private static int measureEntryBytes(ByteBuf buf, TagCompound entry) {
        buf.clear();
        ByteBufUtils.writeTag(buf, entry.internal);
        return buf.writerIndex();
    }

    @Override
    public void sendBuildResult(IServerPlayer targetPlayer, boolean success, IVec3i blockedPos) {
        new ForgeBuildResultPacket(success, blockedPos).sendToPlayer(((ForgeServerPlayer) targetPlayer).umcPlayer());
    }
}
