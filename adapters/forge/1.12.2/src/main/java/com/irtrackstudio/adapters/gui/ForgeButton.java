package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IButton;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Forge 1.12.2 implementation of {@link IButton} backed by {@link GuiButton}.
 */
public final class ForgeButton implements IButton {
    private final GuiButton delegate;
    private final Consumer<IButton> onPress;

    public ForgeButton(GuiButton delegate, Consumer<IButton> onPress) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.onPress = onPress;
    }

    public GuiButton internal() {
        return delegate;
    }

    void render(Minecraft mc, int mouseX, int mouseY, float partialTicks) {
        delegate.drawButton(mc, mouseX, mouseY, partialTicks);
    }

    boolean handleMouseClick(Minecraft mc, int mouseX, int mouseY, int button) {
        if (button == 0 && delegate.mousePressed(mc, mouseX, mouseY)) {
            delegate.playPressSound(mc.getSoundHandler());
            if (onPress != null) {
                onPress.accept(this);
            }
            return true;
        }
        return false;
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
        return delegate.visible;
    }

    @Override
    public void setVisible(boolean visible) {
        delegate.visible = visible;
    }

    @Override
    public boolean isActive() {
        return delegate.enabled;
    }

    @Override
    public void setActive(boolean active) {
        delegate.enabled = active;
    }

    @Override
    public void setMessage(String label) {
        delegate.displayString = label != null ? label : "";
    }
}
