package irstudio.core.adapters.rail;

/**
 * Platform-agnostic track gauge descriptor.
 * Implementations must implement {@code equals} and {@code hashCode} matching the underlying gauge identity.
 */
public interface IRailGauge {
    double value();

    double scale();

    String name();
}
