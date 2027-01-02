package com.irtrackstudio;

import cam72cam.mod.ModCore;
import com.irtrackstudio.adapters.world.ForgeServerWorld;
import irstudio.core.net.ServerBuildQueue;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

@Mod(
        modid = IRTrackStudioMod.MODID,
        name = "IR Track Studio",
        useMetadata = true,
        dependencies = "required-after:universalmodcore@[1.3,);required-after:trackapi@[1.1,);required-after:immersiverailroading@[1.11,);required-after:mixinbooter"
)
public class IRTrackStudioForge {
    public static IRTrackStudioForge instance;

    public IRTrackStudioForge() {
        instance = this;
        ModCore.register(new IRTrackStudioMod());
    }

    @Mod.EventHandler
    public void onPreInit(FMLPreInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(this);
        ForgeChunkManager.setForcedChunkLoadingCallback(this, (tickets, world) -> {
        });
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            ServerBuildQueue.onServerTick();
        }
    }

    @Mod.EventHandler
    public void onServerStopping(FMLServerStoppingEvent event) {
        ServerBuildQueue.onServerStopping();
        ForgeServerWorld.releaseAllChunkTickets();
    }
}
