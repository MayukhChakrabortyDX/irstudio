package com.irtrackstudio.adapters.world;

import irstudio.core.adapters.world.IGradingPalette;
import net.minecraft.block.state.IBlockState;

import java.util.Objects;

/**
 * Forge 1.12.2 implementation of {@link IGradingPalette}.
 */
public final class ForgeGradingPalette implements IGradingPalette {
    private final IBlockState surface;
    private final IBlockState subFill;
    private final IBlockState deepFill;

    public ForgeGradingPalette(IBlockState surface, IBlockState subFill, IBlockState deepFill) {
        this.surface = Objects.requireNonNull(surface, "surface");
        this.subFill = Objects.requireNonNull(subFill, "subFill");
        this.deepFill = Objects.requireNonNull(deepFill, "deepFill");
    }

    public IBlockState surface() {
        return surface;
    }

    public IBlockState subFill() {
        return subFill;
    }

    public IBlockState deepFill() {
        return deepFill;
    }
}
