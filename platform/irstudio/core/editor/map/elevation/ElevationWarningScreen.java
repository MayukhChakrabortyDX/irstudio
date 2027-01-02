package irstudio.core.editor.map.elevation;

import irstudio.core.editor.map.TrackMapScreen;

import irstudio.core.adapters.gui.GuiKey;
import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.gui.IScreen;
import irstudio.core.adapters.gui.IScreenHost;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.editor.StudioGuiScale;
import irstudio.core.graph.TrackGraphSession;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;

public class ElevationWarningScreen implements IScreen {
    public static final class Info {
        private final double minY;
        private final double maxY;
        private final int slopedEdgeCount;
        private final double maxGradePct;
        private final double levelTargetY;
        private final TrackGraphSession.GradeMode gradeMode;
        private final List<IVec3d> profilePts;
        private final double[] nodeCumS;
        private final double[] nodeTrackYs;
        private final double totalLen;

        public Info(
                double minY,
                double maxY,
                int slopedEdgeCount,
                double maxGradePct,
                double levelTargetY,
                TrackGraphSession.GradeMode gradeMode,
                List<IVec3d> profilePts,
                double[] nodeCumS,
                double[] nodeTrackYs,
                double totalLen
        ) {
            this.minY = minY;
            this.maxY = maxY;
            this.slopedEdgeCount = slopedEdgeCount;
            this.maxGradePct = maxGradePct;
            this.levelTargetY = levelTargetY;
            this.gradeMode = gradeMode;
            this.profilePts = profilePts;
            this.nodeCumS = nodeCumS;
            this.nodeTrackYs = nodeTrackYs;
            this.totalLen = totalLen;
        }

        public double minY() {
            return minY;
        }

        public double maxY() {
            return maxY;
        }

        public int slopedEdgeCount() {
            return slopedEdgeCount;
        }

        public double maxGradePct() {
            return maxGradePct;
        }

        public double levelTargetY() {
            return levelTargetY;
        }

        public TrackGraphSession.GradeMode gradeMode() {
            return gradeMode;
        }

        public List<IVec3d> profilePts() {
            return profilePts;
        }

        public double[] nodeCumS() {
            return nodeCumS;
        }

        public double[] nodeTrackYs() {
            return nodeTrackYs;
        }

