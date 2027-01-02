package com.irtrackstudio.adapters.world;

import cam72cam.mod.world.World;
import com.irtrackstudio.IRTrackStudioForge;
import irstudio.core.adapters.world.IGradingPalette;
import irstudio.core.adapters.world.IServerWorld;
import net.minecraft.block.Block;
import net.minecraft.block.BlockFlower;
import net.minecraft.block.BlockSand;
import net.minecraft.block.BlockSapling;
import net.minecraft.block.state.IBlockState;
import net.minecraft.init.Blocks;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;

import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Forge 1.12.2 implementation of {@link IServerWorld}.
 */
public final class ForgeServerWorld implements IServerWorld {
    private static final int BLOCK_FLAGS = 2; // UPDATE_CLIENTS

    private static final ForgeGradingPalette DEFAULT_PALETTE = new ForgeGradingPalette(
            Blocks.GRASS.getDefaultState(),
            Blocks.DIRT.getDefaultState(),
            Blocks.STONE.getDefaultState()
    );
    private static final ForgeGradingPalette SAND_PALETTE = new ForgeGradingPalette(
            Blocks.SAND.getDefaultState(),
            Blocks.SANDSTONE.getDefaultState(),
            Blocks.SANDSTONE.getDefaultState()
    );
    private static final ForgeGradingPalette RED_SAND_PALETTE = new ForgeGradingPalette(
            Blocks.SAND.getDefaultState().withProperty(BlockSand.VARIANT, BlockSand.EnumType.RED_SAND),
            Blocks.RED_SANDSTONE.getDefaultState(),
            Blocks.RED_SANDSTONE.getDefaultState()
    );
    private static final ForgeGradingPalette SNOW_PALETTE = new ForgeGradingPalette(
            Blocks.SNOW.getDefaultState(),
            Blocks.DIRT.getDefaultState(),
            Blocks.STONE.getDefaultState()
    );

    private static final Map<WorldServer, ForgeChunkManager.Ticket> TICKETS =
            new IdentityHashMap<WorldServer, ForgeChunkManager.Ticket>();
    private static final Map<WorldServer, Set<ChunkPos>> FORCED_CHUNKS =
            new IdentityHashMap<WorldServer, Set<ChunkPos>>();

    private final World umcWorld;
    private final WorldServer level;
    private final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();

    public ForgeServerWorld(World umcWorld) {
        this.umcWorld = Objects.requireNonNull(umcWorld, "umcWorld");
        this.level = (umcWorld.internal instanceof WorldServer) ? (WorldServer) umcWorld.internal : null;
    }

    public World umcWorld() {
        return umcWorld;
    }

    public static void releaseAllChunkTickets() {
        synchronized (TICKETS) {
            for (ForgeChunkManager.Ticket ticket : TICKETS.values()) {
                if (ticket != null) {
                    ForgeChunkManager.releaseTicket(ticket);
                }
            }
            TICKETS.clear();
            FORCED_CHUNKS.clear();
        }
    }

    @Override
    public int getMinBuildHeight() {
        return 0;
    }

    @Override
    public int getMaxBuildHeight() {
        return level != null ? level.getHeight() : 256;
    }

    @Override
    public int getSurfaceHeight(int wx, int wz) {
        return level.getHeight(wx, wz);
    }

    @Override
    public boolean isRailBlock(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        return isRailBlock(level.getBlockState(mpos));
    }

    @Override
    public boolean isAir(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        IBlockState st = level.getBlockState(mpos);
        return st.getBlock().isAir(st, level, mpos);
    }

    @Override
    public boolean isAirOrFluid(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        IBlockState st = level.getBlockState(mpos);
        return st.getBlock().isAir(st, level, mpos) || st.getMaterial().isLiquid();
    }

    @Override
    public boolean isOverburdenOrFluid(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        IBlockState st = level.getBlockState(mpos);
        Block block = st.getBlock();
        return block.isAir(st, level, mpos)
                || st.getMaterial().isLiquid()
                || block.isLeaves(st, level, mpos)
                || block.isWood(level, mpos)
                || block instanceof BlockSapling
                || block instanceof BlockFlower
                || st.getMaterial().isReplaceable();
    }

    @Override
    public boolean isClearableFoliage(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        IBlockState st = level.getBlockState(mpos);
        Block block = st.getBlock();
        return block.isLeaves(st, level, mpos)
                || block.isWood(level, mpos)
                || block instanceof BlockSapling
                || block instanceof BlockFlower
                || (!st.getMaterial().isLiquid() && st.getMaterial().isReplaceable());
    }

