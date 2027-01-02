package irstudio.core.adapters.gui;

/**
 * Platform-agnostic button widget mirroring modern Minecraft {@code Button}.
 */
public interface IButton extends IGuiWidget {
    void setMessage(String label);
}
