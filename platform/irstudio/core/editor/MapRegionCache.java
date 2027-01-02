package irstudio.core.editor;

import irstudio.core.adapters.client.IClientAdapter;
import irstudio.core.adapters.graphics.IDynamicTexture;
import irstudio.core.adapters.graphics.IGraphicsAdapter;
import irstudio.core.adapters.world.IClientWorldAdapter;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Streaming 256×256 region-tile terrain cache for the 2D Track Studio.
 * Uses O(1) LevelChunk heightmaps, budgeted per-frame baking, LRU VRAM eviction
 * (64 tiles = 2km × 2km active), and atomic per-world gzipped disk persistence.
 */
public class MapRegionCache {
    public static final int REGION_SHIFT = 8;
    public static final int REGION_SIZE = 1 << REGION_SHIFT; // 256 blocks (16×16 chunks)
    private static final int REGION_MASK = REGION_SIZE - 1;
    private static final int CHUNKS_PER_REGION = 16;
    private static final int CHUNK_COUNT = CHUNKS_PER_REGION * CHUNKS_PER_REGION; // 256
    private static final int PIXELS_PER_CHUNK = 16 * 16; // 256

    private static final int MAX_GPU_TILES = 64;
    private static final int RAIL_TINT = 0xFFE69138;
    private static final int EMPTY_COLOR = 0xFF1F262E;

    private static final int FILE_MAGIC = 0x49524D31; // "IRM1"
    private static final int FILE_VERSION = 4;
    private static final int LAVA_COLOR = 0xFFE85D1A;

    public enum MapViewMode {
        TOPO("Topo"),
        CUT_FILL("CutFill"),
        FLAT("Flat");

        public final String label;

        MapViewMode(String label) {
            this.label = label;
        }

