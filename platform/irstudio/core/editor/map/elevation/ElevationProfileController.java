package irstudio.core.editor.map.elevation;

import irstudio.core.adapters.gui.IGuiAdapter;
import irstudio.core.editor.StudioGuiChrome;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.graph.TrackNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class ElevationProfileController {
    @FunctionalInterface
    public interface SurfaceYSampler {
        double sample(double wx, double wz);
    }

    private final ElevationProfileModel m;
    private final IGuiAdapter gui;
    private final Consumer<String> showToast;
    private final SurfaceYSampler surfaceYSampler;

    public ElevationProfileController(ElevationProfileModel model, IGuiAdapter gui, Consumer<String> showToast, SurfaceYSampler surfaceYSampler) {
        this.m = model;
        this.gui = gui;
        this.showToast = showToast;
        this.surfaceYSampler = surfaceYSampler;
    }

    public boolean handleClick(double mx, double my, int button) {
        TrackGraphSession session = TrackGraphSession.get();
        if (button == 0) {
            for (ElevationProfileModel.ProfileBtn btn : m.profButtons) {
                if (StudioGuiChrome.isInsideRect(mx, my, btn.x0(), btn.y0(), btn.w(), btn.h())) {
                    switch (btn.id()) {
                        case "flat": {
                            if (!m.profNodes.isEmpty()) {
                                double targetY = m.profNodes.get(0).trackY();
                                for (ElevationProfileModel.ProfileNodeMarker mk : m.profNodes) {
                                    if (mk.selected()) {
                                        targetY = mk.trackY();
                                        break;
                                    }
                                }
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (ElevationProfileModel.ProfileNodeMarker mk : m.profNodes) {
                                    updates.put(mk.nodeId(), targetY);
                                }
                                if (session.setNodesYMap(updates)) {
                                    showToast.accept(String.format("Flattened %d nodes to Y %.1f", m.profNodes.size(), targetY));
                                } else {
                                    showToast.accept(String.format("Chain already flat at Y %.1f", targetY));
                                }
                            }
                        break;
                        }
                        case "surf": {
                            if (!m.profNodes.isEmpty()) {
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (ElevationProfileModel.ProfileNodeMarker mk : m.profNodes) {
                                    updates.put(mk.nodeId(), surfaceYSampler.sample(mk.worldX(), mk.worldZ()));
                                }
                                if (session.setNodesYMap(updates)) {
                                    showToast.accept(String.format("Matched %d nodes to surface", m.profNodes.size()));
                                } else {
                                    showToast.accept("Nodes already at surface");
                                }
                            }
                        break;
                        }
                        case "smooth": {
                            if (m.profNodes.size() >= 3 && m.profTotalLen > 1e-4) {
                                double y0 = m.profNodes.get(0).trackY();
                                double y1 = m.profNodes.get(m.profNodes.size() - 1).trackY();
                                Map<Integer, Double> updates = new LinkedHashMap<>();
                                for (int i = 1; i < m.profNodes.size() - 1; i++) {
                                    ElevationProfileModel.ProfileNodeMarker mk = m.profNodes.get(i);
                                    double interp = y0 + (y1 - y0) * (mk.s() / m.profTotalLen);
                                    double rounded = Math.round(interp * 10.0) / 10.0;
                                    updates.put(mk.nodeId(), rounded);
                                }
                                double gradePct = ((y1 - y0) / m.profTotalLen) * 100.0;
                                if (session.setNodesYMap(updates)) {
                                    showToast.accept(String.format("Smoothed grade to %+.1f%%", gradePct));
                                } else {
                                    showToast.accept(String.format("Grade already smooth (%+.1f%%)", gradePct));
                                }
                            }
                            break;
                        }
                    }
                    return true;
                }
            }
        }

        if (m.profInteractive) {
            ElevationProfileModel.ProfileNodeMarker hit = null;
            double bestD = 10.0;
            for (ElevationProfileModel.ProfileNodeMarker mk : m.profNodes) {
                double d = Math.hypot(mx - mk.screenX(), my - mk.screenY());
                if (d <= bestD) {
                    bestD = d;
                    hit = mk;
                }
            }
            if (hit != null) {
                if (button == 1) {
                    double gy = surfaceYSampler.sample(hit.worldX(), hit.worldZ());
                    if (session.setNodeY(hit.nodeId(), gy)) {
                        showToast.accept(String.format("Node #%d → surface Y %.1f", hit.nodeId(), gy));
                    } else {
                        showToast.accept(String.format("Node #%d already at surface", hit.nodeId()));
                    }
                    return true;
                }
                if (button == 0) {
                    long now = System.currentTimeMillis();
                    if (hit.nodeId() == m.profLastClickedNodeId && now - m.profLastClickMs < 350L) {
                        double gy = surfaceYSampler.sample(hit.worldX(), hit.worldZ());
                        if (session.setNodeY(hit.nodeId(), gy)) {
                            showToast.accept(String.format("Node #%d → surface Y %.1f", hit.nodeId(), gy));
                        }
                        m.profLastClickedNodeId = -1;
                        return true;
                    }
                    m.profLastClickedNodeId = hit.nodeId();
                    m.profLastClickMs = now;
                    session.setSelectedNodeId(hit.nodeId());
                    m.profDraggingNodeId = hit.nodeId();
                    m.profDragUndoPushed = false;
                    m.profDragMinY = m.profMinY;
                    m.profDragMaxY = m.profMaxY;
                    m.profDragSnappedGround = false;
                    return true;
                }
            }
        }
        return true;
    }

    public boolean handleDrag(double my, int button) {
        if (m.profDraggingNodeId == null || button != 0) {
            return false;
        }
        TrackGraphSession session = TrackGraphSession.get();
        TrackNode node = session.getNode(m.profDraggingNodeId);
        if (node == null) {
            m.profDraggingNodeId = null;
            m.profDragUndoPushed = false;
            return true;
        }
        double frac = 1.0 - ((my - m.profPlotY0) / (double) Math.max(1, m.profPlotH));
        double rawY = m.profDragMinY + frac * (m.profDragMaxY - m.profDragMinY);
        if (rawY > m.profDragMaxY - 1.0) {
            m.profDragMaxY = Math.min(324.0, Math.ceil(rawY + 2.0));
        } else if (rawY < m.profDragMinY + 1.0) {
            m.profDragMinY = Math.max(-68.0, Math.floor(rawY - 2.0));
        }
        double gy = surfaceYSampler.sample(node.pos.x(), node.pos.z());
        double targetY;
        if (!gui.hasAltDown() && Math.abs(rawY - gy) <= 0.6) {
            targetY = gy;
            m.profDragSnappedGround = true;
        } else {
            double step = gui.hasShiftDown() ? 0.5 : 1.0;
            targetY = Math.round(rawY / step) * step;
            m.profDragSnappedGround = false;
        }
        targetY = Math.max(-64.0, Math.min(320.0, targetY));
        if (Math.abs(targetY - node.pos.y()) >= 1e-4) {
            if (!m.profDragUndoPushed) {
                session.pushUndoSnapshot();
                m.profDragUndoPushed = true;
            }
            session.setNodeYRaw(m.profDraggingNodeId, targetY);
        }
        return true;
    }

    public boolean handleRelease(int button) {
        if (button != 0 || m.profDraggingNodeId == null) {
            return false;
        }
        TrackNode dragged = TrackGraphSession.get().getNode(m.profDraggingNodeId);
        if (m.profDragUndoPushed && dragged != null) {
            showToast.accept(String.format("Node #%d height → Y %.1f", dragged.id, dragged.pos.y()));
        }
        m.profDraggingNodeId = null;
        m.profDragUndoPushed = false;
        m.profDragSnappedGround = false;
        return true;
    }

    public boolean handleScroll(double mx, double my, double scrollY) {
        if (!m.isPointInside(mx, my)) {
            return false;
        }
        if (m.profInteractive) {
            ElevationProfileModel.ProfileNodeMarker hit = null;
            double bestD = 14.0;
            for (ElevationProfileModel.ProfileNodeMarker mk : m.profNodes) {
                double d = Math.hypot(mx - mk.screenX(), my - mk.screenY());
                if (d <= bestD) {
                    bestD = d;
                    hit = mk;
                }
            }
            if (hit != null) {
                double step = gui.hasShiftDown() ? 0.5 : 1.0;
                double delta = scrollY > 0 ? step : -step;
                double targetY = hit.trackY() + delta;
                if (TrackGraphSession.get().setNodeY(hit.nodeId(), targetY)) {
                    showToast.accept(String.format("Node #%d height → Y %.1f", hit.nodeId(), Math.max(-64.0, Math.min(320.0, targetY))));
                }
            }
        }
        return true;
    }
}
