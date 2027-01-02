package irstudio.core.adapters.world;

/**
 * Factory adapter wrapping a platform-native server level into an {@link IServerWorld}.
 * Temporary bridge for {@code ServerBuildQueue} until the {@code server} adapter removes
 * native server level references from {@code ServerBuildQueue}.
 */
public interface IServerWorldAdapter {
    IServerWorld wrap(Object nativeServerLevel);
}
