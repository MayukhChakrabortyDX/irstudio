package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IClientWorldAdapter;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.material.MaterialColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.model.BakedQuad;
import net.minecraft.client.renderer.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Direction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.biome.BiomeColors;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.gen.Heightmap;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

/**
 * Forge 1.16.5 implementation of {@link IClientWorldAdapter}.
 */
public final class ForgeClientWorldAdapter implements IClientWorldAdapter {
    public static final ForgeClientWorldAdapter INSTANCE = new ForgeClientWorldAdapter();

    private static final Logger LOGGER = LogManager.getLogger("IRTrackStudio/MapRegionCache");
    private static final Random MODEL_RAND = new Random(42L);
    private static final int MIN_BUILD_Y = 0;
    private static final int MAX_BUILD_Y = 255;

    private static final class BlockColorSample {
        private final int rgb;
        private final int tintIndex;

        BlockColorSample(int rgb, int tintIndex) {
            this.rgb = rgb;
            this.tintIndex = tintIndex;
        }

        int rgb() {
            return rgb;
        }

        int tintIndex() {
            return tintIndex;
        }
    }

    private final Map<BlockState, BlockColorSample> blockColorCache = new IdentityHashMap<>();
    private final BlockPos.Mutable mpos = new BlockPos.Mutable();

    private ForgeClientWorldAdapter() {
    }

