package irstudio.core.adapters.gui;

import irstudio.core.adapters.graphics.IGraphicsContext;

/**
 * Platform host interface implemented by the native screen bridge backing an {@link IScreen}.
 */
public interface IScreenHost {
    IFont font();

    int width();

    int height();

    void setSize(int width, int height);

    <T extends IGuiWidget> T addRenderableWidget(T widget);

    void renderWidgets(IGraphicsContext gg, int mouseX, int mouseY, float partialTick);

    boolean superMouseClicked(double mouseX, double mouseY, int button);

    boolean superMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY);

    boolean superMouseReleased(double mouseX, double mouseY, int button);

    boolean superMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY);

    boolean superKeyPressed(int keyCode, int scanCode, int modifiers);

    boolean superKeyReleased(int keyCode, int scanCode, int modifiers);

    boolean superCharTyped(char codePoint, int modifiers);

    void close();

    void resize(int width, int height);
}
