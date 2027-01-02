package com.irtrackstudio.adapters.rail;

import cam72cam.mod.item.ItemStack;
import irstudio.core.adapters.rail.IRailBedItem;

/**
 * NeoForge 1.21.1 implementation of {@link IRailBedItem} wrapping UMC's {@link ItemStack}.
 */
public final class NeoForgeRailBedItem implements IRailBedItem {
    public static final NeoForgeRailBedItem EMPTY = new NeoForgeRailBedItem(ItemStack.EMPTY);

    private final ItemStack delegate;

    public NeoForgeRailBedItem(ItemStack delegate) {
        this.delegate = delegate != null ? delegate : ItemStack.EMPTY;
    }

    public static NeoForgeRailBedItem wrap(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return EMPTY;
        }
        return new NeoForgeRailBedItem(stack);
    }

    public static ItemStack unwrap(IRailBedItem item) {
        if (item == null || item.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (item instanceof NeoForgeRailBedItem nf) {
            return nf.delegate;
        }
        throw new IllegalArgumentException("Unsupported IRailBedItem implementation: " + item.getClass().getName());
    }

    public ItemStack nativeStack() {
        return delegate;
    }

    @Override
    public boolean isEmpty() {
        return delegate.isEmpty();
    }

    @Override
    public String displayName() {
        return delegate.isEmpty() ? "" : delegate.getDisplayName();
    }

    @Override
    public boolean matches(IRailBedItem other) {
        if (isEmpty()) {
            return other == null || other.isEmpty();
        }
        if (other == null || other.isEmpty()) {
            return false;
        }
        if (other instanceof NeoForgeRailBedItem nf) {
            return delegate.internal().getItem() == nf.delegate.internal().getItem();
        }
        return false;
    }
}
