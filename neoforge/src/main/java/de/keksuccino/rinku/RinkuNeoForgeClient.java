package de.keksuccino.rinku;

import de.keksuccino.rinku.example.RinkuExampleMod;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/**
 * Client-only part of {@link RinkuNeoForge}.
 *
 * <p>Everything that uses Minecraft's client classes has to stay in here instead of the entrypoint itself. FML also creates
 * the entrypoint on dedicated servers, where these classes don't exist. The JVM can load classes used in a method or lambda
 * body as soon as it verifies the entrypoint, before any of its code runs, so a dist check around client code in the
 * entrypoint doesn't keep the server from crashing.</p>
 */
final class RinkuNeoForgeClient {

    private RinkuNeoForgeClient() {}

    static void init(IEventBus modEventBus, ModContainer modContainer) {
        IConfigScreenFactory configScreenFactory = (container, parent) -> new OptionsScreen(parent);
        modContainer.registerExtensionPoint(IConfigScreenFactory.class, configScreenFactory);
        if (!FMLEnvironment.isProduction()) new RinkuExampleMod(modEventBus);
    }

}
