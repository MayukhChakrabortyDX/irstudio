package com.irtrackstudio.adapters.gui;

import com.mojang.blaze3d.matrix.MatrixStack;
import irstudio.core.adapters.gui.IEditBox;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.widget.TextFieldWidget;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Forge 1.16.5 implementation of {@link IEditBox} backed by {@link TextFieldWidget}.
 */
public final class ForgeEditBox implements IEditBox {
    private final TextFieldWidget delegate;
    private final FontRenderer fontRenderer;
    private String hint = null;

    public ForgeEditBox(TextFieldWidget delegate, FontRenderer fontRenderer) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.fontRenderer = fontRenderer;
    }

    public TextFieldWidget internal() {
        return delegate;
    }

    public void tick() {
        delegate.tick();
    }

    public void renderOverlay(MatrixStack poseStack) {
        if (delegate.isVisible()
                && !delegate.isFocused()
                && delegate.getValue().isEmpty()
                && hint != null
                && !hint.isEmpty()
                && fontRenderer != null) {
            fontRenderer.drawShadow(poseStack, hint, delegate.x + 4, delegate.y + (delegate.getHeight() - 8) / 2, 0xFF707070);
        }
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
        delegate.setValue(value != null ? value : "");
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
        this.hint = hint;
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
        delegate.setFocus(focused);
    }

    @Override
    public void setEditable(boolean editable) {
        delegate.setEditable(editable);
    }
}
