package com.irtrackstudio;

import cam72cam.mod.ModCore;
import irstudio.core.net.ServerBuildQueue;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.server.FMLServerStoppingEvent;

@Mod(IRTrackStudioMod.MODID)
public class IRTrackStudioForge {
    public IRTrackStudioForge() {
        ModCore.register(new IRTrackStudioMod());
        MinecraftForge.EVENT_BUS.addListener((TickEvent.ServerTickEvent e) -> {
            if (e.phase == TickEvent.Phase.END) {
                ServerBuildQueue.onServerTick();
            }
        });
        MinecraftForge.EVENT_BUS.addListener((FMLServerStoppingEvent e) -> ServerBuildQueue.onServerStopping());
    }
}