        public MapViewMode next() {
            MapViewMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private MapViewMode viewMode = MapViewMode.TOPO;
    private int referenceY = 64;

    public MapViewMode getViewMode() {
        return viewMode;
    }

    public void setViewMode(MapViewMode mode) {
        if (mode != null && mode != this.viewMode) {
            this.viewMode = mode;
        }
    }

    public MapViewMode cycleViewMode() {
        this.viewMode = this.viewMode.next();
        return this.viewMode;
    }

    public void setReferenceY(int refY) {
        this.referenceY = refY;
    }

    public int getReferenceY() {
        return referenceY;
    }

    private static final int PASSIVE_SCAN_RADIUS = 16;
    private static final int[][] SPIRAL_OFFSETS = buildSpiralOffsets(PASSIVE_SCAN_RADIUS);

    private static final MapRegionCache INSTANCE = new MapRegionCache();
    private static IGraphicsAdapter graphics;
    private static IClientWorldAdapter world;
    private static IClientAdapter client;

    public static void init(IGraphicsAdapter graphicsAdapter, IClientWorldAdapter worldAdapter, IClientAdapter clientAdapter) {
        graphics = Objects.requireNonNull(graphicsAdapter, "graphicsAdapter");
        world = Objects.requireNonNull(worldAdapter, "worldAdapter");
        client = Objects.requireNonNull(clientAdapter, "clientAdapter");
    }

    private static IGraphicsAdapter requireGraphics() {
        if (graphics == null) {
            throw new IllegalStateException("MapRegionCache not initialized; call init(IGraphicsAdapter, IClientWorldAdapter, IClientAdapter) first.");
        }
        return graphics;
    }

    private static IClientWorldAdapter requireWorld() {
        if (world == null) {
            throw new IllegalStateException("MapRegionCache not initialized; call init(IGraphicsAdapter, IClientWorldAdapter, IClientAdapter) first.");
        }
        return world;
    }

    private static IClientAdapter requireClient() {
        if (client == null) {
            throw new IllegalStateException("MapRegionCache not initialized; call init(IGraphicsAdapter, IClientWorldAdapter, IClientAdapter) first.");
        }
        return client;
    }

    public static MapRegionCache get() {
        return INSTANCE;
    }

    public static final class RegionTile {
        public final int rx;
        public final int rz;
        public final int minX;
        public final int minZ;
        final int[] argb = new int[REGION_SIZE * REGION_SIZE];
        final short[] surfaceY = new short[REGION_SIZE * REGION_SIZE];
        final short[] groundY = new short[REGION_SIZE * REGION_SIZE];
        final byte[] waterDepth = new byte[REGION_SIZE * REGION_SIZE];
        final boolean[] chunkBaked = new boolean[CHUNK_COUNT];
        final int[] chunkRefreshGen = new int[CHUNK_COUNT];

        public IDynamicTexture texture;
        MapViewMode renderedMode = null;
        int renderedRefY = Integer.MIN_VALUE;
        boolean gpuDirty = false;
        boolean diskDirty = false;
        long lastAccessTick = 0L;

        RegionTile(int rx, int rz) {
            this.rx = rx;
            this.rz = rz;
            this.minX = rx << REGION_SHIFT;
            this.minZ = rz << REGION_SHIFT;
            Arrays.fill(this.surfaceY, Short.MIN_VALUE);
            Arrays.fill(this.groundY, Short.MIN_VALUE);
        }

        void writePixel(int rxLocal, int rzLocal, int argbVal, short surfY, short gndY, byte depth) {
            int idx = (rzLocal << REGION_SHIFT) | rxLocal;
            argb[idx] = argbVal;
            surfaceY[idx] = surfY;
            groundY[idx] = gndY;
            waterDepth[idx] = depth;
        }

        public void setSmoothFilter(boolean smooth) {
            if (texture != null) {
                texture.setLinearFilter(smooth);
            }
        }

        void rebuildDisplayPixels(MapViewMode mode, int refY, RegionTile northTile, RegionTile westTile) {
            if (texture == null) {
                return;
            }
            int refGroundY = refY - 1;
            for (int lz = 0; lz < REGION_SIZE; lz++) {
                int row = lz << REGION_SHIFT;
                for (int lx = 0; lx < REGION_SIZE; lx++) {
                    int idx = row | lx;
                    int base = argb[idx];
                    if (base == 0) {
                        continue;
                    }
                    int outColor = base;
                    if (base != RAIL_TINT && mode != MapViewMode.FLAT) {
                        int r = (base >>> 16) & 0xFF;
                        int g = (base >>> 8) & 0xFF;
                        int b = base & 0xFF;
                        int depth = waterDepth[idx] & 0xFF;
                        short sy = surfaceY[idx];
                        short gyRaw = groundY[idx];
                        int visY = (sy != Short.MIN_VALUE) ? (sy - 1) : 64;
                        int gndY = (gyRaw != Short.MIN_VALUE) ? (gyRaw - 1) : visY;

                        int nVisY = visY;
                        int nGndY = gndY;
                        int nDepth = depth;
                        if (lz > 0) {
                            int nIdx = idx - REGION_SIZE;
                            short nsy = surfaceY[nIdx];
                            if (nsy != Short.MIN_VALUE) {
                                nVisY = nsy - 1;
                                short ngy = groundY[nIdx];
                                nGndY = (ngy != Short.MIN_VALUE) ? (ngy - 1) : nVisY;
                                nDepth = waterDepth[nIdx] & 0xFF;
                            }
                        } else if (northTile != null) {
                            int nIdx = ((REGION_SIZE - 1) << REGION_SHIFT) | lx;
                            short nsy = northTile.surfaceY[nIdx];
                            if (nsy != Short.MIN_VALUE) {
                                nVisY = nsy - 1;
                                short ngy = northTile.groundY[nIdx];
                                nGndY = (ngy != Short.MIN_VALUE) ? (ngy - 1) : nVisY;
                                nDepth = northTile.waterDepth[nIdx] & 0xFF;
                            }
                        }

                        int wVisY = visY;
                        int wGndY = gndY;
                        int wDepth = depth;
                        if (lx > 0) {
                            int wIdx = idx - 1;
                            short wsy = surfaceY[wIdx];
                            if (wsy != Short.MIN_VALUE) {
                                wVisY = wsy - 1;
                                short wgy = groundY[wIdx];
                                wGndY = (wgy != Short.MIN_VALUE) ? (wgy - 1) : wVisY;
                                wDepth = waterDepth[wIdx] & 0xFF;
                            }
                        } else if (westTile != null) {
                            int wIdx = row | (REGION_SIZE - 1);
                            short wsy = westTile.surfaceY[wIdx];
                            if (wsy != Short.MIN_VALUE) {
                                wVisY = wsy - 1;
                                short wgy = westTile.groundY[wIdx];
                                wGndY = (wgy != Short.MIN_VALUE) ? (wgy - 1) : wVisY;
                                wDepth = westTile.waterDepth[wIdx] & 0xFF;
                            }
                        }

                        double shade;
                        if (depth == 0) {
                            int dN = visY - nVisY;
                            int dW = visY - wVisY;
                            int slope = dN + dW;
                            double alt = Math.max(-0.08, Math.min(0.14, (visY - 64) * 0.0018));
                            if (slope > 0) {
                                shade = Math.min(1.22, 1.0 + alt + 0.06 + slope * 0.030);
                            } else if (slope < 0) {
                                shade = Math.max(0.58, 1.0 + alt - 0.11 + slope * 0.045);
                            } else {
                                shade = 1.0 + alt;
                            }

                            // Ground-only 10m index contours (never wrapping tree canopies)
                            boolean c10 = (Math.floorDiv(gndY, 10) != Math.floorDiv(nGndY, 10))
                                    || (Math.floorDiv(gndY, 10) != Math.floorDiv(wGndY, 10));
                            if (c10) {
                                shade *= (mode == MapViewMode.TOPO ? 0.84 : 0.86);
                            }
                        } else {
                            if (nDepth == 0 || wDepth == 0) {
                                // Crisp shoreline shadow along land-water edge
                                shade = 0.84;
                            } else {
                                int bedSlope = ((visY - depth) - (nVisY - nDepth)) + ((visY - depth) - (wVisY - wDepth));
                                shade = Math.max(0.90, Math.min(1.08, 1.0 + bedSlope * 0.025));
                            }
                        }

                        r = clampByte((int) Math.round(r * shade));
                        g = clampByte((int) Math.round(g * shade));
                        b = clampByte((int) Math.round(b * shade));

                        if (mode == MapViewMode.CUT_FILL) {
                            int dy = gndY - refGroundY;
                            int tr, tg, tb;
                            double alpha;
                            if (dy == 0) {
                                tr = 56; tg = 220; tb = 110;
                                alpha = 0.28;
                            } else if (dy > 0) {
                                if (dy <= 4) {
                                    tr = 250; tg = 195; tb = 55;
                                } else if (dy <= 12) {
                                    tr = 245; tg = 115; tb = 35;
                                } else {
                                    tr = 225; tg = 45; tb = 55;
                                }
                                alpha = Math.min(0.66, 0.20 + dy * 0.028);
                            } else {
                                int ady = -dy;
                                if (ady <= 4) {
                                    tr = 70; tg = 200; tb = 250;
                                } else if (ady <= 12) {
                                    tr = 45; tg = 125; tb = 245;
                                } else {
                                    tr = 60; tg = 70; tb = 200;
                                }
                                alpha = Math.min(0.66, 0.20 + ady * 0.028);
                            }
                            double inv = 1.0 - alpha;
                            r = clampByte((int) Math.round(r * inv + tr * alpha));
                            g = clampByte((int) Math.round(g * inv + tg * alpha));
                            b = clampByte((int) Math.round(b * inv + tb * alpha));
                        }
                        outColor = 0xFF000000 | (r << 16) | (g << 8) | b;
                    }
                    texture.setPixelArgb(lx, lz, outColor);
                }
            }
            renderedMode = mode;
            renderedRefY = refY;
            gpuDirty = true;
        }

        void ensureTexture() {
            if (texture != null) {
                return;
            }
            String path = "irtrackstudio_region_" + Math.floorMod(rx, 100000) + "_" + (rx < 0 ? "n" : "p")
                    + "_" + Math.floorMod(rz, 100000) + "_" + (rz < 0 ? "n" : "p");
            texture = requireGraphics().createDynamicTexture(path, REGION_SIZE, REGION_SIZE);
            texture.setLinearFilter(false);
            renderedMode = null;
            gpuDirty = true;
        }

        void uploadIfDirty() {
            if (gpuDirty && texture != null) {
                texture.upload();
                gpuDirty = false;
            }
        }

        void releaseGpu() {
            IDynamicTexture tex = texture;
            texture = null;
            gpuDirty = false;
            if (tex != null) {
                tex.close();
            }
        }
    }

    private static final class TileSnapshot {
        private final int rx;
        private final int rz;
        private final int[] chunkIndices;
        private final int[] chunkColors;
        private final short[] chunkHeights;
        private final short[] chunkGroundHeights;
        private final byte[] chunkWaterDepth;

        private TileSnapshot(int rx, int rz, int[] chunkIndices, int[] chunkColors, short[] chunkHeights, short[] chunkGroundHeights, byte[] chunkWaterDepth) {
            this.rx = rx;
            this.rz = rz;
            this.chunkIndices = chunkIndices;
            this.chunkColors = chunkColors;
            this.chunkHeights = chunkHeights;
            this.chunkGroundHeights = chunkGroundHeights;
            this.chunkWaterDepth = chunkWaterDepth;
        }

        private int rx() {
            return rx;
        }

        private int rz() {
            return rz;
        }

        private int[] chunkIndices() {
            return chunkIndices;
        }

        private int[] chunkColors() {
            return chunkColors;
        }

        private short[] chunkHeights() {
            return chunkHeights;
        }

        private short[] chunkGroundHeights() {
            return chunkGroundHeights;
        }

        private byte[] chunkWaterDepth() {
            return chunkWaterDepth;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof TileSnapshot)) return false;
            TileSnapshot that = (TileSnapshot) o;
            return rx == that.rx
                    && rz == that.rz
                    && Arrays.equals(chunkIndices, that.chunkIndices)
                    && Arrays.equals(chunkColors, that.chunkColors)
                    && Arrays.equals(chunkHeights, that.chunkHeights)
                    && Arrays.equals(chunkGroundHeights, that.chunkGroundHeights)
                    && Arrays.equals(chunkWaterDepth, that.chunkWaterDepth);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(rx, rz);
            result = 31 * result + Arrays.hashCode(chunkIndices);
            result = 31 * result + Arrays.hashCode(chunkColors);
            result = 31 * result + Arrays.hashCode(chunkHeights);
            result = 31 * result + Arrays.hashCode(chunkGroundHeights);
            result = 31 * result + Arrays.hashCode(chunkWaterDepth);
            return result;
        }

