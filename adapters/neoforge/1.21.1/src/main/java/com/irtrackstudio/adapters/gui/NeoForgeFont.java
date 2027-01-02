package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IFont;
import net.minecraft.client.gui.Font;

import java.util.Objects;

/**
 * NeoForge 1.21.1 implementation of {@link IFont} backed by {@link Font}.
 */
public final class NeoForgeFont implements IFont {
    private final Font delegate;

    private NeoForgeFont(Font delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    public static IFont wrap(Font font) {
        return font == null ? null : new NeoForgeFont(font);
    }

    public static Font unwrap(IFont font) {
        if (font == null) {
            return null;
        }
        if (font instanceof NeoForgeFont nf) {
            return nf.delegate;
        }
        throw new IllegalArgumentException("Unsupported IFont implementation: " + font.getClass().getName());
    }

    public Font internal() {
        return delegate;
    }

    @Override
    public int width(String text) {
        return delegate.width(text);
    }

    @Override
    public int lineHeight() {
        return delegate.lineHeight;
    }
}
