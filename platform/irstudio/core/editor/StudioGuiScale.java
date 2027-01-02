package irstudio.core.editor;

import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.gui.IScreen;
import irstudio.core.adapters.gui.IScreenHost;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.editor.map.elevation.ElevationWarningScreen;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Objects;
import java.util.Properties;

/**
 * Manages Track Studio's own persistent GUI scale override (config/irtrackstudio-client.properties)
 * so smaller-screen players get a comfortable CAD layout without changing vanilla Minecraft's GUI scale.
 *
 * Modes:
 *   0    = Auto (steps down from vanilla scale so the studio has at least 680x340 logical px)
 *   1..4 = Explicit integer GUI scale (clamped to the window's max supported scale)
 */
public final class StudioGuiScale {
    private static final String CLIENT_PREFS_PATH = "config/irtrackstudio-client.properties";
    private static final String PREF_KEY = "gui_scale";
    private static final int MIN_AUTO_WIDTH = 680;
    private static final int MIN_AUTO_HEIGHT = 340;
    private static final int MAX_MANUAL_SCALE = 4;

    private static IGuiAdapter gui;
    private static boolean prefsLoaded = false;
    private static int savedMode = 0;
    private static boolean overrideActive = false;

    private StudioGuiScale() {
    }

    public static void init(IGuiAdapter adapter) {
        gui = Objects.requireNonNull(adapter, "adapter");
    }

    private static IGuiAdapter requireGui() {
        if (gui == null) {
            throw new IllegalStateException("StudioGuiScale not initialized; call init(IGuiAdapter) first.");
        }
        return gui;
    }

    public static boolean isTrackMapOpen() {
        return gui != null && gui.currentScreen() instanceof TrackMapScreen;
    }

    public static boolean isStudioScreen(IScreen s) {
        return s instanceof TrackMapScreen
                || s instanceof TrackSettingsScreen
                || s instanceof ElevationWarningScreen;
    }

    public static int getMode() {
        if (!prefsLoaded) {
            prefsLoaded = true;
            File file = new File(requireGui().getGameDirectory(), CLIENT_PREFS_PATH);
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
        File file = new File(requireGui().getGameDirectory(), CLIENT_PREFS_PATH);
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

    public static int getMaxSupportedScale() {
        IGuiAdapter g = requireGui();
        return Math.max(1, Math.min(MAX_MANUAL_SCALE, g.calculateGuiScale(0, g.isEnforceUnicode())));
    }

    public static int resolveEffectiveScale() {
        IGuiAdapter g = requireGui();
        int mode = getMode();
        int maxScale = getMaxSupportedScale();
        if (mode > 0) {
            return Math.max(1, Math.min(maxScale, mode));
        }
        int scale = g.calculateGuiScale(g.getVanillaGuiScaleOption(), g.isEnforceUnicode());
        int fbW = g.getWindowWidth();
        int fbH = g.getWindowHeight();
        while (scale > 1 && (fbW / scale < MIN_AUTO_WIDTH || fbH / scale < MIN_AUTO_HEIGHT)) {
            scale--;
        }
        return Math.max(1, scale);
    }

    public static String shortLabel(boolean compact) {
        if (getMode() == 0) {
            return compact ? "UI:A" : "UI:Auto";
        }
        return "UI:" + resolveEffectiveScale() + "x";
    }

    public static String toastLabel() {
        IGuiAdapter g = requireGui();
        int eff = resolveEffectiveScale();
        if (getMode() == 0) {
            return String.format("GUI Scale: Auto (%dx · %d×%d)", eff, g.getGuiScaledWidth(), g.getGuiScaledHeight());
        }
        return String.format("GUI Scale: %dx (%d×%d)", eff, g.getGuiScaledWidth(), g.getGuiScaledHeight());
    }

    public static int cycleMode() {
        int maxScale = getMaxSupportedScale();
        int cur = getMode();
        int next = (cur >= maxScale) ? 0 : (cur + 1);
        saveMode(next);
        return next;
    }

    public static int applyToWindow() {
        IGuiAdapter g = requireGui();
        int eff = resolveEffectiveScale();
        overrideActive = true;
        if (Math.abs(g.getGuiScale() - eff) > 1e-4) {
            g.setGuiScale(eff);
        }
        return eff;
    }

    public static void applyForScreen(IScreenHost host) {
        if (gui == null) {
            return;
        }
        applyToWindow();
        host.setSize(gui.getGuiScaledWidth(), gui.getGuiScaledHeight());
    }

    public static void prepareBeforeOpen() {
        if (gui == null) {
            return;
        }
        applyToWindow();
    }

    public static void restoreVanillaScale() {
        if (!overrideActive || gui == null) {
            return;
        }
        overrideActive = false;
        int vanilla = gui.calculateGuiScale(gui.getVanillaGuiScaleOption(), gui.isEnforceUnicode());
        gui.setGuiScale(vanilla);
        if (gui.isAnyScreenOpen() && !isStudioScreen(gui.currentScreen())) {
            gui.resizeNonStudioCurrentScreen(gui.getGuiScaledWidth(), gui.getGuiScaledHeight());
        }
    }

    public static void syncOnClientTick() {
        if (!overrideActive || gui == null) {
            return;
        }
        if (!isStudioScreen(gui.currentScreen())) {
            restoreVanillaScale();
        }
    }
}
