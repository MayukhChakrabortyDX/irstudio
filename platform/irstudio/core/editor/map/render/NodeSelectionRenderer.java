package irstudio.core.editor.map.render;

import irstudio.core.editor.map.MapCamera;
import irstudio.core.editor.map.math.TrackSnapEngine;

import irstudio.core.adapters.gui.IFont;
import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.adapters.graphics.IGraphicsContext;
import irstudio.core.adapters.math.IMathAdapter;
import irstudio.core.adapters.math.IVec3d;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

public final class NodeSelectionRenderer {
    private static final int COLOR_NODE_NORMAL = 0xFF33E655;
    private static final int COLOR_NODE_SELECTED = 0xFF1AD9FF;
    private static final int COLOR_NODE_DRAG = 0xFFFFE61A;
    private static final int COLOR_NODE_SWITCH = 0xFFFF40D9;
    private static final int COLOR_HANDLE = 0xFFFFAA22;

    private final IMathAdapter math;
    private final IGuiAdapter gui;
    private final MapCamera camera;
    private final MapDraw2D draw2d;
    private final SnapOverlayRenderer snapOverlayRenderer;

    public boolean hasSelBoxBounds = false;
    public int selBoxX0, selBoxY0, selBoxX1, selBoxY1;
    public double selRawMinSX, selRawMaxSX, selRawMinSY, selRawMaxSY;
    public int hoveredScaleCorner = -1;

    public NodeSelectionRenderer(IMathAdapter math, IGuiAdapter gui, MapCamera camera, MapDraw2D draw2d, SnapOverlayRenderer snapOverlayRenderer) {
        this.math = math;
        this.gui = gui;
        this.camera = camera;
        this.draw2d = draw2d;
        this.snapOverlayRenderer = snapOverlayRenderer;
    }

    public int hitTestScaleCorner(double mx, double my, boolean isSelectMode) {
        if (!hasSelBoxBounds || !isSelectMode) {
            return -1;
        }
        int[][] corners = {{selBoxX0, selBoxY0}, {selBoxX1, selBoxY0}, {selBoxX0, selBoxY1}, {selBoxX1, selBoxY1}};
        for (int i = 0; i < 4; i++) {
            if (Math.abs(mx - corners[i][0]) <= 8.0 && Math.abs(my - corners[i][1]) <= 8.0) {
                return i;
            }
        }
        return -1;
    }

