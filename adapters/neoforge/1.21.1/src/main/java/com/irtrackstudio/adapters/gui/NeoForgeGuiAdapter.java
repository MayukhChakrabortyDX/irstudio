package com.irtrackstudio.adapters.gui;

import com.mojang.blaze3d.platform.Window;
import irstudio.core.adapters.gui.IButton;
import irstudio.core.adapters.gui.IEditBox;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.gui.IScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.io.File;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * NeoForge 1.21.1 implementation of {@link IGuiAdapter} backed by Minecraft's client GUI APIs.
 */
public final class NeoForgeGuiAdapter implements IGuiAdapter {
    public static final NeoForgeGuiAdapter INSTANCE = new NeoForgeGuiAdapter();

    private final WeakHashMap<IScreen, NeoForgeScreenBridge> bridges = new WeakHashMap<>();

    private NeoForgeGuiAdapter() {
    }

    private NeoForgeScreenBridge getOrCreateBridge(IScreen screen) {
        return bridges.computeIfAbsent(screen, NeoForgeScreenBridge::new);
    }

    @Override
    public IButton createButton(String label, int x, int y, int width, int height, Consumer<IButton> onPress) {
        final NeoForgeButton[] holder = new NeoForgeButton[1];
        Button btn = Button.builder(Component.literal(label), b -> {
            if (onPress != null) {
                onPress.accept(holder[0]);
            }
        }).bounds(x, y, width, height).build();
        holder[0] = new NeoForgeButton(btn);
        return holder[0];
    }

    @Override
    public IEditBox createEditBox(IFont font, int x, int y, int width, int height, String title) {
        EditBox box = new EditBox(NeoForgeFont.unwrap(font), x, y, width, height, Component.literal(title));
        return new NeoForgeEditBox(box);
    }

    @Override
    public boolean hasShiftDown() {
        return Screen.hasShiftDown();
    }

    @Override
    public boolean hasControlDown() {
        return Screen.hasControlDown();
    }

    @Override
    public boolean hasAltDown() {
        return Screen.hasAltDown();
    }

    @Override
    public void setScreen(IScreen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) {
            return;
        }
        mc.setScreen(screen == null ? null : getOrCreateBridge(screen));
    }

    @Override
    public IScreen currentScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen instanceof NeoForgeScreenBridge bridge) {
            return bridge.delegate();
        }
        return null;
    }

    @Override
    public boolean isAnyScreenOpen() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.screen != null;
    }

    @Override
    public IFont font() {
        Minecraft mc = Minecraft.getInstance();
        return mc == null ? null : NeoForgeFont.wrap(mc.font);
    }

    @Override
    public File getGameDirectory() {
        return Minecraft.getInstance().gameDirectory;
    }

    @Override
    public boolean isWindowActive() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.isWindowActive();
    }

    @Override
    public int getWindowWidth() {
        return Minecraft.getInstance().getWindow().getWidth();
    }

    @Override
    public int getWindowHeight() {
        return Minecraft.getInstance().getWindow().getHeight();
    }

    @Override
    public int getScreenWidth() {
        return Minecraft.getInstance().getWindow().getScreenWidth();
    }

    @Override
    public int getScreenHeight() {
        return Minecraft.getInstance().getWindow().getScreenHeight();
    }

    @Override
    public int getGuiScaledWidth() {
        return Minecraft.getInstance().getWindow().getGuiScaledWidth();
    }

    @Override
    public int getGuiScaledHeight() {
        return Minecraft.getInstance().getWindow().getGuiScaledHeight();
    }

    @Override
    public double getGuiScale() {
        return Minecraft.getInstance().getWindow().getGuiScale();
    }

    @Override
    public void setGuiScale(double scale) {
        Minecraft.getInstance().getWindow().setGuiScale(scale);
    }

    @Override
    public int calculateGuiScale(int guiScaleOption, boolean enforceUnicode) {
        return Minecraft.getInstance().getWindow().calculateScale(guiScaleOption, enforceUnicode);
    }

    @Override
    public int getVanillaGuiScaleOption() {
        return Minecraft.getInstance().options.guiScale().get();
    }

    @Override
    public boolean isEnforceUnicode() {
        return Minecraft.getInstance().isEnforceUnicode();
    }

    @Override
    public void resizeNonStudioCurrentScreen(int scaledWidth, int scaledHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen != null && !(mc.screen instanceof NeoForgeScreenBridge)) {
            mc.screen.resize(mc, scaledWidth, scaledHeight);
        }
    }

    @Override
    public void warpCursorToGui(double guiX, double guiY) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || !mc.isWindowActive()) {
            return;
        }
        Window win = mc.getWindow();
        double winX = guiX * ((double) win.getScreenWidth() / Math.max(1, win.getGuiScaledWidth()));
        double winY = guiY * ((double) win.getScreenHeight() / Math.max(1, win.getGuiScaledHeight()));
        GLFW.glfwSetCursorPos(win.getWindow(), winX, winY);
    }

    @Override
    public void setCursorHidden(boolean hidden) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getWindow() != null) {
            GLFW.glfwSetInputMode(mc.getWindow().getWindow(), GLFW.GLFW_CURSOR,
                    hidden ? GLFW.GLFW_CURSOR_HIDDEN : GLFW.GLFW_CURSOR_NORMAL);
        }
    }
}
