package irstudio.core.net;

import cam72cam.immersiverailroading.Config.ConfigDamage;
import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.track.BuilderBase;
import cam72cam.immersiverailroading.track.TrackBase;
import cam72cam.immersiverailroading.track.TrackGag;
import cam72cam.immersiverailroading.track.TrackRail;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.ModCore;
import cam72cam.mod.entity.Player;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.text.PlayerMessage;
import cam72cam.mod.world.World;
import irstudio.core.adapters.world.IServerWorld;
import irstudio.core.adapters.world.IServerWorldAdapter;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Tick-budgeted server-side track build queue supporting kilometer-scale graphs:
 * - Reassembles multi-packet batches sent by CommitGraphPacket.sendAll(...)
 * - Temporarily force-loads chunks spanned by each piece and releases them on completion/abort/shutdown
 * - Runs PREPARE -> VALIDATE -> BUILD within a 15ms/tick budget with action-bar progress
 */
public final class ServerBuildQueue {
    private static final int GRADE_COLS_PER_TICK = 400;
    private static final int PREPARE_PER_TICK = 8;
    private static final int VALIDATE_PER_TICK = 16;
    private static final int BUILD_PER_TICK = 6;
    private static final long TICK_BUDGET_NANOS = 15_000_000L;
    private static final int PENDING_EXPIRE_TICKS = 200;

    private static final Map<String, PendingBatch> PENDING_BATCHES = new HashMap<>();
    private static final ArrayDeque<BuildJob> ACTIVE_JOBS = new ArrayDeque<>();
    private static IServerWorldAdapter worldAdapter;
    private static long serverTick = 0L;

    public static void init(IServerWorldAdapter adapter) {
        worldAdapter = Objects.requireNonNull(adapter, "adapter");
    }

    private static IServerWorldAdapter requireWorldAdapter() {
        if (worldAdapter == null) {
            throw new IllegalStateException("ServerBuildQueue not initialized; call init(IServerWorldAdapter) first.");
        }
        return worldAdapter;
    }

    private ServerBuildQueue() {
    }

    private static final class PendingBatch {
        final Player player;
        final World world;
        final int expectedCount;
        final TrackGraphSession.GradeMode gradeMode;
        final List<List<CompiledPiece>> slots;
        int receivedCount = 0;
        final long createdTick;

        PendingBatch(Player player, World world, int expectedCount, TrackGraphSession.GradeMode gradeMode, long createdTick) {
            this.player = player;
            this.world = world;
            this.expectedCount = expectedCount;
            this.gradeMode = gradeMode;
            this.createdTick = createdTick;
            this.slots = new ArrayList<>(expectedCount);
            for (int i = 0; i < expectedCount; i++) {
                this.slots.add(null);
            }
        }
    }

    private enum Stage {
        GRADE,
        PREPARE,
        VALIDATE,
        BUILD,
        DONE
    }

    private static final class BuildJob {
        final Player player;
        final World world;
        final ServerLevel serverLevel;
        final IServerWorld serverWorld;
        final boolean creative;
        final TrackGraphSession.GradeMode gradeMode;
        final List<CompiledPiece> pieces;
        final List<BuilderBase> builders;
        final Map<Vec3i, List<BuilderBase>> buildersByOrigin = new HashMap<>();
        final Set<Vec3i> claimedTileRailPositions = new HashSet<>();
        final Set<Long> forcedByUs = new HashSet<>();

        List<TerrainGrader.ColumnTask> gradeColumns = null;
        int gradeCursor = 0;

        Stage stage;
        int cursor = 0;
        int builtCount = 0;

        BuildJob(Player player, World world, List<CompiledPiece> pieces, TrackGraphSession.GradeMode gradeMode) {
            this.player = player;
            this.world = world;
            this.serverLevel = (world.internal instanceof ServerLevel sl) ? sl : null;
            this.serverWorld = (this.serverLevel != null) ? requireWorldAdapter().wrap(this.serverLevel) : null;
            this.creative = player.isCreative();
            this.gradeMode = (gradeMode != null) ? gradeMode : TrackGraphSession.GradeMode.OFF;
            this.pieces = pieces;
            this.builders = new ArrayList<>(pieces.size());
            if (this.creative && this.gradeMode != TrackGraphSession.GradeMode.OFF && this.serverLevel != null) {
                this.gradeColumns = TerrainGrader.planColumns(pieces, this.gradeMode);
                this.stage = this.gradeColumns.isEmpty() ? Stage.PREPARE : Stage.GRADE;
            } else {
                this.stage = Stage.PREPARE;
            }
        }

