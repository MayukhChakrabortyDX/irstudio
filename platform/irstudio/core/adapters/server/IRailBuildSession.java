package irstudio.core.adapters.server;

import irstudio.core.graph.CompiledPiece;

/**
 * Per-job server rail placement session managing builder preparation,
 * TileRail collision avoidance, and switch parent linking.
 */
public interface IRailBuildSession {
    IRailBuildHandle preparePiece(CompiledPiece piece, CompiledPiece nextSwitchChildOrNull, boolean hasPreviousBuilders);
}