    public void drawBezierHandles(IGraphicsContext gg, TrackGraphSession session) {
        for (TrackGraphSession.HandleHit h : session.getVisibleHandles()) {
            TrackNode anchor = session.getNode(h.isStart() ? h.edge().nodeAId : h.edge().nodeBId);
            if (anchor == null) {
                continue;
            }
            double ax = camera.worldToScreenX(anchor.pos.x(), anchor.pos.z());
            double ay = camera.worldToScreenY(anchor.pos.x(), anchor.pos.z());
            double hx = camera.worldToScreenX(h.handlePos().x(), h.handlePos().z());
            double hy = camera.worldToScreenY(h.handlePos().x(), h.handlePos().z());
            draw2d.drawLine(gg, ax, ay, hx, hy, 0xAAFFFFFF, 1);

            int ix = (int) Math.round(hx);
            int iy = (int) Math.round(hy);
            gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
            gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, COLOR_HANDLE);
            gg.fill(ix - 1, iy - 1, ix + 2, iy + 2, 0xFFFFFFFF);
        }
    }

    public void drawHandleSightRay(IGraphicsContext gg, IFont font, TrackSnapEngine.HandleGuideSnap activeHandleSnap,
                            IVec3d activeHandleOrigin, double activeHandleLen) {
        if (activeHandleSnap == null || activeHandleOrigin == null) {
            return;
        }
        if (activeHandleSnap.guideSegA() != null && activeHandleSnap.guideSegB() != null) {
            double gaX = camera.worldToScreenX(activeHandleSnap.guideSegA().x(), activeHandleSnap.guideSegA().z());
            double gaY = camera.worldToScreenY(activeHandleSnap.guideSegA().x(), activeHandleSnap.guideSegA().z());
            double gbX = camera.worldToScreenX(activeHandleSnap.guideSegB().x(), activeHandleSnap.guideSegB().z());
            double gbY = camera.worldToScreenY(activeHandleSnap.guideSegB().x(), activeHandleSnap.guideSegB().z());
            draw2d.drawLine(gg, gaX, gaY, gbX, gbY, 0xCC55FFFF, 3);
        }
        double rayHalf = Math.max(40.0, activeHandleLen * 2.0);
        IVec3d rDir = math.fromYaw(1.0, activeHandleSnap.yaw());
        IVec3d rStart = activeHandleOrigin.add(rDir.scale(-rayHalf));
        IVec3d rEnd = activeHandleOrigin.add(rDir.scale(rayHalf));
        double sx0 = camera.worldToScreenX(rStart.x(), rStart.z());
        double sy0 = camera.worldToScreenY(rStart.x(), rStart.z());
        double sx1 = camera.worldToScreenX(rEnd.x(), rEnd.z());
        double sy1 = camera.worldToScreenY(rEnd.x(), rEnd.z());
        double segLen = Math.hypot(sx1 - sx0, sy1 - sy0);
        int dashCount = Math.max(1, (int) (segLen / 8.0));
        for (int i = 0; i < dashCount; i += 2) {
            double t0 = i / (double) dashCount;
            double t1 = Math.min(1.0, (i + 1) / (double) dashCount);
            draw2d.drawLine(gg, sx0 + (sx1 - sx0) * t0, sy0 + (sy1 - sy0) * t0,
                    sx0 + (sx1 - sx0) * t1, sy0 + (sy1 - sy0) * t1, 0xDD55FFFF, 1);
        }
        IVec3d tip = activeHandleOrigin.add(rDir.scale(Math.max(4.0, activeHandleLen)));
        int tx = (int) Math.round(camera.worldToScreenX(tip.x(), tip.z())) + 8;
        int ty = (int) Math.round(camera.worldToScreenY(tip.x(), tip.z())) - 12;
        String badge = String.format("[%s · %.1f°]", activeHandleSnap.badge(), activeHandleSnap.yaw());
        int bw = font.width(badge);
        gg.fill(tx - 2, ty - 1, tx + bw + 2, ty + 9, 0xDD10141A);
        gg.drawString(font, badge, tx, ty, 0xFF55FFFF, false);
    }

    public void drawNodesAndSelection(
            IGraphicsContext gg, IFont font, TrackGraphSession session,
            double cullMinX, double cullMaxX, double cullMinZ, double cullMaxZ,
            boolean showDimensions, boolean isMulti, boolean isSelectMode, boolean overDock,
            int mouseX, int mouseY,
            boolean isBoxSelecting, double boxStartX, double boxStartY, double boxCurrX, double boxCurrY,
            int draggingScaleCorner, double scaleLastFactor, IVec3d scaleCenterWorld, IVec3d scaleCornerAnchorWorld,
            boolean isGroupDragging, IVec3d groupDragLastDelta
    ) {
        Integer selId = session.getSelectedNodeId();
        Integer dragId = session.getGrabbedNodeId();
        if (session.getSelectedCount() == 1 && selId != null) {
            TrackNode selGuide = session.getNode(selId);
            if (selGuide != null) {
                snapOverlayRenderer.drawNodeProtractorGuide(gg, font, selGuide, showDimensions);
            }
        }
        int boxMinX = (int) Math.round(Math.min(boxStartX, boxCurrX));
        int boxMaxX = (int) Math.round(Math.max(boxStartX, boxCurrX));
        int boxMinY = (int) Math.round(Math.min(boxStartY, boxCurrY));
        int boxMaxY = (int) Math.round(Math.max(boxStartY, boxCurrY));
        boolean activeMarquee = isBoxSelecting && Math.hypot(boxCurrX - boxStartX, boxCurrY - boxStartY) >= 4.0;

        for (TrackNode node : session.getNodes()) {
            if (node.pos.x() < cullMinX || node.pos.x() > cullMaxX || node.pos.z() < cullMinZ || node.pos.z() > cullMaxZ) {
                continue;
            }
            boolean isSelected = session.isNodeSelected(node.id);
            boolean isDragged = (dragId != null && dragId == node.id);
            boolean isSwitch = (node.kind == TrackNode.NodeKind.SWITCH_ROOT);

            double sx = camera.worldToScreenX(node.pos.x(), node.pos.z());
            double sy = camera.worldToScreenY(node.pos.x(), node.pos.z());
            int ix = (int) Math.round(sx);
            int iy = (int) Math.round(sy);
            boolean inMarquee = activeMarquee && sx >= boxMinX && sx <= boxMaxX && sy >= boxMinY && sy <= boxMaxY;

            int col = isDragged ? COLOR_NODE_DRAG
                    : (isSwitch ? COLOR_NODE_SWITCH
                    : (isSelected ? COLOR_NODE_SELECTED : COLOR_NODE_NORMAL));

            if (camera.pixelsPerBlock() >= 6.0) {
                IVec3d dir = math.fromYaw(Math.max(1.4, 14.0 / camera.pixelsPerBlock()), node.yaw);
                double tx = camera.worldToScreenX(node.pos.x() + dir.x(), node.pos.z() + dir.z());
                double ty = camera.worldToScreenY(node.pos.x() + dir.x(), node.pos.z() + dir.z());
                draw2d.drawLine(gg, sx, sy, tx, ty, 0xFF000000, 3);
                draw2d.drawLine(gg, sx, sy, tx, ty, isSwitch ? COLOR_NODE_SWITCH : 0xFFFFFFFF, isSwitch ? 2 : 1);
                if (isSwitch) {
                    drawSwitchChevron(gg, node, dir, tx, ty);
                }
                if (isSelected || inMarquee) {
                    gg.fill(ix - 6, iy - 6, ix + 7, iy + 7, COLOR_NODE_SELECTED);
                }
                gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, 0xFF000000);
                gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, col);
                gg.drawString(font, "#" + node.id + (isSwitch ? " SW" : ""), ix + 7, iy - 4, 0xFFFFFFFF, true);
            } else if (camera.pixelsPerBlock() >= 2.5) {
                if (isSwitch || isSelected || isDragged) {
                    IVec3d dir = math.fromYaw(Math.max(1.4, 12.0 / camera.pixelsPerBlock()), node.yaw);
                    double tx = camera.worldToScreenX(node.pos.x() + dir.x(), node.pos.z() + dir.z());
                    double ty = camera.worldToScreenY(node.pos.x() + dir.x(), node.pos.z() + dir.z());
                    draw2d.drawLine(gg, sx, sy, tx, ty, 0xFF000000, 3);
                    draw2d.drawLine(gg, sx, sy, tx, ty, isSwitch ? COLOR_NODE_SWITCH : 0xFFFFFFFF, isSwitch ? 2 : 1);
                    if (isSwitch) {
                        drawSwitchChevron(gg, node, dir, tx, ty);
                    }
                }
                if (isSelected || inMarquee) {
                    gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, COLOR_NODE_SELECTED);
                }
                gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
                gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, col);
                if (isSwitch || isSelected || isDragged) {
                    gg.drawString(font, "#" + node.id + (isSwitch ? " SW" : ""), ix + 6, iy - 4, 0xFFFFFFFF, true);
                }
            } else if (camera.pixelsPerBlock() >= 0.8) {
                if (isSwitch || isSelected || isDragged || inMarquee) {
                    if (isSelected || inMarquee) {
                        gg.fill(ix - 5, iy - 5, ix + 6, iy + 6, COLOR_NODE_SELECTED);
                    }
                    gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, 0xFF000000);
                    gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, col);
                    if ((isSelected || isDragged) && session.getSelectedCount() <= 4) {
                        gg.drawString(font, "#" + node.id + (isSwitch ? " SW" : ""), ix + 6, iy - 4, 0xFFFFFFFF, true);
                    }
                } else {
                    gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, 0xFF000000);
                    gg.fill(ix - 1, iy - 1, ix + 2, iy + 2, col);
                }
            } else {
                if (isSwitch || isSelected || isDragged || inMarquee) {
                    if (isSelected || inMarquee) {
                        gg.fill(ix - 4, iy - 4, ix + 5, iy + 5, COLOR_NODE_SELECTED);
                    }
                    gg.fill(ix - 3, iy - 3, ix + 4, iy + 4, 0xFF000000);
                    gg.fill(ix - 2, iy - 2, ix + 3, iy + 3, col);
                }
            }
        }

        // Multi-selection bounding box & marquee selection rectangle
        hasSelBoxBounds = false;
        if (isMulti) {
            double minSX = Double.POSITIVE_INFINITY, maxSX = Double.NEGATIVE_INFINITY;
            double minSY = Double.POSITIVE_INFINITY, maxSY = Double.NEGATIVE_INFINITY;
            double selMinX = Double.POSITIVE_INFINITY, selMaxX = Double.NEGATIVE_INFINITY;
            double selMinZ = Double.POSITIVE_INFINITY, selMaxZ = Double.NEGATIVE_INFINITY;
            int cnt = 0;
            for (int id : session.getSelectedNodeIds()) {
                TrackNode n = session.getNode(id);
                if (n == null) {
                    continue;
                }
                double sx = camera.worldToScreenX(n.pos.x(), n.pos.z());
                double sy = camera.worldToScreenY(n.pos.x(), n.pos.z());
                minSX = Math.min(minSX, sx);
                maxSX = Math.max(maxSX, sx);
                minSY = Math.min(minSY, sy);
                maxSY = Math.max(maxSY, sy);
                selMinX = Math.min(selMinX, n.pos.x());
                selMaxX = Math.max(selMaxX, n.pos.x());
                selMinZ = Math.min(selMinZ, n.pos.z());
                selMaxZ = Math.max(selMaxZ, n.pos.z());
                cnt++;
            }
            if (cnt > 1) {
                selRawMinSX = minSX;
                selRawMaxSX = maxSX;
                selRawMinSY = minSY;
                selRawMaxSY = maxSY;
                int bx0 = (int) Math.floor(minSX) - 10;
                int by0 = (int) Math.floor(minSY) - 10;
                int bx1 = (int) Math.ceil(maxSX) + 10;
                int by1 = (int) Math.ceil(maxSY) + 10;
                hasSelBoxBounds = true;
                selBoxX0 = bx0;
                selBoxY0 = by0;
                selBoxX1 = bx1;
                selBoxY1 = by1;
                if (draggingScaleCorner == -1) {
                    hoveredScaleCorner = (isSelectMode && !overDock) ? hitTestScaleCorner(mouseX, mouseY, isSelectMode) : -1;
                }
                gg.fill(bx0, by0, bx1, by1, 0x181AD9FF);
                gg.fill(bx0, by0, bx1, by0 + 1, 0xCC1AD9FF);
                gg.fill(bx0, by1 - 1, bx1, by1, 0xCC1AD9FF);
                gg.fill(bx0, by0, bx0 + 1, by1, 0xCC1AD9FF);
                gg.fill(bx1 - 1, by0, bx1, by1, 0xCC1AD9FF);

                int[][] corners = {{bx0, by0}, {bx1, by0}, {bx0, by1}, {bx1, by1}};
                for (int ci = 0; ci < 4; ci++) {
                    int hx = corners[ci][0];
                    int hy = corners[ci][1];
                    boolean active = (ci == draggingScaleCorner || ci == hoveredScaleCorner);
                    int borderCol = active ? 0xFFFFE61A : 0xFF1AD9FF;
                    int fillCol = active ? 0xFFFFEE77 : 0xFFFFFFFF;
                    gg.fill(hx - 4, hy - 4, hx + 5, hy + 5, 0xFF000000);
                    gg.fill(hx - 3, hy - 3, hx + 4, hy + 4, borderCol);
                    gg.fill(hx - 2, hy - 2, hx + 3, hy + 3, fillCol);
                }

                String bbLabel = String.format("%d nodes · %.0f×%.0fm", cnt, selMaxX - selMinX, selMaxZ - selMinZ);
                if (draggingScaleCorner != -1) {
                    bbLabel += String.format("  ×%.2f", scaleLastFactor);
                    IVec3d activeAnchor = gui.hasAltDown() ? scaleCenterWorld : scaleCornerAnchorWorld;
                    if (activeAnchor != null) {
                        int ax = (int) Math.round(camera.worldToScreenX(activeAnchor.x(), activeAnchor.z()));
                        int ay = (int) Math.round(camera.worldToScreenY(activeAnchor.x(), activeAnchor.z()));
                        gg.fill(ax - 5, ay, ax + 6, ay + 1, 0xFFFFE61A);
                        gg.fill(ax, ay - 5, ax + 1, ay + 6, 0xFFFFE61A);
                    }
                    String scalePill = String.format("×%.2f%s", scaleLastFactor, gui.hasShiftDown() ? " [0.1×]" : "");
                    int spw = font.width(scalePill);
                    gg.fill(mouseX + 10, mouseY - 14, mouseX + 14 + spw, mouseY - 3, 0xDD10141A);
                    gg.drawString(font, scalePill, mouseX + 12, mouseY - 12, 0xFFFFE61A, false);
                } else if (isGroupDragging && groupDragLastDelta != null) {
                    bbLabel += String.format("  Δ%.1f,%.1f", groupDragLastDelta.x(), groupDragLastDelta.z());
                }
                int tw = font.width(bbLabel);
                gg.fill(bx0, by0 - 12, bx0 + tw + 6, by0, 0xCC10141A);
                gg.drawString(font, bbLabel, bx0 + 3, by0 - 10, COLOR_NODE_SELECTED, false);
            }
        }
        if (activeMarquee) {
            gg.fill(boxMinX, boxMinY, boxMaxX, boxMaxY, 0x331AD9FF);
            gg.fill(boxMinX, boxMinY, boxMaxX, boxMinY + 1, 0xFF1AD9FF);
            gg.fill(boxMinX, boxMaxY - 1, boxMaxX, boxMaxY, 0xFF1AD9FF);
            gg.fill(boxMinX, boxMinY, boxMinX + 1, boxMaxY, 0xFF1AD9FF);
            gg.fill(boxMaxX - 1, boxMinY, boxMaxX, boxMaxY, 0xFF1AD9FF);
        }
    }

    private void drawSwitchChevron(IGraphicsContext gg, TrackNode node, IVec3d dir, double tx, double ty) {
        IVec3d back = math.fromYaw(-0.6, node.yaw);
        IVec3d side = math.fromYaw(0.4, TrackNode.normalizeYaw(node.yaw + 90f));
        double ax = camera.worldToScreenX(node.pos.x() + dir.x() + back.x() + side.x(), node.pos.z() + dir.z() + back.z() + side.z());
        double ay = camera.worldToScreenY(node.pos.x() + dir.x() + back.x() + side.x(), node.pos.z() + dir.z() + back.z() + side.z());
        double bx = camera.worldToScreenX(node.pos.x() + dir.x() + back.x() - side.x(), node.pos.z() + dir.z() + back.z() - side.z());
        double by = camera.worldToScreenY(node.pos.x() + dir.x() + back.x() - side.x(), node.pos.z() + dir.z() + back.z() - side.z());
        draw2d.drawLine(gg, tx, ty, ax, ay, 0xFF000000, 3);
        draw2d.drawLine(gg, tx, ty, bx, by, 0xFF000000, 3);
        draw2d.drawLine(gg, tx, ty, ax, ay, COLOR_NODE_SWITCH, 2);
        draw2d.drawLine(gg, tx, ty, bx, by, COLOR_NODE_SWITCH, 2);
    }
}
