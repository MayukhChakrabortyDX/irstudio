package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IGradingPalette;
import net.minecraft.block.BlockState;

/**
 * Forge 1.16.5 implementation of {@link IGradingPalette}.
 */
public final class ForgeGradingPalette implements IGradingPalette {
    private final BlockState surface;
    private final BlockState subFill;
    private final BlockState deepFill;

    public ForgeGradingPalette(BlockState surface, BlockState subFill, BlockState deepFill) {
        this.surface = surface;
        this.subFill = subFill;
        this.deepFill = deepFill;
    }

    public BlockState surface() {
        return surface;
    }

    public BlockState subFill() {
        return subFill;
    }

    public BlockState deepFill() {
        return deepFill;
    }
}
