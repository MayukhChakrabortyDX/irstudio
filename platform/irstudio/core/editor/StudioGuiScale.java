package irstudio.core.editor;

import irstudio.core.editor.map.elevation.ElevationWarningScreen;
import irstudio.core.editor.map.TrackMapScreen;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

/**
 * Manages Track Studio's own persistent GUI scale override (config/irtrackstudio-client.properties)
 * so smaller-screen players get a comfortable CAD layout without changing vanilla Minecraft's GUI scale.
 *
 * Modes:
 *   0   = Auto (steps down from vanilla scale so the studio has at least 680×340 logical px)
 *   1..4 = Explicit integer GUI scale (clamped to the window's max supported scale)
 */
public final class StudioGuiScale {
    private static final String CLIENT_PREFS_PATH = "config/irtrackstudio-client.properties";
    private static final String PREF_KEY = "gui_scale";
    private static final int MIN_AUTO_WIDTH = 680;
    private static final int MIN_AUTO_HEIGHT = 340;
    private static final int MAX_MANUAL_SCALE = 4;

    private static boolean prefsLoaded = false;
    private static int savedMode = 0;
    private static boolean overrideActive = false;

    private StudioGuiScale() {
    }

    public static boolean isStudioScreen(Screen s) {
        return s instanceof TrackMapScreen
                || s instanceof TrackSettingsScreen
                || s instanceof ElevationWarningScreen;
    }

    public static int getMode() {
        if (!prefsLoaded) {
            prefsLoaded = true;
            File file = new File(Minecraft.getInstance().gameDirectory, CLIENT_PREFS_PATH);
            if (file.isFile()) {
                Properties props = new Properties();
                try (FileInputStream fis = new FileInputStream(file)) {
                    props.load(fis);
                    String raw = props.getProperty(PREF_KEY);
                    if (raw != null) {
                        savedMode = Math.max(0, Math.min(MAX_MANUAL_SCALE, Integer.parseInt(raw.trim())));
                    }
                } catch (IOException | NumberFormatException ignored) {
                    savedMode = 0;
                }
            }
        }
        return savedMode;
    }

    private static void saveMode(int mode) {
        savedMode = Math.max(0, Math.min(MAX_MANUAL_SCALE, mode));
        prefsLoaded = true;
        File file = new File(Minecraft.getInstance().gameDirectory, CLIENT_PREFS_PATH);
        Properties props = new Properties();
        if (file.isFile()) {
            try (FileInputStream fis = new FileInputStream(file)) {
                props.load(fis);
            } catch (IOException ignored) {
            }
        }
        props.setProperty(PREF_KEY, String.valueOf(savedMode));
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            props.store(fos, "IR Track Studio client preferences");
        } catch (IOException ignored) {
        }
    }

    public static int getMaxSupportedScale(Minecraft mc) {
        Window window = mc.getWindow();
        return Math.max(1, Math.min(MAX_MANUAL_SCALE, window.calculateScale(0, mc.isEnforceUnicode())));
    }

    public static int resolveEffectiveScale(Minecraft mc) {
        int mode = getMode();
        int maxScale = getMaxSupportedScale(mc);
        if (mode > 0) {
            return Math.max(1, Math.min(maxScale, mode));
        }
        Window window = mc.getWindow();
        int scale = window.calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
        int fbW = window.getWidth();
        int fbH = window.getHeight();
        while (scale > 1 && (fbW / scale < MIN_AUTO_WIDTH || fbH / scale < MIN_AUTO_HEIGHT)) {
            scale--;
        }
        return Math.max(1, scale);
    }

    public static String shortLabel(Minecraft mc, boolean compact) {
        if (getMode() == 0) {
            return compact ? "UI:A" : "UI:Auto";
        }
        return "UI:" + resolveEffectiveScale(mc) + "x";
    }

    public static String toastLabel(Minecraft mc) {
        int eff = resolveEffectiveScale(mc);
        Window w = mc.getWindow();
        if (getMode() == 0) {
            return String.format("GUI Scale: Auto (%dx · %d×%d)", eff, w.getGuiScaledWidth(), w.getGuiScaledHeight());
        }
        return String.format("GUI Scale: %dx (%d×%d)", eff, w.getGuiScaledWidth(), w.getGuiScaledHeight());
    }

    public static int cycleMode(Minecraft mc) {
        int maxScale = getMaxSupportedScale(mc);
        int cur = getMode();
        int next = (cur >= maxScale) ? 0 : (cur + 1);
        saveMode(next);
        return next;
    }

    public static int applyToWindow(Minecraft mc) {
        Window window = mc.getWindow();
        int eff = resolveEffectiveScale(mc);
        overrideActive = true;
        if (Math.abs(window.getGuiScale() - eff) > 1e-4) {
            window.setGuiScale(eff);
        }
        return eff;
    }

    public static void applyForScreen(Screen screen) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) {
            return;
        }
        applyToWindow(mc);
        screen.width = mc.getWindow().getGuiScaledWidth();
        screen.height = mc.getWindow().getGuiScaledHeight();
    }

    public static void prepareBeforeOpen(Minecraft mc) {
        if (mc == null || mc.getWindow() == null) {
            return;
        }
        applyToWindow(mc);
    }

    public static void restoreVanillaScale(Minecraft mc) {
        if (!overrideActive || mc == null || mc.getWindow() == null) {
            return;
        }
        overrideActive = false;
        Window window = mc.getWindow();
        int vanilla = window.calculateScale(mc.options.guiScale().get(), mc.isEnforceUnicode());
        window.setGuiScale(vanilla);
        if (mc.screen != null && !isStudioScreen(mc.screen)) {
            mc.screen.resize(mc, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        }
    }

    public static void syncOnClientTick() {
        if (!overrideActive) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && !isStudioScreen(mc.screen)) {
            restoreVanillaScale(mc);
        }
    }
}
