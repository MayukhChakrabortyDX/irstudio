package irstudio.core.adapters.client;

/**
 * Abstraction over client-side player state and chat messaging.
 */
public interface IClientAdapter {
    boolean hasPlayer();

    double getPlayerX();

    double getPlayerY();

    double getPlayerZ();

    /**
     * Raw player yaw rotation in degrees (Minecraft's {@code player.getYRot()}).
     */
    float getPlayerYRot();

    void sendPlayerMessage(String message);
}
