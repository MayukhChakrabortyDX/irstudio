package com.irtrackstudio.adapters.server;

import cam72cam.immersiverailroading.Config.ConfigDamage;
import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.tile.TileRail;
import cam72cam.immersiverailroading.track.BuilderBase;
import cam72cam.immersiverailroading.track.BuilderIterator;
import cam72cam.immersiverailroading.track.TrackBase;
import cam72cam.immersiverailroading.track.TrackGag;
import cam72cam.immersiverailroading.track.TrackRail;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.mod.math.Vec3i;
import cam72cam.mod.world.World;
import com.irtrackstudio.access.BuilderSwitchAccess;
import com.irtrackstudio.adapters.rail.ForgeRailInfo;
import irstudio.core.adapters.math.IVec3i;
import irstudio.core.adapters.server.IRailBuildHandle;
import irstudio.core.adapters.server.IRailBuildSession;
import irstudio.core.adapters.server.IServerPlayer;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.GraphCompiler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Forge 1.12.2 implementation of {@link IRailBuildSession}.
 * Owns Immersive Railroading builder preparation, TileRail collision avoidance,
 * and switch parent linking for a single build job.
 */
public final class ForgeRailBuildSession implements IRailBuildSession {
    private final World umcWorld;
    private final boolean creative;
    private final Map<Vec3i, List<BuilderBase>> buildersByOrigin = new HashMap<Vec3i, List<BuilderBase>>();
    private final Set<Vec3i> claimedTileRailPositions = new HashSet<Vec3i>();

    public ForgeRailBuildSession(World umcWorld, boolean creative) {
        this.umcWorld = Objects.requireNonNull(umcWorld, "umcWorld");
        this.creative = creative;
    }

    @Override
    public IRailBuildHandle preparePiece(CompiledPiece piece, CompiledPiece nextSwitchChildOrNull, boolean hasPreviousBuilders) {
        RailInfo info = ((ForgeRailInfo) piece.info()).nativeRailInfo();
        Vec3i origin = toCam(piece.originPos());
        BuilderBase builder = info.getBuilder(umcWorld, origin);
        if (builder == null) {
            return null;
        }

        Set<Vec3i> avoidPositions = null;
        if (nextSwitchChildOrNull != null) {
            BuilderBase childPreview = ((ForgeRailInfo) nextSwitchChildOrNull.info()).nativeRailInfo()
                    .getBuilder(umcWorld, toCam(nextSwitchChildOrNull.originPos()));
            if (childPreview != null) {
                avoidPositions = new HashSet<Vec3i>();
                for (TrackBase t : childPreview.getTracksForRender()) {
                    avoidPositions.add(t.getPos());
                }
            }
        }
        avoidTileRailCollision(umcWorld, builder, claimedTileRailPositions, avoidPositions);
        List<TrackBase> tracks = builder.getTracksForRender();

        // Allow close-range junctions (different originPos with overlapping TrackGags)
        // to stack cleanly without blocking canBuild().
        for (TrackBase t : tracks) {
            if (t instanceof TrackGag) {
                t.setFlexible();
            }
        }
        if (hasPreviousBuilders) {
            builder.overrideFlexible = true;
        }

        List<BuilderBase> existingAtOrigin = buildersByOrigin.get(origin);
        if (existingAtOrigin != null && !existingAtOrigin.isEmpty() && piece.attachToParentSwitch()) {
            BuilderBase match = findMatchingSwitchParent(existingAtOrigin, info.placementInfo.yaw);
            if (match != null) {
                Vec3i parentPos = getTrueParentPos(match);
                for (TrackBase t : tracks) {
                    if (t instanceof TrackRail) {
                        t.overrideParent(parentPos);
                    }
                }
            }
        }
        buildersByOrigin.computeIfAbsent(origin, k -> new ArrayList<BuilderBase>()).add(builder);
        if (creative && ConfigDamage.creativePlacementClearsBlocks) {
            builder.clearArea();
        }
        return new Handle(builder, info, origin);
    }

    private static final class Handle implements IRailBuildHandle {
        private final BuilderBase builder;
        private final RailInfo info;
        private final Vec3i origin;

        Handle(BuilderBase builder, RailInfo info, Vec3i origin) {
            this.builder = builder;
            this.info = info;
            this.origin = origin;
        }

        @Override
        public boolean canBuild() {
            return builder.canBuild();
        }

        @Override
        public boolean build(IServerPlayer player, boolean creative) {
            if (creative) {
                builder.build();
                return true;
            }
            return info.build(((ForgeServerPlayer) player).umcPlayer(), origin, true) != null;
        }
    }

    private static Vec3i toCam(IVec3i v) {
        return v == null ? null : new Vec3i(v.x(), v.y(), v.z());
    }

    private static Vec3i getTrueParentPos(BuilderBase b) {
        if (b instanceof BuilderSwitchAccess) {
            return ((BuilderSwitchAccess) b).irtrackstudio$getStraightBuilder().getParentPos();
        }
        return b.getParentPos();
    }

