package irstudio.core.adapters.gui;

/**
 * Platform-agnostic font metrics interface mirroring modern Minecraft {@code Font}.
 */
public interface IFont {
    int width(String text);

    int lineHeight();
}
