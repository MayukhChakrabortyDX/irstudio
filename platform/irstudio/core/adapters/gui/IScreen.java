package irstudio.core.adapters.gui;

import irstudio.core.adapters.graphics.IGraphicsContext;

/**
 * Platform-agnostic screen lifecycle interface mirroring modern Minecraft {@code Screen}.
 */
public interface IScreen {
    String getTitle();

    default boolean isPauseScreen() {
        return false;
    }

    void init(IScreenHost host, int width, int height);

    void render(IGraphicsContext gg, int mouseX, int mouseY, float partialTick);

    default void renderBackground(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
    }

    default boolean mouseClicked(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return false;
    }

    default boolean mouseReleased(double mouseX, double mouseY, int button) {
        return false;
    }

    default boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return false;
    }

    default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default boolean charTyped(char codePoint, int modifiers) {
        return false;
    }

    default void onClose() {
    }

    default void removed() {
    }

    default int width() {
        return 0;
    }

    default int height() {
        return 0;
    }

    default void resize(int width, int height) {
    }
}
