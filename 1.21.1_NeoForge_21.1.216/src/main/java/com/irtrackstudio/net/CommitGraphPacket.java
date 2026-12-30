package com.irtrackstudio.net;

import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.tile.TileRail;
import cam72cam.immersiverailroading.track.BuilderBase;
import cam72cam.immersiverailroading.track.BuilderIterator;
import cam72cam.immersiverailroading.track.TrackBase;
import cam72cam.immersiverailroading.track.TrackGag;
import cam72cam.immersiverailroading.track.TrackRail;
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
import com.irtrackstudio.graph.CompiledPiece;
import com.irtrackstudio.graph.GraphCompiler;
import com.irtrackstudio.graph.TrackGraphSession;
import com.irtrackstudio.access.BuilderSwitchAccess;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

public class CommitGraphPacket extends Packet {
    public static final int MAX_PIECES_PER_PACKET = 128;
    private static final AtomicLong NEXT_BATCH_ID = new AtomicLong(1L);

    @TagField("payload")
    private TagCompound payload = new TagCompound();

    public CommitGraphPacket() {
    }

    public CommitGraphPacket(List<CompiledPiece> pieces) {
        this(pieces, 0L, 0, 1, TrackGraphSession.GradeMode.OFF);
    }

    public CommitGraphPacket(List<CompiledPiece> pieces, long batchId, int batchIndex, int batchCount) {
        this(pieces, batchId, batchIndex, batchCount, TrackGraphSession.GradeMode.OFF);
    }

    public CommitGraphPacket(List<CompiledPiece> pieces, long batchId, int batchIndex, int batchCount, TrackGraphSession.GradeMode gradeMode) {
        payload.setLong("batchId", batchId);
        payload.setInteger("batchIndex", batchIndex);
        payload.setInteger("batchCount", batchCount);
        payload.setInteger("gradeMode", (gradeMode != null ? gradeMode : TrackGraphSession.GradeMode.OFF).ordinal());
        payload.setInteger("count", pieces.size());
        for (int i = 0; i < pieces.size(); i++) {
            CompiledPiece piece = pieces.get(i);
            TagCompound entry = new TagCompound();
            entry.setVec3i("origin", piece.originPos());
            entry.setBoolean("attach", piece.attachToParentSwitch());
            try {
                TagCompound holderTag = new TagCompound();
                TagSerializer.serialize(holderTag, new InfoHolder(piece.info()));
                entry.set("infoHolder", holderTag);
            } catch (SerializationException e) {
                throw new RuntimeException("Failed to serialize RailInfo", e);
            }
            payload.set("p_" + i, entry);
        }
    }

    public static void sendAll(List<CompiledPiece> pieces) {
        sendAll(pieces, TrackGraphSession.GradeMode.OFF);
    }

