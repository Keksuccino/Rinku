package de.keksuccino.rinku.util;

import de.keksuccino.rinku.OSPlatform;
import de.keksuccino.rinku.Rinku;
import de.keksuccino.rinku.RinkuSettings;
import de.keksuccino.rinku.testing.OffscreenTestClient;
import com.mojang.blaze3d.systems.RenderSystem;
import org.cef.CefApp;
import org.cef.CefClient;
import org.cef.CefSettings;
import org.lwjgl.sdl.SDLEvents;
import org.slf4j.Logger;
import com.mojang.logging.LogUtils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;

/**
 * This class mostly just interacts with org.cef.* for internal use in {@link Rinku}.
 */
public final class CefUtil {

    private static final Logger LOGGER = LogUtils.getLogger();

    private static boolean init;
    private static CefApp cefAppInstance;
    private static CefClient cefClientInstance;

    private CefUtil() {}

    public static void addUnixExecutePermissions(Path file) throws IOException {
        PosixFileAttributeView posixView = Files.getFileAttributeView(file, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if (posixView == null) {
            addPortableExecutePermissions(file);
            return;
        }

        Set<PosixFilePermission> existing = posixView.readAttributes().permissions();
        Set<PosixFilePermission> updated = EnumSet.noneOf(PosixFilePermission.class);
        updated.addAll(existing);
        updated.add(PosixFilePermission.OWNER_EXECUTE);
        if (existing.contains(PosixFilePermission.GROUP_READ)) {
            updated.add(PosixFilePermission.GROUP_EXECUTE);
        }
        if (existing.contains(PosixFilePermission.OTHERS_READ)) {
            updated.add(PosixFilePermission.OTHERS_EXECUTE);
        }
        posixView.setPermissions(updated);
    }

    public static void addPortableExecutePermissions(Path file) throws IOException {
        boolean changed;
        try {
            changed = file.toFile().setExecutable(true, false);
        } catch (SecurityException | UnsupportedOperationException failure) {
            throw new IOException("Could not set executable permissions on " + file, failure);
        }
        if (!Files.isExecutable(file)) {
            throw new IOException("Could not set executable permissions on " + file + "; File.setExecutable returned " + changed);
        }
    }

    public static List<Path> unixExecutablePaths(Path installation, OSPlatform platform) {
        if (platform.isLinux()) {
            return List.of(installation.resolve("jcef_helper"), installation.resolve("chrome-sandbox"));
        }
        if (!platform.isMacOS()) {
            return List.of();
        }
        Path contents = installation.resolve("jcef_app.app/Contents");
        Path frameworks = contents.resolve("Frameworks");
        return List.of(contents.resolve("MacOS/JavaAppLauncher"), frameworks.resolve("Chromium Embedded Framework.framework/Chromium Embedded Framework"), frameworks.resolve("jcef Helper.app/Contents/MacOS/jcef Helper"), frameworks.resolve("jcef Helper (Alerts).app/Contents/MacOS/jcef Helper (Alerts)"), frameworks.resolve("jcef Helper (GPU).app/Contents/MacOS/jcef Helper (GPU)"), frameworks.resolve("jcef Helper (Plugin).app/Contents/MacOS/jcef Helper (Plugin)"), frameworks.resolve("jcef Helper (Renderer).app/Contents/MacOS/jcef Helper (Renderer)"));
    }

    private static void ensureUnixExecutables(Path installation, OSPlatform platform) {
        for (Path file : unixExecutablePaths(installation, platform)) {
            try {
                addUnixExecutePermissions(file);
            } catch (IOException e) {
                LOGGER.error("Failed to set " + file + " as executable.", e);
            }
        }
    }

    public static boolean init() {
        OSPlatform platform = OSPlatform.getPlatform();
        String configuredJcefPath = System.getProperty("jcef.path");
        if (configuredJcefPath == null || configuredJcefPath.isBlank()) {
            LOGGER.error("JCEF installation path is unavailable; the downloader must finish before CEF initialization.");
            return false;
        }
        Path jcefInstallation = Path.of(configuredJcefPath);

        // Archive modes are canonicalized during extraction. This remains a non-destructive fallback
        // for installations copied by tools that discarded executable bits.
        ensureUnixExecutables(jcefInstallation, platform);

        RinkuSettings settings = Rinku.getSettings();
        ArrayList<String> cefSwitchesList = new ArrayList<>();
        cefSwitchesList.add("--autoplay-policy=no-user-gesture-required");
        cefSwitchesList.add("--disable-features=ImmersiveReadAnything");
        if (settings.isDisableWebSecurity()) {
            cefSwitchesList.add("--disable-web-security");
        }
        if (settings.isEnableWidevineCdm()) {
            cefSwitchesList.add("--enable-widevine-cdm");
        }
        // Chromium plays audio on its own, without Minecraft's sound engine, so off-screen test clients mute it here.
        if (OffscreenTestClient.isEnabled()) {
            cefSwitchesList.add("--mute-audio");
        }
        String[] cefSwitches = cefSwitchesList.toArray(String[]::new);

        if (!CefApp.startup(cefSwitches)) {
            return false;
        }

        CefSettings cefSettings = new CefSettings();
        cefSettings.windowless_rendering_enabled = true;
        if (settings.isUsingCache()) {
            Path cachePath = resolvePersistentCefCachePath().toAbsolutePath();
            try {
                Files.createDirectories(cachePath);
                // jcef wants an absolute path, so make sure it's absolute.
                cefSettings.cache_path = cachePath.toString();
                cefSettings.persist_session_cookies = true;
                LOGGER.info("Using persistent Rinku browser data directory: {}", cachePath);
            } catch (IOException e) {
                LOGGER.warn("Failed to create persistent Rinku cache directory {}. Falling back to non-persistent browser data.", cachePath, e);
            }
        }
        cefSettings.log_severity = settings.getNativeCefLogSeverity();
        cefSettings.background_color = cefSettings.new ColorType(0, 255, 255, 255);
        // Set the user agent if there's one defined in RinkuSettings
        if (settings.getUserAgent() != null) {
            cefSettings.user_agent = settings.getUserAgent();
        } else {
            // If there is no custom defined user agent, set a user agent product.
            // Work around for Google sign-in "This browser or app may not be secure."
            cefSettings.user_agent_product = "Rinku/2";
        }

        cefAppInstance = CefApp.getInstance(cefSwitches, cefSettings);
        cefClientInstance = cefAppInstance.createClient();

        return init = true;
    }

    public static void shutdown() {
        if (isInit()) {
            init = false;
            cefClientInstance.dispose();
            cefAppInstance.dispose();
        }
    }

    /** Completes asynchronous macOS disposal before Minecraft destroys SDL and leaves AppKit main. */
    public static void finishShutdownOnRenderThread() {
        RenderSystem.assertOnRenderThread();
        if (!OSPlatform.getPlatform().isMacOS() || CefApp.getState() != CefApp.CefAppState.SHUTTING_DOWN) {
            return;
        }

        // JCEF's shutdown worker synchronously dispatches CefShutdown to AppKit main, which is
        // Minecraft's render thread with -XstartOnFirstThread. Joining that worker, or returning
        // from main before it finishes, deadlocks. Keep AppKit servicing its queued selectors
        // through SDL, without dispatching more Minecraft input or holding Rinku lifecycle locks.
        boolean terminated = awaitTermination(() -> CefApp.getState() == CefApp.CefAppState.TERMINATED, SDLEvents::SDL_PumpEvents, System::nanoTime, LockSupport::parkNanos, TimeUnit.SECONDS.toNanos(10));
        if (!terminated) {
            LOGGER.warn("CEF did not finish macOS shutdown within 10 seconds; current state: {}", CefApp.getState());
        }
    }

    static boolean awaitTermination(BooleanSupplier terminated, Runnable pumpEvents, LongSupplier nanoTime, LongConsumer pause, long timeoutNanos) {
        long started = nanoTime.getAsLong();
        boolean interrupted = Thread.interrupted();
        try {
            while (!terminated.getAsBoolean()) {
                long remaining = timeoutNanos - (nanoTime.getAsLong() - started);
                if (remaining <= 0) return false;
                pumpEvents.run();
                if (terminated.getAsBoolean()) return true;
                remaining = timeoutNanos - (nanoTime.getAsLong() - started);
                if (remaining <= 0) return false;
                // Preserve interruption without letting parkNanos turn this into a busy loop.
                interrupted |= Thread.interrupted();
                pause.accept(Math.min(remaining, TimeUnit.MILLISECONDS.toNanos(1)));
                interrupted |= Thread.interrupted();
            }
            return true;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    public static boolean isInit() {
        return init;
    }

    public static CefApp getCefApp() {
        return cefAppInstance;
    }

    public static CefClient getCefClient() {
        return cefClientInstance;
    }

    private static Path resolvePersistentCefCachePath() {
        // Off-screen test clients keep their browser data in their own game directory. Tests must never touch the browser profile
        // of the user, and Chromium lets only one process at a time use a profile, so a running game of the user would block it.
        if (OffscreenTestClient.isEnabled()) {
            return GameDirectoryUtils.getGameDirectory().toPath().resolve("rinku-test-cef-cache");
        }
        return resolvePersistentDataRoot().resolve("cef-cache");
    }

    private static Path resolvePersistentDataRoot() {
        OSPlatform platform = OSPlatform.getPlatform();
        String userHome = System.getProperty("user.home", ".");

        if (platform.isWindows()) {
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                return Path.of(localAppData).resolve("Rinku");
            }

            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData).resolve("Rinku");
            }

            return Path.of(userHome, "AppData", "Local", "Rinku");
        }

        if (platform.isMacOS()) {
            return Path.of(userHome, "Library", "Application Support", "Rinku");
        }

        String xdgDataHome = System.getenv("XDG_DATA_HOME");
        if (xdgDataHome != null && !xdgDataHome.isBlank()) {
            return Path.of(xdgDataHome).resolve("rinku");
        }

        return Path.of(userHome, ".local", "share", "rinku");
    }

}
