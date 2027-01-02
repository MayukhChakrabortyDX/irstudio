package irstudio.core.adapters.gui;

/**
 * Platform-agnostic base interface for interactive GUI widgets.
 */
public interface IGuiWidget {
    int getX();

    int getY();

    int getWidth();

    int getHeight();

    void setPosition(int x, int y);

    boolean isVisible();

    void setVisible(boolean visible);

    boolean isActive();

    void setActive(boolean active);
}