    public static void sendAll(List<CompiledPiece> pieces, TrackGraphSession.GradeMode gradeMode) {
        if (pieces == null || pieces.isEmpty()) {
            return;
        }
        long batchId = NEXT_BATCH_ID.getAndIncrement();
        int total = pieces.size();
        int batchCount = (total + MAX_PIECES_PER_PACKET - 1) / MAX_PIECES_PER_PACKET;
        for (int b = 0; b < batchCount; b++) {
            int start = b * MAX_PIECES_PER_PACKET;
            int end = Math.min(total, start + MAX_PIECES_PER_PACKET);
            new CommitGraphPacket(pieces.subList(start, end), batchId, b, batchCount, gradeMode).sendToServer();
        }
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

        List<CompiledPiece> pieces = new ArrayList<>(count);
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
                    pieces.add(new CompiledPiece(holder.info, origin, attach));
                }
            } catch (SerializationException e) {
                player.sendMessage(PlayerMessage.direct("[Track Studio] Failed to decode track graph data."));
                new BuildResultPacket(false).sendToPlayer(player);
                return;
            }
        }

        if (pieces.isEmpty()) {
            new BuildResultPacket(false).sendToPlayer(player);
            return;
        }

        long batchId = payload.hasKey("batchId") ? payload.getLong("batchId") : 0L;
        int batchIndex = payload.hasKey("batchIndex") ? payload.getInteger("batchIndex") : 0;
        int batchCount = payload.hasKey("batchCount") ? payload.getInteger("batchCount") : 1;
        int gradeOrd = payload.hasKey("gradeMode") ? payload.getInteger("gradeMode") : 0;
        TrackGraphSession.GradeMode gradeMode = TrackGraphSession.GradeMode.fromOrdinal(gradeOrd);
        ServerBuildQueue.receiveBatch(player, world, batchId, batchIndex, batchCount, pieces, gradeMode);
    }

    static Vec3i getTrueParentPos(BuilderBase b) {
        if (b instanceof BuilderSwitchAccess sw) {
            return sw.irtrackstudio$getStraightBuilder().getParentPos();
        }
        return b.getParentPos();
    }

    static void avoidTileRailCollision(World world, BuilderBase builder, Set<Vec3i> claimed) {
        avoidTileRailCollision(world, builder, claimed, null);
    }

    static void avoidTileRailCollision(World world, BuilderBase builder, Set<Vec3i> claimed, Set<Vec3i> avoidPositions) {
        if (builder instanceof BuilderSwitchAccess sw) {
            BuilderIterator sb = sw.irtrackstudio$getStraightBuilder();
            BuilderIterator tb = sw.irtrackstudio$getTurnBuilder();
            avoidIteratorTileRailCollision(world, sb, claimed, avoidPositions);
            avoidIteratorTileRailCollision(world, tb, claimed, null);
            Vec3i straightParent = sb.getParentPos();
            for (TrackBase t : tb.getTracksForRender()) {
                if (t instanceof TrackRail) {
                    t.overrideParent(straightParent);
                }
            }
            return;
        }
        if (builder instanceof BuilderIterator it) {
            avoidIteratorTileRailCollision(world, it, claimed, avoidPositions);
            return;
        }
        for (TrackBase t : builder.getTracksForRender()) {
            if (t instanceof TrackRail) {
                claimed.add(t.getPos());
            }
        }
    }

    private static void avoidIteratorTileRailCollision(World world, BuilderIterator builder, Set<Vec3i> claimed, Set<Vec3i> avoidPositions) {
        List<TrackBase> tracks = builder.getTracksForRender();
        int railIdx = -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i) instanceof TrackRail) {
                railIdx = i;
                break;
            }
        }
        if (railIdx >= 0) {
            TrackBase rail = tracks.get(railIdx);
            Vec3i railPos = rail.getPos();
            boolean hardCollision = claimed.contains(railPos) || world.getBlockEntity(railPos, TileRail.class) != null;
            boolean softAvoid = avoidPositions != null && avoidPositions.contains(railPos);
            if (hardCollision || softAvoid) {
                int bestCleanIdx = -1;
                long bestCleanDistSq = Long.MAX_VALUE;
                int bestFallbackIdx = -1;
                long bestFallbackDistSq = Long.MAX_VALUE;
                for (int i = 0; i < tracks.size(); i++) {
                    TrackBase candidate = tracks.get(i);
                    if (!(candidate instanceof TrackGag)) {
                        continue;
                    }
                    Vec3i gagPos = candidate.getPos();
                    if (claimed.contains(gagPos) || world.getBlockEntity(gagPos, TileRail.class) != null) {
                        continue;
                    }
                    long dx = gagPos.x - railPos.x;
                    long dy = gagPos.y - railPos.y;
                    long dz = gagPos.z - railPos.z;
                    long distSq = dx * dx + dy * dy + dz * dz;
                    boolean avoided = avoidPositions != null && avoidPositions.contains(gagPos);
                    if (!avoided) {
                        if (distSq < bestCleanDistSq) {
                            bestCleanDistSq = distSq;
                            bestCleanIdx = i;
                        }
                    } else if (distSq < bestFallbackDistSq) {
                        bestFallbackDistSq = distSq;
                        bestFallbackIdx = i;
                    }
                }
                int chosenGagIdx = bestCleanIdx >= 0 ? bestCleanIdx : (hardCollision ? bestFallbackIdx : -1);
                if (chosenGagIdx >= 0) {
                    TrackBase gag = tracks.get(chosenGagIdx);
                    Vec3i gagPos = gag.getPos();
                    Vec3i oldRel = railPos.subtract(builder.pos);
                    Vec3i newRel = gagPos.subtract(builder.pos);

                    TrackGag replacementGag = new TrackGag(builder, oldRel);
                    replacementGag.setRailHeight(rail.getRailHeight());
                    replacementGag.setBedHeight(rail.getBedHeight());
                    replacementGag.setScaleModel(rail.isScaleModel());
                    replacementGag.setFlexible();

                    TrackRail replacementRail = new TrackRail(builder, newRel);
                    replacementRail.setRailHeight(gag.getRailHeight());
                    replacementRail.setBedHeight(gag.getBedHeight());
                    replacementRail.setScaleModel(gag.isScaleModel());

                    tracks.set(railIdx, replacementGag);
                    tracks.set(chosenGagIdx, replacementRail);
                    builder.setParentPos(newRel);
                }
            }
        }
        for (TrackBase t : tracks) {
            if (t instanceof TrackRail) {
                claimed.add(t.getPos());
            }
        }
    }

    static BuilderBase findMatchingSwitchParent(List<BuilderBase> existing, float yaw) {
        for (BuilderBase b : existing) {
            if (b.info.settings.type == TrackItems.SWITCH
                    && GraphCompiler.angleDelta(b.info.placementInfo.yaw, yaw) < 45f) {
                return b;
            }
        }
        return null;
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
