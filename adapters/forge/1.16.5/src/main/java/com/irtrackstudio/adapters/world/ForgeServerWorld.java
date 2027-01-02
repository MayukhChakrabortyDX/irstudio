package com.irtrackstudio.adapters.world;

import cam72cam.mod.world.World;
import irstudio.core.adapters.world.IGradingPalette;
import irstudio.core.adapters.world.IServerWorld;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.gen.Heightmap;
import net.minecraft.world.server.ServerWorld;
import net.minecraftforge.common.util.Constants;

import java.util.Objects;

/**
 * Forge 1.16.5 implementation of {@link IServerWorld}.
 */
public final class ForgeServerWorld implements IServerWorld {
    private static final int BLOCK_FLAGS = Constants.BlockFlags.BLOCK_UPDATE;

    private static final ForgeGradingPalette DEFAULT_PALETTE = new ForgeGradingPalette(
            Blocks.GRASS_BLOCK.defaultBlockState(),
            Blocks.DIRT.defaultBlockState(),
            Blocks.STONE.defaultBlockState()
    );
    private static final ForgeGradingPalette SAND_PALETTE = new ForgeGradingPalette(
            Blocks.SAND.defaultBlockState(),
            Blocks.SANDSTONE.defaultBlockState(),
            Blocks.SANDSTONE.defaultBlockState()
    );
    private static final ForgeGradingPalette RED_SAND_PALETTE = new ForgeGradingPalette(
            Blocks.RED_SAND.defaultBlockState(),
            Blocks.RED_SANDSTONE.defaultBlockState(),
            Blocks.RED_SANDSTONE.defaultBlockState()
    );
    private static final ForgeGradingPalette SNOW_PALETTE = new ForgeGradingPalette(
            Blocks.SNOW_BLOCK.defaultBlockState(),
            Blocks.DIRT.defaultBlockState(),
            Blocks.STONE.defaultBlockState()
    );

    private final World umcWorld;
    private final ServerWorld level;
    private final BlockPos.Mutable mpos = new BlockPos.Mutable();

    public ForgeServerWorld(World umcWorld) {
        this.umcWorld = Objects.requireNonNull(umcWorld, "umcWorld");
        this.level = (umcWorld.internal instanceof ServerWorld) ? (ServerWorld) umcWorld.internal : null;
    }

    public World umcWorld() {
        return umcWorld;
    }

    @Override
    public int getMinBuildHeight() {
        return 0;
    }

    @Override
    public int getMaxBuildHeight() {
        return 256;
    }

    @Override
    public int getSurfaceHeight(int wx, int wz) {
        return level.getHeight(Heightmap.Type.WORLD_SURFACE, wx, wz);
    }

    @Override
    public boolean isRailBlock(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        return isRailBlock(level.getBlockState(mpos));
    }

    @Override
    public boolean isAir(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        return level.getBlockState(mpos).isAir();
    }

    @Override
    public boolean isAirOrFluid(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        BlockState st = level.getBlockState(mpos);
        return st.isAir() || !st.getFluidState().isEmpty();
    }

    @Override
    public boolean isOverburdenOrFluid(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        BlockState st = level.getBlockState(mpos);
        return st.isAir()
                || !st.getFluidState().isEmpty()
                || st.is(BlockTags.LEAVES)
                || st.is(BlockTags.LOGS)
                || st.is(BlockTags.SAPLINGS)
                || st.is(BlockTags.FLOWERS)
                || st.getMaterial().isReplaceable();
    }

    @Override
    public boolean isClearableFoliage(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        BlockState st = level.getBlockState(mpos);
        return st.is(BlockTags.LEAVES)
                || st.is(BlockTags.LOGS)
                || st.is(BlockTags.SAPLINGS)
                || st.is(BlockTags.FLOWERS)
                || st.getMaterial().isReplaceable();
    }

    @Override
    public boolean isNaturalRock(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        BlockState st = level.getBlockState(mpos);
        return st.is(Blocks.STONE);
    }

    @Override
    public IGradingPalette resolvePalette(int wx, int y, int wz) {
        if (y < 0) {
            return DEFAULT_PALETTE;
        }
        mpos.set(wx, y, wz);
        BlockState origSurface = level.getBlockState(mpos);
        if (origSurface.is(Blocks.SAND) || origSurface.is(Blocks.SANDSTONE)) {
            return SAND_PALETTE;
        }
        if (origSurface.is(Blocks.RED_SAND) || origSurface.is(Blocks.RED_SANDSTONE)) {
            return RED_SAND_PALETTE;
        }
        if (origSurface.getBlock().getDescriptionId().contains("terracotta")) {
            return new ForgeGradingPalette(
                    origSurface,
                    Blocks.TERRACOTTA.defaultBlockState(),
                    Blocks.TERRACOTTA.defaultBlockState()
            );
        }
        if (origSurface.is(Blocks.SNOW_BLOCK)) {
            return SNOW_PALETTE;
        }
        return DEFAULT_PALETTE;
    }

    @Override
    public void setAir(int wx, int y, int wz) {
        mpos.set(wx, y, wz);
        level.setBlock(mpos, Blocks.AIR.defaultBlockState(), BLOCK_FLAGS);
    }

    @Override
    public void setSurface(int wx, int y, int wz, IGradingPalette palette) {
        mpos.set(wx, y, wz);
        level.setBlock(mpos, ((ForgeGradingPalette) palette).surface(), BLOCK_FLAGS);
    }

    @Override
    public void setSubFill(int wx, int y, int wz, IGradingPalette palette) {
        mpos.set(wx, y, wz);
        level.setBlock(mpos, ((ForgeGradingPalette) palette).subFill(), BLOCK_FLAGS);
    }

    @Override
    public void setDeepFill(int wx, int y, int wz, IGradingPalette palette) {
        mpos.set(wx, y, wz);
        level.setBlock(mpos, ((ForgeGradingPalette) palette).deepFill(), BLOCK_FLAGS);
    }

    @Override
    public boolean canGradeTerrain() {
        return level != null;
    }

    @Override
    public boolean isChunkForced(int cx, int cz) {
        return level != null && level.getForcedChunks().contains(ChunkPos.asLong(cx, cz));
    }

    @Override
    public void setChunkForced(int cx, int cz, boolean forced) {
        if (level != null) {
            level.setChunkForced(cx, cz, forced);
        }
    }

    @Override
    public void loadChunk(int cx, int cz) {
        if (level != null) {
            level.getChunk(cx, cz);
        }
    }

    private static boolean isRailBlock(BlockState st) {
        return st.getBlock().getDescriptionId().contains("immersiverailroading");
    }
}
