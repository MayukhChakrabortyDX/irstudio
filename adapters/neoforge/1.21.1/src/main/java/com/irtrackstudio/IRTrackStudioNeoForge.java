package com.irtrackstudio;

import cam72cam.mod.ModCore;
import irstudio.core.net.ServerBuildQueue;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@Mod(IRTrackStudioMod.MODID)
public class IRTrackStudioNeoForge {
    public IRTrackStudioNeoForge() {
        ModCore.register(new IRTrackStudioMod());
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> ServerBuildQueue.onServerTick());
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> ServerBuildQueue.onServerStopping());
    }
}