        private void ensureChunkForced(int cx, int cz) {
            if (serverLevel == null) {
                return;
            }
            long key = ChunkPos.asLong(cx, cz);
            if (!forcedByUs.contains(key) && !serverLevel.getForcedChunks().contains(key)) {
                serverLevel.setChunkForced(cx, cz, true);
                forcedByUs.add(key);
            }
            serverLevel.getChunk(cx, cz);
        }

        private void ensureChunksLoadedForPiece(CompiledPiece piece) {
            if (serverLevel == null) {
                return;
            }
            RailInfo info = piece.info();
            Vec3i origin = piece.originPos();
            double startX = origin.x;
            double startZ = origin.z;
            double endX;
            double endZ;
            if (info.customInfo != null && info.customInfo.placementPosition != null) {
                endX = origin.x + info.customInfo.placementPosition.x;
                endZ = origin.z + info.customInfo.placementPosition.z;
            } else {
                Vec3d ext = VecUtil.fromYaw(info.settings.length + 2.0, info.placementInfo.yaw);
                endX = origin.x + ext.x;
                endZ = origin.z + ext.z;
            }

            int oCX = origin.x >> 4;
            int oCZ = origin.z >> 4;
            int minCX = Math.max(oCX - 8, ((int) Math.floor(Math.min(startX, endX)) >> 4) - 1);
            int maxCX = Math.min(oCX + 8, ((int) Math.floor(Math.max(startX, endX)) >> 4) + 1);
            int minCZ = Math.max(oCZ - 8, ((int) Math.floor(Math.min(startZ, endZ)) >> 4) - 1);
            int maxCZ = Math.min(oCZ + 8, ((int) Math.floor(Math.max(startZ, endZ)) >> 4) + 1);

            for (int cz = minCZ; cz <= maxCZ; cz++) {
                for (int cx = minCX; cx <= maxCX; cx++) {
                    ensureChunkForced(cx, cz);
                }
            }
        }

        void releaseForcedChunks() {
            if (serverLevel != null && !forcedByUs.isEmpty()) {
                for (long key : forcedByUs) {
                    serverLevel.setChunkForced(ChunkPos.getX(key), ChunkPos.getZ(key), false);
                }
            }
            forcedByUs.clear();
        }

