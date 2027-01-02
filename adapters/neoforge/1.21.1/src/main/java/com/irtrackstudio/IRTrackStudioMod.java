package com.irtrackstudio;

import cam72cam.mod.MinecraftClient;
import cam72cam.mod.ModCore;
import cam72cam.mod.ModEvent;
import cam72cam.mod.entity.Player;
import cam72cam.mod.event.ClientEvents;
import cam72cam.mod.input.Keyboard;
import cam72cam.mod.input.Keyboard.KeyCode;
import cam72cam.mod.text.PlayerMessage;
import com.irtrackstudio.adapters.client.NeoForgeClientAdapter;
import com.irtrackstudio.adapters.graphics.NeoForgeGraphicsAdapter;
import com.irtrackstudio.adapters.gui.NeoForgeGuiAdapter;
import com.irtrackstudio.adapters.math.NeoForgeMathAdapter;
import com.irtrackstudio.adapters.net.NeoForgeNetworkAdapter;
import com.irtrackstudio.adapters.rail.NeoForgeRailAdapter;
import com.irtrackstudio.adapters.world.NeoForgeClientWorldAdapter;
import com.irtrackstudio.adapters.world.NeoForgeServerWorldAdapter;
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

    private static final Map<KeyCode, Boolean> KEY_HELD = new HashMap<>();

    @Override
    public String modID() {
        return MODID;
    }

    @Override
    public void commonEvent(ModEvent event) {
        if (event == ModEvent.CONSTRUCT) {
            GraphCommitService.init(NeoForgeNetworkAdapter.INSTANCE);
            ServerBuildQueue.init(NeoForgeMathAdapter.INSTANCE, NeoForgeServerWorldAdapter.INSTANCE, NeoForgeNetworkAdapter.INSTANCE);
            NeoForgeNetworkAdapter.INSTANCE.registerPackets();
        }
    }

    @Override
    public void clientEvent(ModEvent event) {
        switch (event) {
            case CONSTRUCT:
                TrackGraphSession.init(NeoForgeMathAdapter.INSTANCE, NeoForgeRailAdapter.INSTANCE);
                MeasureGuideStore.init(NeoForgeMathAdapter.INSTANCE);
                StudioGuiScale.init(NeoForgeGuiAdapter.INSTANCE);
                MapRegionCache.init(NeoForgeGraphicsAdapter.INSTANCE, NeoForgeClientWorldAdapter.INSTANCE, NeoForgeClientAdapter.INSTANCE);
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
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.screen == null && mc.level != null) {
            StudioGuiScale.prepareBeforeOpen();
            NeoForgeGuiAdapter.INSTANCE.setScreen(new TrackMapScreen(
                    NeoForgeMathAdapter.INSTANCE,
                    NeoForgeGuiAdapter.INSTANCE,
                    NeoForgeClientAdapter.INSTANCE,
                    NeoForgeRailAdapter.INSTANCE
            ));
        }
    }
}
