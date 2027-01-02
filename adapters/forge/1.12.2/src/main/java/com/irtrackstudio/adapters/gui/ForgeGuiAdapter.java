package com.irtrackstudio.adapters.gui;

import irstudio.core.adapters.gui.IButton;
import irstudio.core.adapters.gui.IEditBox;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.gui.IScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.BufferUtils;
import org.lwjgl.LWJGLException;
import org.lwjgl.input.Cursor;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

import java.io.File;
import java.nio.IntBuffer;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/**
 * Forge 1.12.2 implementation of {@link IGuiAdapter} backed by Minecraft's client GUI APIs and LWJGL 2.
 */
public final class ForgeGuiAdapter implements IGuiAdapter {
    public static final ForgeGuiAdapter INSTANCE = new ForgeGuiAdapter();

    private final WeakHashMap<IScreen, ForgeScreenBridge> bridges = new WeakHashMap<IScreen, ForgeScreenBridge>();
    private final AtomicInteger nextWidgetId = new AtomicInteger(1000);

    private Integer stashedVanillaGuiScale = null;
    private Cursor blankCursor = null;
    private boolean blankCursorFailed = false;

    private ForgeGuiAdapter() {
    }

    private ForgeScreenBridge getOrCreateBridge(IScreen screen) {
        ForgeScreenBridge bridge = bridges.get(screen);
        if (bridge == null) {
            bridge = new ForgeScreenBridge(screen);
            bridges.put(screen, bridge);
        }
        return bridge;
    }

    @Override
    public IButton createButton(String label, int x, int y, int width, int height, Consumer<IButton> onPress) {
        GuiButton btn = new GuiButton(nextWidgetId.getAndIncrement(), x, y, width, height, label != null ? label : "");
        return new ForgeButton(btn, onPress);
    }

    @Override
    public IEditBox createEditBox(IFont font, int x, int y, int width, int height, String title) {
        GuiTextField field = new GuiTextField(nextWidgetId.getAndIncrement(), ForgeFont.unwrap(font), x, y, width, height);
        return new ForgeEditBox(field, ForgeFont.unwrap(font));
    }

    @Override
    public boolean hasShiftDown() {
        return GuiScreen.isShiftKeyDown();
    }

    @Override
    public boolean hasControlDown() {
        return GuiScreen.isCtrlKeyDown();
    }

    @Override
    public boolean hasAltDown() {
        return GuiScreen.isAltKeyDown();
    }

    @Override
    public void setScreen(IScreen screen) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        mc.displayGuiScreen(screen == null ? null : getOrCreateBridge(screen));
    }

    @Override
    public IScreen currentScreen() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen instanceof ForgeScreenBridge) {
            return ((ForgeScreenBridge) mc.currentScreen).delegate();
        }
        return null;
    }

    @Override
    public boolean isAnyScreenOpen() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc != null && mc.currentScreen != null;
    }

    @Override
    public IFont font() {
        Minecraft mc = Minecraft.getMinecraft();
        return mc == null ? null : ForgeFont.wrap(mc.fontRenderer);
    }

    @Override
    public File getGameDirectory() {
        return Minecraft.getMinecraft().gameDir;
    }

    @Override
    public boolean isWindowActive() {
        return Display.isActive();
    }

    @Override
    public int getWindowWidth() {
        return Minecraft.getMinecraft().displayWidth;
    }

    @Override
    public int getWindowHeight() {
        return Minecraft.getMinecraft().displayHeight;
    }

    @Override
    public int getScreenWidth() {
        return Minecraft.getMinecraft().displayWidth;
    }

    @Override
    public int getScreenHeight() {
        return Minecraft.getMinecraft().displayHeight;
    }

    @Override
    public int getGuiScaledWidth() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledWidth();
    }

    @Override
    public int getGuiScaledHeight() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaledHeight();
    }

    @Override
    public double getGuiScale() {
        return new ScaledResolution(Minecraft.getMinecraft()).getScaleFactor();
    }

    @Override
    public void setGuiScale(double scale) {
        Minecraft mc = Minecraft.getMinecraft();
        int target = Math.max(1, (int) Math.round(scale));
        if (stashedVanillaGuiScale != null && target == calculateGuiScale(stashedVanillaGuiScale, isEnforceUnicode())) {
            mc.gameSettings.guiScale = stashedVanillaGuiScale;
            stashedVanillaGuiScale = null;
        } else {
            if (stashedVanillaGuiScale == null) {
                stashedVanillaGuiScale = mc.gameSettings.guiScale;
            }
            mc.gameSettings.guiScale = target;
        }
    }

    @Override
    public int calculateGuiScale(int guiScaleOption, boolean enforceUnicode) {
        Minecraft mc = Minecraft.getMinecraft();
        int scale = 1;
        int opt = guiScaleOption;
        if (opt == 0) {
            opt = 1000;
        }
        int w = mc.displayWidth;
        int h = mc.displayHeight;
        while (scale < opt && w / (scale + 1) >= 320 && h / (scale + 1) >= 240) {
            scale++;
        }
        if (enforceUnicode && scale % 2 != 0 && scale != 1) {
            scale--;
        }
        return scale;
    }

    @Override
    public int getVanillaGuiScaleOption() {
        if (stashedVanillaGuiScale != null) {
            return stashedVanillaGuiScale;
        }
        return Minecraft.getMinecraft().gameSettings.guiScale;
    }

    @Override
    public boolean isEnforceUnicode() {
        return Minecraft.getMinecraft().isUnicode();
    }

    @Override
    public void resizeNonStudioCurrentScreen(int scaledWidth, int scaledHeight) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen != null && !(mc.currentScreen instanceof ForgeScreenBridge)) {
            mc.currentScreen.setWorldAndResolution(mc, scaledWidth, scaledHeight);
        }
    }

    @Override
    public void warpCursorToGui(double guiX, double guiY) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !Display.isActive()) {
            return;
        }
        ScaledResolution sr = new ScaledResolution(mc);
        int winX = (int) Math.round(guiX * ((double) mc.displayWidth / Math.max(1, sr.getScaledWidth())));
        int winY = (int) Math.round(guiY * ((double) mc.displayHeight / Math.max(1, sr.getScaledHeight())));
        Mouse.setCursorPosition(winX, mc.displayHeight - 1 - winY);
    }

    @Override
    public void setCursorHidden(boolean hidden) {
        try {
            if (!hidden) {
                Mouse.setNativeCursor(null);
                return;
            }
            if (blankCursor == null && !blankCursorFailed) {
                IntBuffer pixels = BufferUtils.createIntBuffer(1);
                pixels.put(0, 0x00000000);
                blankCursor = new Cursor(1, 1, 0, 0, 1, pixels, null);
            }
            if (blankCursor != null) {
                Mouse.setNativeCursor(blankCursor);
            }
        } catch (LWJGLException e) {
            blankCursorFailed = true;
        }
    }
}
