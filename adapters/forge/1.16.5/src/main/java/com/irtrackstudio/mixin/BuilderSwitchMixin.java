package com.irtrackstudio.mixin;

import cam72cam.immersiverailroading.track.BuilderIterator;
import cam72cam.immersiverailroading.track.BuilderStraight;
import cam72cam.immersiverailroading.track.BuilderSwitch;
import cam72cam.immersiverailroading.track.TrackBase;
import com.irtrackstudio.access.BuilderSwitchAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Fixes IR's BuilderSwitch.getTracksForRender() mutating straightBuilder.tracks in place via addAll,
 * which caused BuilderSwitch.build() to place turnBuilder's TrackRail twice (destroying the switch
 * via world.breakBlock on close junctions), and exposes internal sub-builders for safe TileRail
 * midpoint collision avoidance.
 */
@Mixin(value = BuilderSwitch.class, remap = false)
public abstract class BuilderSwitchMixin implements BuilderSwitchAccess {
    @Shadow
    private BuilderStraight straightBuilder;

    @Shadow
    private BuilderIterator turnBuilder;

    @Override
    public BuilderIterator irtrackstudio$getStraightBuilder() {
        return this.straightBuilder;
    }

    @Override
    public BuilderIterator irtrackstudio$getTurnBuilder() {
        return this.turnBuilder;
    }

    @Inject(method = "getTracksForRender", at = @At("HEAD"), cancellable = true)
    private void irtrackstudio$nonMutatingTracksForRender(CallbackInfoReturnable<List<TrackBase>> cir) {
        List<TrackBase> combined = new ArrayList<TrackBase>(this.straightBuilder.getTracksForRender());
        combined.addAll(this.turnBuilder.getTracksForRender());
        cir.setReturnValue(combined);
    }
}
