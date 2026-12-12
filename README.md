<p align="center">
<img width="100" alt="rinku_icon" src="https://github.com/user-attachments/assets/900ef024-282d-4d88-a5c2-01234c084faa" />
</p>

## About

Rinku is a library mod for rendering a Chromium-based browser in Minecraft.

**Support & Discussion:** https://discord.gg/rhayah27GC

**Current Chromium version:** `151.0.7922.34`

## Supported Platforms

- Windows 10/11 (x86_64, arm64)*
- macOS 11 or greater (Intel, Apple Silicon)
- GNU Linux glibc 2.31 or greater (x86_64, arm64)**

**This mod will not work on Android.**

## Using Rinku in Your Projects

Snapshots and releases are mirrored on a static Maven repository hosted at `https://keksuccino.github.io/maven/`. Add the repository to your build script, then depend on the loader-specific artifact you need. Artifacts follow the pattern `de.keksuccino:<mod_id>-<loader>:<mod_version>-<minecraft_version>`.

### Fabric

```groovy
repositories {
    maven { url = "https://keksuccino.github.io/maven/" }
}

dependencies {
    implementation "de.keksuccino:rinku-fabric:3.0.6-26.4"
}
```

Use a published Rinku version for your target Minecraft version. The coordinates above describe this branch's target artifact and become available after publication. Minecraft 26.4 uses unobfuscated Loom, so use `implementation` to make Rinku available in development.

### NeoForge

```groovy
repositories {
    maven { url = "https://keksuccino.github.io/maven/" }
}

dependencies {
    implementation "de.keksuccino:rinku-neoforge:3.0.6-26.4"
}
```

NeoForge ships deobfuscated jars by default, so the dependency can be declared with a plain `implementation`. Replace the Rinku and Minecraft version as required.

## Building & Modifying Rinku

This branch targets Minecraft 26.4 with Java 25. Use the included Gradle 9.9.4 wrapper. See `TESTING_GUIDELINES.md` for running the tests and off-screen test clients.

Minecraft 26.4 uses SDL input. Forward Minecraft `KeyEvent` objects directly to `RinkuBrowser.sendKeyPress(event)` and `sendKeyRelease(event)`. The integer input methods accept Minecraft's SDL key, mouse-button, and modifier values from `InputConstants`. The optional `scanCode` argument is an OS-native code; pass `0` to let JCEF resolve it, since SDL scancodes are not OS-native codes. Call `setFocus(true)` when the browser gains focus and `setFocus(false)` when it loses focus so Minecraft can deliver committed text to the correct input owner. While the browser has keyboard focus, also return `true` from your screen's `isInputCaptured()`, like vanilla does for a focused `EditBox`. Otherwise Minecraft treats arrow keys, Space and Enter as keyboard navigation and hides the mouse cursor, and other key presses can trigger the global Friends key mapping. Browser textures use the RenderPearl GPU API on both OpenGL and Vulkan.

The build resolves the JCEF Java binary and source JARs from the `Keksuccino/jcef-rinku` GitHub release selected by `jcef_commit` in `gradle.properties`; no submodule checkout is required. When updating JCEF, select a lowercase 40-character commit that has a matching `java-cef-<commit>` release containing both `jcef-rinku.jar` and `jcef-rinku-sources.jar`. The same compiled identity selects the matching native runtime release. JCEF classes are flat-merged into Rinku binaries and the upstream source classifier is flat-merged into every Rinku sources JAR, so published metadata needs no transitive JCEF dependency and consumers still receive JCEF sources.

In-game, there is a demo browser if you press F12 after you're loaded into a world (the demo browser only exists when you're running from a development environment).

### JCEF runtime cache and checksum trust

Rinku validates each downloaded runtime archive against the `.sha256` file supplied by the selected endpoint before extraction. This establishes consistency with that endpoint; it is not an independent publisher signature. Mirror policy affects where a missing runtime is downloaded from, while completed cache entries are source-agnostic.

Each complete installation is published atomically under `<game instance>/rinku-libraries/jcef-v1/<platform>/<java-cef commit>`. Rinku reuses only the structurally valid entry for the exact commit compiled into the mod. `skip-download=true` therefore requires that exact completed entry to exist already.

## Clearing Rinku Cache

Rinku skips the downloader screen once it detects that the exact compiled JCEF runtime is complete. Remove the following paths when needed:

- **JCEF runtime installations:** `<game instance>/rinku-libraries`. Development game instances are `<repo>/fabric/run_client` for Fabric and `<repo>/run_client` for NeoForge with the supplied run configurations.
- **Config overrides:** `<game instance>/config/rinku/rinku.properties` (delete or edit this file if it sets `skip-download=true`).
- **Persistent browser data:** `%LOCALAPPDATA%\Rinku\cef-cache` on Windows, `~/Library/Application Support/Rinku/cef-cache` on macOS, or `${XDG_DATA_HOME:-~/.local/share}/rinku/cef-cache` on Linux.

Stop every Minecraft instance using a cache before removing it. Rinku intentionally never auto-deletes completed directories for older commits; delete the selected completed commit directory, or the whole `rinku-libraries` tree, manually only while those instances are stopped.

After clearing these locations, restart the game and the Download screen will reappear to fetch a fresh Chromium bundle.
