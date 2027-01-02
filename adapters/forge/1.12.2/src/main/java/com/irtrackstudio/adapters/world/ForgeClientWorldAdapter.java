package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IClientWorldAdapter;
import net.minecraft.block.Block;
import net.minecraft.block.material.MapColor;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.IBakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeColorHelper;
import net.minecraft.world.chunk.Chunk;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.File;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Forge 1.12.2 implementation of {@link IClientWorldAdapter}.
 */
public final class ForgeClientWorldAdapter implements IClientWorldAdapter {
    public static final ForgeClientWorldAdapter INSTANCE = new ForgeClientWorldAdapter();

    private static final Logger LOGGER = LogManager.getLogger("IRTrackStudio/MapRegionCache");

    private static final class BlockColorSample {
        final int rgb;
        final int tintIndex;

        BlockColorSample(int rgb, int tintIndex) {
            this.rgb = rgb;
            this.tintIndex = tintIndex;
        }
    }

    private final Map<IBlockState, BlockColorSample> blockColorCache =
            new IdentityHashMap<IBlockState, BlockColorSample>();
    private final Map<Block, Boolean> railBlockCache = new IdentityHashMap<Block, Boolean>();
    private final int[] chunkWaterTintCache = new int[256];
    private final Map<IBlockState, int[]> chunkBlockTintCache = new IdentityHashMap<IBlockState, int[]>();
    private final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

    private ForgeClientWorldAdapter() {
    }

