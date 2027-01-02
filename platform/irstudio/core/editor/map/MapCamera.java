package irstudio.core.editor.map;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;

public final class MapCamera {
    public static final double MIN_ZOOM = 0.25;
    public static final double MAX_ZOOM = 32.0;
    public static final String[] DIRS = {"N", "E", "S", "W"};
    private static final String CLIENT_PREFS_PATH = "config/irtrackstudio-client.properties";

    private static int savedQuarterTurns = 0;
    private static boolean prefsLoaded = false;

    public static final class ViewBounds {
        public final double minX, maxX, minZ, maxZ;

        public ViewBounds(double minX, double maxX, double minZ, double maxZ) {
            this.minX = minX;
            this.maxX = maxX;
            this.minZ = minZ;
            this.maxZ = maxZ;
        }
    }

    private double centerX;
    private double centerZ;
    private double pixelsPerBlock = 10.0;
    // 0 = N-Up (-Z up, +X right), 1 = E-Up (+X up, +Z right),
    // 2 = S-Up (+Z up, -X right), 3 = W-Up (-X up, -Z right)
    private int quarterTurns = 0;

    private int screenWidth = 1;
    private int screenHeight = 1;
    private int topBarH = 26;
    private int bottomBarH = 26;

    public MapCamera(File gameDir) {
        this.quarterTurns = loadSavedQuarterTurns(gameDir);
    }

    public void setViewport(int width, int height, int topBarH, int bottomBarH) {
        this.screenWidth = Math.max(1, width);
        this.screenHeight = Math.max(1, height);
        this.topBarH = topBarH;
        this.bottomBarH = bottomBarH;
    }

    public int mapTop() { return topBarH; }
    public int mapBottom() { return screenHeight - bottomBarH; }
    public double centerScreenX() { return screenWidth * 0.5; }
    public double centerScreenY() { return (mapTop() + mapBottom()) * 0.5; }

    public double centerX() { return centerX; }
    public double centerZ() { return centerZ; }
    public double pixelsPerBlock() { return pixelsPerBlock; }
    public int quarterTurns() { return quarterTurns; }
    public boolean isXHorizontal() { return quarterTurns == 0 || quarterTurns == 2; }
    public String orientationLabel() { return DIRS[quarterTurns] + "-Up"; }

    public void setCenter(double wx, double wz) {
        this.centerX = wx;
        this.centerZ = wz;
    }

    public void setPixelsPerBlock(double ppb) {
        this.pixelsPerBlock = Math.max(MIN_ZOOM, Math.min(MAX_ZOOM, ppb));
    }

    public void scaleZoom(double factor) {
        setPixelsPerBlock(pixelsPerBlock * factor);
    }

    public void rotateQuarterTurn(File gameDir) {
        this.quarterTurns = (this.quarterTurns + 1) & 3;
        saveQuarterTurns(gameDir, this.quarterTurns);
    }

    // --- World <-> Screen Transforms ---

    public double worldToScreenX(double wx, double wz) {
        double dx = wx - centerX;
        double dz = wz - centerZ;
        return centerScreenX() + dirToScreenX(dx, dz) * pixelsPerBlock;
    }

    public double worldToScreenY(double wx, double wz) {
        double dx = wx - centerX;
        double dz = wz - centerZ;
        return centerScreenY() + dirToScreenY(dx, dz) * pixelsPerBlock;
    }

    public double dirToScreenX(double dx, double dz) {
        switch (quarterTurns) {
            case 1: return dz;
            case 2: return -dx;
            case 3: return -dz;
            default: return dx;
        }
    }

    public double dirToScreenY(double dx, double dz) {
        switch (quarterTurns) {
            case 1: return -dx;
            case 2: return -dz;
            case 3: return dx;
            default: return dz;
        }
    }

    public double screenToWorldX(double sx, double sy) {
        double rx = (sx - centerScreenX()) / pixelsPerBlock;
        double ry = (sy - centerScreenY()) / pixelsPerBlock;
        switch (quarterTurns) {
            case 1: return centerX - ry;
            case 2: return centerX - rx;
            case 3: return centerX + ry;
            default: return centerX + rx;
        }
    }

    public double screenToWorldZ(double sx, double sy) {
        double rx = (sx - centerScreenX()) / pixelsPerBlock;
        double ry = (sy - centerScreenY()) / pixelsPerBlock;
        switch (quarterTurns) {
            case 1: return centerZ + rx;
            case 2: return centerZ - ry;
            case 3: return centerZ - rx;
            default: return centerZ + ry;
        }
    }

    public double screenDeltaToWorldX(double screenDx, double screenDy) {
        switch (quarterTurns) {
            case 1: return -screenDy;
            case 2: return -screenDx;
            case 3: return screenDy;
            default: return screenDx;
        }
    }

