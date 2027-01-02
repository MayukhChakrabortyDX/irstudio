package com.irtrackstudio.adapters.rail;

import cam72cam.immersiverailroading.items.nbt.RailSettings;
import cam72cam.immersiverailroading.library.Gauge;
import cam72cam.immersiverailroading.library.TrackPositionType;
import cam72cam.immersiverailroading.library.TrackSmoothing;
import cam72cam.mod.item.ItemStack;
import irstudio.core.adapters.rail.IRailBedItem;
import irstudio.core.adapters.rail.IRailGauge;
import irstudio.core.adapters.rail.IRailSettings;
import irstudio.core.adapters.rail.RailSmoothing;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IRailSettings} wrapping IR's {@link RailSettings}.
 */
public final class NeoForgeRailSettings implements IRailSettings {
    private final RailSettings delegate;

    public NeoForgeRailSettings(RailSettings delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static RailSettings unwrap(IRailSettings settings) {
        if (settings instanceof NeoForgeRailSettings nf) {
            return nf.delegate;
        }
        throw new IllegalArgumentException("Unsupported IRailSettings implementation: " + settings.getClass().getName());
    }

    public RailSettings nativeSettings() {
        return delegate;
    }

    @Override
    public String trackId() {
        return delegate.track;
    }

    @Override
    public IRailGauge gauge() {
        return new NeoForgeRailGauge(delegate.gauge);
    }

    @Override
    public IRailBedItem railBed() {
        return NeoForgeRailBedItem.wrap(delegate.railBed);
    }

    @Override
    public IRailBedItem railBedFill() {
        return NeoForgeRailBedItem.wrap(delegate.railBedFill);
    }

    @Override
    public boolean isGradeCrossing() {
        return delegate.isGradeCrossing;
    }

    @Override
    public String posTypeName() {
        return delegate.posType != null ? delegate.posType.name() : TrackPositionType.SMOOTH.name();
    }

    @Override
    public RailSmoothing smoothing() {
        if (delegate.smoothing == null) {
            return RailSmoothing.BOTH;
        }
        return switch (delegate.smoothing) {
            case NEITHER -> RailSmoothing.NEITHER;
            case NEAR -> RailSmoothing.NEAR;
            case FAR -> RailSmoothing.FAR;
            case BOTH -> RailSmoothing.BOTH;
        };
    }

    @Override
    public float curvosity() {
        return delegate.curvosity;
    }

    @Override
    public IRailSettings withTrack(String trackId) {
        return new NeoForgeRailSettings(delegate.with(m -> m.track = trackId));
    }

    @Override
    public IRailSettings withGauge(IRailGauge gauge) {
        Gauge g = NeoForgeRailGauge.unwrap(gauge);
        return new NeoForgeRailSettings(delegate.with(m -> m.gauge = g));
    }

    @Override
    public IRailSettings withRailBed(IRailBedItem bed) {
        ItemStack stack = copySingleOrEmpty(bed);
        return new NeoForgeRailSettings(delegate.with(m -> m.railBed = stack));
    }

    @Override
    public IRailSettings withRailBedFill(IRailBedItem fill) {
        ItemStack stack = copySingleOrEmpty(fill);
        return new NeoForgeRailSettings(delegate.with(m -> m.railBedFill = stack));
    }

    @Override
    public IRailSettings withGradeCrossing(boolean enabled) {
        return new NeoForgeRailSettings(delegate.with(m -> m.isGradeCrossing = enabled));
    }

    @Override
    public IRailSettings withNextPosType() {
        TrackPositionType[] vals = TrackPositionType.values();
        TrackPositionType cur = delegate.posType != null ? delegate.posType : TrackPositionType.SMOOTH;
        TrackPositionType next = vals[(cur.ordinal() + 1) % vals.length];
        return new NeoForgeRailSettings(delegate.with(m -> m.posType = next));
    }

    @Override
    public IRailSettings withNextSmoothing() {
        TrackSmoothing[] vals = TrackSmoothing.values();
        TrackSmoothing cur = delegate.smoothing != null ? delegate.smoothing : TrackSmoothing.BOTH;
        TrackSmoothing next = vals[(cur.ordinal() + 1) % vals.length];
        return new NeoForgeRailSettings(delegate.with(m -> m.smoothing = next));
    }

    private static ItemStack copySingleOrEmpty(IRailBedItem item) {
        ItemStack raw = NeoForgeRailBedItem.unwrap(item);
        if (raw == null || raw.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack single = raw.copy();
        single.internal().setCount(1);
        return single;
    }
}
