package irstudio.core.graph;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Editable geometric preset stamps built directly as TrackGraphSession nodes & edges.
 * Presets append onto the existing graph (never clearing existing tracks), push a single
 * undo snapshot, enforce MAX_EDGES, and auto-select the newly stamped nodes for easy dragging.
 */
public final class TrackPresets {
    // Magic constant for approximating a 90° circular arc with a cubic Bézier curve.
    private static final double BEZIER_CIRCLE_K = 0.55228475;

    private TrackPresets() {
    }

    /**
     * Exact 4-arc cubic Bézier circle centered at (cx, y, cz) with radius R.
     * Verified against IR VecUtil.fromYaw (0°=+Z, 90°=+X, 180°=-Z, 270°=-X).
     */
    public static boolean stampCircle(TrackGraphSession session, double cx, double y, double cz, double radius) {
        if (session.getEdgeCount() + 4 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double r = Math.max(6.0, radius);
        double k = BEZIER_CIRCLE_K * r;

        TrackNode n = session.createNodeRaw(session.math().vec3d(cx, y, cz - r), 90f, TrackNode.NodeKind.WAYPOINT);
        TrackNode e = session.createNodeRaw(session.math().vec3d(cx + r, y, cz), 0f, TrackNode.NodeKind.WAYPOINT);
        TrackNode s = session.createNodeRaw(session.math().vec3d(cx, y, cz + r), 270f, TrackNode.NodeKind.WAYPOINT);
        TrackNode w = session.createNodeRaw(session.math().vec3d(cx - r, y, cz), 180f, TrackNode.NodeKind.WAYPOINT);

        session.createEdgeRaw(n.id, e.id, k, k, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(e.id, s.id, k, k, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(s.id, w.id, k, k, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(w.id, n.id, k, k, TrackEdge.EdgeKind.CUSTOM, false);
        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(n.id, e.id, s.id, w.id)));
        return true;
    }

    /**
     * Exact 4-arc cubic Bézier ellipse centered at (cx, y, cz) with radii (rx, rz).
     */
    public static boolean stampEllipse(TrackGraphSession session, double cx, double y, double cz, double rx, double rz) {
        if (session.getEdgeCount() + 4 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double radX = Math.max(6.0, rx);
        double radZ = Math.max(6.0, rz);
        double kx = BEZIER_CIRCLE_K * radX;
        double kz = BEZIER_CIRCLE_K * radZ;

        TrackNode n = session.createNodeRaw(session.math().vec3d(cx, y, cz - radZ), 90f, TrackNode.NodeKind.WAYPOINT);
        TrackNode e = session.createNodeRaw(session.math().vec3d(cx + radX, y, cz), 0f, TrackNode.NodeKind.WAYPOINT);
        TrackNode s = session.createNodeRaw(session.math().vec3d(cx, y, cz + radZ), 270f, TrackNode.NodeKind.WAYPOINT);
        TrackNode w = session.createNodeRaw(session.math().vec3d(cx - radX, y, cz), 180f, TrackNode.NodeKind.WAYPOINT);
        n.yawManuallySet = true;
        e.yawManuallySet = true;
        s.yawManuallySet = true;
        w.yawManuallySet = true;

        session.createEdgeRaw(n.id, e.id, kx, kz, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(e.id, s.id, kz, kx, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(s.id, w.id, kx, kz, TrackEdge.EdgeKind.CUSTOM, false);
        session.createEdgeRaw(w.id, n.id, kz, kx, TrackEdge.EdgeKind.CUSTOM, false);
        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(n.id, e.id, s.id, w.id)));
        return true;
    }

    /**
     * Constant-radius circular arc (e.g., 45° or 90°) centered near (cx, y, cz).
     * Verified against IR VecUtil.fromYaw (0°=+Z, 90°=+X, 180°=-Z, 270°=-X).
     */
    public static boolean stampArc(TrackGraphSession session, double cx, double y, double cz, double radius, double sweepDegrees) {
        if (session.getEdgeCount() + 1 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double r = Math.max(6.0, radius);
        double theta = Math.toRadians(Math.max(10.0, Math.min(135.0, sweepDegrees)));
        double h = (4.0 / 3.0) * r * Math.tan(theta / 4.0);

        double endOffX = r * Math.sin(theta);
        double endOffZ = -r * (1.0 - Math.cos(theta));
        double midOffX = r * Math.sin(theta * 0.5);
        double midOffZ = -r * (1.0 - Math.cos(theta * 0.5));

        double sx = cx - midOffX;
        double sz = cz - midOffZ;
        double ex = sx + endOffX;
        double ez = sz + endOffZ;

        TrackNode start = session.createNodeRaw(session.math().vec3d(sx, y, sz), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode end = session.createNodeRaw(session.math().vec3d(ex, y, ez), TrackNode.normalizeYaw(90f + (float) sweepDegrees), TrackNode.NodeKind.ENDPOINT);
        start.yawManuallySet = true;
        end.yawManuallySet = true;

        session.createEdgeRaw(start.id, end.id, h, h, TrackEdge.EdgeKind.CUSTOM, false);
        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(start.id, end.id)));
        return true;
    }

    /**
     * Two parallel straight tracks connected by one opposing dual-switch crossover.
     */
    public static boolean stampSingleCrossover(TrackGraphSession session, double cx, double y, double cz, double spacing, double length) {
        if (session.getEdgeCount() + 5 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double halfL = Math.max(12.0, length / 2.0);
        double halfS = Math.max(2.5, spacing / 2.0);
        double dx = Math.min(7.0, halfL - 5.0);

        double z1 = cz - halfS;
        double z2 = cz + halfS;

        // Track 1 (Eastbound 90°): A1 -> SW1 -> B1
        TrackNode a1 = session.createNodeRaw(session.math().vec3d(cx - halfL, y, z1), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode sw1 = session.createNodeRaw(session.math().vec3d(cx - dx, y, z1), 90f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode b1 = session.createNodeRaw(session.math().vec3d(cx + halfL, y, z1), 90f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(a1.id, sw1.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(sw1.id, b1.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);

        // Track 2 (Westbound 270°): A2 -> SW2 -> B2
        TrackNode a2 = session.createNodeRaw(session.math().vec3d(cx - halfL, y, z2), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode sw2 = session.createNodeRaw(session.math().vec3d(cx + dx, y, z2), 270f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode b2 = session.createNodeRaw(session.math().vec3d(cx + halfL, y, z2), 90f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(a2.id, sw2.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(sw2.id, b2.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);

        // Dual-switch diagonal crossover (SW1 -> SW2)
        session.createEdgeRaw(sw1.id, sw2.id, 0, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(a1.id, sw1.id, b1.id, a2.id, sw2.id, b2.id)));
        return true;
    }

    /**
     * Full double (scissors) crossover: 2 parallel tracks + 4 switches crossing in an X.
     */
    public static boolean stampDoubleCrossover(TrackGraphSession session, double cx, double y, double cz, double spacing, double length) {
        if (session.getEdgeCount() + 8 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double halfL = Math.max(15.0, length / 2.0);
        double halfS = Math.max(2.5, spacing / 2.0);
        double dx = Math.min(8.0, halfL - 6.0);

        double z1 = cz - halfS;
        double z2 = cz + halfS;

        // Track 1: A1 -> SW1 (East) -> SW2 (West) -> B1
        TrackNode a1 = session.createNodeRaw(session.math().vec3d(cx - halfL, y, z1), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode sw1 = session.createNodeRaw(session.math().vec3d(cx - dx, y, z1), 90f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode sw2 = session.createNodeRaw(session.math().vec3d(cx + dx, y, z1), 270f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode b1 = session.createNodeRaw(session.math().vec3d(cx + halfL, y, z1), 90f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(a1.id, sw1.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(sw1.id, sw2.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);
        session.createEdgeRaw(sw2.id, b1.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);

        // Track 2: A2 -> SW3 (East) -> SW4 (West) -> B2
        TrackNode a2 = session.createNodeRaw(session.math().vec3d(cx - halfL, y, z2), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode sw3 = session.createNodeRaw(session.math().vec3d(cx - dx, y, z2), 90f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode sw4 = session.createNodeRaw(session.math().vec3d(cx + dx, y, z2), 270f, TrackNode.NodeKind.SWITCH_ROOT);
        TrackNode b2 = session.createNodeRaw(session.math().vec3d(cx + halfL, y, z2), 90f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(a2.id, sw3.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(sw3.id, sw4.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);
        session.createEdgeRaw(sw4.id, b2.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);

        // Two opposing diagonal dual-switch crossovers forming the scissors X
        session.createEdgeRaw(sw1.id, sw4.id, 0, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
        session.createEdgeRaw(sw3.id, sw2.id, 0, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(a1.id, sw1.id, sw2.id, b1.id, a2.id, sw3.id, sw4.id, b2.id)));
        return true;
    }

    /**
     * Two parallel East-West tracks crossing two parallel North-South tracks at 90°.
     */
    public static boolean stampTwoTrackCrossing(TrackGraphSession session, double cx, double y, double cz, double spacing, double length) {
        if (session.getEdgeCount() + 4 > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double halfL = Math.max(10.0, length / 2.0);
        double halfS = Math.max(2.5, spacing / 2.0);

        // East-West pair
        TrackNode ew1a = session.createNodeRaw(session.math().vec3d(cx - halfL, y, cz - halfS), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ew1b = session.createNodeRaw(session.math().vec3d(cx + halfL, y, cz - halfS), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ew2a = session.createNodeRaw(session.math().vec3d(cx - halfL, y, cz + halfS), 90f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ew2b = session.createNodeRaw(session.math().vec3d(cx + halfL, y, cz + halfS), 90f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(ew1a.id, ew1b.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(ew2a.id, ew2b.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);

        // North-South pair
        TrackNode ns1a = session.createNodeRaw(session.math().vec3d(cx - halfS, y, cz - halfL), 0f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ns1b = session.createNodeRaw(session.math().vec3d(cx - halfS, y, cz + halfL), 0f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ns2a = session.createNodeRaw(session.math().vec3d(cx + halfS, y, cz - halfL), 0f, TrackNode.NodeKind.ENDPOINT);
        TrackNode ns2b = session.createNodeRaw(session.math().vec3d(cx + halfS, y, cz + halfL), 0f, TrackNode.NodeKind.ENDPOINT);
        session.createEdgeRaw(ns1a.id, ns1b.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
        session.createEdgeRaw(ns2a.id, ns2b.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);

        session.setSelectedNodeIds(Collections.unmodifiableList(Arrays.asList(ew1a.id, ew1b.id, ew2a.id, ew2b.id, ns1a.id, ns1b.id, ns2a.id, ns2b.id)));
        return true;
    }

    /**
     * Multi-track yard ladder (AnyRail / NIMBY Rails style): parallel tracks peeling off
     * sequentially via clean diagonal turnouts with zero crossings and zero origin conflicts.
     */
    public static boolean stampYardLadder(TrackGraphSession session, double cx, double y, double cz, int tracks, double spacing, double length) {
        int count = Math.max(2, Math.min(6, tracks));
        int neededEdges = 3 * count - 2;
        if (session.getEdgeCount() + neededEdges > TrackGraphSession.MAX_EDGES) {
            return false;
        }
        session.pushUndoSnapshot();
        double stepZ = Math.max(4.0, spacing);
        double totalZ = (count - 1) * stepZ;
        double zStart = cz - totalZ / 2.0;

        double switchDx = 10.0;
        double stubBeforeNextSw = 4.0;
        double ladderSpan = (count - 1) * (switchDx + stubBeforeNextSw);
        double xStart = cx - Math.max(length * 0.5, ladderSpan * 0.5 + 8.0);
        double xEnd = Math.max(cx + Math.max(length * 0.5, ladderSpan * 0.5 + 10.0), xStart + ladderSpan + 18.0);

        TrackNode prevSwitch = null;
        double xCursor = xStart + 6.0;
        List<Integer> createdIds = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            double zi = zStart + i * stepZ;
            TrackNode entry = session.createNodeRaw(session.math().vec3d(i == 0 ? xStart : xCursor, y, zi), 90f, TrackNode.NodeKind.ENDPOINT);
            TrackNode end = session.createNodeRaw(session.math().vec3d(xEnd, y, zi), 90f, TrackNode.NodeKind.ENDPOINT);
            createdIds.add(entry.id);
            createdIds.add(end.id);

            if (i < count - 1) {
                double swX = (i == 0) ? xCursor : (xCursor + stubBeforeNextSw);
                TrackNode sw = session.createNodeRaw(session.math().vec3d(swX, y, zi), 90f, TrackNode.NodeKind.SWITCH_ROOT);
                createdIds.add(sw.id);
                session.createEdgeRaw(entry.id, sw.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
                session.createEdgeRaw(sw.id, end.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, true);
                if (prevSwitch != null) {
                    session.createEdgeRaw(prevSwitch.id, entry.id, 0, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
                }
                prevSwitch = sw;
                xCursor = swX + switchDx;
            } else {
                session.createEdgeRaw(entry.id, end.id, 0, 0, TrackEdge.EdgeKind.STRAIGHT, false);
                if (prevSwitch != null) {
                    session.createEdgeRaw(prevSwitch.id, entry.id, 0, 0, TrackEdge.EdgeKind.SWITCH_DIVERGING, false);
                }
            }
        }
        session.setSelectedNodeIds(createdIds);
        return true;
    }
}
