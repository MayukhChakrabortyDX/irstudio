package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IEditBox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * NeoForge 1.21.1 implementation of {@link IEditBox} backed by {@link EditBox}.
 */
public final class NeoForgeEditBox implements IEditBox {
    private final EditBox delegate;

    public NeoForgeEditBox(EditBox delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public EditBox internal() {
        return delegate;
    }

    @Override
    public int getX() {
        return delegate.getX();
    }

    @Override
    public int getY() {
        return delegate.getY();
    }

    @Override
    public int getWidth() {
        return delegate.getWidth();
    }

    @Override
    public int getHeight() {
        return delegate.getHeight();
    }

    @Override
    public void setPosition(int x, int y) {
        delegate.setPosition(x, y);
    }

    @Override
    public boolean isVisible() {
        return delegate.isVisible();
    }

    @Override
    public void setVisible(boolean visible) {
        delegate.setVisible(visible);
    }

    @Override
    public boolean isActive() {
        return delegate.active;
    }

    @Override
    public void setActive(boolean active) {
        delegate.active = active;
    }

    @Override
    public String getValue() {
        return delegate.getValue();
    }

    @Override
    public void setValue(String value) {
        delegate.setValue(value);
    }

    @Override
    public void setMaxLength(int maxLength) {
        delegate.setMaxLength(maxLength);
    }

    @Override
    public void setTextColor(int color) {
        delegate.setTextColor(color);
    }

    @Override
    public void setHint(String hint) {
        delegate.setHint(Component.literal(hint));
    }

    @Override
    public void setResponder(Consumer<String> responder) {
        delegate.setResponder(responder);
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
        delegate.setEditable(editable);
    }
}
