package irstudio.core.adapters.rail;

/**
 * Platform-agnostic handle for a rail bed or ballast fill item.
 */
public interface IRailBedItem {
    boolean isEmpty();

    String displayName();

    boolean matches(IRailBedItem other);
}
