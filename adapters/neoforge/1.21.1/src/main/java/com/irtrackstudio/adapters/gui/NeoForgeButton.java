package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IButton} backed by {@link Button}.
 */
public final class NeoForgeButton implements IButton {
    private final Button delegate;

    public NeoForgeButton(Button delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public Button internal() {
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
        delegate.setMessage(Component.literal(label));
    }
}