    public double screenDeltaToWorldZ(double screenDx, double screenDy) {
        switch (quarterTurns) {
            case 1: return screenDx;
            case 2: return -screenDy;
            case 3: return -screenDx;
            default: return screenDy;
        }
    }

    // --- Pan, Zoom, Fit, Bounds ---

    public void panByScreenPixels(double moveX, double moveY) {
        double sdx = -moveX / pixelsPerBlock;
        double sdy = -moveY / pixelsPerBlock;
        centerX += screenDeltaToWorldX(sdx, sdy);
        centerZ += screenDeltaToWorldZ(sdx, sdy);
    }

    public void panByWorldScreenDelta(double screenBlocksX, double screenBlocksY) {
        centerX += screenDeltaToWorldX(screenBlocksX, screenBlocksY);
        centerZ += screenDeltaToWorldZ(screenBlocksX, screenBlocksY);
    }

    public void zoomAt(double mouseX, double mouseY, double scrollY) {
        double beforeX = screenToWorldX(mouseX, mouseY);
        double beforeZ = screenToWorldZ(mouseX, mouseY);
        if (scrollY > 0) {
            setPixelsPerBlock(pixelsPerBlock * 1.15);
        } else if (scrollY < 0) {
            setPixelsPerBlock(pixelsPerBlock / 1.15);
        }
        double afterX = screenToWorldX(mouseX, mouseY);
        double afterZ = screenToWorldZ(mouseX, mouseY);
        centerX += (beforeX - afterX);
        centerZ += (beforeZ - afterZ);
    }

    public void fitBounds(double minX, double maxX, double minZ, double maxZ) {
        centerX = (minX + maxX) * 0.5;
        centerZ = (minZ + maxZ) * 0.5;
        double spanX = Math.max(0.0, maxX - minX);
        double spanZ = Math.max(0.0, maxZ - minZ);
        if (spanX < 1.0 && spanZ < 1.0) {
            pixelsPerBlock = 10.0;
            return;
        }
        double screenSpanX = isXHorizontal() ? spanX : spanZ;
        double screenSpanY = isXHorizontal() ? spanZ : spanX;
        double availW = Math.max(120.0, screenWidth - 120.0);
        double availH = Math.max(120.0, (mapBottom() - mapTop()) - 100.0);
        double fitX = screenSpanX > 1e-3 ? availW / screenSpanX : 16.0;
        double fitY = screenSpanY > 1e-3 ? availH / screenSpanY : 16.0;
        pixelsPerBlock = Math.max(MIN_ZOOM, Math.min(16.0, Math.min(fitX, fitY)));
    }

    public ViewBounds computeViewBounds() {
        int top = mapTop();
        int bottom = mapBottom();
        double c1x = screenToWorldX(0, top),           c1z = screenToWorldZ(0, top);
        double c2x = screenToWorldX(screenWidth, top), c2z = screenToWorldZ(screenWidth, top);
        double c3x = screenToWorldX(0, bottom),        c3z = screenToWorldZ(0, bottom);
        double c4x = screenToWorldX(screenWidth, bottom), c4z = screenToWorldZ(screenWidth, bottom);

        return new ViewBounds(
                Math.min(Math.min(c1x, c2x), Math.min(c3x, c4x)),
                Math.max(Math.max(c1x, c2x), Math.max(c3x, c4x)),
                Math.min(Math.min(c1z, c2z), Math.min(c3z, c4z)),
                Math.max(Math.max(c1z, c2z), Math.max(c3z, c4z))
        );
    }

    // --- Client Prefs Persistence ---

    private static int loadSavedQuarterTurns(File gameDir) {
        if (!prefsLoaded && gameDir != null) {
            prefsLoaded = true;
            File file = new File(gameDir, CLIENT_PREFS_PATH);
            if (file.isFile()) {
                Properties props = new Properties();
                try (FileInputStream fis = new FileInputStream(file)) {
                    props.load(fis);
                    String raw = props.getProperty("map_quarter_turns");
                    if (raw != null) {
                        savedQuarterTurns = Integer.parseInt(raw.trim()) & 3;
                    }
                } catch (IOException | NumberFormatException ignored) {
                    savedQuarterTurns = 0;
                }
            }
        }
        return savedQuarterTurns;
    }

    private static void saveQuarterTurns(File gameDir, int turns) {
        savedQuarterTurns = turns & 3;
        prefsLoaded = true;
        if (gameDir == null) return;
        File file = new File(gameDir, CLIENT_PREFS_PATH);
        Properties props = new Properties();
        if (file.isFile()) {
            try (FileInputStream fis = new FileInputStream(file)) {
                props.load(fis);
            } catch (IOException ignored) {
            }
        }
        props.setProperty("map_quarter_turns", String.valueOf(savedQuarterTurns));
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try (FileOutputStream fos = new FileOutputStream(file)) {
            props.store(fos, "IR Track Studio client preferences");
        } catch (IOException ignored) {
        }
    }
}