        public double totalLen() {
            return totalLen;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Info)) return false;
            Info that = (Info) o;
            return Double.compare(that.minY, minY) == 0
                    && Double.compare(that.maxY, maxY) == 0
                    && slopedEdgeCount == that.slopedEdgeCount
                    && Double.compare(that.maxGradePct, maxGradePct) == 0
                    && Double.compare(that.levelTargetY, levelTargetY) == 0
                    && Double.compare(that.totalLen, totalLen) == 0
                    && Objects.equals(gradeMode, that.gradeMode)
                    && Objects.equals(profilePts, that.profilePts)
                    && Arrays.equals(nodeCumS, that.nodeCumS)
                    && Arrays.equals(nodeTrackYs, that.nodeTrackYs);
        }

        @Override
        public int hashCode() {
            int result = Objects.hash(minY, maxY, slopedEdgeCount, maxGradePct, levelTargetY, gradeMode, profilePts, totalLen);
            result = 31 * result + Arrays.hashCode(nodeCumS);
            result = 31 * result + Arrays.hashCode(nodeTrackYs);
            return result;
        }

        @Override
        public String toString() {
            return "Info[minY=" + minY
                    + ", maxY=" + maxY
                    + ", slopedEdgeCount=" + slopedEdgeCount
                    + ", maxGradePct=" + maxGradePct
                    + ", levelTargetY=" + levelTargetY
                    + ", gradeMode=" + gradeMode
                    + ", profilePts=" + profilePts
                    + ", nodeCumS=" + Arrays.toString(nodeCumS)
                    + ", nodeTrackYs=" + Arrays.toString(nodeTrackYs)
                    + ", totalLen=" + totalLen + "]";
        }
    }

    private final TrackMapScreen parent;
    private final IGuiAdapter gui;
    private final Info info;
    private IScreenHost host;
    private IFont font;
    private int width;
    private int height;
    private int cardX0, cardY0, cardW, cardH;

    public ElevationWarningScreen(TrackMapScreen parent, Info info) {
        this.parent = parent;
        this.gui = parent.gui();
        this.info = info;
    }

    @Override
    public String getTitle() {
        return "Confirm Build";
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
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        // Rendered directly over the live Track Studio screen in render().
    }

    @Override
    public void init(IScreenHost host, int width, int height) {
        this.host = host;
        this.font = host.font();
        StudioGuiScale.applyForScreen(host);
        this.width = host.width();
        this.height = host.height();
        if (parent.width() != this.width || parent.height() != this.height) {
            parent.resize(this.width, this.height);
        }
        cardW = 356;
        cardH = 192;
        cardX0 = (this.width - cardW) / 2;
        cardY0 = (this.height - cardH) / 2;

        int btnY = cardY0 + cardH - 27;
        int gap = 6;
        String levelLabel = String.format("Level Y %.0f", info.levelTargetY());
        int wBuild = Math.max(92, this.font.width("Confirm Build") + 16);
        int wLevel = Math.max(88, this.font.width(levelLabel) + 16);
        int wCancel = Math.max(72, this.font.width("Cancel") + 16);
        int totalW = wBuild + gap + wLevel + gap + wCancel;
        int bx = cardX0 + (cardW - totalW) / 2;

        host.addRenderableWidget(gui.createButton("Confirm Build", bx, btnY, wBuild, 19, b -> parent.executeCommitAndClose()));
        bx += wBuild + gap;
        host.addRenderableWidget(gui.createButton(levelLabel, bx, btnY, wLevel, 19, b -> parent.levelAllAndReturn(info.levelTargetY())));
        bx += wLevel + gap;
        host.addRenderableWidget(gui.createButton("Cancel", bx, btnY, wCancel, 19, b -> gui.setScreen(parent)));
    }

    @Override
    public void render(IGraphicsContext gg, int mouseX, int mouseY, float partialTick) {
        // Draw live Track Studio underneath, then dim and raise modal layer above it
        parent.render(gg, -1000, -1000, partialTick);
        gg.flush();
        gg.pushPose();
        gg.translate(0, 0, 200.0f);
        gg.fill(0, 0, this.width, this.height, 0x99080B10);

        StudioGuiChrome.drawMcPanel(gg, cardX0, cardY0, cardW, cardH);

        // Header
        gg.drawString(this.font, "CONFIRM BUILD", cardX0 + 8, cardY0 + 9, 0xFF55FFFF, false);
        String summary = String.format("Y %.0f → %.0f · %.1f%%", info.minY(), info.maxY(), info.maxGradePct());
        int sumCol = info.maxGradePct() > 4.5 ? 0xFFFF6666 : (info.maxGradePct() > 2.5 ? 0xFFFFB84D : 0xFF88FFAA);
        gg.drawString(this.font, summary, cardX0 + cardW - 8 - this.font.width(summary), cardY0 + 9, sumCol, false);
        StudioGuiChrome.drawMcDividerH(gg, cardX0 + 8, cardY0 + 22, cardX0 + cardW - 8);

        // Height-map profile graph
        int plotX0 = cardX0 + 36;
        int plotY0 = cardY0 + 30;
        int plotW = cardW - 44;
        int plotH = 92;
        StudioGuiChrome.drawMcSlot(gg, plotX0 - 1, plotY0 - 1, plotW + 2, plotH + 2);
        drawConfirmationProfile(gg, plotX0, plotY0, plotW, plotH);

        // Simple confirmation prompt
        String prompt = info.gradeMode() != TrackGraphSession.GradeMode.OFF
                ? "Build with this elevation? (" + info.gradeMode().label + " will cut/fill terrain)"
                : "Build track with this elevation profile?";
        int pCol = info.gradeMode() != TrackGraphSession.GradeMode.OFF ? 0xFFFFB84D : 0xFFD0D8E0;
        int cx = cardX0 + cardW / 2;
        gg.drawString(this.font, prompt, cx - this.font.width(prompt) / 2, cardY0 + 134, pCol, false);

        StudioGuiChrome.drawMcDividerH(gg, cardX0 + 8, cardY0 + cardH - 34, cardX0 + cardW - 8);

        host.renderWidgets(gg, mouseX, mouseY, partialTick);
        gg.popPose();
    }

    private void drawConfirmationProfile(IGraphicsContext gg, int plotX0, int plotY0, int plotW, int plotH) {
        List<IVec3d> pts = info.profilePts();
        int n = pts != null ? pts.size() : 0;
        if (n < 2) {
            return;
        }
        double[] cumLen = new double[n];
        double totalLen = 0.0;
        for (int i = 1; i < n; i++) {
            IVec3d a = pts.get(i - 1);
            IVec3d b = pts.get(i);
            totalLen += Math.hypot(b.x() - a.x(), b.z() - a.z());
            cumLen[i] = totalLen;
        }
        if (totalLen < 1e-3) {
            totalLen = Math.max(1.0, info.totalLen());
        }

        MapRegionCache regionCache = MapRegionCache.get();
        int samples = 72;
        double[] trackYs = new double[samples];
        double[] groundYs = new double[samples];
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        int seg = 0;
        for (int i = 0; i < samples; i++) {
            double targetS = (totalLen * i) / (samples - 1);
            while (seg < n - 2 && cumLen[seg + 1] < targetS) {
                seg++;
            }
            double s0 = cumLen[seg];
            double s1 = cumLen[seg + 1];
            double f = (s1 - s0 > 1e-6) ? Math.max(0.0, Math.min(1.0, (targetS - s0) / (s1 - s0))) : 0.0;
            IVec3d a = pts.get(seg);
            IVec3d b = pts.get(seg + 1);
            double px = a.x() + (b.x() - a.x()) * f;
            double py = a.y() + (b.y() - a.y()) * f;
            double pz = a.z() + (b.z() - a.z()) * f;
            double gy = regionCache.getTrackY((int) Math.floor(px), (int) Math.floor(pz), py);
            trackYs[i] = py;
            groundYs[i] = gy;
            minY = Math.min(minY, Math.min(py, gy));
            maxY = Math.max(maxY, Math.max(py, gy));
        }

        double lo = Math.floor(minY - 2.0);
        double hi = Math.ceil(maxY + 3.0);
        if (hi - lo < 8.0) {
            double mid = (lo + hi) * 0.5;
            lo = Math.floor(mid - 4.0);
            hi = Math.ceil(mid + 4.0);
        }
        double spanY = Math.max(1.0, hi - lo);
        int baseBottom = plotY0 + plotH;

        // Y-axis gridlines & tick labels
        int tickStep = spanY <= 12.0 ? 2 : (spanY <= 30.0 ? 5 : (spanY <= 60.0 ? 10 : 20));
        int firstTick = (int) Math.ceil(lo / tickStep) * tickStep;
        int lastTickY = Integer.MIN_VALUE;
        for (int ty = firstTick; ty <= (int) Math.floor(hi); ty += tickStep) {
            int gy = baseBottom - (int) Math.round(((ty - lo) / spanY) * plotH);
            if (gy < plotY0 || gy > baseBottom) {
                continue;
            }
            gg.fill(plotX0, gy, plotX0 + plotW, gy + 1, 0x26FFFFFF);
            if (Math.abs(gy - lastTickY) >= 10) {
                String lbl = String.valueOf(ty);
                int tw = this.font.width(lbl);
                int ly = Math.max(plotY0 - 1, Math.min(baseBottom - 7, gy - 3));
                gg.drawString(this.font, lbl, plotX0 - tw - 3, ly, 0xFFAAAAAA, false);
                lastTickY = gy;
            }
        }

        // Terrain, CUT (red), FILL (blue), ground line, and yellow track line
        int prevTPix = -1;
        int prevGPix = -1;
        for (int i = 0; i < samples; i++) {
            int sx0 = plotX0 + (i * plotW) / samples;
            int sx1 = Math.max(sx0 + 1, plotX0 + ((i + 1) * plotW) / samples);
            int gPix = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((groundYs[i] - lo) / spanY) * plotH)));
            int tPix = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((trackYs[i] - lo) / spanY) * plotH)));

            gg.fill(sx0, gPix, sx1, baseBottom, 0xFF2E542E);
            if (gPix < tPix) {
                gg.fill(sx0, gPix, sx1, tPix, 0xAAEE4433);
            } else if (tPix < gPix) {
                gg.fill(sx0, tPix, sx1, gPix, 0x993388FF);
            }
            gg.fill(sx0, gPix, sx1, Math.min(baseBottom, gPix + 1), 0xFF66BB66);
            if (prevGPix >= 0 && Math.abs(gPix - prevGPix) > 1) {
                gg.fill(sx0, Math.min(prevGPix, gPix), sx0 + 1, Math.max(prevGPix, gPix), 0xFF66BB66);
            }
            gg.fill(sx0, Math.max(plotY0, tPix - 1), sx1, Math.min(baseBottom, tPix + 1), 0xFFFFEE55);
            if (prevTPix >= 0 && Math.abs(tPix - prevTPix) > 1) {
                gg.fill(sx0, Math.min(prevTPix, tPix), sx0 + 1, Math.max(prevTPix, tPix), 0xFFFFEE55);
            }
            prevGPix = gPix;
            prevTPix = tPix;
        }

        // Station markers along the confirmed chain
        double[] cumS = info.nodeCumS();
        double[] nodeYs = info.nodeTrackYs();
        double chainLen = Math.max(1.0, info.totalLen());
        if (cumS != null && nodeYs != null) {
            for (int i = 0; i < Math.min(cumS.length, nodeYs.length); i++) {
                int sx = Math.max(plotX0, Math.min(plotX0 + plotW, plotX0 + (int) Math.round((cumS[i] / chainLen) * plotW)));
                int sy = Math.max(plotY0, Math.min(baseBottom, baseBottom - (int) Math.round(((nodeYs[i] - lo) / spanY) * plotH)));
                for (int dy = plotY0; dy < baseBottom; dy += 4) {
                    gg.fill(sx, dy, sx + 1, Math.min(baseBottom, dy + 2), 0x44FFFFFF);
                }
                gg.fill(sx - 3, sy - 3, sx + 4, sy + 4, 0xFF000000);
                gg.fill(sx - 2, sy - 2, sx + 3, sy + 3, 0xFF1AD9FF);
                gg.fill(sx, sy, sx + 1, sy + 1, 0xFFFFFFFF);
            }
        }

        // Compact top-right CUT / FILL legend pill inside plot
        int lx = plotX0 + plotW - 58;
        int ly = plotY0 + 3;
        gg.fill(lx - 2, ly - 1, plotX0 + plotW - 2, ly + 9, 0xAA10141A);
        gg.fill(lx, ly + 1, lx + 5, ly + 6, 0xFFEE4433);
        gg.drawString(this.font, "CUT", lx + 7, ly, 0xFFFF9988, false);
        int lx2 = lx + 28;
        gg.fill(lx2, ly + 1, lx2 + 5, ly + 6, 0xFF3388FF);
        gg.drawString(this.font, "FILL", lx2 + 7, ly, 0xFF88CCFF, false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        return host != null && host.superMouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return host != null && host.superMouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return host != null && host.superMouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return host != null && host.superMouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GuiKey.KEY_ESCAPE) {
            gui.setScreen(parent);
            return true;
        }
        // Deliberately do NOT confirm on Enter so double-tapping Enter cannot bypass confirmation.
        return host.superKeyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        return host != null && host.superKeyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char codePoint, int modifiers) {
        return host != null && host.superCharTyped(codePoint, modifiers);
    }

    @Override
    public void onClose() {
        gui.setScreen(parent);
    }
}