    @Override
    public boolean isNaturalRock(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        IBlockState st = level.getBlockState(mpos);
        return st.getBlock() == Blocks.STONE;
    }

    @Override
    public IGradingPalette resolvePalette(int wx, int y, int wz) {
        if (y < 0) {
            return DEFAULT_PALETTE;
        }
        mpos.setPos(wx, y, wz);
        IBlockState origSurface = level.getBlockState(mpos);
        Block block = origSurface.getBlock();
        if (block == Blocks.SAND) {
            if (origSurface.getValue(BlockSand.VARIANT) == BlockSand.EnumType.RED_SAND) {
                return RED_SAND_PALETTE;
            }
            return SAND_PALETTE;
        }
        if (block == Blocks.SANDSTONE) {
            return SAND_PALETTE;
        }
        if (block == Blocks.RED_SANDSTONE) {
            return RED_SAND_PALETTE;
        }
        if (block == Blocks.HARDENED_CLAY || block == Blocks.STAINED_HARDENED_CLAY) {
            return new ForgeGradingPalette(
                    origSurface,
                    Blocks.HARDENED_CLAY.getDefaultState(),
                    Blocks.HARDENED_CLAY.getDefaultState()
            );
        }
        if (block == Blocks.SNOW) {
            return SNOW_PALETTE;
        }
        return DEFAULT_PALETTE;
    }

    @Override
    public void setAir(int wx, int y, int wz) {
        mpos.setPos(wx, y, wz);
        level.setBlockState(mpos, Blocks.AIR.getDefaultState(), BLOCK_FLAGS);
    }

    @Override
    public void setSurface(int wx, int y, int wz, IGradingPalette palette) {
        mpos.setPos(wx, y, wz);
        level.setBlockState(mpos, ((ForgeGradingPalette) palette).surface(), BLOCK_FLAGS);
    }

    @Override
    public void setSubFill(int wx, int y, int wz, IGradingPalette palette) {
        mpos.setPos(wx, y, wz);
        level.setBlockState(mpos, ((ForgeGradingPalette) palette).subFill(), BLOCK_FLAGS);
    }

    @Override
    public void setDeepFill(int wx, int y, int wz, IGradingPalette palette) {
        mpos.setPos(wx, y, wz);
        level.setBlockState(mpos, ((ForgeGradingPalette) palette).deepFill(), BLOCK_FLAGS);
    }

    @Override
    public boolean canGradeTerrain() {
        return level != null;
    }

    @Override
    public boolean isChunkForced(int cx, int cz) {
        if (level == null) {
            return false;
        }
        synchronized (TICKETS) {
            Set<ChunkPos> set = FORCED_CHUNKS.get(level);
            return set != null && set.contains(new ChunkPos(cx, cz));
        }
    }

    @Override
    public void setChunkForced(int cx, int cz, boolean forced) {
        if (level == null || IRTrackStudioForge.instance == null) {
            return;
        }
        ChunkPos chunkPos = new ChunkPos(cx, cz);
        synchronized (TICKETS) {
            ForgeChunkManager.Ticket ticket = TICKETS.get(level);
            if (forced) {
                if (ticket == null) {
                    ticket = ForgeChunkManager.requestTicket(IRTrackStudioForge.instance, level, ForgeChunkManager.Type.NORMAL);
                    if (ticket == null) {
                        return;
                    }
                    TICKETS.put(level, ticket);
                }
                Set<ChunkPos> set = FORCED_CHUNKS.get(level);
                if (set == null) {
                    set = new HashSet<ChunkPos>();
                    FORCED_CHUNKS.put(level, set);
                }
                if (set.add(chunkPos)) {
                    ForgeChunkManager.forceChunk(ticket, chunkPos);
                }
            } else {
                Set<ChunkPos> set = FORCED_CHUNKS.get(level);
                if (set != null && set.remove(chunkPos) && ticket != null) {
                    ForgeChunkManager.unforceChunk(ticket, chunkPos);
                }
            }
        }
    }

    @Override
    public void loadChunk(int cx, int cz) {
        if (level != null) {
            level.getChunk(cx, cz);
        }
    }

    private static boolean isRailBlock(IBlockState st) {
        Block b = st.getBlock();
        ResourceLocation reg = b.getRegistryName();
        String key = (reg != null) ? reg.toString() : b.getTranslationKey();
        return key.contains("immersiverailroading");
    }
}
