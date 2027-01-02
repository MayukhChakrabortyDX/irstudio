package irstudio.core.adapters.gui;

import java.io.File;
import java.util.function.Consumer;

/**
 * Entry-point adapter interface combining widget factories, screen management,
 * modifier key queries, and window/GUI-scale helpers using modern Minecraft conventions.
 */
public interface IGuiAdapter {
    IButton createButton(String label, int x, int y, int width, int height, Consumer<IButton> onPress);

    IEditBox createEditBox(IFont font, int x, int y, int width, int height, String title);

    boolean hasShiftDown();

    boolean hasControlDown();

    boolean hasAltDown();

    void setScreen(IScreen screen);

    IScreen currentScreen();

    boolean isAnyScreenOpen();

    IFont font();

    File getGameDirectory();

    boolean isWindowActive();

    int getWindowWidth();

    int getWindowHeight();

    int getScreenWidth();

    int getScreenHeight();

    int getGuiScaledWidth();

    int getGuiScaledHeight();

    double getGuiScale();

    void setGuiScale(double scale);

    int calculateGuiScale(int guiScaleOption, boolean enforceUnicode);

    int getVanillaGuiScaleOption();

    boolean isEnforceUnicode();

    void resizeNonStudioCurrentScreen(int scaledWidth, int scaledHeight);

    void warpCursorToGui(double guiX, double guiY);

    void setCursorHidden(boolean hidden);
}
