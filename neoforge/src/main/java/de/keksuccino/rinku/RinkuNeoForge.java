package de.keksuccino.rinku;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLEnvironment;

@Mod(Rinku.MOD_ID)
public class RinkuNeoForge {

    public RinkuNeoForge(IEventBus modEventBus, ModContainer modContainer) {
        // Rinku does nothing on dedicated servers. Never use client classes directly in here, see RinkuNeoForgeClient.
        if (FMLEnvironment.getDist() == Dist.CLIENT) RinkuNeoForgeClient.init(modEventBus, modContainer);
    }

}
