package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IFont;
import net.minecraft.client.gui.FontRenderer;

import java.util.Objects;

/**
 * Forge 1.12.2 implementation of {@link IFont} backed by {@link FontRenderer}.
 */
public final class ForgeFont implements IFont {
    private final FontRenderer delegate;

    private ForgeFont(FontRenderer delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static IFont wrap(FontRenderer font) {
        return font == null ? null : new ForgeFont(font);
    }

    public static FontRenderer unwrap(IFont font) {
        if (font == null) {
            return null;
        }
        if (font instanceof ForgeFont) {
            return ((ForgeFont) font).delegate;
        }
        throw new IllegalArgumentException("Unsupported IFont implementation: " + font.getClass().getName());
    }

    public FontRenderer internal() {
        return delegate;
    }

    @Override
    public int width(String text) {
        return delegate.getStringWidth(text != null ? text : "");
    }

    @Override
    public int lineHeight() {
        return delegate.FONT_HEIGHT;
    }
}
