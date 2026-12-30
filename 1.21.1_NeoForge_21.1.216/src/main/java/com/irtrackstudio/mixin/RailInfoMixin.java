package com.irtrackstudio.mixin;

import cam72cam.immersiverailroading.items.nbt.RailSettings;
import cam72cam.immersiverailroading.library.TrackDirection;
import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.track.BuilderBase;
import cam72cam.immersiverailroading.track.BuilderCubicCurve;
import cam72cam.immersiverailroading.util.PlacementInfo;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.world.World;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Unlocks true curved-to-curved switches (Y-switches & curved turnouts) in Immersive Railroading
 * with zero straight stubs, zero per-tick overhead, and 100% native save/reload compatibility.
 *
 * Vanilla IR never sets customInfo.direction = TrackDirection.LEFT on a SWITCH RailInfo.
 * When set, constructBuilder returns a pure BuilderCubicCurve carrying type=SWITCH so IR's
 * SwitchUtil and TileRailBase route rolling stock between two curved legs seamlessly.
 */
@Mixin(value = RailInfo.class, remap = false)
public abstract class RailInfoMixin {
    @Shadow
    @Final
    public RailSettings settings;

    @Shadow
    @Final
    public PlacementInfo customInfo;

    @Inject(method = "constructBuilder", at = @At("HEAD"), cancellable = true)
    private void irtrackstudio$constructCurvedSwitchBuilder(World world, Vec3i pos, CallbackInfoReturnable<BuilderBase> cir) {
        if (settings != null
                && settings.type == TrackItems.SWITCH
                && customInfo != null
                && customInfo.direction == TrackDirection.LEFT) {
            cir.setReturnValue(new BuilderCubicCurve((RailInfo) (Object) this, world, pos));
        }
    }
}
