package irstudio.core.net;

import cam72cam.immersiverailroading.library.TrackItems;
import cam72cam.immersiverailroading.util.RailInfo;
import cam72cam.immersiverailroading.util.VecUtil;
import cam72cam.mod.math.Vec3d;
import cam72cam.mod.math.Vec3i;
import irstudio.core.adapters.world.IGradingPalette;
import irstudio.core.adapters.world.IServerWorld;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Civil-engineering Cut-and-Fill terrain grader for Track Studio:
 * - Builds a unified corridor distance field across all compiled pieces so switches,
 *   curves, and double-tracks merge seamlessly with zero overlap artifacts.
 * - Fills sloped embankments below track grade (biome-matched surface + dirt/stone core).
 * - Excavates sloped valleys above track grade (grass terraces on hills, rock cliffs on deep cuts).
 * - Clears trees/foliage/overburden across the roadbed and embankment slopes.
 * - Never touches columns containing existing Immersive Railroading tracks.
 */
public final class TerrainGrader {
    private TerrainGrader() {
    }

    public record ColumnTask(int wx, int wz, int fillY, int cutY, boolean isRoadbed) {
    }

    private static final class MutableCol {
        final int wx;
        final int wz;
        int fillY = Integer.MIN_VALUE;
        int cutY = Integer.MAX_VALUE;
        boolean isRoadbed = false;

        MutableCol(int wx, int wz) {
            this.wx = wx;
            this.wz = wz;
        }
    }

    private static long colKey(int wx, int wz) {
        return (((long) wx) << 32) | (wz & 0xFFFFFFFFL);
    }

    public static List<ColumnTask> planColumns(List<CompiledPiece> pieces, TrackGraphSession.GradeMode mode) {
        if (mode == null || mode == TrackGraphSession.GradeMode.OFF || pieces == null || pieces.isEmpty()) {
            return List.of();
        }
        Map<Long, MutableCol> columns = new HashMap<>();
        int maxReach = mode.maxSlopeReach;

        for (CompiledPiece piece : pieces) {
            RailInfo info = piece.info();
            Vec3i origin = piece.originPos();
            double gauge = info.settings.gauge.value();
            double halfCrown = Math.max(2.5, Math.ceil(gauge * 0.875) + 1.0);
            double totalR = halfCrown + maxReach;
            int rCeil = (int) Math.ceil(totalR);

            List<Vec3d> centerline = sampleCenterline(info, origin);
            for (Vec3d p : centerline) {
                int roadbedY = (int) Math.floor(p.y) - 1;
                int baseWX = (int) Math.floor(p.x);
                int baseWZ = (int) Math.floor(p.z);

                for (int dz = -rCeil; dz <= rCeil; dz++) {
                    int wz = baseWZ + dz;
                    double oz = (wz + 0.5) - p.z;
                    for (int dx = -rCeil; dx <= rCeil; dx++) {
                        int wx = baseWX + dx;
                        double ox = (wx + 0.5) - p.x;
                        double d = Math.hypot(ox, oz);
                        if (d > totalR) {
                            continue;
                        }
                        MutableCol col = columns.computeIfAbsent(colKey(wx, wz), k -> new MutableCol(wx, wz));
                        if (d <= halfCrown) {
                            col.isRoadbed = true;
                            col.fillY = Math.max(col.fillY, roadbedY);
                            col.cutY = Math.min(col.cutY, roadbedY);
                        } else {
                            double excess = d - halfCrown;
                            double vertOff;
                            if (mode.slopeRatio <= 1.05) {
                                vertOff = excess;
                            } else {
                                // Gentle 1:2 slope for first 16m horizontal, smoothly steepening to 1:1 on tall mountains
                                vertOff = excess <= 16.0 ? (excess * 0.5) : (8.0 + (excess - 16.0));
                            }
                            int fY = (int) Math.floor(roadbedY - vertOff);
                            int cY = (int) Math.ceil(roadbedY + vertOff);
                            col.fillY = Math.max(col.fillY, fY);
                            col.cutY = Math.min(col.cutY, cY);
                        }
                    }
                }
            }
        }

        List<ColumnTask> tasks = new ArrayList<>(columns.size());
        for (MutableCol c : columns.values()) {
            int fY = c.fillY;
            int cY = c.cutY;
            if (c.isRoadbed) {
                cY = Math.min(cY, fY);
            }
            tasks.add(new ColumnTask(c.wx, c.wz, fY, cY, c.isRoadbed));
        }
        return tasks;
    }

    private static List<Vec3d> sampleCenterline(RailInfo info, Vec3i origin) {
        Vec3d originD = new Vec3d(origin.x, origin.y, origin.z);
        Vec3d p0 = originD.add(info.placementInfo.placementPosition);
        List<Vec3d> pts = new ArrayList<>();

        if (info.settings.type == TrackItems.STRAIGHT
                || info.customInfo == null
                || info.customInfo.placementPosition == null) {
            double length = Math.max(1.0, info.settings.length - 1.0);
            Vec3d dir = VecUtil.fromYaw(1.0, info.placementInfo.yaw);
            int steps = Math.max(1, (int) Math.ceil(length / 1.5));
            for (int i = 0; i <= steps; i++) {
                double s = (length * i) / steps;
                pts.add(p0.add(dir.scale(s)));
            }
            return pts;
        }

        Vec3d p3 = originD.add(info.customInfo.placementPosition);
        double dist = Math.max(1.0, p3.subtract(p0).length());
        Vec3d p1 = info.placementInfo.control != null
                ? originD.add(info.placementInfo.control)
                : p0.add(VecUtil.fromYaw(dist * 0.33, info.placementInfo.yaw));
        Vec3d p2 = info.customInfo.control != null
                ? originD.add(info.customInfo.control)
                : p3.add(VecUtil.fromYaw(dist * 0.33, info.customInfo.yaw));

        int steps = Math.max(4, (int) Math.ceil(Math.max(dist, info.settings.length) / 1.5));
        for (int i = 0; i <= steps; i++) {
            pts.add(evalCubic(p0, p1, p2, p3, i / (double) steps));
        }
        return pts;
    }