    @Override
    public boolean hasWorld() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.level != null;
    }

    @Override
    public String getWorldCacheKey() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return null;
        }
        String dim = sanitize(mc.level.dimension().location().toString());
        if (mc.getSingleplayerServer() != null) {
            return "sp_" + sanitize(mc.getSingleplayerServer().getWorldData().getLevelName()) + "_" + dim;
        }
        if (mc.getCurrentServer() != null) {
            return "mp_" + sanitize(mc.getCurrentServer().ip) + "_" + dim;
        }
        return "world_" + dim;
    }

    @Override
    public File getGameDirectory() {
        return Minecraft.getInstance().gameDirectory;
    }

    @Override
    public int getEffectiveRenderDistance() {
        return Minecraft.getInstance().options.renderDistance;
    }

    @Override
    public int getMinBuildHeight() {
        return MIN_BUILD_Y;
    }

    @Override
    public boolean isChunkLoaded(int cx, int cz) {
        ClientWorld level = Minecraft.getInstance().level;
        return level != null && level.getChunkSource().getChunkNow(cx, cz) != null;
    }

    @Override
    public int sampleTrackY(int wx, int wz, int fallbackY) {
        ClientWorld level = Minecraft.getInstance().level;
        if (level != null) {
            Chunk chunk = level.getChunkSource().getChunkNow(wx >> 4, wz >> 4);
            if (chunk != null) {
                int lx = wx & 15;
                int lz = wz & 15;
                int startY = Math.min(MAX_BUILD_Y, Math.max(MIN_BUILD_Y, chunk.getHeight(Heightmap.Type.WORLD_SURFACE, lx, lz)));
                BlockPos.Mutable localPos = new BlockPos.Mutable();
                for (int y = startY; y >= MIN_BUILD_Y; y--) {
                    localPos.set(wx, y, wz);
                    BlockState cand = chunk.getBlockState(localPos);
                    if (isFoliageOrNonGround(cand)) {
                        continue;
                    }
                    return y + 1;
                }
            }
        }
        return fallbackY;
    }

    @Override
    public boolean sampleChunk(int cx, int cz, int fallbackY, int railTint, int emptyColor, int lavaColor,
                               int[] outArgb, short[] outSurfaceY, short[] outGroundY, byte[] outWaterDepth) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.level == null) {
            return false;
        }
        ClientWorld level = mc.level;
        Chunk chunk = level.getChunkSource().getChunkNow(cx, cz);
        if (chunk == null) {
            return false;
        }

        boolean hasCeiling = level.dimensionType().hasCeiling();

        int baseWX = cx << 4;
        int baseWZ = cz << 4;

        for (int lz = 0; lz < 16; lz++) {
            int wz = baseWZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                int wx = baseWX + lx;
                int idx = (lz << 4) | lx;

                int topSolidY = MIN_BUILD_Y - 1;
                BlockState state = null;
                boolean isRail = false;

                if (!hasCeiling) {
                    int startY = Math.min(MAX_BUILD_Y, Math.max(MIN_BUILD_Y, chunk.getHeight(Heightmap.Type.WORLD_SURFACE, lx, lz) + 1));
                    for (int y = startY; y >= MIN_BUILD_Y; y--) {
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
                        if (!candidate.getMaterial().isReplaceable() || !candidate.getFluidState().isEmpty()) {
                            topSolidY = y;
                            state = candidate;
                            break;
                        }
                    }
                } else {
                    int startY = Math.min(MAX_BUILD_Y - 1, fallbackY + 24);
                    boolean seenAir = false;
                    for (int y = startY; y >= MIN_BUILD_Y; y--) {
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
                        if (!candidate.getMaterial().isReplaceable() || !candidate.getFluidState().isEmpty()) {
                            topSolidY = y;
                            state = candidate;
                            break;
                        }
                    }
                }

                if (state == null) {
                    short fb = (short) fallbackY;
                    outArgb[idx] = emptyColor;
                    outSurfaceY[idx] = fb;
                    outGroundY[idx] = fb;
                    outWaterDepth[idx] = 0;
                    continue;
                }

                int topAirY = topSolidY + 1;
                if (!isRail && topAirY <= MAX_BUILD_Y) {
                    mpos.set(wx, topAirY, wz);
                    if (chunk.getBlockState(mpos).getBlock().getDescriptionId().contains("immersiverailroading")) {
                        isRail = true;
                    }
                }

                short surfY = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, topAirY));
                if (isRail) {
                    outArgb[idx] = railTint;
                    outSurfaceY[idx] = surfY;
                    outGroundY[idx] = surfY;
                    outWaterDepth[idx] = 0;
                    continue;
                }

                // True ground height beneath trees/leaves (scan downward from client-synced WORLD_SURFACE topSolidY)
                short gndY = surfY;
                if (!hasCeiling) {
                    int terrainY = MIN_BUILD_Y - 1;
                    for (int y = topSolidY; y >= MIN_BUILD_Y; y--) {
                        mpos.set(wx, y, wz);
                        BlockState cand = chunk.getBlockState(mpos);
                        if (isFoliageOrNonGround(cand)) {
                            continue;
                        }
                        terrainY = y;
                        break;
                    }
                    int gAir = (terrainY >= MIN_BUILD_Y) ? Math.min(topAirY, terrainY + 1) : topAirY;
                    gndY = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, gAir));
                }

                mpos.set(wx, topSolidY, wz);
                boolean isWater = state.getFluidState().is(FluidTags.WATER);
                boolean isLava = state.getFluidState().is(FluidTags.LAVA);
                if (isLava) {
                    outArgb[idx] = lavaColor;
                    outSurfaceY[idx] = surfY;
                    outGroundY[idx] = gndY;
                    outWaterDepth[idx] = 0;
                    continue;
                }
                if (isWater) {
                    int waterRgb = BiomeColors.getAverageWaterColor(level, mpos);
                    int wr = clampByte((int) Math.round(((waterRgb >>> 16) & 0xFF) * 1.08));
                    int wg = clampByte((int) Math.round(((waterRgb >>> 8) & 0xFF) * 1.08));
                    int wb = clampByte((int) Math.round((waterRgb & 0xFF) * 1.08));

                    int bedY = topSolidY - 1;
                    BlockState bedState = null;
                    int minScan = Math.max(MIN_BUILD_Y, topSolidY - 32);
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
                    int bedRgb = (bedState != null) ? sampleBlockRgb(level, bedState, mpos, emptyColor) : 0x5A6658;
                    int depth = Math.max(1, Math.min(64, topSolidY - bedY));
                    double alpha = Math.min(0.90, 0.34 + depth * 0.055);
                    double depthShade = Math.max(0.46, 1.0 - depth * 0.018);

                    int r = clampByte((int) Math.round((bedRgb >>> 16 & 0xFF) * (1.0 - alpha) + wr * alpha * depthShade));
                    int g = clampByte((int) Math.round((bedRgb >>> 8 & 0xFF) * (1.0 - alpha) + wg * alpha * depthShade));
                    int b = clampByte((int) Math.round((bedRgb & 0xFF) * (1.0 - alpha) + wb * alpha * depthShade));
                    outArgb[idx] = 0xFF000000 | (r << 16) | (g << 8) | b;
                    outSurfaceY[idx] = surfY;
                    outGroundY[idx] = gndY;
                    outWaterDepth[idx] = (byte) depth;
                } else {
                    int rgb = sampleBlockRgb(level, state, mpos, emptyColor);
                    outArgb[idx] = 0xFF000000 | rgb;
                    outSurfaceY[idx] = surfY;
                    outGroundY[idx] = gndY;
                    outWaterDepth[idx] = 0;
                }
            }
        }
        return true;
    }

    @Override
    public void clearBlockColorCache() {
        blockColorCache.clear();
    }

    @Override
    public void logWarn(String message) {
        LOGGER.warn(message);
    }

    private int sampleBlockRgb(ClientWorld level, BlockState state, BlockPos pos, int emptyColor) {
        BlockColorSample sample = blockColorCache.get(state);
        if (sample == null) {
            int avgRgb = -1;
            int tintIdx = -1;
            try {
                IBakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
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
                if (sprite != null) {
                    int sw = sprite.getWidth();
                    int sh = sprite.getHeight();
                    if (sw > 0 && sh > 0) {
                        long sumR = 0, sumG = 0, sumB = 0, count = 0;
                        for (int py = 0; py < sh; py++) {
                            for (int px = 0; px < sw; px++) {
                                int abgr = sprite.getPixelRGBA(0, px, py);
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
                MaterialColor mc = state.getMapColor(level, pos);
                avgRgb = (mc == MaterialColor.NONE) ? (emptyColor & 0xFFFFFF) : mc.col;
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

    private static boolean isFoliageOrNonGround(BlockState state) {
        return state.isAir()
                || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.LOGS)
                || state.is(Blocks.NETHER_WART_BLOCK)
                || state.is(Blocks.WARPED_WART_BLOCK)
                || (state.getMaterial().isReplaceable() && state.getFluidState().isEmpty());
    }

    private static String sanitize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "unknown";
        }
        return raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9._-]", "_");
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }
}
