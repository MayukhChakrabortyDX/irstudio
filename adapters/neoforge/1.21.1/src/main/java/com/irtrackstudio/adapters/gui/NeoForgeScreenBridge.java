package com.irtrackstudio.adapters.gui;

import com.irtrackstudio.adapters.graphics.NeoForgeGraphicsContext;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiWidget;
import irstudio.core.adapters.gui.IScreen;
import irstudio.core.adapters.gui.IScreenHost;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Objects;

/**
 * Native NeoForge 1.21.1 {@link Screen} bridge delegating lifecycle and input events to an {@link IScreen}.
 */
public final class NeoForgeScreenBridge extends Screen implements IScreenHost {
    private final IScreen delegate;

    public NeoForgeScreenBridge(IScreen delegate) {
        super(Component.literal(Objects.requireNonNull(delegate, "delegate").getTitle()));
        this.delegate = delegate;
    }

    public IScreen delegate() {
        return delegate;
    }

    @Override
    public boolean isPauseScreen() {
        return delegate.isPauseScreen();
    }

    @Override
    protected void init() {
        super.init();
        delegate.init(this, this.width, this.height);
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        delegate.renderBackground(new NeoForgeGraphicsContext(gg), mouseX, mouseY, partialTick);
    }

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        delegate.render(new NeoForgeGraphicsContext(gg), mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return delegate.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return delegate.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return delegate.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return delegate.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return delegate.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return delegate.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return delegate.charTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        delegate.onClose();
    }

    @Override
    public void removed() {
        super.removed();
        delegate.removed();
    }

    // --- IScreenHost ---
    @Override
    public IFont font() {
        return NeoForgeFont.wrap(this.font);
    }

    @Override
    public int width() {
        return this.width;
    }

    @Override
    public int height() {
        return this.height;
    }

    @Override
    public void setSize(int width, int height) {
        this.width = width;
        this.height = height;
    }

    @Override
    public <T extends IGuiWidget> T addRenderableWidget(T widget) {
        if (widget instanceof NeoForgeButton nb) {
            super.addRenderableWidget(nb.internal());
            return widget;
        }
        if (widget instanceof NeoForgeEditBox ne) {
            super.addRenderableWidget(ne.internal());
            return widget;
        }
        throw new IllegalArgumentException("Unsupported IGuiWidget implementation: " + widget.getClass().getName());
    }

    @Override
    public void renderWidgets(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        super.render(NeoForgeGraphicsContext.unwrap(gg), mouseX, mouseY, partialTick);
    }

    @Override
    public boolean superMouseClicked(double mouseX, double mouseY, int button) {
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean superMouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean superMouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean superMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean superKeyPressed(int keyCode, int scanCode, int modifiers) {
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean superKeyReleased(int keyCode, int scanCode, int modifiers) {
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean superCharTyped(char codePoint, int modifiers) {
        return super.charTyped(codePoint, modifiers);
    }

    @Override
    public void close() {
        super.onClose();
    }

    @Override
    public void resize(int width, int height) {
        super.resize(Minecraft.getInstance(), width, height);
    }
}
