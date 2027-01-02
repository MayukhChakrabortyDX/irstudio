package irstudio.core.adapters.gui;

import java.util.function.Consumer;

/**
 * Platform-agnostic text input widget mirroring modern Minecraft {@code EditBox}.
 */
public interface IEditBox extends IGuiWidget {
    String getValue();

    void setValue(String value);

    void setMaxLength(int maxLength);

    void setTextColor(int color);

    void setHint(String hint);

    void setResponder(Consumer<String> responder);

    boolean isFocused();

    void setFocused(boolean focused);

    void setEditable(boolean editable);
}