        @Override
        public String toString() {
            return "TileSnapshot[rx=" + rx
                    + ", rz=" + rz
                    + ", chunkIndices=" + Arrays.toString(chunkIndices)
                    + ", chunkColors=" + Arrays.toString(chunkColors)
                    + ", chunkHeights=" + Arrays.toString(chunkHeights)
                    + ", chunkGroundHeights=" + Arrays.toString(chunkGroundHeights)
                    + ", chunkWaterDepth=" + Arrays.toString(chunkWaterDepth) + "]";
        }
    }

    private final Map<Long, RegionTile> tiles = new HashMap<>();
    private final Set<Long> diskMissingKeys = new HashSet<>();
    private final ExecutorService ioExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "IRTrackStudio-MapIO");
        t.setDaemon(true);
        return t;
    });

    private String currentWorldKey = null;
    private long accessCounter = 0L;
    private int refreshGeneration = 1;
    private long tickCounter = 0L;
    private int lastPlayerChunkX = Integer.MIN_VALUE;
    private int lastPlayerChunkZ = Integer.MIN_VALUE;
    private int passiveSpiralIdx = 0;

    private final int[] chunkArgb = new int[PIXELS_PER_CHUNK];
    private final short[] chunkSurfaceY = new short[PIXELS_PER_CHUNK];
    private final short[] chunkGroundY = new short[PIXELS_PER_CHUNK];
    private final byte[] chunkWaterDepth = new byte[PIXELS_PER_CHUNK];

    private MapRegionCache() {
    }

    private static long regionKey(int rx, int rz) {
        return (((long) rx) << 32) | (rz & 0xFFFFFFFFL);
    }

    private static int[][] buildSpiralOffsets(int maxR) {
        List<int[]> list = new ArrayList<>((maxR * 2 + 1) * (maxR * 2 + 1));
        int maxRSq = maxR * maxR;
        for (int dz = -maxR; dz <= maxR; dz++) {
            for (int dx = -maxR; dx <= maxR; dx++) {
                if (dx * dx + dz * dz <= maxRSq) {
                    list.add(new int[]{dx, dz});
                }
            }
        }
        list.sort(Comparator.comparingInt(o -> o[0] * o[0] + o[1] * o[1]));
        return list.toArray(new int[0][]);
    }

    private File getWorldCacheDir(String worldKey) {
        return new File(requireWorld().getGameDirectory(), "irtrackstudio_map/" + worldKey);
    }

    private void ensureWorldContext() {
        IClientWorldAdapter w = requireWorld();
        if (!w.hasWorld()) {
            if (currentWorldKey != null || !tiles.isEmpty()) {
                resetAndFlush();
            }
            return;
        }
        String key = w.getWorldCacheKey();
        if (key == null) {
            if (currentWorldKey != null || !tiles.isEmpty()) {
                resetAndFlush();
            }
            return;
        }
        if (!key.equals(currentWorldKey)) {
            resetAndFlush();
            currentWorldKey = key;
        }
    }

    public void resetAndFlush() {
        flushDirtyToDisk();
        for (RegionTile tile : tiles.values()) {
            tile.releaseGpu();
        }
        tiles.clear();
        if (world != null) {
            world.clearBlockColorCache();
        }
        diskMissingKeys.clear();
        currentWorldKey = null;
        lastPlayerChunkX = Integer.MIN_VALUE;
        lastPlayerChunkZ = Integer.MIN_VALUE;
        passiveSpiralIdx = 0;
    }

    /**
     * Bumps the refresh generation so currently loaded chunks re-bake smoothly in place
     * (catching newly placed tracks or terrain edits) without clearing the map.
     */
    public void markLoadedChunksForRefresh() {
        ensureWorldContext();
        refreshGeneration++;
    }

    public void onClientTick() {
        ensureWorldContext();
        IClientWorldAdapter w = requireWorld();
        if (currentWorldKey == null || !w.hasWorld()) {
            return;
        }
        tickCounter++;
        if (tickCounter % 600 == 0) {
            flushDirtyToDisk();
        }
        IClientAdapter c = requireClient();
        if (StudioGuiScale.isTrackMapOpen() || !c.hasPlayer()) {
            return;
        }
        int pcx = Math.floorDiv((int) Math.floor(c.getPlayerX()), 16);
        int pcz = Math.floorDiv((int) Math.floor(c.getPlayerZ()), 16);
        if (pcx != lastPlayerChunkX || pcz != lastPlayerChunkZ) {
            lastPlayerChunkX = pcx;
            lastPlayerChunkZ = pcz;
            passiveSpiralIdx = 0;
        }

        int maxR = Math.min(PASSIVE_SCAN_RADIUS, w.getEffectiveRenderDistance());
        int maxRSq = maxR * maxR;
        int scanned = 0;
        int baked = 0;
        int totalOffsets = SPIRAL_OFFSETS.length;
        while (scanned < 24 && baked < 2 && totalOffsets > 0) {
            int[] off = SPIRAL_OFFSETS[passiveSpiralIdx];
            passiveSpiralIdx = (passiveSpiralIdx + 1) % totalOffsets;
            scanned++;
            if (off[0] * off[0] + off[1] * off[1] > maxRSq) {
                continue;
            }
            if (bakeChunk(pcx + off[0], pcz + off[1], false)) {
                baked++;
            }
        }

        for (RegionTile tile : tiles.values()) {
            if (tile.gpuDirty) {
                tile.uploadIfDirty();
                break;
            }
        }
        evictIfNeeded(Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE);
    }

    /**
     * Streams visible region tiles from disk, bakes visible loaded chunks within budget,
     * uploads dirty GPU textures, and LRU-evicts off-screen tiles over MAX_GPU_TILES.
     */
    public void pumpViewport(double viewMinX, double viewMaxX, double viewMinZ, double viewMaxZ, int maxChunkBakes) {
        ensureWorldContext();
        IClientWorldAdapter w = requireWorld();
        if (currentWorldKey == null || !w.hasWorld()) {
            return;
        }

        int minRX = Math.floorDiv((int) Math.floor(viewMinX), REGION_SIZE);
        int maxRX = Math.floorDiv((int) Math.ceil(viewMaxX), REGION_SIZE);
        int minRZ = Math.floorDiv((int) Math.floor(viewMinZ), REGION_SIZE);
        int maxRZ = Math.floorDiv((int) Math.ceil(viewMaxZ), REGION_SIZE);
        int centerRX = (minRX + maxRX) >> 1;
        int centerRZ = (minRZ + maxRZ) >> 1;

        // Guard against absurdly wide extents
        if (maxRX - minRX > 32) {
            minRX = centerRX - 16;
            maxRX = centerRX + 16;
        }
        if (maxRZ - minRZ > 32) {
            minRZ = centerRZ - 16;
            maxRZ = centerRZ + 16;
        }

        // 1. Disk loads (budget: 2 per frame, closest to viewport center first)
        List<int[]> missingRegions = null;
        for (int rz = minRZ; rz <= maxRZ; rz++) {
            for (int rx = minRX; rx <= maxRX; rx++) {
                long key = regionKey(rx, rz);
                if (!tiles.containsKey(key) && !diskMissingKeys.contains(key)) {
                    if (missingRegions == null) {
                        missingRegions = new ArrayList<>();
                    }
                    missingRegions.add(new int[]{rx, rz});
                }
            }
        }
        if (missingRegions != null) {
            missingRegions.sort(Comparator.comparingInt(o -> {
                int dx = o[0] - centerRX;
                int dz = o[1] - centerRZ;
                return dx * dx + dz * dz;
            }));
            int loaded = 0;
            for (int[] r : missingRegions) {
                if (loaded >= 2) {
                    break;
                }
                RegionTile t = loadTileFromDisk(r[0], r[1]);
                if (t != null) {
                    loaded++;
                }
            }
        }

        // 2. Bake visible loaded chunks around the player (budget: maxChunkBakes per frame)
        IClientAdapter c = requireClient();
        if (maxChunkBakes > 0 && c.hasPlayer()) {
            int pcx = Math.floorDiv((int) Math.floor(c.getPlayerX()), 16);
            int pcz = Math.floorDiv((int) Math.floor(c.getPlayerZ()), 16);
            int rDist = Math.max(2, w.getEffectiveRenderDistance());

            int viewMinCX = Math.max(pcx - rDist, Math.floorDiv((int) Math.floor(viewMinX), 16));
            int viewMaxCX = Math.min(pcx + rDist, Math.floorDiv((int) Math.ceil(viewMaxX), 16));
            int viewMinCZ = Math.max(pcz - rDist, Math.floorDiv((int) Math.floor(viewMinZ), 16));
            int viewMaxCZ = Math.min(pcz + rDist, Math.floorDiv((int) Math.ceil(viewMaxZ), 16));

            if (viewMinCX <= viewMaxCX && viewMinCZ <= viewMaxCZ) {
                double midCX = (viewMinX + viewMaxX) * 0.5 / 16.0;
                double midCZ = (viewMinZ + viewMaxZ) * 0.5 / 16.0;
                List<int[]> candidates = new ArrayList<>();
                for (int cz = viewMinCZ; cz <= viewMaxCZ; cz++) {
                    for (int cx = viewMinCX; cx <= viewMaxCX; cx++) {
                        int rx = Math.floorDiv(cx, CHUNKS_PER_REGION);
                        int rz = Math.floorDiv(cz, CHUNKS_PER_REGION);
                        RegionTile existing = tiles.get(regionKey(rx, rz));
                        if (existing != null) {
                            int rcx = Math.floorMod(cx, CHUNKS_PER_REGION);
                            int rcz = Math.floorMod(cz, CHUNKS_PER_REGION);
                            int cIdx = (rcz << 4) | rcx;
                            if (existing.chunkBaked[cIdx] && existing.chunkRefreshGen[cIdx] >= refreshGeneration) {
                                continue;
                            }
                        }
                        if (w.isChunkLoaded(cx, cz)) {
                            candidates.add(new int[]{cx, cz});
                        }
                    }
                }
                if (!candidates.isEmpty()) {
                    candidates.sort(Comparator.comparingDouble(o -> {
                        double dx = o[0] + 0.5 - midCX;
                        double dz = o[1] + 0.5 - midCZ;
                        return dx * dx + dz * dz;
                    }));
                    int baked = 0;
                    for (int[] cand : candidates) {
                        if (baked >= maxChunkBakes) {
                            break;
                        }
                        if (bakeChunk(cand[0], cand[1], false)) {
                            baked++;
                        }
                    }
                }
            }
        }

        // 3. Re-tint & GPU uploads (budget: 4 visible tiles per frame)
        int uploads = 0;
        for (int rz = minRZ; rz <= maxRZ && uploads < 4; rz++) {
            for (int rx = minRX; rx <= maxRX && uploads < 4; rx++) {
                RegionTile tile = tiles.get(regionKey(rx, rz));
                if (tile == null) {
                    continue;
                }
                boolean needsRetint = (tile.renderedMode != viewMode)
                        || (viewMode == MapViewMode.CUT_FILL && tile.renderedRefY != referenceY);
                if (needsRetint) {
                    RegionTile northTile = tiles.get(regionKey(rx, rz - 1));
                    RegionTile westTile = tiles.get(regionKey(rx - 1, rz));
                    tile.rebuildDisplayPixels(viewMode, referenceY, northTile, westTile);
                }
                if (tile.gpuDirty) {
                    tile.uploadIfDirty();
                    uploads++;
                }
            }
        }

        // 4. LRU eviction preserving visible tiles
        evictIfNeeded(minRX, maxRX, minRZ, maxRZ);
    }

    public RegionTile getLoadedTile(int rx, int rz) {
        RegionTile tile = tiles.get(regionKey(rx, rz));
        if (tile != null) {
            tile.lastAccessTick = ++accessCounter;
        }
        return tile;
    }

    public int getTrackY(int wx, int wz, double fallbackY) {
        IClientWorldAdapter w = requireWorld();
        int minBuildY = w.getMinBuildHeight();
        int rx = Math.floorDiv(wx, REGION_SIZE);
        int rz = Math.floorDiv(wz, REGION_SIZE);
        RegionTile tile = tiles.get(regionKey(rx, rz));
        if (tile != null) {
            int lx = Math.floorMod(wx, REGION_SIZE);
            int lz = Math.floorMod(wz, REGION_SIZE);
            int idx = (lz << REGION_SHIFT) | lx;
            short gy = tile.groundY[idx];
            if (gy != Short.MIN_VALUE && gy > minBuildY) {
                return gy;
            }
            short sy = tile.surfaceY[idx];
            if (sy != Short.MIN_VALUE && sy > minBuildY) {
                return sy;
            }
        }
        return w.sampleTrackY(wx, wz, (int) Math.floor(fallbackY));
    }

    public int getWaterDepth(int wx, int wz) {
        int rx = Math.floorDiv(wx, REGION_SIZE);
        int rz = Math.floorDiv(wz, REGION_SIZE);
        RegionTile tile = tiles.get(regionKey(rx, rz));
        if (tile == null) {
            return 0;
        }
        int lx = Math.floorMod(wx, REGION_SIZE);
        int lz = Math.floorMod(wz, REGION_SIZE);
        return tile.waterDepth[(lz << REGION_SHIFT) | lx] & 0xFF;
    }

    private RegionTile getOrCreateTile(int rx, int rz) {
        long key = regionKey(rx, rz);
        RegionTile tile = tiles.get(key);
        if (tile != null) {
            return tile;
        }
        if (!diskMissingKeys.contains(key)) {
            RegionTile loaded = loadTileFromDisk(rx, rz);
            if (loaded != null) {
                return loaded;
            }
        }
        tile = new RegionTile(rx, rz);
        tiles.put(key, tile);
        return tile;
    }

    private boolean bakeChunk(int cx, int cz, boolean forceRefresh) {
        IClientWorldAdapter w = requireWorld();
        if (!w.isChunkLoaded(cx, cz)) {
            return false;
        }
        int rx = Math.floorDiv(cx, CHUNKS_PER_REGION);
        int rz = Math.floorDiv(cz, CHUNKS_PER_REGION);
        int rcx = Math.floorMod(cx, CHUNKS_PER_REGION);
        int rcz = Math.floorMod(cz, CHUNKS_PER_REGION);
        int cIdx = (rcz << 4) | rcx;

        RegionTile tile = getOrCreateTile(rx, rz);
        if (!forceRefresh && tile.chunkBaked[cIdx] && tile.chunkRefreshGen[cIdx] >= refreshGeneration) {
            return false;
        }
        tile.ensureTexture();

        IClientAdapter c = requireClient();
        int fallbackY = c.hasPlayer() ? (int) Math.floor(c.getPlayerY()) : 64;
        if (!w.sampleChunk(cx, cz, fallbackY, RAIL_TINT, EMPTY_COLOR, LAVA_COLOR,
                chunkArgb, chunkSurfaceY, chunkGroundY, chunkWaterDepth)) {
            return false;
        }

        int baseRX = rcx << 4;
        int baseRZ = rcz << 4;
        for (int lz = 0; lz < 16; lz++) {
            int rzLocal = baseRZ + lz;
            int row = lz << 4;
            for (int lx = 0; lx < 16; lx++) {
                int idx = row | lx;
                tile.writePixel(baseRX + lx, rzLocal,
                        chunkArgb[idx], chunkSurfaceY[idx], chunkGroundY[idx], chunkWaterDepth[idx]);
            }
        }

        tile.chunkBaked[cIdx] = true;
        tile.chunkRefreshGen[cIdx] = refreshGeneration;
        tile.renderedMode = null;
        tile.gpuDirty = true;
        tile.diskDirty = true;
        tile.lastAccessTick = ++accessCounter;
        diskMissingKeys.remove(regionKey(rx, rz));
        return true;
    }

    private void evictIfNeeded(int keepMinRX, int keepMaxRX, int keepMinRZ, int keepMaxRZ) {
        while (tiles.size() > MAX_GPU_TILES) {
            long victimKey = 0L;
            RegionTile victim = null;
            long oldest = Long.MAX_VALUE;
            for (Map.Entry<Long, RegionTile> e : tiles.entrySet()) {
                RegionTile t = e.getValue();
                if (t.rx >= keepMinRX && t.rx <= keepMaxRX && t.rz >= keepMinRZ && t.rz <= keepMaxRZ) {
                    continue;
                }
                if (t.lastAccessTick < oldest) {
                    oldest = t.lastAccessTick;
                    victimKey = e.getKey();
                    victim = t;
                }
            }
            if (victim == null) {
                break;
            }
            if (victim.diskDirty) {
                submitTileSave(victim);
            }
            victim.releaseGpu();
            tiles.remove(victimKey);
            diskMissingKeys.remove(victimKey);
        }
    }

    public void flushDirtyToDisk() {
        if (currentWorldKey == null) {
            return;
        }
        for (RegionTile tile : tiles.values()) {
            if (tile.diskDirty) {
                submitTileSave(tile);
            }
        }
    }

    private void submitTileSave(RegionTile tile) {
        String worldKey = currentWorldKey;
        if (worldKey == null) {
            return;
        }
        tile.diskDirty = false;
        int bakedCount = 0;
        for (int i = 0; i < CHUNK_COUNT; i++) {
            if (tile.chunkBaked[i]) {
                bakedCount++;
            }
        }
        if (bakedCount == 0) {
            return;
        }
        int[] indices = new int[bakedCount];
        int[] colors = new int[bakedCount * PIXELS_PER_CHUNK];
        short[] heights = new short[bakedCount * PIXELS_PER_CHUNK];
        short[] gndHeights = new short[bakedCount * PIXELS_PER_CHUNK];
        byte[] depths = new byte[bakedCount * PIXELS_PER_CHUNK];
        int out = 0;
        for (int cIdx = 0; cIdx < CHUNK_COUNT; cIdx++) {
            if (!tile.chunkBaked[cIdx]) {
                continue;
            }
            indices[out] = cIdx;
            int baseRX = (cIdx & 15) << 4;
            int baseRZ = (cIdx >> 4) << 4;
            int dstBase = out * PIXELS_PER_CHUNK;
            for (int lz = 0; lz < 16; lz++) {
                int srcRow = ((baseRZ + lz) << REGION_SHIFT) | baseRX;
                int dstRow = dstBase + (lz << 4);
                System.arraycopy(tile.argb, srcRow, colors, dstRow, 16);
                System.arraycopy(tile.surfaceY, srcRow, heights, dstRow, 16);
                System.arraycopy(tile.groundY, srcRow, gndHeights, dstRow, 16);
                System.arraycopy(tile.waterDepth, srcRow, depths, dstRow, 16);
            }
            out++;
        }
        TileSnapshot snap = new TileSnapshot(tile.rx, tile.rz, indices, colors, heights, gndHeights, depths);
        File dir = getWorldCacheDir(worldKey);
        ioExecutor.submit(() -> writeTileToDisk(dir, snap));
    }

    private void writeTileToDisk(File dir, TileSnapshot snap) {
        if (!dir.exists() && !dir.mkdirs()) {
            requireWorld().logWarn("Failed to create map cache dir: " + dir);
            return;
        }
        File target = new File(dir, "r." + snap.rx + "." + snap.rz + ".dat");
        File tmp = new File(dir, "r." + snap.rx + "." + snap.rz + ".dat.tmp");
        try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(tmp))))) {
            dos.writeInt(FILE_MAGIC);
            dos.writeInt(FILE_VERSION);
            int count = snap.chunkIndices.length;
            dos.writeInt(count);
            for (int i = 0; i < count; i++) {
                dos.writeShort(snap.chunkIndices[i]);
                int base = i * PIXELS_PER_CHUNK;
                for (int p = 0; p < PIXELS_PER_CHUNK; p++) {
                    dos.writeInt(snap.chunkColors[base + p]);
                }
                for (int p = 0; p < PIXELS_PER_CHUNK; p++) {
                    dos.writeShort(snap.chunkHeights[base + p]);
                }
                for (int p = 0; p < PIXELS_PER_CHUNK; p++) {
                    dos.writeShort(snap.chunkGroundHeights[base + p]);
                }
                for (int p = 0; p < PIXELS_PER_CHUNK; p++) {
                    dos.writeByte(snap.chunkWaterDepth[base + p]);
                }
            }
        } catch (IOException e) {
            requireWorld().logWarn("Failed to save map region (" + snap.rx + ", " + snap.rz + "): " + e.getMessage());
            tmp.delete();
            return;
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                requireWorld().logWarn("Failed to move map region (" + snap.rx + ", " + snap.rz + "): " + ex.getMessage());
                tmp.delete();
            }
        } catch (IOException e) {
            requireWorld().logWarn("Failed to commit map region (" + snap.rx + ", " + snap.rz + "): " + e.getMessage());
            tmp.delete();
        }
    }

    private RegionTile loadTileFromDisk(int rx, int rz) {
        long key = regionKey(rx, rz);
        String worldKey = currentWorldKey;
        if (worldKey == null) {
            return null;
        }
        File file = new File(getWorldCacheDir(worldKey), "r." + rx + "." + rz + ".dat");
        if (!file.isFile()) {
            diskMissingKeys.add(key);
            return null;
        }
        RegionTile tile = new RegionTile(rx, rz);
        try (DataInputStream dis = new DataInputStream(new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            int magic = dis.readInt();
            int version = dis.readInt();
            if (magic != FILE_MAGIC || version != FILE_VERSION) {
                diskMissingKeys.add(key);
                return null;
            }
            int count = dis.readInt();
            if (count < 0 || count > CHUNK_COUNT) {
                diskMissingKeys.add(key);
                return null;
            }
            for (int i = 0; i < count; i++) {
                int cIdx = dis.readUnsignedShort();
                if (cIdx >= CHUNK_COUNT) {
                    diskMissingKeys.add(key);
                    return null;
                }
                int baseRX = (cIdx & 15) << 4;
                int baseRZ = (cIdx >> 4) << 4;
                for (int lz = 0; lz < 16; lz++) {
                    int dstRow = ((baseRZ + lz) << REGION_SHIFT) | baseRX;
                    for (int lx = 0; lx < 16; lx++) {
                        tile.argb[dstRow | lx] = dis.readInt();
                    }
                }
                for (int lz = 0; lz < 16; lz++) {
                    int dstRow = ((baseRZ + lz) << REGION_SHIFT) | baseRX;
                    for (int lx = 0; lx < 16; lx++) {
                        tile.surfaceY[dstRow | lx] = dis.readShort();
                    }
                }
                for (int lz = 0; lz < 16; lz++) {
                    int dstRow = ((baseRZ + lz) << REGION_SHIFT) | baseRX;
                    for (int lx = 0; lx < 16; lx++) {
                        tile.groundY[dstRow | lx] = dis.readShort();
                    }
                }
                for (int lz = 0; lz < 16; lz++) {
                    int dstRow = ((baseRZ + lz) << REGION_SHIFT) | baseRX;
                    for (int lx = 0; lx < 16; lx++) {
                        tile.waterDepth[dstRow | lx] = dis.readByte();
                    }
                }
                tile.chunkBaked[cIdx] = true;
                tile.chunkRefreshGen[cIdx] = 0; // Allow live refresh for currently loaded chunks
            }
        } catch (IOException e) {
            requireWorld().logWarn("Failed to load map region (" + rx + ", " + rz + "): " + e.getMessage());
            diskMissingKeys.add(key);
            return null;
        }
        tile.ensureTexture();
        tile.lastAccessTick = ++accessCounter;
        tiles.put(key, tile);
        return tile;
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }
}