        boolean step(long deadlineNanos) {
            int total = pieces.size();
            if (total == 0) {
                releaseForcedChunks();
                return true;
            }
            boolean showProgress = total > 8;

            switch (stage) {
                case GRADE: {
                    int gTotal = gradeColumns != null ? gradeColumns.size() : 0;
                    int processed = 0;
                    while (gradeCursor < gTotal && processed < GRADE_COLS_PER_TICK) {
                        if (processed >= 16 && System.nanoTime() > deadlineNanos) {
                            break;
                        }
                        TerrainGrader.ColumnTask col = gradeColumns.get(gradeCursor);
                        ensureChunkForced(col.wx() >> 4, col.wz() >> 4);
                        TerrainGrader.applyColumn(serverWorld, col);
                        gradeCursor++;
                        processed++;
                    }
                    if (gTotal > 0) {
                        int pct = (gradeCursor * 100) / gTotal;
                        player.sendActionBarMessage(PlayerMessage.direct(
                                "[Track Studio] Grading terrain " + gradeCursor + "/" + gTotal + " (" + pct + "%)..."));
                    }
                    if (gradeCursor >= gTotal) {
                        gradeColumns = null;
                        stage = Stage.PREPARE;
                        cursor = 0;
                    }
                    return false;
                }
                case PREPARE: {
                    int processed = 0;
                    while (cursor < total && processed < PREPARE_PER_TICK) {
                        if (processed > 0 && System.nanoTime() > deadlineNanos) {
                            break;
                        }
                        CompiledPiece piece = pieces.get(cursor);
                        RailInfo info = piece.info();
                        ensureChunksLoadedForPiece(piece);

                        ModCore.info("[Track Studio] Build piece: type=%s len=%d origin=%s attach=%s start=(%.2f,%.2f,%.2f) yaw=%.1f end=(%.2f,%.2f,%.2f) endYaw=%.1f ctrl1=%s ctrl2=%s",
                                info.settings.type,
                                info.settings.length,
                                piece.originPos(),
                                piece.attachToParentSwitch(),
                                info.placementInfo.placementPosition.x,
                                info.placementInfo.placementPosition.y,
                                info.placementInfo.placementPosition.z,
                                info.placementInfo.yaw,
                                info.customInfo != null ? info.customInfo.placementPosition.x : 0.0,
                                info.customInfo != null ? info.customInfo.placementPosition.y : 0.0,
                                info.customInfo != null ? info.customInfo.placementPosition.z : 0.0,
                                info.customInfo != null ? info.customInfo.yaw : 0.0,
                                info.placementInfo.control,
                                info.customInfo != null ? info.customInfo.control : null
                        );

                        BuilderBase builder = info.getBuilder(world, piece.originPos());
                        if (builder == null) {
                            releaseForcedChunks();
                            player.sendMessage(PlayerMessage.direct("[Track Studio] Invalid track piece at " + piece.originPos() + "."));
                            new BuildResultPacket(false, piece.originPos()).sendToPlayer(player);
                            stage = Stage.DONE;
                            return true;
                        }
                        Set<Vec3i> avoidPositions = null;
                        if (info.settings.type == TrackItems.SWITCH && cursor + 1 < total) {
                            CompiledPiece nextPiece = pieces.get(cursor + 1);
                            if (nextPiece.attachToParentSwitch() && nextPiece.originPos().equals(piece.originPos())) {
                                BuilderBase childPreview = nextPiece.info().getBuilder(world, nextPiece.originPos());
                                if (childPreview != null) {
                                    avoidPositions = new HashSet<>();
                                    for (TrackBase t : childPreview.getTracksForRender()) {
                                        avoidPositions.add(t.getPos());
                                    }
                                }
                            }
                        }
                        CommitGraphPacket.avoidTileRailCollision(world, builder, claimedTileRailPositions, avoidPositions);
                        List<TrackBase> tracks = builder.getTracksForRender();

                        // Allow close-range junctions (different originPos with overlapping TrackGags)
                        // to stack cleanly without blocking canBuild().
                        for (TrackBase t : tracks) {
                            if (t instanceof TrackGag) {
                                t.setFlexible();
                            }
                        }
                        if (!builders.isEmpty()) {
                            builder.overrideFlexible = true;
                        }

                        List<BuilderBase> existingAtOrigin = buildersByOrigin.get(piece.originPos());
                        if (existingAtOrigin != null && !existingAtOrigin.isEmpty() && piece.attachToParentSwitch()) {
                            BuilderBase match = CommitGraphPacket.findMatchingSwitchParent(existingAtOrigin, info.placementInfo.yaw);
                            if (match != null) {
                                Vec3i parentPos = CommitGraphPacket.getTrueParentPos(match);
                                for (TrackBase t : tracks) {
                                    if (t instanceof TrackRail) {
                                        t.overrideParent(parentPos);
                                    }
                                }
                            }
                        }
                        buildersByOrigin.computeIfAbsent(piece.originPos(), k -> new ArrayList<>()).add(builder);
                        if (creative && ConfigDamage.creativePlacementClearsBlocks) {
                            builder.clearArea();
                        }
                        builders.add(builder);
                        cursor++;
                        processed++;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(PlayerMessage.direct(
                                "[Track Studio] Preparing " + cursor + "/" + total + " (" + pct + "%)..."));
                    }
                    if (cursor >= total) {
                        stage = Stage.VALIDATE;
                        cursor = 0;
                    }
                    return false;
                }
                case VALIDATE: {
                    int processed = 0;
                    while (cursor < total && processed < VALIDATE_PER_TICK) {
                        if (processed > 0 && System.nanoTime() > deadlineNanos) {
                            break;
                        }
                        if (!builders.get(cursor).canBuild()) {
                            releaseForcedChunks();
                            Vec3i blockedPos = pieces.get(cursor).originPos();
                            player.sendMessage(PlayerMessage.direct(
                                    "[Track Studio] Placement blocked at " + blockedPos + ". Nothing was built. Press [M] to adjust and retry."));
                            new BuildResultPacket(false, blockedPos).sendToPlayer(player);
                            stage = Stage.DONE;
                            return true;
                        }
                        cursor++;
                        processed++;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(PlayerMessage.direct(
                                "[Track Studio] Validating " + cursor + "/" + total + " (" + pct + "%)..."));
                    }
                    if (cursor >= total) {
                        stage = Stage.BUILD;
                        cursor = 0;
                    }
                    return false;
                }
                case BUILD: {
                    int processed = 0;
                    while (cursor < total && processed < BUILD_PER_TICK) {
                        if (processed > 0 && System.nanoTime() > deadlineNanos) {
                            break;
                        }
                        if (creative) {
                            builders.get(cursor).build();
                            builtCount++;
                        } else {
                            CompiledPiece piece = pieces.get(cursor);
                            if (piece.info().build(player, piece.originPos(), true) != null) {
                                builtCount++;
                            } else {
                                releaseForcedChunks();
                                player.sendMessage(PlayerMessage.direct(
                                        "[Track Studio] Missing materials after placing " + builtCount + "/" + total + " piece(s)."));
                                new BuildResultPacket(false, piece.originPos()).sendToPlayer(player);
                                stage = Stage.DONE;
                                return true;
                            }
                        }
                        cursor++;
                        processed++;
                    }
                    if (cursor >= total) {
                        releaseForcedChunks();
                        String msg = "[Track Studio] Built " + builtCount + " track piece(s).";
                        if (showProgress) {
                            player.sendActionBarMessage(PlayerMessage.direct(msg));
                        }
                        player.sendMessage(PlayerMessage.direct(msg));
                        new BuildResultPacket(true).sendToPlayer(player);
                        stage = Stage.DONE;
                        return true;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(PlayerMessage.direct(
                                "[Track Studio] Building " + cursor + "/" + total + " (" + pct + "%)..."));
                    }
                    return false;
                }
                default:
                    releaseForcedChunks();
                    return true;
            }
        }
    }