    private static Vec3d evalCubic(Vec3d p0, Vec3d p1, Vec3d p2, Vec3d p3, double t) {
        double u = 1.0 - t;
        double b0 = u * u * u;
        double b1 = 3.0 * u * u * t;
        double b2 = 3.0 * u * t * t;
        double b3 = t * t * t;
        return new Vec3d(
                b0 * p0.x + b1 * p1.x + b2 * p2.x + b3 * p3.x,
                b0 * p0.y + b1 * p1.y + b2 * p2.y + b3 * p3.y,
                b0 * p0.z + b1 * p1.z + b2 * p2.z + b3 * p3.z
        );
    }

    public static void applyColumn(IServerWorld world, ColumnTask col) {
        int minBuildY = world.getMinBuildHeight();
        int maxBuildY = world.getMaxBuildHeight();
        int minTargetY = minBuildY + 1;
        int maxTargetY = maxBuildY - 8;

        int fillY = Math.max(minTargetY, Math.min(maxTargetY, col.fillY));
        int cutY = Math.max(minTargetY, Math.min(maxTargetY, col.cutY));

        // Protect any column that already contains Immersive Railroading tracks
        int guardLow = Math.max(minBuildY, Math.min(fillY, cutY) - 1);
        int guardHigh = Math.min(maxBuildY - 1, Math.max(fillY, cutY) + 4);
        for (int y = guardLow; y <= guardHigh; y++) {
            if (world.isRailBlock(col.wx, y, col.wz)) {
                return;
            }
        }

        // Find natural solid terrain surface (skipping air, fluids, trees, and replaceable foliage)
        int worldTopY = Math.min(maxBuildY - 1, world.getSurfaceHeight(col.wx, col.wz));
        int naturalGroundY = minBuildY;
        boolean foundGround = false;
        for (int y = worldTopY; y >= minBuildY; y--) {
            if (world.isOverburdenOrFluid(col.wx, y, col.wz)) {
                continue;
            }
            naturalGroundY = y;
            foundGround = true;
            break;
        }

        // Biome-matched grading materials
        IGradingPalette palette = world.resolvePalette(col.wx, foundGround ? naturalGroundY : (minBuildY - 1), col.wz);

        if (naturalGroundY > cutY) {
            // Case A: CUT / VALLEY
            for (int y = worldTopY; y > cutY; y--) {
                if (!world.isAir(col.wx, y, col.wz) && !world.isRailBlock(col.wx, y, col.wz)) {
                    world.setAir(col.wx, y, col.wz);
                }
            }
            if (col.isRoadbed) {
                world.setSurface(col.wx, cutY, col.wz, palette);
                if (cutY - 1 >= minBuildY && world.isAirOrFluid(col.wx, cutY - 1, col.wz)) {
                    world.setSubFill(col.wx, cutY - 1, col.wz, palette);
                }
            } else {
                int cutDepth = naturalGroundY - cutY;
                if (cutDepth <= 8 || !world.isNaturalRock(col.wx, cutY, col.wz)) {
                    world.setSurface(col.wx, cutY, col.wz, palette);
                }
            }
        } else if (fillY > naturalGroundY) {
            // Case B: FILL / EMBANKMENT
            int startFill = Math.max(minTargetY, naturalGroundY + 1);
            for (int y = startFill; y < fillY; y++) {
                if (fillY - y > 3) {
                    world.setDeepFill(col.wx, y, col.wz, palette);
                } else {
                    world.setSubFill(col.wx, y, col.wz, palette);
                }
            }
            world.setSurface(col.wx, fillY, col.wz, palette);

            if (col.isRoadbed) {
                int clearTop = Math.min(maxBuildY - 1, Math.max(worldTopY, fillY + 6));
                for (int y = fillY + 1; y <= clearTop; y++) {
                    if (!world.isAir(col.wx, y, col.wz) && !world.isRailBlock(col.wx, y, col.wz)) {
                        world.setAir(col.wx, y, col.wz);
                    }
                }
            } else {
                for (int y = fillY + 1; y <= worldTopY; y++) {
                    if (!world.isAir(col.wx, y, col.wz) && world.isClearableFoliage(col.wx, y, col.wz)) {
                        world.setAir(col.wx, y, col.wz);
                    }
                }
            }
        } else if (col.isRoadbed && naturalGroundY == fillY) {
            // Case C: LEVEL ROADBED — clear headroom and right-of-way overburden
            int clearTop = Math.min(maxBuildY - 1, Math.max(worldTopY, fillY + 6));
            for (int y = fillY + 1; y <= clearTop; y++) {
                if (!world.isAir(col.wx, y, col.wz) && !world.isRailBlock(col.wx, y, col.wz)) {
                    world.setAir(col.wx, y, col.wz);
                }
            }
        }
    }
}
