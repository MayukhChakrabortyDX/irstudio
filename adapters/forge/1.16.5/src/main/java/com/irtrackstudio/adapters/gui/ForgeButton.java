package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IButton;
import net.minecraft.client.gui.widget.button.Button;
import net.minecraft.util.text.StringTextComponent;

import java.util.Objects;

/**
 * Forge 1.16.5 implementation of {@link IButton} backed by {@link Button}.
 */
public final class ForgeButton implements IButton {
    private final Button delegate;

    public ForgeButton(Button delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public Button internal() {
        return delegate;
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
        return delegate.getWidth();
    }

    @Override
    public int getHeight() {
        return delegate.getHeight();
    }

    @Override
    public void setPosition(int x, int y) {
        delegate.x = x;
        delegate.y = y;
    }

    @Override
    public boolean isVisible() {
        return delegate.visible;
    }

    @Override
    public void setVisible(boolean visible) {
        delegate.visible = visible;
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
    public void setMessage(String label) {
        delegate.setMessage(new StringTextComponent(label != null ? label : ""));
    }
}
