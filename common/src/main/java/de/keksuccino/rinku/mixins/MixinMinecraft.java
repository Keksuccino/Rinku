package de.keksuccino.rinku.mixins;

import com.mojang.logging.LogUtils;
import de.keksuccino.rinku.Rinku;
import de.keksuccino.rinku.RinkuRenderCoordinator;
import de.keksuccino.rinku.binarydownload.RinkuDownloadListener;
import de.keksuccino.rinku.binarydownload.RinkuDownloaderScreen;
import de.keksuccino.rinku.lifecycle.ClientInitializationReadinessController;
import de.keksuccino.rinku.platform.Services;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.CreateBuffetWorldScreen;
import net.minecraft.client.gui.screens.CreateFlatWorldScreen;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.packs.PackSelectionScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.EditGameRulesScreen;
import net.minecraft.client.gui.screens.worldselection.ExperimentsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.atomic.AtomicBoolean;

@Mixin(Minecraft.class)
public abstract class MixinMinecraft {
    @Shadow public abstract void setScreen(@Nullable Screen screen);

    @Unique private static final Logger LOGGER_RINKU = LogUtils.getLogger();
    @Unique private static final AtomicBoolean RECURSION_DETECTOR_RINKU = new AtomicBoolean(false);
    @Unique private static final AtomicBoolean INITIALIZATION_SCHEDULED_RINKU = new AtomicBoolean(false);
    @Unique private static final ClientInitializationReadinessController CLIENT_INITIALIZATION_READINESS_RINKU = new ClientInitializationReadinessController();

    /** @reason Loader-sensitive native UI startup must wait until client initialization reaches a stable frame. */
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void before_setScreen_Rinku(@Nullable Screen screen, CallbackInfo info) {
        if (!Rinku.isInitializationAllowed()) return;
        if (CLIENT_INITIALIZATION_READINESS_RINKU.shouldDeferInitialization(Services.PLATFORM.requiresClientInitializationDeferral())) return;
        if (handleScreenChangeWithRecursion_Rinku(screen)) info.cancel();
    }

    // Keep this as a direct frame hook: Minecraft may discard queued executor tasks during shutdown.
    @Inject(method = "runTick", at = @At("HEAD"))
    private void before_runTick_Rinku(boolean advanceGameTime, CallbackInfo info) {
        RinkuRenderCoordinator.pumpOnRenderThread();
        Minecraft minecraft = (Minecraft) (Object) this;
        boolean requiresDeferral = Services.PLATFORM.requiresClientInitializationDeferral();
        boolean stableCandidate = Services.PLATFORM.isClientInitializationCandidateReady() && minecraft.isGameLoadFinished() && minecraft.getOverlay() == null && minecraft.screen != null;
        boolean retryInitialization = CLIENT_INITIALIZATION_READINESS_RINKU.observeTick(requiresDeferral, stableCandidate);
        if (retryInitialization && Rinku.isInitializationAllowed()) handleScreenChangeWithRecursion_Rinku(minecraft.screen);
    }

    // Drain and close browser GPU resources before vanilla tears down the render device and GL context.
    @Inject(method = "close", at = @At("HEAD"))
    private void before_close_Rinku(CallbackInfo info) {
        RinkuRenderCoordinator.shutdownOnRenderThread();
        Rinku.shutdown();
    }

    @Unique
    private boolean handleScreenChangeWithRecursion_Rinku(@Nullable Screen screen) {
        boolean recursionValue = RECURSION_DETECTOR_RINKU.get();
        RECURSION_DETECTOR_RINKU.set(true);
        try {
            return handleScreenChange_Rinku(screen, recursionValue);
        } finally {
            RECURSION_DETECTOR_RINKU.set(recursionValue);
        }
    }

    @Unique
    private boolean handleScreenChange_Rinku(@Nullable Screen screen, boolean recursionValue) {
        if (!Rinku.isInitializationAllowed() || !shouldHandleScreenChange_Rinku(screen, recursionValue)) return false;
        if (RinkuDownloadListener.INSTANCE.isDone() && !RinkuDownloadListener.INSTANCE.isFailed()) {
            scheduleInitialization_Rinku();
            return false;
        }
        if (!RinkuDownloadListener.INSTANCE.isDone() && !RinkuDownloadListener.INSTANCE.isFailed()) {
            LOGGER_RINKU.debug("Rinku has not finished loading, displaying loading screen.");
            this.setScreen(new RinkuDownloaderScreen(screen));
            return true;
        }
        LOGGER_RINKU.error("Rinku failed to initialize!");
        return false;
    }

    @Unique
    private static void scheduleInitialization_Rinku() {
        if (!INITIALIZATION_SCHEDULED_RINKU.compareAndSet(false, true)) return;
        LOGGER_RINKU.debug("Rinku finished downloading; scheduling one initialization attempt.");
        Minecraft.getInstance().execute(() -> {
            if (!Rinku.isInitializationAllowed()) return;
            LOGGER_RINKU.debug("Rinku is attempting to load after the client readiness gate.");
            Rinku.initialize();
        });
    }

    @Unique
    private static boolean shouldHandleScreenChange_Rinku(@Nullable Screen screen, boolean recursionValue) {
        // Mods may open screens before vanilla's initial screen. Recursive replacement is safe only while vanilla is
        // moving through a known startup, world-creation, or connection screen that must wait for Rinku.
        return !recursionValue
                || screen instanceof TitleScreen
                || screen instanceof LevelLoadingScreen
                || screen instanceof SelectWorldScreen
                || screen instanceof DirectJoinServerScreen
                || screen instanceof ConnectScreen
                || screen instanceof AccessibilityOnboardingScreen
                || screen instanceof SafetyScreen
                || screen instanceof JoinMultiplayerScreen
                || screen instanceof CreateWorldScreen
                || screen instanceof EditGameRulesScreen
                || screen instanceof ExperimentsScreen
                || screen instanceof PackSelectionScreen
                || screen instanceof CreateFlatWorldScreen
                || screen instanceof CreateBuffetWorldScreen;
    }
}
