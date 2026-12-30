package com.irtrackstudio.client.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * JourneyMap-style top-down terrain snapshot around the player.
 * Uses biome colors (grass, water, foliage) + true RGB map colors + north-south
 * elevation relief shading, and highlights existing Immersive Railroading tracks.
 */
public class MapSnapshot {
    public static final int DEFAULT_RADIUS = 64;
    private static final int RAIL_TINT = 0xFFE69138;
    private static final int EMPTY_COLOR = 0xFF1F262E;

    public final int minX;
    public final int minZ;
    public final int size;
    private final int[] argb;
    private final int[] surfaceY;

    private MapSnapshot(int minX, int minZ, int size, int[] argb, int[] surfaceY) {
        this.minX = minX;
        this.minZ = minZ;
        this.size = size;
        this.argb = argb;
        this.surfaceY = surfaceY;
    }

    public static MapSnapshot capture(int centerX, int centerZ, int radius) {
        int size = radius * 2 + 1;
        int minX = centerX - radius;
        int minZ = centerZ - radius;
        int[] argb = new int[size * size];
        int[] surfaceY = new int[size * size];

        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return new MapSnapshot(minX, minZ, size, argb, surfaceY);
        }

        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        int[] prevRowY = new int[size];
        int fallbackY = Minecraft.getInstance().player != null
                ? (int) Math.floor(Minecraft.getInstance().player.getY())
                : 64;
        int minBuildY = level.getMinBuildHeight();
        int scanTopY = Math.min(level.getMaxBuildHeight() - 1, fallbackY + 48);

        for (int lz = 0; lz < size; lz++) {
            int wz = minZ + lz;
            for (int lx = 0; lx < size; lx++) {
                int wx = minX + lx;
                int idx = lz * size + lx;

                if (!level.hasChunk(wx >> 4, wz >> 4)) {
                    argb[idx] = EMPTY_COLOR;
                    surfaceY[idx] = fallbackY;
                    prevRowY[lx] = fallbackY;
                    continue;
                }

                // Scan directly downward to find the true top solid, fluid, or IR rail block.
                int groundY = minBuildY - 1;
                BlockState state = null;
                for (int y = scanTopY; y >= minBuildY; y--) {
                    mpos.set(wx, y, wz);
                    BlockState candidate = level.getBlockState(mpos);
                    if (candidate.isAir()) {
                        continue;
                    }
                    if (!candidate.canBeReplaced() || !candidate.getFluidState().isEmpty()) {
                        groundY = y;
                        state = candidate;
                        break;
                    }
                }
                if (state == null) {
                    argb[idx] = EMPTY_COLOR;
                    surfaceY[idx] = fallbackY;
                    prevRowY[lx] = fallbackY;
                    continue;
                }

                int topAirY = groundY + 1;
                surfaceY[idx] = topAirY;
                mpos.set(wx, groundY, wz);

                // Check for existing Immersive Railroading tracks first.
                String id = state.getBlock().getDescriptionId();
                boolean isRail = id.contains("immersiverailroading");
                if (!isRail) {
                    mpos.set(wx, topAirY, wz);
                    if (level.getBlockState(mpos).getBlock().getDescriptionId().contains("immersiverailroading")) {
                        isRail = true;
                    }
                    mpos.set(wx, groundY, wz);
                }

                if (isRail) {
                    argb[idx] = RAIL_TINT;
                    prevRowY[lx] = groundY;
                    continue;
                }

                // Compute crisp 0xRRGGBB using biome tints for grass, water, and foliage.
                MapColor mapColor = state.getMapColor(level, mpos);
                int baseRgb;
                if (mapColor == MapColor.GRASS) {
                    baseRgb = BiomeColors.getAverageGrassColor(level, mpos);
                } else if (mapColor == MapColor.WATER) {
                    baseRgb = BiomeColors.getAverageWaterColor(level, mpos);
                } else if (mapColor == MapColor.PLANT) {
                    baseRgb = BiomeColors.getAverageFoliageColor(level, mpos);
                } else if (mapColor == MapColor.NONE) {
                    baseRgb = EMPTY_COLOR & 0xFFFFFF;
                } else {
                    baseRgb = mapColor.col;
                }

                double shade = 0.88;
                if (lz > 0) {
                    int diff = groundY - prevRowY[lx];
                    if (diff > 0) {
                        shade = 1.0;
                    } else if (diff < 0) {
                        shade = 0.74;
                    }
                }
                prevRowY[lx] = groundY;

                // Subtle 1-block checkerboard variation so flat terrain reads clearly.
                if (((wx + wz) & 1) == 0) {
                    shade = Math.min(1.06, shade + 0.04);
                }

                int r = clampByte((int) Math.round(((baseRgb >> 16) & 0xFF) * shade));
                int g = clampByte((int) Math.round(((baseRgb >> 8) & 0xFF) * shade));
                int b = clampByte((int) Math.round((baseRgb & 0xFF) * shade));
                argb[idx] = 0xFF000000 | (r << 16) | (g << 8) | b;
            }
        }

        return new MapSnapshot(minX, minZ, size, argb, surfaceY);
    }

    private static int clampByte(int v) {
        return v < 0 ? 0 : Math.min(255, v);
    }

    public int getRawArgb(int lx, int lz) {
        return argb[lz * size + lx];
    }

    public int getColor(int wx, int wz) {
        int lx = wx - minX;
        int lz = wz - minZ;
        if (lx < 0 || lz < 0 || lx >= size || lz >= size) {
            return EMPTY_COLOR;
        }
        return argb[lz * size + lx];
    }

    public int getTrackY(int wx, int wz, double fallbackY) {
        int lx = wx - minX;
        int lz = wz - minZ;
        if (lx < 0 || lz < 0 || lx >= size || lz >= size) {
            return (int) Math.floor(fallbackY);
        }
        return surfaceY[lz * size + lx];
    }
}
