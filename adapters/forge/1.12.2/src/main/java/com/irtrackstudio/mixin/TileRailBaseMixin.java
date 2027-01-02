package com.irtrackstudio.mixin;

import cam72cam.immersiverailroading.tile.TileRail;
import cam72cam.immersiverailroading.tile.TileRailBase;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.math.Vec3i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * Fixes IR's TileRailBase.getNextPositionShort() overlap-cache construction silently dropping
 * a switch's diverging child leg (CUSTOM/TURN) when BuilderBase.build() buries the child's
 * TrackGag beneath the parent SWITCH's TileRail.
 *
 * Without this, map.putIfAbsent(rootPos, tile) keeps the parent SWITCH tile and discards the
 * child leg, causing SwitchUtil.getSwitchState() to return NONE and forcing trains straight
 * on closely placed switches.
 */
@Mixin(value = TileRailBase.class, remap = false)
public abstract class TileRailBaseMixin {
    @Shadow
    private Collection<TileRail> tiles;

    @Inject(method = "getNextPositionShort", at = @At("HEAD"))
    private void irtrackstudio$preferSwitchChildInOverlapCache(
            Vec3d currentPosition,
            Vec3d motion,
            CallbackInfoReturnable<Vec3d> cir
    ) {
        TileRailBase self = (TileRailBase) (Object) this;
        if (self.getReplaced() == null || this.tiles != null) {
            return;
        }
        Map<Vec3i, TileRail> map = new HashMap<Vec3i, TileRail>();
        TileRailBase curr = self;
        while (curr != null) {
            TileRail tile = (curr instanceof TileRail) ? (TileRail) curr : curr.getParentTile();
            TileRail root = tile;
            int guard = 0;
            while (root != null && root.getParent() != null && !root.getPos().equals(root.getParent()) && guard++ < 8) {
                root = root.getParentTile();
            }
            if (tile != null && root != null) {
                Vec3i rootPos = root.getPos();
                TileRail existing = map.get(rootPos);
                if (existing == null) {
                    map.put(rootPos, tile);
                } else if (existing.getPos().equals(rootPos) && !tile.getPos().equals(rootPos)) {
                    // Prefer the child (CUSTOM/TURN) leg over its parent SWITCH root so SwitchUtil can route TURN.
                    map.put(rootPos, tile);
                }
            }
            curr = curr.getReplacedTile();
        }
        this.tiles = map.values();
    }
}
