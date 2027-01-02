package irstudio.core.editor.map.elevation;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.MapGeometryCache;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackEdge;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public final class ElevationProfileRenderer {
    private final IMathAdapter math;
    private final MapCamera camera;
    private final MapGeometryCache geomCache;
    private final ElevationProfileModel m;

    public ElevationProfileRenderer(IMathAdapter math, MapCamera camera, MapGeometryCache geomCache, ElevationProfileModel model) {
        this.math = math;
        this.camera = camera;
        this.geomCache = geomCache;
        this.m = model;
    }

    public void buildAndDraw(
            IGraphicsContext gg,
            IFont font,
            int screenWidth,
            int mapTop,
            int mapBottom,
            int mouseX,
            int mouseY,
            TrackGraphSession session,
            List<IVec3d> previewPts,
            MapRegionCache regionCache,
            TrackEdge hoveredEdge,
            boolean showDimensions,
            int rulerSize
    ) {
        List<Integer> chainIds = Collections.emptyList();
        boolean interactive = false;

        if (m.profDraggingNodeId != null && m.profActiveNodeIds.size() >= 2) {
            List<Integer> kept = new ArrayList<>(m.profActiveNodeIds.size());
            for (int id : m.profActiveNodeIds) {
                if (session.getNode(id) != null) {
                    kept.add(id);
                }
            }
            if (kept.size() >= 2) {
                chainIds = kept;
                interactive = true;
            }
        }

        if (chainIds.isEmpty() && previewPts != null && previewPts.size() >= 2) {
            interactive = false;
        } else if (chainIds.isEmpty() && session.getSelectedCount() > 0) {
            Integer seed = session.getSelectedNodeId();
            if (seed == null || session.getNode(seed) == null) {
                for (int id : session.getSelectedNodeIds()) {
                    if (session.getNode(id) != null) {
                        seed = id;
                        break;
                    }
                }
            }
            if (seed != null) {
                List<Integer> traced = ElevationProfileModel.traceProfileChain(
                        session,
                        seed,
                        session.hasMultiSelection() ? session.getSelectedNodeIds() : null
                );
                if (traced.size() < 2 && session.hasMultiSelection()) {
                    traced = ElevationProfileModel.traceProfileChain(session, seed, null);
                }
                if (traced.size() >= 2) {
                    // Preserve orientation if editing the exact same node set; otherwise deterministic low->high ID order
                    boolean sameSet = m.profActiveNodeIds.size() == traced.size()
                            && new HashSet<>(m.profActiveNodeIds).equals(new HashSet<>(traced));
                    if (sameSet) {
                        chainIds = new ArrayList<>(m.profActiveNodeIds);
                    } else {
                        if (traced.get(0) > traced.get(traced.size() - 1)) {
                            Collections.reverse(traced);
                        }
                        chainIds = traced;
                    }
                    interactive = true;
                }
            }
        } else if (chainIds.isEmpty() && hoveredEdge != null) {
            int lo = Math.min(hoveredEdge.nodeAId, hoveredEdge.nodeBId);
            int hi = Math.max(hoveredEdge.nodeAId, hoveredEdge.nodeBId);
            if (session.getNode(lo) != null && session.getNode(hi) != null) {
                chainIds = Collections.unmodifiableList(Arrays.asList(lo, hi));
                interactive = true;
            }
        }

        List<IVec3d> fullPts;
        double[] nodeCumS = null;
        if (interactive && chainIds.size() >= 2) {
            fullPts = new ArrayList<>();
            nodeCumS = new double[chainIds.size()];
            double runningS = 0.0;
            for (int i = 0; i < chainIds.size() - 1; i++) {
                List<IVec3d> segPts = geomCache.getEdgePointsOrdered(session, chainIds.get(i), chainIds.get(i + 1));
                if (segPts.size() < 2) {
                    nodeCumS[i + 1] = runningS;
                    continue;
                }
                int startIdx = fullPts.isEmpty() ? 0 : 1;
                if (fullPts.isEmpty()) {
                    nodeCumS[i] = 0.0;
                }
                for (int j = startIdx; j < segPts.size(); j++) {
                    IVec3d p = segPts.get(j);
                    if (!fullPts.isEmpty()) {
                        IVec3d last = fullPts.get(fullPts.size() - 1);
                        runningS += Math.hypot(p.x() - last.x(), p.z() - last.z());
                    }
                    fullPts.add(p);
                }
                nodeCumS[i + 1] = runningS;
            }
            m.profActiveNodeIds = chainIds;
        } else if (previewPts != null && previewPts.size() >= 2) {
            fullPts = previewPts;
            m.profActiveNodeIds = Collections.emptyList();
        } else {
            m.clear();
            return;
        }

        int n = fullPts.size();
        if (n < 2) {
            m.profileVisible = false;
            return;
        }
        double[] cumLen = new double[n];
        double totalLen = 0.0;
        for (int i = 1; i < n; i++) {
            IVec3d a = fullPts.get(i - 1);
            IVec3d b = fullPts.get(i);
            totalLen += Math.hypot(b.x() - a.x(), b.z() - a.z());
            cumLen[i] = totalLen;
        }
        if (totalLen < 1.0) {
            m.profileVisible = false;
            return;
        }

        int leftMargin = showDimensions ? rulerSize + 6 : 8;
        int w = Math.min(340, Math.max(248, (screenWidth - leftMargin - 20) / 3));
        int h = 94;
        int maxAllowedH = Math.max(64, mapBottom - mapTop - 14);
        h = Math.min(h, maxAllowedH);
        int x0 = leftMargin;
        int y0 = mapBottom - h - 6;

        m.profX0 = x0;
        m.profY0 = y0;
        m.profW = w;
        m.profH = h;
        m.profPlotX0 = x0 + 32;
        m.profPlotY0 = y0 + 21;
        m.profPlotW = Math.max(40, w - 38);
        m.profPlotH = Math.max(28, h - 27);
        m.profTotalLen = totalLen;
        m.profInteractive = interactive;
        m.profileVisible = true;

        int samples = 64;
        double[] trackYs = new double[samples];
        double[] groundYs = new double[samples];
        List<IVec3d> sampleWorlds = new ArrayList<>(samples);
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        double maxCut = 0.0;
        double maxFill = 0.0;

        int seg = 0;
        for (int i = 0; i < samples; i++) {
            double targetS = (totalLen * i) / (samples - 1);
            while (seg < n - 2 && cumLen[seg + 1] < targetS) {
                seg++;
            }
            double s0 = cumLen[seg];
            double s1 = cumLen[seg + 1];
            double f = (s1 - s0 > 1e-6) ? Math.max(0.0, Math.min(1.0, (targetS - s0) / (s1 - s0))) : 0.0;
            IVec3d a = fullPts.get(seg);
            IVec3d b = fullPts.get(seg + 1);
            double px = a.x() + (b.x() - a.x()) * f;
            double py = a.y() + (b.y() - a.y()) * f;
            double pz = a.z() + (b.z() - a.z()) * f;

            double gy = regionCache.getTrackY((int) Math.floor(px), (int) Math.floor(pz), py);
            trackYs[i] = py;
            groundYs[i] = gy;
            sampleWorlds.add(math.vec3d(px, py, pz));

            minY = Math.min(minY, Math.min(py, gy));
            maxY = Math.max(maxY, Math.max(py, gy));
            double diff = gy - py;
            if (diff > maxCut) maxCut = diff;
            if (-diff > maxFill) maxFill = -diff;
        }
        m.profSamplesWorld = sampleWorlds;

        double maxGradePct = 0.0;
        if (interactive && nodeCumS != null) {
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                if (tn != null) {
                    double gy = regionCache.getTrackY((int) Math.floor(tn.pos.x()), (int) Math.floor(tn.pos.z()), tn.pos.y());
                    minY = Math.min(minY, Math.min(tn.pos.y(), gy));
                    maxY = Math.max(maxY, Math.max(tn.pos.y(), gy));
                }
                if (i < chainIds.size() - 1) {
                    TrackNode na = session.getNode(chainIds.get(i));
                    TrackNode nb = session.getNode(chainIds.get(i + 1));
                    double segLen = nodeCumS[i + 1] - nodeCumS[i];
                    if (na != null && nb != null && segLen >= 0.5) {
                        double g = Math.abs(((nb.pos.y() - na.pos.y()) / segLen) * 100.0);
                        if (g > maxGradePct) {
                            maxGradePct = g;
                        }
                    }
                }
            }
        } else {
            maxGradePct = Math.abs(((fullPts.get(n - 1).y() - fullPts.get(0).y()) / totalLen) * 100.0);
        }

        if (m.profDraggingNodeId != null) {
            m.profMinY = m.profDragMinY;
            m.profMaxY = m.profDragMaxY;
        } else {
            double lo = Math.floor(minY - 2.0);
            double hi = Math.ceil(maxY + 3.0);
            if (hi - lo < 8.0) {
                double mid = (lo + hi) * 0.5;
                lo = Math.floor(mid - 4.0);
                hi = Math.ceil(mid + 4.0);
            }
            m.profMinY = lo;
            m.profMaxY = hi;
        }
        double spanY = Math.max(1.0, m.profMaxY - m.profMinY);

        // Compute interactive node handle screen positions
        List<ElevationProfileModel.ProfileNodeMarker> markers = new ArrayList<>();
        if (interactive && nodeCumS != null) {
            for (int i = 0; i < chainIds.size(); i++) {
                TrackNode tn = session.getNode(chainIds.get(i));
                if (tn == null) {
                    continue;
                }
                double gy = regionCache.getTrackY((int) Math.floor(tn.pos.x()), (int) Math.floor(tn.pos.z()), tn.pos.y());
                int sx = m.profPlotX0 + (int) Math.round((nodeCumS[i] / totalLen) * m.profPlotW);
                int sy = m.profPlotY0 + m.profPlotH - (int) Math.round(((tn.pos.y() - m.profMinY) / spanY) * m.profPlotH);
                sx = Math.max(m.profPlotX0, Math.min(m.profPlotX0 + m.profPlotW, sx));
                sy = Math.max(m.profPlotY0, Math.min(m.profPlotY0 + m.profPlotH, sy));
                markers.add(new ElevationProfileModel.ProfileNodeMarker(
                        tn.id,
                        nodeCumS[i],
                        tn.pos.y(),
                        gy,
                        tn.pos.x(),
                        tn.pos.z(),
                        tn.kind,
                        session.isNodeSelected(tn.id),
                        sx,
                        sy
                ));
            }
        }
        m.profNodes = markers;

        // Update hover cross-highlight state BEFORE drawing the profile panel
        m.profHoveredNodeId = null;
        m.profHoverWorldPos = null;
        if (m.profDraggingNodeId != null) {
            m.profHoveredNodeId = m.profDraggingNodeId;
        } else if (StudioGuiChrome.isInsideRect(mouseX, mouseY, m.profX0, m.profY0, m.profW, m.profH)) {
            ElevationProfileModel.ProfileNodeMarker bestHover = null;
            double bestD = 10.0;
            for (ElevationProfileModel.ProfileNodeMarker mk : markers) {
                double d = Math.hypot(mouseX - mk.screenX(), mouseY - mk.screenY());
                if (d <= bestD) {
                    bestD = d;
                    bestHover = mk;
                }
            }
            if (bestHover != null) {
                m.profHoveredNodeId = bestHover.nodeId();
            } else if (mouseX >= m.profPlotX0 && mouseX <= m.profPlotX0 + m.profPlotW
                    && mouseY >= m.profPlotY0 && mouseY <= m.profPlotY0 + m.profPlotH
                    && !sampleWorlds.isEmpty()) {
                double frac = Math.max(0.0, Math.min(1.0, (mouseX - m.profPlotX0) / (double) Math.max(1, m.profPlotW)));
                int idx = Math.max(0, Math.min(sampleWorlds.size() - 1, (int) Math.round(frac * (sampleWorlds.size() - 1))));
                m.profHoverWorldPos = sampleWorlds.get(idx);
            }
        }

        // Cross-highlight hovered/dragged profile node or terrain station on the 2D map
        if (m.profHoveredNodeId != null) {
            TrackNode hn = session.getNode(m.profHoveredNodeId);
            if (hn != null) {
                int mxMap = (int) Math.round(camera.worldToScreenX(hn.pos.x(), hn.pos.z()));
                int myMap = (int) Math.round(camera.worldToScreenY(hn.pos.x(), hn.pos.z()));
                int r = 9;
                int ringCol = m.profDraggingNodeId != null ? 0xFFFFEE55 : 0xFF55FFFF;
                gg.fill(mxMap - r, myMap - r, mxMap + r + 1, myMap - r + 1, ringCol);
                gg.fill(mxMap - r, myMap + r, mxMap + r + 1, myMap + r + 1, ringCol);
                gg.fill(mxMap - r, myMap - r, mxMap - r + 1, myMap + r + 1, ringCol);
                gg.fill(mxMap + r, myMap - r, mxMap + r + 1, myMap + r + 1, ringCol);
                String lbl = String.format("#%d Y:%.1f", hn.id, hn.pos.y());
                int tw = font.width(lbl);
                int lx = mxMap + r + 4;
                int ly = myMap - 5;
                gg.fill(lx - 2, ly - 1, lx + tw + 2, ly + 9, 0xCC10141A);
                gg.drawString(font, lbl, lx, ly, ringCol, false);
            }
        } else if (m.profHoverWorldPos != null) {
            int mxMap = (int) Math.round(camera.worldToScreenX(m.profHoverWorldPos.x(), m.profHoverWorldPos.z()));
            int myMap = (int) Math.round(camera.worldToScreenY(m.profHoverWorldPos.x(), m.profHoverWorldPos.z()));
            gg.fill(mxMap - 4, myMap, mxMap + 5, myMap + 1, 0xFFFFEE55);
            gg.fill(mxMap, myMap - 4, mxMap + 1, myMap + 5, 0xFFFFEE55);
            gg.fill(mxMap - 1, myMap - 1, mxMap + 2, myMap + 2, 0xFF000000);
            gg.fill(mxMap, myMap, mxMap + 1, myMap + 1, 0xFFFFFFFF);
        }

        // Draw Minecraft-styled Elevation Profile Panel
        StudioGuiChrome.drawMcPanel(gg, x0, y0, w, h);
        StudioGuiChrome.drawMcSlot(gg, m.profPlotX0 - 1, m.profPlotY0 - 1, m.profPlotW + 2, m.profPlotH + 2);

        // Right-aligned header micro-buttons
        List<ElevationProfileModel.ProfileBtn> buttons = new ArrayList<>();
        int bx = x0 + w - 5;
        int by = y0 + 4;
        int bh = 13;

        if (interactive) {
            if (markers.size() >= 3) {
                int bw = font.width("Smooth") + 6;
                bx -= bw;
                buttons.add(new ElevationProfileModel.ProfileBtn(bx, by, bw, bh, "smooth", "Smooth"));
                bx -= 2;
            }
            int surfW = font.width("Surf") + 6;
            bx -= surfW;
            buttons.add(new ElevationProfileModel.ProfileBtn(bx, by, surfW, bh, "surf", "Surf"));
            int flatW = font.width("Flat") + 6;
            bx -= flatW + 2;
            buttons.add(new ElevationProfileModel.ProfileBtn(bx, by, flatW, bh, "flat", "Flat"));
        }
        m.profButtons = buttons;

        for (ElevationProfileModel.ProfileBtn btn : buttons) {
            boolean hovered = StudioGuiChrome.isInsideRect(mouseX, mouseY, btn.x0(), btn.y0(), btn.w(), btn.h());
            int bg = hovered ? 0xFF5A6578 : 0xFF3E3E3E;
            int hi = hovered ? 0xFF9FB2CC : 0xFF757575;
            int lo = hovered ? 0xFF283040 : 0xFF1E1E1E;
            gg.fill(btn.x0(), btn.y0(), btn.x0() + btn.w(), btn.y0() + btn.h(), bg);
            gg.fill(btn.x0(), btn.y0(), btn.x0() + btn.w(), btn.y0() + 1, hi);
            gg.fill(btn.x0(), btn.y0(), btn.x0() + 1, btn.y0() + btn.h(), hi);
            gg.fill(btn.x0(), btn.y0() + btn.h() - 1, btn.x0() + btn.w(), btn.y0() + btn.h(), lo);
            gg.fill(btn.x0() + btn.w() - 1, btn.y0(), btn.x0() + btn.w(), btn.y0() + btn.h(), lo);
            int tw = font.width(btn.label());
            gg.drawString(font, btn.label(), btn.x0() + (btn.w() - tw) / 2, btn.y0() + 3, 0xFFEFEFEF, false);
        }

        // Left-aligned header title (never overlaps buttons)
        int maxTitleW = Math.max(40, bx - (x0 + 6) - 4);
        String title = interactive
                ? String.format("HEIGHT · %dn · %.0fm · MAX %.1f%%", markers.size(), totalLen, maxGradePct)
                : String.format("PREVIEW · CUT:+%.0f FILL:-%.0f %.1f%%", maxCut, maxFill, maxGradePct);
        if (font.width(title) > maxTitleW) {
            title = interactive
                    ? String.format("Y · %dn · %.0fm · %.1f%%", markers.size(), totalLen, maxGradePct)
                    : String.format("CUT:+%.0f FILL:-%.0f", maxCut, maxFill);
        }
        if (font.width(title) > maxTitleW) {
            title = interactive ? String.format("%dn · %.0fm", markers.size(), totalLen) : "PREVIEW";
        }
        gg.drawString(font, title, x0 + 6, y0 + 6, interactive ? 0xFF55FFFF : 0xFFFFEE55, false);

        // Horizontal Y-axis gridlines & labels
        int tickStep = spanY <= 12.0 ? 2 : (spanY <= 30.0 ? 5 : (spanY <= 60.0 ? 10 : 20));
        int firstTick = (int) Math.ceil(m.profMinY / tickStep) * tickStep;
        int lastTickY = Integer.MIN_VALUE;
        for (int ty = firstTick; ty <= (int) Math.floor(m.profMaxY); ty += tickStep) {
            int gy = m.profPlotY0 + m.profPlotH - (int) Math.round(((ty - m.profMinY) / spanY) * m.profPlotH);
            if (gy < m.profPlotY0 || gy > m.profPlotY0 + m.profPlotH) {
                continue;
            }
            gg.fill(m.profPlotX0, gy, m.profPlotX0 + m.profPlotW, gy + 1, 0x26FFFFFF);
            if (Math.abs(gy - lastTickY) >= 10) {
                String lbl = String.valueOf(ty);
                int tw = font.width(lbl);
                int labelY = Math.max(m.profPlotY0 - 1, Math.min(m.profPlotY0 + m.profPlotH - 7, gy - 3));
                gg.drawString(font, lbl, m.profPlotX0 - tw - 3, labelY, 0xFFAAAAAA, false);
                lastTickY = gy;
            }
        }

        // Terrain cross-section, CUT (red), FILL (blue), ground line, and track curve
        int baseBottom = m.profPlotY0 + m.profPlotH;
        int prevTPix = -1;
        int prevGPix = -1;
        for (int i = 0; i < samples; i++) {
            int sx0 = m.profPlotX0 + (i * m.profPlotW) / samples;
            int sx1 = Math.max(sx0 + 1, m.profPlotX0 + ((i + 1) * m.profPlotW) / samples);
            int gPix = baseBottom - (int) Math.round(((groundYs[i] - m.profMinY) / spanY) * m.profPlotH);
            int tPix = baseBottom - (int) Math.round(((trackYs[i] - m.profMinY) / spanY) * m.profPlotH);
            gPix = Math.max(m.profPlotY0, Math.min(baseBottom, gPix));
            tPix = Math.max(m.profPlotY0, Math.min(baseBottom, tPix));

            // Natural terrain fill
            gg.fill(sx0, gPix, sx1, baseBottom, 0xFF2E542E);
            if (gPix < tPix) {
                // Ground above track -> CUT (red)
                gg.fill(sx0, gPix, sx1, tPix, 0xAAEE4433);
            } else if (tPix < gPix) {
                // Ground below track -> FILL (blue)
                gg.fill(sx0, tPix, sx1, gPix, 0x993388FF);
            }
            // Ground top line
            gg.fill(sx0, gPix, sx1, Math.min(baseBottom, gPix + 1), 0xFF66BB66);
            if (prevGPix >= 0 && Math.abs(gPix - prevGPix) > 1) {
                int loY = Math.min(prevGPix, gPix);
                int hiY = Math.max(prevGPix, gPix);
                gg.fill(sx0, loY, sx0 + 1, hiY, 0xFF66BB66);
            }
            // Track grade line
            gg.fill(sx0, Math.max(m.profPlotY0, tPix - 1), sx1, Math.min(baseBottom, tPix + 1), 0xFFFFEE55);
            if (prevTPix >= 0 && Math.abs(tPix - prevTPix) > 1) {
                int loY = Math.min(prevTPix, tPix);
                int hiY = Math.max(prevTPix, tPix);
                gg.fill(sx0, loY, sx0 + 1, hiY, 0xFFFFEE55);
            }
            prevGPix = gPix;
            prevTPix = tPix;
        }

        // Station dashed vertical lines & per-segment grade labels
        for (int i = 0; i < markers.size(); i++) {
            ElevationProfileModel.ProfileNodeMarker mk = markers.get(i);
            for (int sy = m.profPlotY0; sy < baseBottom; sy += 4) {
                gg.fill(mk.screenX(), sy, mk.screenX() + 1, Math.min(baseBottom, sy + 2), 0x44FFFFFF);
            }
            if (i < markers.size() - 1) {
                ElevationProfileModel.ProfileNodeMarker next = markers.get(i + 1);
                int gapPx = next.screenX() - mk.screenX();
                double segLen = next.s() - mk.s();
                if (gapPx >= 30 && segLen >= 0.5) {
                    double gPct = ((next.trackY() - mk.trackY()) / segLen) * 100.0;
                    String gStr = String.format("%+.1f%%", gPct);
                    int gCol = Math.abs(gPct) > 4.5 ? 0xFFFF6666 : (Math.abs(gPct) > 2.5 ? 0xFFFFB84D : 0xFF99FF99);
                    int gw = font.width(gStr);
                    int gx = (mk.screenX() + next.screenX() - gw) / 2;
                    int gy = m.profPlotY0 + 2;
                    gg.fill(gx - 1, gy - 1, gx + gw + 1, gy + 8, 0xAA10141A);
                    gg.drawString(font, gStr, gx, gy, gCol, false);
                }
            }
        }

        // Draggable Node Handles
        ElevationProfileModel.ProfileNodeMarker activeReadout = null;
        for (ElevationProfileModel.ProfileNodeMarker mk : markers) {
            boolean isDrag = (m.profDraggingNodeId != null && m.profDraggingNodeId == mk.nodeId());
            boolean isHov = (m.profHoveredNodeId != null && m.profHoveredNodeId == mk.nodeId());
            if (isDrag || isHov) {
                activeReadout = mk;
            }
            int half = (isDrag || isHov) ? 5 : 4;
            int col = mk.selected() ? 0xFF1AD9FF : (mk.kind() == TrackNode.NodeKind.SWITCH_ROOT ? 0xFFFF44CC : 0xFFFFEE55);
            if (isDrag || isHov) {
                gg.fill(mk.screenX() - half - 1, mk.screenY() - half - 1, mk.screenX() + half + 2, mk.screenY() + half + 2, 0xFFFFFFFF);
            }
            gg.fill(mk.screenX() - half, mk.screenY() - half, mk.screenX() + half + 1, mk.screenY() + half + 1, 0xFF000000);
            gg.fill(mk.screenX() - half + 1, mk.screenY() - half + 1, mk.screenX() + half, mk.screenY() + half, col);
            gg.fill(mk.screenX(), mk.screenY(), mk.screenX() + 1, mk.screenY() + 1, 0xFFFFFFFF);
        }

        // Live node readout pill & hint
        if (activeReadout != null) {
            double delta = activeReadout.trackY() - activeReadout.groundY();
            String tag;
            if ((m.profDraggingNodeId != null && m.profDraggingNodeId == activeReadout.nodeId() && m.profDragSnappedGround)
                    || Math.abs(delta) < 0.05) {
                tag = "[GROUND]";
            } else if (delta > 0.0) {
                tag = String.format("(+%.1fm FILL)", delta);
            } else {
                tag = String.format("(%.1fm CUT)", delta);
            }
            String pill = String.format("#%d Y:%.1f %s", activeReadout.nodeId(), activeReadout.trackY(), tag);
            int pw = font.width(pill);
            int px = Math.max(m.profPlotX0 + 2, Math.min(m.profPlotX0 + m.profPlotW - pw - 4, activeReadout.screenX() - pw / 2));
            int py = activeReadout.screenY() - 16;
            if (py < m.profPlotY0 + 2) {
                py = Math.min(baseBottom - 10, activeReadout.screenY() + 8);
            }
            gg.fill(px - 2, py - 1, px + pw + 2, py + 9, 0xDD10141A);
            gg.drawString(font, pill, px, py, 0xFFFFEE55, false);
        }
    }
}
