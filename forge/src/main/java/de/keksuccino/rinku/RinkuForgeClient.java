package de.keksuccino.rinku;

import de.keksuccino.rinku.example.RinkuExampleMod;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.loading.FMLEnvironment;

/**
 * Client-only part of {@link RinkuForge}.
 *
 * <p>Everything that uses Minecraft's client classes has to stay in here instead of the entrypoint itself. FML also creates
 * the entrypoint on dedicated servers, where these classes don't exist. The JVM can load classes used in a method or lambda
 * body as soon as it verifies the entrypoint, before any of its code runs, so a dist check around client code in the
 * entrypoint doesn't keep the server from crashing.</p>
 */
final class RinkuForgeClient {

    private RinkuForgeClient() {}

    static void init(IEventBus modEventBus) {
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class, () -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new OptionsScreen(parent)));
        if (!FMLEnvironment.production) modEventBus.addListener((FMLClientSetupEvent event) -> new RinkuExampleMod(modEventBus));
    }

}
