package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IGradingPalette;
import net.minecraft.world.level.block.state.BlockState;

/**
 * NeoForge 1.21.1 implementation of {@link IGradingPalette}.
 */
public record NeoForgeGradingPalette(BlockState surface, BlockState subFill, BlockState deepFill)
        implements IGradingPalette {
}
