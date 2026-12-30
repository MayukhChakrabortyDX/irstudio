package com.irtrackstudio.mixin;

import cam72cam.immersiverailroading.library.SwitchState;
import cam72cam.immersiverailroading.library.TrackDirection;
import cam72cam.immersiverailroading.library.TrackModelPart;
import cam72cam.immersiverailroading.track.BuilderBase;
import cam72cam.immersiverailroading.track.BuilderIterator;
import cam72cam.immersiverailroading.track.VecYPR;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.math.Vec3d;
import org.apache.commons.lang3.tuple.Pair;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Replaces vanilla IR's discontinuous linear switch-blade ramp with a C1-smooth cosine taper
 * when SwitchState == STRAIGHT (client visual rendering only; physics and world saves are untouched).
 *
 * Also provides a safe non-zero fallback switchOffset for shallow turnouts whose lateral deflection
 * never reaches IR's 0.5 * gaugeScale threshold, eliminating both divide-by-zero and popped rail seams.
 */
@Mixin(value = BuilderIterator.class, remap = false)
public abstract class BuilderIteratorMixin {
    @Inject(method = "getRenderData", at = @At("HEAD"), cancellable = true)
    private void irtrackstudio$smoothSwitchBladeRenderData(CallbackInfoReturnable<List<VecYPR>> cir) {
        BuilderIterator self = (BuilderIterator) (Object) this;
        RailInfo info = ((BuilderBase) self).info;
        if (info == null || info.switchState != SwitchState.STRAIGHT) {
            return;
        }

        double gaugeScale = info.settings.gauge.scale();
        double spacing = info.getTrackModel().spacing;
        Pair<Double, List<VecYPR>> renderPath = self.getPathForRender(gaugeScale * spacing);
        if (renderPath == null || renderPath.getRight() == null) {
            return;
        }

        List<VecYPR> path = renderPath.getRight();
        int size = path.size();
        float scale = (float) (renderPath.getLeft() / spacing) * 1.005f;
        TrackDirection dir = info.placementInfo.direction;

        int switchOffset = 0;
        for (int i = 0; i < size; i++) {
            Vec3d rotated = VecUtil.rotateYaw(path.get(i), -info.placementInfo.yaw);
            if (Math.abs(rotated.z) >= 0.5 * gaugeScale) {
                switchOffset = i;
                break;
            }
        }
        if (switchOffset == 0 && size > 1) {
            double step = Math.max(0.25, gaugeScale * spacing);
            int maxBladeSteps = Math.max(1, (int) Math.round(16.0 / step));
            switchOffset = Math.max(1, Math.min(size - 1, maxBladeSteps));
        }

        List<VecYPR> result = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            VecYPR orig = path.get(i);
            VecYPR shifted = orig;

            if (switchOffset > 0 && i < switchOffset) {
                double u = (double) i / (double) switchOffset;
                double ease = 0.5 * (1.0 + Math.cos(Math.PI * u));
                double shift = 0.2 * ease * gaugeScale * spacing;
                Vec3d offset = VecUtil.fromYaw(shift, orig.getYaw() + 90f + dir.toYaw());

                double slope = (0.1 * Math.PI * Math.sin(Math.PI * u)) / (double) switchOffset;
                double angleDeg = Math.toDegrees(Math.atan(slope));
                if (dir == TrackDirection.RIGHT) {
                    angleDeg = -angleDeg;
                }
                shifted = new VecYPR((Vec3d) orig.add(offset), orig.getYaw() + (float) angleDeg, orig.getPitch());
            }

            float angleDelta;
            if (size == 1) {
                angleDelta = 0f;
            } else if (i + 1 == size) {
                angleDelta = irtrackstudio$yawDelta(path.get(i - 1).getYaw(), orig.getYaw()) * 2f;
            } else if (i == 0) {
                angleDelta = irtrackstudio$yawDelta(orig.getYaw(), path.get(i + 1).getYaw()) * 2f;
            } else {
                angleDelta = irtrackstudio$yawDelta(path.get(i - 1).getYaw(), path.get(i + 1).getYaw());
            }

            if (angleDelta != 0f || (switchOffset > 0 && i < switchOffset)) {
                VecYPR base = new VecYPR(orig, scale, TrackModelPart.RAIL_BASE);
                if (dir == TrackDirection.RIGHT) {
                    base.addChild(new VecYPR(shifted, (1f - angleDelta / 180f) * scale, TrackModelPart.RAIL_LEFT));
                    base.addChild(new VecYPR(orig, (1f + angleDelta / 180f) * scale, TrackModelPart.RAIL_RIGHT));
                } else {
                    base.addChild(new VecYPR(orig, (1f - angleDelta / 180f) * scale, TrackModelPart.RAIL_LEFT));
                    base.addChild(new VecYPR(shifted, (1f + angleDelta / 180f) * scale, TrackModelPart.RAIL_RIGHT));
                }
                result.add(base);
            } else {
                result.add(new VecYPR(orig, scale));
            }
        }

        cir.setReturnValue(result);
    }

    private static float irtrackstudio$yawDelta(float a, float b) {
        float diff = (float) Math.toDegrees(Math.toRadians(a) - Math.toRadians(b));
        if (diff > 180f) {
            diff -= 360f;
        }
        if (diff < -180f) {
            diff += 360f;
        }
        return diff;
    }
}
