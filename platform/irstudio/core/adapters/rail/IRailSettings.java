package irstudio.core.adapters.rail;

/**
 * Immutable platform-agnostic wrapper for track placement settings.
 */
public interface IRailSettings {
    String trackId();

    IRailGauge gauge();

    IRailBedItem railBed();

    IRailBedItem railBedFill();

    boolean isGradeCrossing();

    String posTypeName();

    RailSmoothing smoothing();

    float curvosity();

    IRailSettings withTrack(String trackId);

    IRailSettings withGauge(IRailGauge gauge);

    IRailSettings withRailBed(IRailBedItem bed);

    IRailSettings withRailBedFill(IRailBedItem fill);

    IRailSettings withGradeCrossing(boolean enabled);

    IRailSettings withNextPosType();

    IRailSettings withNextSmoothing();
}
