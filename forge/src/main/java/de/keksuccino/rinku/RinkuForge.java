package de.keksuccino.rinku;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(Rinku.MOD_ID)
public class RinkuForge {

    public RinkuForge() {
        // Rinku does nothing on dedicated servers. Never use client classes directly in here, see RinkuForgeClient.
        if (FMLEnvironment.dist == Dist.CLIENT) RinkuForgeClient.init(FMLJavaModLoadingContext.get().getModEventBus());
    }

}
