package com.irtrackstudio;

import cam72cam.mod.MinecraftClient;
import cam72cam.mod.ModCore;
import cam72cam.mod.ModEvent;
import cam72cam.mod.entity.Player;
import cam72cam.mod.event.ClientEvents;
import cam72cam.mod.input.Keyboard;
import cam72cam.mod.input.Keyboard.KeyCode;
import cam72cam.mod.text.PlayerMessage;
import com.irtrackstudio.adapters.client.ForgeClientAdapter;
import com.irtrackstudio.adapters.graphics.ForgeGraphicsAdapter;
import com.irtrackstudio.adapters.gui.ForgeGuiAdapter;
import com.irtrackstudio.adapters.math.ForgeMathAdapter;
import com.irtrackstudio.adapters.net.ForgeNetworkAdapter;
import com.irtrackstudio.adapters.rail.ForgeRailAdapter;
import com.irtrackstudio.adapters.server.ForgeServerAdapter;
import com.irtrackstudio.adapters.world.ForgeClientWorldAdapter;
import irstudio.core.editor.MapRegionCache;
import irstudio.core.editor.MeasureGuideStore;
import irstudio.core.editor.StudioGuiScale;
import irstudio.core.editor.map.TrackMapScreen;
import irstudio.core.graph.CompiledPiece;
import irstudio.core.graph.TrackGraphSession;
import irstudio.core.net.GraphCommitService;
import irstudio.core.net.ServerBuildQueue;
import net.minecraft.client.Minecraft;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class IRTrackStudioMod extends ModCore.Mod {
    public static final String MODID = "irtrackstudio";

    private static final Map<KeyCode, Boolean> KEY_HELD = new HashMap<KeyCode, Boolean>();

    @Override
    public String modID() {
        return MODID;
    }

    @Override
    public void commonEvent(ModEvent event) {
        if (event == ModEvent.CONSTRUCT) {
            GraphCommitService.init(ForgeNetworkAdapter.INSTANCE);
            ServerBuildQueue.init(ForgeMathAdapter.INSTANCE, ForgeNetworkAdapter.INSTANCE, ForgeServerAdapter.INSTANCE);
            ForgeNetworkAdapter.INSTANCE.registerPackets();
        }
    }

    @Override
    public void clientEvent(ModEvent event) {
        switch (event) {
            case CONSTRUCT:
                TrackGraphSession.init(ForgeMathAdapter.INSTANCE, ForgeRailAdapter.INSTANCE);
                MeasureGuideStore.init(ForgeMathAdapter.INSTANCE);
                StudioGuiScale.init(ForgeGuiAdapter.INSTANCE);
                MapRegionCache.init(ForgeGraphicsAdapter.INSTANCE, ForgeClientWorldAdapter.INSTANCE, ForgeClientAdapter.INSTANCE);
                registerEdgeKey("irtrackstudio.key.open_map", KeyCode.M, IRTrackStudioMod::onOpenMapPressed);
                registerEdgeKey("irtrackstudio.key.confirm", KeyCode.RETURN, IRTrackStudioMod::onConfirmPressed);
                registerEdgeKey("irtrackstudio.key.cancel", KeyCode.BACK, IRTrackStudioMod::onCancelPressed);

                ClientEvents.TICK.subscribe(() -> {
                    for (KeyCode code : KEY_HELD.keySet()) {
                        if (!Keyboard.isKeyDown(code)) {
                            KEY_HELD.put(code, false);
                        }
                    }
                    MapRegionCache.get().onClientTick();
                    StudioGuiScale.syncOnClientTick();
                });
                break;
            default:
                break;
        }
    }

    @Override
    public void serverEvent(ModEvent event) {
    }

    private static void registerEdgeKey(String langKey, KeyCode code, Runnable action) {
        KEY_HELD.put(code, false);
        Keyboard.registerKey(langKey, code, "key.categories." + MODID, () -> {
            if (Boolean.TRUE.equals(KEY_HELD.get(code))) {
                return;
            }
            KEY_HELD.put(code, true);
            action.run();
        });
    }

    private static void onConfirmPressed() {
        Player player = MinecraftClient.getPlayer();
        if (player == null) {
            return;
        }
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getEdgeCount() == 0 || session.isCommitInFlight()) {
            return;
        }
        if (session.hasOriginConflict()) {
            player.sendMessage(PlayerMessage.direct("[Track Studio] Cannot build: two edges share the same origin block. Move a node."));
            return;
        }
        List<CompiledPiece> pieces = session.getCompiledPieces();
        if (pieces.isEmpty()) {
            return;
        }
        session.setLastBlockedOrigin(null);
        session.setCommitInFlight(true);
        GraphCommitService.sendAll(pieces, session.getGradeMode());
    }

    private static void onCancelPressed() {
        Player player = MinecraftClient.getPlayer();
        TrackGraphSession session = TrackGraphSession.get();
        if (session.getNodeCount() > 0 || session.getEdgeCount() > 0) {
            session.clear();
            if (player != null) {
                player.sendMessage(PlayerMessage.direct("[Track Studio] Cleared track graph."));
            }
        }
    }

    private static void onOpenMapPressed() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen == null && mc.world != null) {
            StudioGuiScale.prepareBeforeOpen();
            ForgeGuiAdapter.INSTANCE.setScreen(new TrackMapScreen(
                    ForgeMathAdapter.INSTANCE,
                    ForgeGuiAdapter.INSTANCE,
                    ForgeClientAdapter.INSTANCE,
                    ForgeRailAdapter.INSTANCE
            ));
        }
    }
}
