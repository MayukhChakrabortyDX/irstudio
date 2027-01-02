package com.irtrackstudio.adapters.rail;

import cam72cam.mod.item.ItemStack;
import irstudio.core.adapters.rail.IRailBedItem;

/**
 * Forge 1.12.2 implementation of {@link IRailBedItem} wrapping UMC's {@link ItemStack}.
 */
public final class ForgeRailBedItem implements IRailBedItem {
    public static final ForgeRailBedItem EMPTY = new ForgeRailBedItem(ItemStack.EMPTY);

    private final ItemStack delegate;

    public ForgeRailBedItem(ItemStack delegate) {
        this.delegate = delegate != null ? delegate : ItemStack.EMPTY;
    }

    public static ForgeRailBedItem wrap(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return EMPTY;
        }
        return new ForgeRailBedItem(stack);
    }

    public static ItemStack unwrap(IRailBedItem item) {
        if (item == null || item.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (item instanceof ForgeRailBedItem) {
            return ((ForgeRailBedItem) item).delegate;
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
        if (other instanceof ForgeRailBedItem) {
            ForgeRailBedItem f = (ForgeRailBedItem) other;
            return delegate.internal.getItem() == f.delegate.internal.getItem()
                    && delegate.internal.getMetadata() == f.delegate.internal.getMetadata();
        }
        return false;
    }
}
