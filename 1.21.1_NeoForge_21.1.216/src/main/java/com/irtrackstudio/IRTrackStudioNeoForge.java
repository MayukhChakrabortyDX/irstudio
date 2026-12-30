package com.irtrackstudio;

import cam72cam.mod.ModCore;
import com.irtrackstudio.net.ServerBuildQueue;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;

@Mod(IRTrackStudioMod.MODID)
public class IRTrackStudioNeoForge {
    public IRTrackStudioNeoForge() {
        ModCore.register(new IRTrackStudioMod());
        NeoForge.EVENT_BUS.addListener(ServerBuildQueue::onServerTick);
        NeoForge.EVENT_BUS.addListener(ServerBuildQueue::onServerStopping);
    }
}