    @Override
    public boolean hasWorld() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.world != null;
    }

    @Override
    public String getWorldCacheKey() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.world == null) {
            return null;
        }
        String dim = sanitize(mc.world.provider.getDimensionType().getName() + "_" + mc.world.provider.getDimension());
        if (mc.getIntegratedServer() != null) {
            return "sp_" + sanitize(mc.getIntegratedServer().getWorldName()) + "_" + dim;
        }
        if (mc.getCurrentServerData() != null) {
            return "mp_" + sanitize(mc.getCurrentServerData().serverIP) + "_" + dim;
        }
        return "world_" + dim;
    }

    @Override
    public File getGameDirectory() {
        return Minecraft.getMinecraft().gameDir;
    }

    @Override
    public int getEffectiveRenderDistance() {
        return Minecraft.getMinecraft().gameSettings.renderDistanceChunks;
    }

    @Override
    public int getMinBuildHeight() {
        return 0;
    }

    @Override
    public boolean isChunkLoaded(int cx, int cz) {
        WorldClient world = Minecraft.getMinecraft().world;
        return world != null && world.getChunkProvider().getLoadedChunk(cx, cz) != null;
    }

    @Override
    public int sampleTrackY(int wx, int wz, int fallbackY) {
        WorldClient world = Minecraft.getMinecraft().world;
        if (world != null) {
            int minBuildY = 0;
            Chunk chunk = world.getChunkProvider().getLoadedChunk(wx >> 4, wz >> 4);
            if (chunk != null) {
                int lx = wx & 15;
                int lz = wz & 15;
                int maxBuildY = world.getHeight() - 1;
                int startY = Math.min(maxBuildY, Math.max(minBuildY, chunk.getHeightValue(lx, lz)));
                BlockPos.MutableBlockPos localPos = new BlockPos.MutableBlockPos();
                for (int y = startY; y >= minBuildY; y--) {
                    localPos.setPos(wx, y, wz);
                    IBlockState cand = chunk.getBlockState(localPos);
                    if (isFoliageOrNonGround(cand, world, localPos)) {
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
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.world == null) {
            return false;
        }
        WorldClient world = mc.world;
        Chunk chunk = world.getChunkProvider().getLoadedChunk(cx, cz);
        if (chunk == null) {
            return false;
        }

        int minBuildY = 0;
        int maxBuildY = world.getHeight() - 1;
        boolean hasCeiling = world.provider.isNether() || !world.provider.hasSkyLight();

        byte[] biomeIds = chunk.getBiomeArray();
        boolean hasBiomeIds = biomeIds != null && biomeIds.length >= 256;
        boolean uniformChunk = false;
        if (hasBiomeIds) {
            byte firstBiome = biomeIds[0];
            if (firstBiome != -1) {
                uniformChunk = true;
                for (int i = 1; i < 256; i++) {
                    if (biomeIds[i] != firstBiome) {
                        uniformChunk = false;
                        break;
                    }
                }
            }
        }
        Arrays.fill(chunkWaterTintCache, Integer.MIN_VALUE);
        chunkBlockTintCache.clear();

        int baseWX = cx << 4;
        int baseWZ = cz << 4;

        try {
            for (int lz = 0; lz < 16; lz++) {
                int wz = baseWZ + lz;
                for (int lx = 0; lx < 16; lx++) {
                    int wx = baseWX + lx;
                    int idx = (lz << 4) | lx;

                    int topSolidY = minBuildY - 1;
                    IBlockState state = null;
                    boolean isRail = false;

                    if (!hasCeiling) {
                        int startY = Math.min(maxBuildY, Math.max(minBuildY, chunk.getHeightValue(lx, lz) + 1));
                        for (int y = startY; y >= minBuildY; y--) {
                            mpos.setPos(wx, y, wz);
                            IBlockState candidate = chunk.getBlockState(mpos);
                            if (candidate.getBlock().isAir(candidate, world, mpos)) {
                                continue;
                            }
                            if (isRailBlock(candidate)) {
                                topSolidY = y;
                                state = candidate;
                                isRail = true;
                                break;
                            }
                            if (!candidate.getMaterial().isReplaceable() || candidate.getMaterial().isLiquid()) {
                                topSolidY = y;
                                state = candidate;
                                break;
                            }
                        }
                    } else {
                        int startY = Math.min(maxBuildY - 1, fallbackY + 24);
                        boolean seenAir = false;
                        for (int y = startY; y >= minBuildY; y--) {
                            mpos.setPos(wx, y, wz);
                            IBlockState candidate = chunk.getBlockState(mpos);
                            if (candidate.getBlock().isAir(candidate, world, mpos)) {
                                seenAir = true;
                                continue;
                            }
                            if (!seenAir) {
                                continue;
                            }
                            if (isRailBlock(candidate)) {
                                topSolidY = y;
                                state = candidate;
                                isRail = true;
                                break;
                            }
                            if (!candidate.getMaterial().isReplaceable() || candidate.getMaterial().isLiquid()) {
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
                    if (!isRail && topAirY <= maxBuildY) {
                        mpos.setPos(wx, topAirY, wz);
                        if (isRailBlock(chunk.getBlockState(mpos))) {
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

                    short gndY = surfY;
                    if (!hasCeiling) {
                        int terrainY = minBuildY - 1;
                        for (int y = topSolidY; y >= minBuildY; y--) {
                            mpos.setPos(wx, y, wz);
                            IBlockState cand = chunk.getBlockState(mpos);
                            if (isFoliageOrNonGround(cand, world, mpos)) {
                                continue;
                            }
                            terrainY = y;
                            break;
                        }
                        int gAir = (terrainY >= minBuildY) ? Math.min(topAirY, terrainY + 1) : topAirY;
                        gndY = (short) Math.max(Short.MIN_VALUE + 1, Math.min(Short.MAX_VALUE, gAir));
                    }

                    int uniformBiomeId = (hasBiomeIds && isUniform3x3Biome(biomeIds, uniformChunk, lx, lz))
                            ? (biomeIds[idx] & 0xFF)
                            : -1;

                    mpos.setPos(wx, topSolidY, wz);
                    Material mat = state.getMaterial();
                    if (mat == Material.LAVA) {
                        outArgb[idx] = lavaColor;
                        outSurfaceY[idx] = surfY;
                        outGroundY[idx] = gndY;
                        outWaterDepth[idx] = 0;
                        continue;
                    }
                    if (mat == Material.WATER) {
                        int waterRgb;
                        if (uniformBiomeId >= 0) {
                            waterRgb = chunkWaterTintCache[uniformBiomeId];
                            if (waterRgb == Integer.MIN_VALUE) {
                                waterRgb = BiomeColorHelper.getWaterColorAtPos(world, mpos);
                                chunkWaterTintCache[uniformBiomeId] = waterRgb;
                            }
                        } else {
                            waterRgb = BiomeColorHelper.getWaterColorAtPos(world, mpos);
                        }
                        int wr = clampByte((int) Math.round(((waterRgb >>> 16) & 0xFF) * 1.08));
                        int wg = clampByte((int) Math.round(((waterRgb >>> 8) & 0xFF) * 1.08));
                        int wb = clampByte((int) Math.round((waterRgb & 0xFF) * 1.08));

                        int bedY = topSolidY - 1;
                        IBlockState bedState = null;
                        int minScan = Math.max(minBuildY, topSolidY - 32);
                        for (int y = topSolidY - 1; y >= minScan; y--) {
                            mpos.setPos(wx, y, wz);
                            IBlockState below = chunk.getBlockState(mpos);
                            if (!below.getMaterial().isLiquid()) {
                                bedY = y;
                                bedState = below;
                                break;
                            }
                            bedY = y - 1;
                        }
                        int bedRgb = (bedState != null)
                                ? sampleBlockRgb(world, bedState, mpos, emptyColor, uniformBiomeId)
                                : 0x5A6658;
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
                        int rgb = sampleBlockRgb(world, state, mpos, emptyColor, uniformBiomeId);
                        outArgb[idx] = 0xFF000000 | rgb;
                        outSurfaceY[idx] = surfY;
                        outGroundY[idx] = gndY;
                        outWaterDepth[idx] = 0;
                    }
                }
            }
        } finally {
            chunkBlockTintCache.clear();
        }
        return true;
    }

    @Override
    public void clearBlockColorCache() {
        blockColorCache.clear();
        railBlockCache.clear();
        chunkBlockTintCache.clear();
        Arrays.fill(chunkWaterTintCache, Integer.MIN_VALUE);
    }

    @Override
    public void logWarn(String message) {
        LOGGER.warn(message);
    }

    private int sampleBlockRgb(WorldClient world, IBlockState state, BlockPos pos, int emptyColor, int uniformBiomeId) {
        BlockColorSample sample = blockColorCache.get(state);
        if (sample == null) {
            int avgRgb = -1;
            int tintIdx = -1;
            try {
                IBakedModel model = Minecraft.getMinecraft().getBlockRendererDispatcher().getModelForState(state);
                List<BakedQuad> quads = model.getQuads(state, EnumFacing.UP, 42L);
                BakedQuad chosen = quads.isEmpty() ? null : quads.get(0);
                if (chosen == null) {
                    List<BakedQuad> general = model.getQuads(state, null, 42L);
                    for (BakedQuad q : general) {
                        if (q.getFace() == EnumFacing.UP) {
                            chosen = q;
                            break;
                        }
                    }
                    if (chosen == null && !general.isEmpty()) {
                        chosen = general.get(0);
                    }
                }
                TextureAtlasSprite sprite = (chosen != null) ? chosen.getSprite() : model.getParticleTexture();
                tintIdx = (chosen != null && chosen.hasTintIndex()) ? chosen.getTintIndex() : -1;
                if (sprite != null && sprite.getFrameCount() > 0) {
                    int[][] frameData = sprite.getFrameTextureData(0);
                    if (frameData != null && frameData.length > 0 && frameData[0] != null) {
                        int[] pixels = frameData[0];
                        long sumR = 0L;
                        long sumG = 0L;
                        long sumB = 0L;
                        long count = 0L;
                        for (int i = 0; i < pixels.length; i++) {
                            int argb = pixels[i];
                            int a = (argb >>> 24) & 0xFF;
                            if (a >= 64) {
                                sumR += (argb >>> 16) & 0xFF;
                                sumG += (argb >>> 8) & 0xFF;
                                sumB += argb & 0xFF;
                                count++;
                            }
                        }
                        if (count > 0L) {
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
                MapColor mc = state.getMapColor(world, pos);
                avgRgb = (mc == MapColor.AIR) ? (emptyColor & 0xFFFFFF) : mc.colorValue;
                tintIdx = -1;
            }
            sample = new BlockColorSample(avgRgb, tintIdx);
            blockColorCache.put(state, sample);
        }

        int rgb = sample.rgb;
        if (sample.tintIndex >= 0) {
            int tint;
            if (uniformBiomeId >= 0) {
                int[] byBiome = chunkBlockTintCache.get(state);
                if (byBiome == null) {
                    byBiome = new int[256];
                    Arrays.fill(byBiome, Integer.MIN_VALUE);
                    chunkBlockTintCache.put(state, byBiome);
                }
                tint = byBiome[uniformBiomeId];
                if (tint == Integer.MIN_VALUE) {
                    tint = Minecraft.getMinecraft().getBlockColors().colorMultiplier(state, world, pos, sample.tintIndex);
                    byBiome[uniformBiomeId] = tint;
                }
            } else {
                tint = Minecraft.getMinecraft().getBlockColors().colorMultiplier(state, world, pos, sample.tintIndex);
            }
            if (tint != -1) {
                int r = (((rgb >>> 16) & 0xFF) * ((tint >>> 16) & 0xFF)) / 255;
                int g = (((rgb >>> 8) & 0xFF) * ((tint >>> 8) & 0xFF)) / 255;
                int b = ((rgb & 0xFF) * (tint & 0xFF)) / 255;
                rgb = (r << 16) | (g << 8) | b;
            }
        }
        return rgb & 0xFFFFFF;
    }

    private boolean isRailBlock(IBlockState st) {
        Block b = st.getBlock();
        Boolean cached = railBlockCache.get(b);
        if (cached != null) {
            return cached.booleanValue();
        }
        ResourceLocation reg = b.getRegistryName();
        boolean result;
        if (reg != null) {
            result = "immersiverailroading".equals(reg.getNamespace());
        } else {
            String key = b.getTranslationKey();
            result = key != null && key.contains("immersiverailroading");
        }
        railBlockCache.put(b, Boolean.valueOf(result));
        return result;
    }

    private static boolean isUniform3x3Biome(byte[] biomeIds, boolean uniformChunk, int lx, int lz) {
        if (biomeIds == null || lx <= 0 || lx >= 15 || lz <= 0 || lz >= 15) {
            return false;
        }
        int idx = (lz << 4) | lx;
        byte b = biomeIds[idx];
        if (b == -1) {
            return false;
        }
        if (uniformChunk) {
            return true;
        }
        return biomeIds[idx - 17] == b
                && biomeIds[idx - 16] == b
                && biomeIds[idx - 15] == b
                && biomeIds[idx - 1] == b
                && biomeIds[idx + 1] == b
                && biomeIds[idx + 15] == b
                && biomeIds[idx + 16] == b
                && biomeIds[idx + 17] == b;
    }

    private static boolean isFoliageOrNonGround(IBlockState state, World world, BlockPos pos) {
        Block b = state.getBlock();
        return b.isAir(state, world, pos)
                || b.isLeaves(state, world, pos)
                || b.isWood(world, pos)
                || (state.getMaterial().isReplaceable() && !state.getMaterial().isLiquid());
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