    private static void avoidTileRailCollision(World world, BuilderBase builder, Set<Vec3i> claimed) {
        avoidTileRailCollision(world, builder, claimed, null);
    }

    private static void avoidTileRailCollision(World world, BuilderBase builder, Set<Vec3i> claimed, Set<Vec3i> avoidPositions) {
        if (builder instanceof BuilderSwitchAccess) {
            BuilderSwitchAccess sw = (BuilderSwitchAccess) builder;
            BuilderIterator sb = sw.irtrackstudio$getStraightBuilder();
            BuilderIterator tb = sw.irtrackstudio$getTurnBuilder();
            avoidIteratorTileRailCollision(world, sb, claimed, avoidPositions);
            avoidIteratorTileRailCollision(world, tb, claimed, null);
            Vec3i straightParent = sb.getParentPos();
            for (TrackBase t : tb.getTracksForRender()) {
                if (t instanceof TrackRail) {
                    t.overrideParent(straightParent);
                }
            }
            return;
        }
        if (builder instanceof BuilderIterator) {
            avoidIteratorTileRailCollision(world, (BuilderIterator) builder, claimed, avoidPositions);
            return;
        }
        for (TrackBase t : builder.getTracksForRender()) {
            if (t instanceof TrackRail) {
                claimed.add(t.getPos());
            }
        }
    }

    private static void avoidIteratorTileRailCollision(World world, BuilderIterator builder, Set<Vec3i> claimed, Set<Vec3i> avoidPositions) {
        List<TrackBase> tracks = builder.getTracksForRender();
        int railIdx = -1;
        for (int i = 0; i < tracks.size(); i++) {
            if (tracks.get(i) instanceof TrackRail) {
                railIdx = i;
                break;
            }
        }
        if (railIdx >= 0) {
            TrackBase rail = tracks.get(railIdx);
            Vec3i railPos = rail.getPos();
            boolean hardCollision = claimed.contains(railPos) || world.getBlockEntity(railPos, TileRail.class) != null;
            boolean softAvoid = avoidPositions != null && avoidPositions.contains(railPos);
            if (hardCollision || softAvoid) {
                int bestCleanIdx = -1;
                long bestCleanDistSq = Long.MAX_VALUE;
                int bestFallbackIdx = -1;
                long bestFallbackDistSq = Long.MAX_VALUE;
                for (int i = 0; i < tracks.size(); i++) {
                    TrackBase candidate = tracks.get(i);
                    if (!(candidate instanceof TrackGag)) {
                        continue;
                    }
                    Vec3i gagPos = candidate.getPos();
                    if (claimed.contains(gagPos) || world.getBlockEntity(gagPos, TileRail.class) != null) {
                        continue;
                    }
                    long dx = gagPos.x - railPos.x;
                    long dy = gagPos.y - railPos.y;
                    long dz = gagPos.z - railPos.z;
                    long distSq = dx * dx + dy * dy + dz * dz;
                    boolean avoided = avoidPositions != null && avoidPositions.contains(gagPos);
                    if (!avoided) {
                        if (distSq < bestCleanDistSq) {
                            bestCleanDistSq = distSq;
                            bestCleanIdx = i;
                        }
                    } else if (distSq < bestFallbackDistSq) {
                        bestFallbackDistSq = distSq;
                        bestFallbackIdx = i;
                    }
                }
                int chosenGagIdx = bestCleanIdx >= 0 ? bestCleanIdx : (hardCollision ? bestFallbackIdx : -1);
                if (chosenGagIdx >= 0) {
                    TrackBase gag = tracks.get(chosenGagIdx);
                    Vec3i gagPos = gag.getPos();
                    Vec3i oldRel = railPos.subtract(builder.pos);
                    Vec3i newRel = gagPos.subtract(builder.pos);

                    TrackGag replacementGag = new TrackGag(builder, oldRel);
                    replacementGag.setRailHeight(rail.getRailHeight());
                    replacementGag.setBedHeight(rail.getBedHeight());
                    replacementGag.setScaleModel(rail.isScaleModel());
                    replacementGag.setFlexible();

                    TrackRail replacementRail = new TrackRail(builder, newRel);
                    replacementRail.setRailHeight(gag.getRailHeight());
                    replacementRail.setBedHeight(gag.getBedHeight());
                    replacementRail.setScaleModel(gag.isScaleModel());

                    tracks.set(railIdx, replacementGag);
                    tracks.set(chosenGagIdx, replacementRail);
                    builder.setParentPos(newRel);
                }
            }
        }
        for (TrackBase t : tracks) {
            if (t instanceof TrackRail) {
                claimed.add(t.getPos());
            }
        }
    }

    private static BuilderBase findMatchingSwitchParent(List<BuilderBase> existing, float yaw) {
        for (BuilderBase b : existing) {
            if (b.info.settings.type == TrackItems.SWITCH
                    && GraphCompiler.angleDelta(b.info.placementInfo.yaw, yaw) < 45f) {
                return b;
            }
        }
        return null;
    }
}
