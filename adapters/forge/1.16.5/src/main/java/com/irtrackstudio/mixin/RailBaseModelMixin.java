package com.irtrackstudio.mixin;

import cam72cam.immersiverailroading.items.nbt.RailSettings;
import cam72cam.immersiverailroading.library.TrackDirection;
import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.render.block.RailBaseModel;
import cam72cam.immersiverailroading.util.RailInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Consumer;

/**
 * Prevents IR's RailBaseModel from forcing curved-switch parent rails to render as STRAIGHT tracks.
 *
 * Vanilla IR rewrites every TileRail with type=SWITCH to type=STRAIGHT before calling RailRender.get().
 * For our curved-to-curved switches (marked by customInfo.direction == TrackDirection.LEFT), rewriting
 * to TrackItems.CUSTOM preserves the exact cubic curve geometry at render time.
 */
@Mixin(value = RailBaseModel.class, remap = false)
public abstract class RailBaseModelMixin {
    @Redirect(
            method = "lambda$getModel$0",
            at = @At(
                    value = "INVOKE",
                    target = "Lcam72cam/immersiverailroading/util/RailInfo;withSettings(Ljava/util/function/Consumer;)Lcam72cam/immersiverailroading/util/RailInfo;"
            )
    )
    private static RailInfo irtrackstudio$preserveCurvedSwitchRender(RailInfo info, Consumer<RailSettings.Mutable> modifier) {
        if (info.customInfo != null && info.customInfo.direction == TrackDirection.LEFT) {
            return info.withSettings(b -> b.type = TrackItems.CUSTOM);
        }
        return info.withSettings(modifier);
    }
}
