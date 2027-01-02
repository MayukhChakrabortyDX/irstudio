package irstudio.core.editor;

import irstudio.core.editor.map.TrackMapScreen;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
    private static final Logger LOGGER = LoggerFactory.getLogger("IRTrackStudio/MapRegionCache");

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
    private static final RandomSource MODEL_RAND = RandomSource.create(42L);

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

        DynamicTexture texture;
        public ResourceLocation textureId;
        private boolean smoothFilter = false;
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
            if (texture != null && smooth != smoothFilter) {
                texture.setFilter(smooth, false);
                smoothFilter = smooth;
            }
        }

        void rebuildDisplayPixels(MapViewMode mode, int refY, RegionTile northTile, RegionTile westTile) {
            if (texture == null) {
                return;
            }
            NativeImage img = texture.getPixels();
            if (img == null) {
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
                    img.setPixelRGBA(lx, lz, argbToAbgr(outColor));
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
            NativeImage img = new NativeImage(REGION_SIZE, REGION_SIZE, true);
            texture = new DynamicTexture(img);
            texture.setFilter(false, false);
            smoothFilter = false;
            String path = "irtrackstudio_region_" + Math.floorMod(rx, 100000) + "_" + (rx < 0 ? "n" : "p")
                    + "_" + Math.floorMod(rz, 100000) + "_" + (rz < 0 ? "n" : "p");
            textureId = Minecraft.getInstance().getTextureManager().register(path, texture);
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
            ResourceLocation id = textureId;
            DynamicTexture tex = texture;
            textureId = null;
            texture = null;
            gpuDirty = false;
            if (id == null && tex == null) {
                return;
            }
            Runnable cleanup = () -> {
                if (id != null) {
                    Minecraft.getInstance().getTextureManager().release(id);
                }
                if (tex != null) {
                    tex.close();
                }
            };
            if (RenderSystem.isOnRenderThread()) {
                cleanup.run();
            } else {
                Minecraft.getInstance().execute(cleanup);
            }
        }

        private static int argbToAbgr(int c) {
            int a = (c >>> 24) & 0xFF;
            int r = (c >>> 16) & 0xFF;
            int g = (c >>> 8) & 0xFF;
            int b = c & 0xFF;
            return (a << 24) | (b << 16) | (g << 8) | r;
        }
    }

    private record TileSnapshot(int rx, int rz, int[] chunkIndices, int[] chunkColors, short[] chunkHeights, short[] chunkGroundHeights, byte[] chunkWaterDepth) {
    }

    private record BlockColorSample(int rgb, int tintIndex) {
    }

    private final Map<Long, RegionTile> tiles = new HashMap<>();
    private final Map<BlockState, BlockColorSample> blockColorCache = new IdentityHashMap<>();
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

    private final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
    private final int[] prevRowY = new int[16];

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

    private static String sanitize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "unknown";
        }
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }

    private File getWorldCacheDir(String worldKey) {
        return new File(Minecraft.getInstance().gameDirectory, "irtrackstudio_map/" + worldKey);
    }

    private void ensureWorldContext(Minecraft mc) {
        if (mc == null || mc.level == null) {
            if (currentWorldKey != null || !tiles.isEmpty()) {
                resetAndFlush();
            }
            return;
        }
        String dim = sanitize(mc.level.dimension().location().toString());
        String key;
        if (mc.getSingleplayerServer() != null) {
            key = "sp_" + sanitize(mc.getSingleplayerServer().getWorldData().getLevelName()) + "_" + dim;
        } else if (mc.getCurrentServer() != null) {
            key = "mp_" + sanitize(mc.getCurrentServer().ip) + "_" + dim;
        } else {
            key = "world_" + dim;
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
        blockColorCache.clear();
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
        ensureWorldContext(Minecraft.getInstance());
        refreshGeneration++;
    }

    public void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        ensureWorldContext(mc);
        if (currentWorldKey == null || mc.level == null) {
            return;
        }
        tickCounter++;
        if (tickCounter % 600 == 0) {
            flushDirtyToDisk();
        }
        if (mc.screen instanceof TrackMapScreen || mc.player == null) {
            return;
        }
        int pcx = mc.player.chunkPosition().x;
        int pcz = mc.player.chunkPosition().z;
        if (pcx != lastPlayerChunkX || pcz != lastPlayerChunkZ) {
            lastPlayerChunkX = pcx;
            lastPlayerChunkZ = pcz;
            passiveSpiralIdx = 0;
        }

        int maxR = Math.min(PASSIVE_SCAN_RADIUS, mc.options.getEffectiveRenderDistance());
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
            if (bakeChunk(mc.level, pcx + off[0], pcz + off[1], false)) {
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
        Minecraft mc = Minecraft.getInstance();
        ensureWorldContext(mc);
        if (currentWorldKey == null || mc.level == null) {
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
        if (maxChunkBakes > 0 && mc.player != null) {
            int pcx = mc.player.chunkPosition().x;
            int pcz = mc.player.chunkPosition().z;
            int rDist = Math.max(2, mc.options.getEffectiveRenderDistance());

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
                        if (mc.level.getChunkSource().getChunkNow(cx, cz) != null) {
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
                    for (int[] c : candidates) {
                        if (baked >= maxChunkBakes) {
                            break;
                        }
                        if (bakeChunk(mc.level, c[0], c[1], false)) {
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

    private static boolean isFoliageOrNonGround(BlockState state) {
        return state.isAir()
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(BlockTags.WART_BLOCKS)
                || (state.canBeReplaced() && state.getFluidState().isEmpty());
    }

    public int getTrackY(int wx, int wz, double fallbackY) {
        ClientLevel level = Minecraft.getInstance().level;
        int minBuildY = (level != null) ? level.getMinBuildHeight() : -64;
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
        if (level != null) {
            LevelChunk chunk = level.getChunkSource().getChunkNow(wx >> 4, wz >> 4);
            if (chunk != null) {
                int lx = wx & 15;
                int lz = wz & 15;
                int maxBuildY = level.getMaxBuildHeight() - 1;
                int startY = Math.min(maxBuildY, Math.max(minBuildY, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz)));
                BlockPos.MutableBlockPos localPos = new BlockPos.MutableBlockPos();
                for (int y = startY; y >= minBuildY; y--) {
                    localPos.set(wx, y, wz);
                    BlockState cand = chunk.getBlockState(localPos);
                    if (isFoliageOrNonGround(cand)) {
                        continue;
                    }
                    return y + 1;
                }
            }
        }
        return (int) Math.floor(fallbackY);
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

    private int sampleBlockRgb(ClientLevel level, BlockState state, BlockPos pos) {
        BlockColorSample sample = blockColorCache.get(state);
        if (sample == null) {
            int avgRgb = -1;
            int tintIdx = -1;
            try {
                BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
                MODEL_RAND.setSeed(42L);
                List<BakedQuad> quads = model.getQuads(state, Direction.UP, MODEL_RAND);
                BakedQuad chosen = quads.isEmpty() ? null : quads.get(0);
                if (chosen == null) {
                    MODEL_RAND.setSeed(42L);
                    List<BakedQuad> general = model.getQuads(state, null, MODEL_RAND);
                    for (BakedQuad q : general) {
                        if (q.getDirection() == Direction.UP) {
                            chosen = q;
                            break;
                        }
                    }
                    if (chosen == null && !general.isEmpty()) {
                        chosen = general.get(0);
                    }
                }
                TextureAtlasSprite sprite = (chosen != null) ? chosen.getSprite() : model.getParticleIcon();
                tintIdx = (chosen != null && chosen.isTinted()) ? chosen.getTintIndex() : -1;
                if (sprite != null && sprite.contents() != null) {
                    NativeImage orig = sprite.contents().getOriginalImage();
                    int sw = sprite.contents().width();
                    int sh = sprite.contents().height();
                    if (orig != null && sw > 0 && sh > 0) {
                        long sumR = 0, sumG = 0, sumB = 0, count = 0;
                        int maxX = Math.min(sw, orig.getWidth());
                        int maxY = Math.min(sh, orig.getHeight());
                        for (int py = 0; py < maxY; py++) {
                            for (int px = 0; px < maxX; px++) {
                                int abgr = orig.getPixelRGBA(px, py);
                                int a = (abgr >>> 24) & 0xFF;
                                if (a >= 64) {
                                    sumR += abgr & 0xFF;
                                    sumG += (abgr >>> 8) & 0xFF;
                                    sumB += (abgr >>> 16) & 0xFF;
                                    count++;
                                }
                            }
                        }
                        if (count > 0) {
                            int r = (int) (sumR / count);
                            int g = (int) (sumG / count);
                            int b = (int) (sumB / count);
                            avgRgb = (r << 16) | (g << 8) | b;
                        }
                    }
                }
            } catch (Throwable ignored) {
                avgRgb = -1;
            }
            if (avgRgb < 0) {
                MapColor mc = state.getMapColor(level, pos);
                avgRgb = (mc == MapColor.NONE) ? (EMPTY_COLOR & 0xFFFFFF) : mc.col;
                tintIdx = -1;
            }
            sample = new BlockColorSample(avgRgb, tintIdx);
            blockColorCache.put(state, sample);
        }

        int rgb = sample.rgb();
        if (sample.tintIndex() >= 0) {
            int tint = Minecraft.getInstance().getBlockColors().getColor(state, level, pos, sample.tintIndex());
            if (tint != -1) {
                int r = (((rgb >>> 16) & 0xFF) * ((tint >>> 16) & 0xFF)) / 255;
                int g = (((rgb >>> 8) & 0xFF) * ((tint >>> 8) & 0xFF)) / 255;
                int b = ((rgb & 0xFF) * (tint & 0xFF)) / 255;
                rgb = (r << 16) | (g << 8) | b;
            }
        }
        return rgb & 0xFFFFFF;
    }

    private boolean bakeChunk(ClientLevel level, int cx, int cz, boolean forceRefresh) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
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

        Minecraft mc = Minecraft.getInstance();
        int minBuildY = level.getMinBuildHeight();
        int maxBuildY = level.getMaxBuildHeight() - 1;
        boolean hasCeiling = level.dimensionType().hasCeiling();
        int fallbackY = (mc.player != null) ? (int) Math.floor(mc.player.getY()) : 64;

        int baseWX = cx << 4;
        int baseWZ = cz << 4;
        int baseRX = rcx << 4;
        int baseRZ = rcz << 4;

        for (int lz = 0; lz < 16; lz++) {
            int wz = baseWZ + lz;
            int rzLocal = baseRZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                int wx = baseWX + lx;
                int rxLocal = baseRX + lx;

                int topSolidY = minBuildY - 1;
                BlockState state = null;
                boolean isRail = false;

                if (!hasCeiling) {
                    int startY = Math.min(maxBuildY, Math.max(minBuildY, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, lx, lz) + 1));
                    for (int y = startY; y >= minBuildY; y--) {
                        mpos.set(wx, y, wz);
                        BlockState candidate = chunk.getBlockState(mpos);
                        if (candidate.isAir()) {
                            continue;
                        }
                        if (candidate.getBlock().getDescriptionId().contains("immersiverailroading")) {
                            topSolidY = y;
                            state = candidate;
                            isRail = true;
                            break;
                        }
                        if (!candidate.canBeReplaced() || !candidate.getFluidState().isEmpty()) {
                            topSolidY = y;
                            state = candidate;
                            break;
                        }
                    }
                } else {
                    int startY = Math.min(maxBuildY - 1, fallbackY + 24);
                    boolean seenAir = false;
                    for (int y = startY; y >= minBuildY; y--) {
                        mpos.set(wx, y, wz);
                        BlockState candidate = chunk.getBlockState(mpos);
                        if (candidate.isAir()) {
                            seenAir = true;
                            continue;
                        }
                        if (!seenAir) {
                            continue;
                        }
                        if (candidate.getBlock().getDescriptionId().contains("immersiverailroading")) {
                            topSolidY = y;
                            state = candidate;
                            isRail = true;
                            break;
                        }
                        if (!candidate.canBeReplaced() || !candidate.getFluidState().isEmpty()) {
                            topSolidY = y;
                            state = candidate;
                            break;
                        }
                    }
                }

                if (state == null) {
                    short fb = (short) fallbackY;
                    tile.writePixel(rxLocal, rzLocal, EMPTY_COLOR, fb, fb, (byte) 0);
                    prevRowY[lx] = fallbackY;
                    continue;
                }

                int topAirY = topSolidY + 1;
                if (!isRail && topAirY <= maxBuildY) {
                    mpos.set(wx, topAirY, wz);
                    if (chunk.getBlockState(mpos).getBlock().getDescriptionId().contains("immersiverailroading")) {
                        isRail = true;
                    }
                }
                prevRowY[lx] = topSolidY;

                short surfY = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, topAirY));
                if (isRail) {
                    tile.writePixel(rxLocal, rzLocal, RAIL_TINT, surfY, surfY, (byte) 0);
                    continue;
                }

                // True ground height beneath trees/leaves (scan downward from client-synced WORLD_SURFACE topSolidY)
                short gndY = surfY;
                if (!hasCeiling) {
                    int terrainY = minBuildY - 1;
                    for (int y = topSolidY; y >= minBuildY; y--) {
                        mpos.set(wx, y, wz);
                        BlockState cand = chunk.getBlockState(mpos);
                        if (isFoliageOrNonGround(cand)) {
                            continue;
                        }
                        terrainY = y;
                        break;
                    }
                    int gAir = (terrainY >= minBuildY) ? Math.min(topAirY, terrainY + 1) : topAirY;
                    gndY = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, gAir));
                }

                mpos.set(wx, topSolidY, wz);
                boolean isWater = state.getFluidState().is(FluidTags.WATER);
                boolean isLava = state.getFluidState().is(FluidTags.LAVA);
                if (isLava) {
                    tile.writePixel(rxLocal, rzLocal, LAVA_COLOR, surfY, gndY, (byte) 0);
                    continue;
                }
                if (isWater) {
                    int waterRgb = BiomeColors.getAverageWaterColor(level, mpos);
                    int wr = clampByte((int) Math.round(((waterRgb >>> 16) & 0xFF) * 1.08));
                    int wg = clampByte((int) Math.round(((waterRgb >>> 8) & 0xFF) * 1.08));
                    int wb = clampByte((int) Math.round((waterRgb & 0xFF) * 1.08));

                    int bedY = topSolidY - 1;
                    BlockState bedState = null;
                    int minScan = Math.max(minBuildY, topSolidY - 32);
                    for (int y = topSolidY - 1; y >= minScan; y--) {
                        mpos.set(wx, y, wz);
                        BlockState below = chunk.getBlockState(mpos);
                        if (below.getFluidState().isEmpty()) {
                            bedY = y;
                            bedState = below;
                            break;
                        }
                        bedY = y - 1;
                    }
                    int bedRgb = (bedState != null) ? sampleBlockRgb(level, bedState, mpos) : 0x5A6658;
                    int depth = Math.max(1, Math.min(64, topSolidY - bedY));
                    double alpha = Math.min(0.90, 0.34 + depth * 0.055);
                    double depthShade = Math.max(0.46, 1.0 - depth * 0.018);

                    int r = clampByte((int) Math.round((bedRgb >>> 16 & 0xFF) * (1.0 - alpha) + wr * alpha * depthShade));
                    int g = clampByte((int) Math.round((bedRgb >>> 8 & 0xFF) * (1.0 - alpha) + wg * alpha * depthShade));
                    int b = clampByte((int) Math.round((bedRgb & 0xFF) * (1.0 - alpha) + wb * alpha * depthShade));
                    tile.writePixel(rxLocal, rzLocal, 0xFF000000 | (r << 16) | (g << 8) | b, surfY, gndY, (byte) depth);
                } else {
                    int rgb = sampleBlockRgb(level, state, mpos);
                    tile.writePixel(rxLocal, rzLocal, 0xFF000000 | rgb, surfY, gndY, (byte) 0);
                }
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
            LOGGER.warn("Failed to create map cache dir: {}", dir);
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
            LOGGER.warn("Failed to save map region ({}, {}): {}", snap.rx, snap.rz, e.getMessage());
            tmp.delete();
            return;
        }
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            try {
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ex) {
                LOGGER.warn("Failed to move map region ({}, {}): {}", snap.rx, snap.rz, ex.getMessage());
                tmp.delete();
            }
        } catch (IOException e) {
            LOGGER.warn("Failed to commit map region ({}, {}): {}", snap.rx, snap.rz, e.getMessage());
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
            LOGGER.warn("Failed to load map region ({}, {}): {}", rx, rz, e.getMessage());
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
