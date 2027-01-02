package irstudio.core.net;

import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.net.INetworkAdapter;
import irstudio.core.adapters.rail.IRailInfo;
import irstudio.core.adapters.rail.RailTrackType;
import irstudio.core.adapters.server.IRailBuildHandle;
import irstudio.core.adapters.server.IRailBuildSession;
import irstudio.core.adapters.server.IServerAdapter;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.adapters.world.IServerWorld;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Tick-budgeted server-side track build queue supporting kilometer-scale graphs:
 * - Reassembles multi-packet batches sent by GraphCommitService.sendAll(...)
 * - Temporarily force-loads chunks spanned by each piece and releases them on completion/abort/shutdown
 * - Runs GRADE -> PREPARE -> VALIDATE -> BUILD within a 15ms/tick budget with action-bar progress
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
    private static IMathAdapter mathAdapter;
    private static INetworkAdapter networkAdapter;
    private static IServerAdapter serverAdapter;
    private static long serverTick = 0L;

    public static void init(IMathAdapter math, INetworkAdapter network, IServerAdapter server) {
        mathAdapter = Objects.requireNonNull(math, "math");
        networkAdapter = Objects.requireNonNull(network, "network");
        serverAdapter = Objects.requireNonNull(server, "server");
    }

    private static IMathAdapter requireMathAdapter() {
        if (mathAdapter == null) {
            throw new IllegalStateException("ServerBuildQueue not initialized; call init(IMathAdapter, INetworkAdapter, IServerAdapter) first.");
        }
        return mathAdapter;
    }

    private static INetworkAdapter requireNetworkAdapter() {
        if (networkAdapter == null) {
            throw new IllegalStateException("ServerBuildQueue not initialized; call init(IMathAdapter, INetworkAdapter, IServerAdapter) first.");
        }
        return networkAdapter;
    }

    private static IServerAdapter requireServerAdapter() {
        if (serverAdapter == null) {
            throw new IllegalStateException("ServerBuildQueue not initialized; call init(IMathAdapter, INetworkAdapter, IServerAdapter) first.");
        }
        return serverAdapter;
    }

    private static long packChunkPos(int cx, int cz) {
        return (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
    }

    private static int unpackChunkX(long key) {
        return (int) (key >> 32);
    }

    private static int unpackChunkZ(long key) {
        return (int) key;
    }

    private ServerBuildQueue() {
    }

    private static final class PendingBatch {
        final IServerPlayer player;
        final IServerWorld world;
        final int expectedCount;
        final TrackGraphSession.GradeMode gradeMode;
        final List<List<CompiledPiece>> slots;
        int receivedCount = 0;
        final long createdTick;

        PendingBatch(IServerPlayer player, IServerWorld world, int expectedCount, TrackGraphSession.GradeMode gradeMode, long createdTick) {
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
        final IServerPlayer player;
        final IServerWorld world;
        final boolean creative;
        final TrackGraphSession.GradeMode gradeMode;
        final List<CompiledPiece> pieces;
        final IRailBuildSession buildSession;
        final List<IRailBuildHandle> handles;
        final Set<Long> forcedByUs = new HashSet<>();

        List<TerrainGrader.ColumnTask> gradeColumns = null;
        int gradeCursor = 0;

        Stage stage;
        int cursor = 0;
        int builtCount = 0;

        BuildJob(IServerPlayer player, IServerWorld world, List<CompiledPiece> pieces, TrackGraphSession.GradeMode gradeMode) {
            this.player = player;
            this.world = world;
            this.creative = player.isCreative();
            this.gradeMode = (gradeMode != null) ? gradeMode : TrackGraphSession.GradeMode.OFF;
            this.pieces = pieces;
            this.buildSession = requireServerAdapter().createBuildSession(world, this.creative);
            this.handles = new ArrayList<>(pieces.size());
            if (this.creative && this.gradeMode != TrackGraphSession.GradeMode.OFF && this.world.canGradeTerrain()) {
                this.gradeColumns = TerrainGrader.planColumns(requireMathAdapter(), pieces, this.gradeMode);
                this.stage = this.gradeColumns.isEmpty() ? Stage.PREPARE : Stage.GRADE;
            } else {
                this.stage = Stage.PREPARE;
            }
        }

        private void ensureChunkForced(int cx, int cz) {
            if (!world.canGradeTerrain()) {
                return;
            }
            long key = packChunkPos(cx, cz);
            if (!forcedByUs.contains(key) && !world.isChunkForced(cx, cz)) {
                world.setChunkForced(cx, cz, true);
                forcedByUs.add(key);
            }
            world.loadChunk(cx, cz);
        }

        private void ensureChunksLoadedForPiece(CompiledPiece piece) {
            if (!world.canGradeTerrain()) {
                return;
            }
            IRailInfo info = piece.info();
            IVec3i origin = piece.originPos();
            double startX = origin.x();
            double startZ = origin.z();
            double endX;
            double endZ;
            if (info.hasCustomEnd() && info.endPos() != null) {
                IVec3d end = info.endPos();
                endX = origin.x() + end.x();
                endZ = origin.z() + end.z();
            } else {
                IVec3d ext = requireMathAdapter().fromYaw(info.length() + 2.0, info.startYaw());
                endX = origin.x() + ext.x();
                endZ = origin.z() + ext.z();
            }

            int oCX = origin.x() >> 4;
            int oCZ = origin.z() >> 4;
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
            if (world.canGradeTerrain() && !forcedByUs.isEmpty()) {
                for (long key : forcedByUs) {
                    world.setChunkForced(unpackChunkX(key), unpackChunkZ(key), false);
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
                        TerrainGrader.applyColumn(world, col);
                        gradeCursor++;
                        processed++;
                    }
                    if (gTotal > 0) {
                        int pct = (gradeCursor * 100) / gTotal;
                        player.sendActionBarMessage(
                                "[Track Studio] Grading terrain " + gradeCursor + "/" + gTotal + " (" + pct + "%)...");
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
                        IRailInfo info = piece.info();
                        IVec3i origin = piece.originPos();
                        ensureChunksLoadedForPiece(piece);

                        IVec3d start = info.startPos();
                        IVec3d end = info.hasCustomEnd() ? info.endPos() : null;
                        requireServerAdapter().logInfo(String.format(
                                Locale.ROOT,
                                "[Track Studio] Build piece: type=%s len=%d origin=%s attach=%s start=(%.2f,%.2f,%.2f) yaw=%.1f end=(%.2f,%.2f,%.2f) endYaw=%.1f ctrl1=%s ctrl2=%s",
                                info.trackType(),
                                info.length(),
                                origin,
                                piece.attachToParentSwitch(),
                                start != null ? start.x() : 0.0,
                                start != null ? start.y() : 0.0,
                                start != null ? start.z() : 0.0,
                                info.startYaw(),
                                end != null ? end.x() : 0.0,
                                end != null ? end.y() : 0.0,
                                end != null ? end.z() : 0.0,
                                info.endYaw(),
                                info.startControl(),
                                info.endControl()
                        ));

                        CompiledPiece nextSwitchChild = null;
                        if (info.trackType() == RailTrackType.SWITCH && cursor + 1 < total) {
                            CompiledPiece nextPiece = pieces.get(cursor + 1);
                            if (nextPiece.attachToParentSwitch() && nextPiece.originPos().equals(origin)) {
                                nextSwitchChild = nextPiece;
                            }
                        }
                        IRailBuildHandle handle = buildSession.preparePiece(piece, nextSwitchChild, !handles.isEmpty());
                        if (handle == null) {
                            releaseForcedChunks();
                            player.sendMessage("[Track Studio] Invalid track piece at " + origin + ".");
                            requireNetworkAdapter().sendBuildResult(player, false, origin);
                            stage = Stage.DONE;
                            return true;
                        }
                        handles.add(handle);
                        cursor++;
                        processed++;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(
                                "[Track Studio] Preparing " + cursor + "/" + total + " (" + pct + "%)...");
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
                        if (!handles.get(cursor).canBuild()) {
                            releaseForcedChunks();
                            IVec3i blockedPos = pieces.get(cursor).originPos();
                            player.sendMessage(
                                    "[Track Studio] Placement blocked at " + blockedPos + ". Nothing was built. Press [M] to adjust and retry.");
                            requireNetworkAdapter().sendBuildResult(player, false, blockedPos);
                            stage = Stage.DONE;
                            return true;
                        }
                        cursor++;
                        processed++;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(
                                "[Track Studio] Validating " + cursor + "/" + total + " (" + pct + "%)...");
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
                        if (handles.get(cursor).build(player, creative)) {
                            builtCount++;
                        } else {
                            releaseForcedChunks();
                            CompiledPiece piece = pieces.get(cursor);
                            player.sendMessage(
                                    "[Track Studio] Missing materials after placing " + builtCount + "/" + total + " piece(s).");
                            requireNetworkAdapter().sendBuildResult(player, false, piece.originPos());
                            stage = Stage.DONE;
                            return true;
                        }
                        cursor++;
                        processed++;
                    }
                    if (cursor >= total) {
                        releaseForcedChunks();
                        String msg = "[Track Studio] Built " + builtCount + " track piece(s).";
                        if (showProgress) {
                            player.sendActionBarMessage(msg);
                        }
                        player.sendMessage(msg);
                        requireNetworkAdapter().sendBuildResult(player, true);
                        stage = Stage.DONE;
                        return true;
                    }
                    if (showProgress) {
                        int pct = (cursor * 100) / total;
                        player.sendActionBarMessage(
                                "[Track Studio] Building " + cursor + "/" + total + " (" + pct + "%)...");
                    }
                    return false;
                }
                default:
                    releaseForcedChunks();
                    return true;
            }
        }
    }

    public static void receiveBatch(IServerPlayer player, IServerWorld world, long batchId, int batchIndex, int batchCount,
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
        String key = player.getUuidString() + ":" + batchId;
        PendingBatch pending = PENDING_BATCHES.computeIfAbsent(key,
                k -> new PendingBatch(player, world, batchCount, gradeMode, serverTick));
        if (pending.expectedCount != batchCount) {
            PENDING_BATCHES.remove(key);
            requireNetworkAdapter().sendBuildResult(pending.player, false);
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
                requireNetworkAdapter().sendBuildResult(pending.player, false);
            }
        }
    }

    public static void onServerTick() {
        serverTick++;
        if (!PENDING_BATCHES.isEmpty()) {
            Iterator<Map.Entry<String, PendingBatch>> it = PENDING_BATCHES.entrySet().iterator();
            while (it.hasNext()) {
                PendingBatch pending = it.next().getValue();
                if (serverTick - pending.createdTick > PENDING_EXPIRE_TICKS) {
                    requireNetworkAdapter().sendBuildResult(pending.player, false);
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
            requireServerAdapter().logError("[Track Studio] ServerBuildQueue error: " + e);
            job.player.sendMessage("[Track Studio] Build aborted due to an internal error.");
            requireNetworkAdapter().sendBuildResult(job.player, false);
            done = true;
        }
        if (done) {
            ACTIVE_JOBS.poll();
        }
    }

    public static void onServerStopping() {
        for (BuildJob job : ACTIVE_JOBS) {
            job.releaseForcedChunks();
        }
        ACTIVE_JOBS.clear();
        PENDING_BATCHES.clear();
    }
}
