package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IEditBox;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiPageButtonList;
import net.minecraft.client.gui.GuiTextField;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Forge 1.12.2 implementation of {@link IEditBox} backed by {@link GuiTextField}.
 */
public final class ForgeEditBox implements IEditBox {
    private final GuiTextField delegate;
    private final FontRenderer fontRenderer;
    private boolean active = true;
    private boolean editable = true;
    private String hint = null;
    private Consumer<String> responder;

    public ForgeEditBox(GuiTextField delegate, FontRenderer fontRenderer) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.fontRenderer = fontRenderer;
        this.delegate.setGuiResponder(new GuiPageButtonList.GuiResponder() {
            @Override
            public void setEntryValue(int id, boolean value) {
            }

            @Override
            public void setEntryValue(int id, float value) {
            }

            @Override
            public void setEntryValue(int id, String value) {
                if (responder != null) {
                    responder.accept(value);
                }
            }
        });
    }

    public GuiTextField internal() {
        return delegate;
    }

    void tick() {
        delegate.updateCursorCounter();
    }

    void render() {
        delegate.drawTextBox();
        if (delegate.getVisible()
                && !delegate.isFocused()
                && delegate.getText().isEmpty()
                && hint != null
                && !hint.isEmpty()
                && fontRenderer != null) {
            fontRenderer.drawStringWithShadow(hint, delegate.x + 4, delegate.y + (delegate.height - 8) / 2, 0xFF707070);
        }
    }

    boolean handleMouseClick(int mouseX, int mouseY, int button) {
        if (!delegate.getVisible() || !active) {
            return false;
        }
        delegate.mouseClicked(mouseX, mouseY, button);
        return delegate.isFocused();
    }

    boolean handleKeyTyped(char ch, int lwjglKey) {
        if (!delegate.getVisible() || !active || !delegate.isFocused()) {
            return false;
        }
        return delegate.textboxKeyTyped(ch, lwjglKey);
    }

    @Override
    public int getX() {
        return delegate.x;
    }

    @Override
    public int getY() {
        return delegate.y;
    }

    @Override
    public int getWidth() {
        return delegate.width;
    }

    @Override
    public int getHeight() {
        return delegate.height;
    }

    @Override
    public void setPosition(int x, int y) {
        delegate.x = x;
        delegate.y = y;
    }

    @Override
    public boolean isVisible() {
        return delegate.getVisible();
    }

    @Override
    public void setVisible(boolean visible) {
        delegate.setVisible(visible);
    }

    @Override
    public boolean isActive() {
        return active;
    }

    @Override
    public void setActive(boolean active) {
        this.active = active;
        delegate.setEnabled(this.active && this.editable);
    }

    @Override
    public String getValue() {
        return delegate.getText();
    }

    @Override
    public void setValue(String value) {
        delegate.setText(value != null ? value : "");
    }

    @Override
    public void setMaxLength(int maxLength) {
        delegate.setMaxStringLength(maxLength);
    }

    @Override
    public void setTextColor(int color) {
        delegate.setTextColor(color);
    }

    @Override
    public void setHint(String hint) {
        this.hint = hint;
    }

    @Override
    public void setResponder(Consumer<String> responder) {
        this.responder = responder;
    }

    @Override
    public boolean isFocused() {
        return delegate.isFocused();
    }

    @Override
    public void setFocused(boolean focused) {
        delegate.setFocused(focused);
    }

    @Override
    public void setEditable(boolean editable) {
        this.editable = editable;
        delegate.setEnabled(this.active && this.editable);
    }
}
