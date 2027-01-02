package irstudio.core.editor.map.elevation;

import irstudio.core.editor.map.math.MapGeometryCache;

import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class ElevationWarningAnalyzer {
    private ElevationWarningAnalyzer() {
    }

    public static ElevationWarningScreen.Info analyze(TrackGraphSession session, MapGeometryCache geomCache) {
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        TrackNode firstNode = null;
        TrackNode minNode = null;
        TrackNode maxNode = null;
        for (TrackNode n : session.getNodes()) {
            if (firstNode == null) {
                firstNode = n;
            }
            if (n.pos.y() < minY) {
                minY = n.pos.y();
                minNode = n;
            }
            if (n.pos.y() > maxY) {
                maxY = n.pos.y();
                maxNode = n;
            }
        }
        if (firstNode == null) {
            return null;
        }
        int slopedEdges = 0;
        double maxGradePct = 0.0;
        TrackEdge steepestEdge = null;
        for (TrackEdge e : session.getEdges()) {
            TrackNode a = session.getNode(e.nodeAId);
            TrackNode b = session.getNode(e.nodeBId);
            if (a == null || b == null) {
                continue;
            }
            double dy = Math.abs(b.pos.y() - a.pos.y());
            if (dy >= 0.05) {
                slopedEdges++;
                double horiz = Math.max(1.0, Math.hypot(b.pos.x() - a.pos.x(), b.pos.z() - a.pos.z()));
                double grade = (dy / horiz) * 100.0;
                if (grade > maxGradePct) {
                    maxGradePct = grade;
                    steepestEdge = e;
                }
            }
        }
        if (slopedEdges == 0 && (maxY - minY) < 0.05) {
            return null;
        }

        // Trace the steepest sloped chain for the confirmation height-map graph
        geomCache.ensure(session, session.getBaseSettings().gauge().value());
        int seedId = steepestEdge != null
                ? Math.min(steepestEdge.nodeAId, steepestEdge.nodeBId)
                : minNode.id;
        List<Integer> chainIds = ElevationProfileModel.traceProfileChain(session, seedId, null);
        if (chainIds.size() >= 2 && chainIds.get(0) > chainIds.get(chainIds.size() - 1)) {
            Collections.reverse(chainIds);
        }

        List<IVec3d> fullPts = new ArrayList<>();
        double[] nodeCumS;
        double[] nodeTrackYs;
        double runningS = 0.0;
        if (chainIds.size() >= 2) {
            nodeCumS = new double[chainIds.size()];
            nodeTrackYs = new double[chainIds.size()];
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                nodeTrackYs[i] = tn != null ? tn.pos.y() : minY;
            }
            for (int i = 0; i < chainIds.size() - 1; i++) {
                List<IVec3d> segPts = geomCache.getEdgePointsOrdered(session, chainIds.get(i), chainIds.get(i + 1));
                if (segPts.size() < 2) {
                    nodeCumS[i + 1] = runningS;
                    continue;
                }
                int startIdx = fullPts.isEmpty() ? 0 : 1;
                if (fullPts.isEmpty()) {
                    nodeCumS[i] = 0.0;
                }
                for (int j = startIdx; j < segPts.size(); j++) {
                    IVec3d p = segPts.get(j);
                    if (!fullPts.isEmpty()) {
                        IVec3d last = fullPts.get(fullPts.size() - 1);
                        runningS += Math.hypot(p.x() - last.x(), p.z() - last.z());
                    }
                    fullPts.add(p);
                }
                nodeCumS[i + 1] = runningS;
            }
        } else {
            // Fallback for disconnected nodes at different heights
            fullPts.add(minNode.pos);
            fullPts.add(maxNode.pos);
            runningS = Math.max(1.0, Math.hypot(maxNode.pos.x() - minNode.pos.x(), maxNode.pos.z() - minNode.pos.z()));
            nodeCumS = new double[]{0.0, runningS};
            nodeTrackYs = new double[]{minNode.pos.y(), maxNode.pos.y()};
        }

        TrackNode sel = session.getNode(session.getSelectedNodeId());
        double levelTargetY = (sel != null) ? sel.pos.y() : firstNode.pos.y();
        return new ElevationWarningScreen.Info(
                minY, maxY, slopedEdges, maxGradePct, levelTargetY, session.getGradeMode(),
                fullPts, nodeCumS, nodeTrackYs, runningS
        );
    }
}
