package irstudio.core.adapters.server;

/**
 * Platform-agnostic handle for a server-side player.
 */
public interface IServerPlayer {
    String getUuidString();

    boolean isCreative();

    void sendMessage(String message);

    void sendActionBarMessage(String message);
}
