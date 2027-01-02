package irstudio.core.editor;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;

public final class StudioGuiChrome {
    private StudioGuiChrome() {
    }

    public static void drawMcDividerH(IGraphicsContext gg, int x0, int y, int x1) {
        gg.fill(x0, y, x1, y + 1, 0xFF141414);
        gg.fill(x0, y + 1, x1, y + 2, 0xFF5E5E5E);
    }

    public static void drawMcPanel(IGraphicsContext gg, int x0, int y0, int w, int h) {
        // Drop shadow
        gg.fill(x0 + 2, y0 + 2, x0 + w + 2, y0 + h + 2, 0x66000000);
        // 1px crisp black outer border
        gg.fill(x0, y0, x0 + w, y0 + h, 0xFF000000);
        // Dark-stone Minecraft GUI body
        gg.fill(x0 + 1, y0 + 1, x0 + w - 1, y0 + h - 1, 0xFF2B2B2B);
        // 2px top & left light stone bevel
        gg.fill(x0 + 1, y0 + 1, x0 + w - 1, y0 + 3, 0xFF5E5E5E);
        gg.fill(x0 + 1, y0 + 1, x0 + 3, y0 + h - 1, 0xFF5E5E5E);
        // 2px bottom & right dark stone bevel
        gg.fill(x0 + 1, y0 + h - 3, x0 + w - 1, y0 + h - 1, 0xFF141414);
        gg.fill(x0 + w - 3, y0 + 1, x0 + w - 1, y0 + h - 1, 0xFF141414);
        // Neutral bevel corners
        gg.fill(x0 + w - 3, y0 + 1, x0 + w - 1, y0 + 3, 0xFF3A3A3A);
        gg.fill(x0 + 1, y0 + h - 3, x0 + 3, y0 + h - 1, 0xFF3A3A3A);
    }

    public static void drawMcSlot(IGraphicsContext gg, int x0, int y0, int w, int h) {
        gg.fill(x0, y0, x0 + w, y0 + h, 0xFF181818);
        gg.fill(x0, y0, x0 + w - 1, y0 + 1, 0xFF0A0A0A);
        gg.fill(x0, y0, x0 + 1, y0 + h - 1, 0xFF0A0A0A);
        gg.fill(x0, y0 + h - 1, x0 + w, y0 + h, 0xFF4A4A4A);
        gg.fill(x0 + w - 1, y0, x0 + w, y0 + h, 0xFF4A4A4A);
    }

    public static void drawFloatingPanel(IGraphicsContext gg, int x0, int y0, int w, int h) {
        drawMcPanel(gg, x0, y0, w, h);
    }

    public static boolean isInsideRect(double mx, double my, int x0, int y0, int w, int h) {
        return mx >= x0 && mx < x0 + w && my >= y0 && my < y0 + h;
    }

    public static int fitBtnW(IFont font, int minW, String... labels) {
        return fitBtnW(font, minW, 10, labels);
    }

    public static int fitBtnW(IFont font, int minW, int pad, String... labels) {
        int max = 0;
        for (String s : labels) {
            max = Math.max(max, font.width(s));
        }
        return Math.max(minW, max + pad);
    }
}
