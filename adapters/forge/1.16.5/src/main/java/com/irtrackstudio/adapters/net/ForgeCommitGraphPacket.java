package com.irtrackstudio.adapters.net;

import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.mod.entity.Player;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.net.Packet;
import cam72cam.mod.serialization.SerializationException;
import cam72cam.mod.serialization.TagCompound;
import cam72cam.mod.serialization.TagField;
import cam72cam.mod.serialization.TagSerializer;
import cam72cam.mod.text.PlayerMessage;
import cam72cam.mod.world.World;
import com.irtrackstudio.adapters.math.ForgeMathAdapter;
import com.irtrackstudio.adapters.rail.ForgeRailAdapter;
import com.irtrackstudio.adapters.rail.ForgeRailInfo;
import com.irtrackstudio.adapters.server.ForgeServerPlayer;
import com.irtrackstudio.adapters.world.ForgeServerWorld;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.net.ServerBuildQueue;

import java.util.ArrayList;
import java.util.List;

public class ForgeCommitGraphPacket extends Packet {
    @TagField("payload")
    private TagCompound payload = new TagCompound();

    private static Vec3i toCam(IVec3i v) {
        return v == null ? null : new Vec3i(v.x(), v.y(), v.z());
    }

    public ForgeCommitGraphPacket() {
    }

    public ForgeCommitGraphPacket(List<CompiledPiece> pieces) {
        this(pieces, 0L, 0, 1, TrackGraphSession.GradeMode.OFF);
    }

    public ForgeCommitGraphPacket(List<CompiledPiece> pieces, long batchId, int batchIndex, int batchCount) {
        this(pieces, batchId, batchIndex, batchCount, TrackGraphSession.GradeMode.OFF);
    }

    public ForgeCommitGraphPacket(List<CompiledPiece> pieces, long batchId, int batchIndex, int batchCount, TrackGraphSession.GradeMode gradeMode) {
        initHeader(batchId, batchIndex, batchCount, gradeMode, pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            payload.set("p_" + i, serializePiece(pieces.get(i)));
        }
    }

    static ForgeCommitGraphPacket fromSerializedEntries(List<TagCompound> serializedEntries, long batchId, int batchIndex, int batchCount, TrackGraphSession.GradeMode gradeMode) {
        ForgeCommitGraphPacket packet = new ForgeCommitGraphPacket();
        packet.initHeader(batchId, batchIndex, batchCount, gradeMode, serializedEntries.size());
        for (int i = 0; i < serializedEntries.size(); i++) {
            packet.payload.set("p_" + i, serializedEntries.get(i));
        }
        return packet;
    }

    private void initHeader(long batchId, int batchIndex, int batchCount, TrackGraphSession.GradeMode gradeMode, int count) {
        payload.setLong("batchId", batchId);
        payload.setInteger("batchIndex", batchIndex);
        payload.setInteger("batchCount", batchCount);
        payload.setInteger("gradeMode", (gradeMode != null ? gradeMode : TrackGraphSession.GradeMode.OFF).ordinal());
        payload.setInteger("count", count);
    }

    static TagCompound serializePiece(CompiledPiece piece) {
        TagCompound entry = new TagCompound();
        entry.setVec3i("origin", toCam(piece.originPos()));
        entry.setBoolean("attach", piece.attachToParentSwitch());
        try {
            TagCompound holderTag = new TagCompound();
            TagSerializer.serialize(holderTag, new InfoHolder(((ForgeRailInfo) piece.info()).nativeRailInfo()));
            entry.set("infoHolder", holderTag);
        } catch (SerializationException e) {
            throw new RuntimeException("Failed to serialize RailInfo", e);
        }
        return entry;
    }

    @Override
    protected void handle() {
        Player player = getPlayer();
        World world = getWorld();
        if (player == null || world == null || payload == null) {
            return;
        }

        int count = payload.getInteger("count");
        if (count <= 0) {
            return;
        }

        List<CompiledPiece> pieces = new ArrayList<CompiledPiece>(count);
        for (int i = 0; i < count; i++) {
            String key = "p_" + i;
            if (!payload.hasKey(key)) {
                continue;
            }
            TagCompound entry = payload.get(key);
            try {
                Vec3i origin = entry.getVec3i("origin");
                boolean attach = entry.hasKey("attach") && entry.getBoolean("attach");
                InfoHolder holder = new InfoHolder();
                TagSerializer.deserialize(entry.get("infoHolder"), holder, world);
                if (holder.info != null) {
                    pieces.add(new CompiledPiece(
                            ForgeRailAdapter.INSTANCE.wrapRailInfo(holder.info),
                            ForgeMathAdapter.INSTANCE.vec3i(origin.x, origin.y, origin.z),
                            attach
                    ));
                }
            } catch (SerializationException e) {
                player.sendMessage(PlayerMessage.direct("[Track Studio] Failed to decode track graph data."));
                new ForgeBuildResultPacket(false).sendToPlayer(player);
                return;
            }
        }

        if (pieces.isEmpty()) {
            new ForgeBuildResultPacket(false).sendToPlayer(player);
            return;
        }

        long batchId = payload.hasKey("batchId") ? payload.getLong("batchId") : 0L;
        int batchIndex = payload.hasKey("batchIndex") ? payload.getInteger("batchIndex") : 0;
        int batchCount = payload.hasKey("batchCount") ? payload.getInteger("batchCount") : 1;
        int gradeOrd = payload.hasKey("gradeMode") ? payload.getInteger("gradeMode") : 0;
        TrackGraphSession.GradeMode gradeMode = TrackGraphSession.GradeMode.fromOrdinal(gradeOrd);
        ServerBuildQueue.receiveBatch(new ForgeServerPlayer(player), new ForgeServerWorld(world), batchId, batchIndex, batchCount, pieces, gradeMode);
    }

    private static class InfoHolder {
        @TagField("info")
        public RailInfo info;

        public InfoHolder() {
        }

        public InfoHolder(RailInfo info) {
            this.info = info;
        }
    }
}
