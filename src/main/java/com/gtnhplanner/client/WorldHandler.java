package com.gtnhplanner.client;

import net.minecraft.client.Minecraft;

import com.gtnhplanner.data.flowchart.Plan;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

public class WorldHandler {

    @SubscribeEvent
    public void onClientDisconnect(final FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        Minecraft.getMinecraft()
            .func_152344_a(() -> {
                com.gtnhplanner.ui.SecondWindow.shutdown();
                com.gtnhplanner.ui.BoardSession.unload();
                Plan.unloadPlan();
                com.gtnhplanner.hologram.HologramStore.get()
                    .unload();
                com.gtnhplanner.nei.RecipeRefs.clearCache();
            });
    }
}