    public static void receiveBatch(Player player, World world, long batchId, int batchIndex, int batchCount,
                                    List<CompiledPiece> pieces, TrackGraphSession.GradeMode gradeMode) {
        if (batchCount <= 1) {
            if (!pieces.isEmpty()) {
                ACTIVE_JOBS.add(new BuildJob(player, world, pieces, gradeMode));
            }
            return;
        }
        if (batchIndex < 0 || batchIndex >= batchCount) {
            return;
        }
        String key = player.internal.getUUID() + ":" + batchId;
        PendingBatch pending = PENDING_BATCHES.computeIfAbsent(key,
                k -> new PendingBatch(player, world, batchCount, gradeMode, serverTick));
        if (pending.expectedCount != batchCount) {
            PENDING_BATCHES.remove(key);
            new BuildResultPacket(false).sendToPlayer(pending.player);
            return;
        }
        if (pending.slots.get(batchIndex) == null) {
            pending.slots.set(batchIndex, pieces);
            pending.receivedCount++;
        }
        if (pending.receivedCount >= pending.expectedCount) {
            PENDING_BATCHES.remove(key);
            List<CompiledPiece> combined = new ArrayList<>();
            for (List<CompiledPiece> slot : pending.slots) {
                if (slot != null) {
                    combined.addAll(slot);
                }
            }
            if (!combined.isEmpty()) {
                ACTIVE_JOBS.add(new BuildJob(pending.player, pending.world, combined, pending.gradeMode));
            } else {
                new BuildResultPacket(false).sendToPlayer(pending.player);
            }
        }
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        serverTick++;
        if (!PENDING_BATCHES.isEmpty()) {
            Iterator<Map.Entry<String, PendingBatch>> it = PENDING_BATCHES.entrySet().iterator();
            while (it.hasNext()) {
                PendingBatch pending = it.next().getValue();
                if (serverTick - pending.createdTick > PENDING_EXPIRE_TICKS) {
                    new BuildResultPacket(false).sendToPlayer(pending.player);
                    it.remove();
                }
            }
        }
        if (ACTIVE_JOBS.isEmpty()) {
            return;
        }
        long deadline = System.nanoTime() + TICK_BUDGET_NANOS;
        BuildJob job = ACTIVE_JOBS.peek();
        if (job == null) {
            return;
        }
        boolean done;
        try {
            done = job.step(deadline);
        } catch (Exception e) {
            job.releaseForcedChunks();
            ModCore.error("[Track Studio] ServerBuildQueue error: %s", e.toString());
            job.player.sendMessage(PlayerMessage.direct("[Track Studio] Build aborted due to an internal error."));
            new BuildResultPacket(false).sendToPlayer(job.player);
            done = true;
        }
        if (done) {
            ACTIVE_JOBS.poll();
        }
    }

    public static void onServerStopping(ServerStoppingEvent event) {
        for (BuildJob job : ACTIVE_JOBS) {
            job.releaseForcedChunks();
        }
        ACTIVE_JOBS.clear();
        PENDING_BATCHES.clear();
    }
}
