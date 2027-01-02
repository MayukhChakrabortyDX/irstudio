package irstudio.core.adapters.server;

/**
 * Prepared rail build piece handle returned by {@link IRailBuildSession}.
 */
public interface IRailBuildHandle {
    boolean canBuild();

    boolean build(IServerPlayer player, boolean creative);
}
