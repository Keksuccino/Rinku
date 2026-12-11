# Testing Guidelines

## Unit tests

- Unit tests run through the `fabric` module (`sh gradlew :fabric:test`). It also runs the shared tests in `common/src/test`.
  The NeoForge test task is disabled.
- They run headless: the root `build.gradle` gives every `Test` task `java.awt.headless=true` and `apple.awt.UIElement=true`.
  Without headless mode, macOS puts the test JVM in the Dock as soon as a test loads AWT (fonts, images).
  Never remove these properties, and never start SDL, Swing, CEF or anything else that opens a window from a unit test.
  `testing/TestEnvironmentTest` checks both properties.
- The native JCEF runtime needs a running game, so unit tests never start CEF. Test the logic around it instead, like
  `BrowserCursorControllerTest` does with a fake cursor backend.
- To check a new kind of test, watch `lsappinfo list` while it runs. No process of the test may show up there with `type="Foreground"`,
  which is what gets a Dock icon, and `lsappinfo front` must never switch to it.

## Off-screen test clients

Rinku has a dev-only off-screen mode for test clients. In this mode, the client never shows its window, never takes the focus,
never touches the mouse cursor and never plays sound. Always launch test clients through `offscreen_client.sh`:

```bash
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh fabric
JAVA_HOME=$(/usr/libexec/java_home -v 25) sh offscreen_client.sh neoforge
```

- The script runs the loader's client task (`runClient`, or `Client` for Forge) with the `RINKU_TEST_OFFSCREEN=true` environment variable.
  Extra arguments get passed on to Gradle.
- By default the client uses the game directory of the normal dev client: `fabric/run_client` for Fabric and `run_client` for NeoForge.
  To test with a separate, clean game instance, set `RINKU_TEST_RUN_DIR` to another folder name, for example `RINKU_TEST_RUN_DIR=run_client_test`.
  Like the default one, it ends up in the `fabric` folder for Fabric and in the project root for NeoForge. The script passes it to the
  loader build scripts as the `rinku_client_run_dir` Gradle property. Git ignores `run_client_*` folders in both places.
- Rinku installs the JCEF runtime (about 360 MB) into `<game directory>/rinku-libraries` on the first launch of a game directory.
  To skip that download for a new game directory, copy the `rinku-libraries/jcef-v1` folder of another game directory that uses the same
  `jcef_commit` (see `gradle.properties`), for example with `ditto`, which keeps the macOS app bundles of the runtime intact.
- Off-screen clients of the same game directory run one at a time, guarded by a lock in the game directory, because they would
  overwrite each other's config backups and game files. The script compiles the loader before waiting for the lock.
- For (Neo)Forge, it sets `earlyWindowControl = false` in `<game directory>/config/fml.toml` for the run.
  The early loading window opens before any mod code runs, so the FML config is the only way to keep it closed.
- It sets `soundCategory_master:0.0` in `<game directory>/options.txt` for the run, so test clients stay silent.
  Chromium plays its audio on its own, so the master volume doesn't reach browsers. The off-screen mode mutes them through
  the `--mute-audio` switch instead.
- It also sets `onboardAccessibility:false` there, so a new game instance opens the title screen instead of the accessibility
  onboarding screen, which would wait for input.
- All of these files get restored when the script exits.
- The game log contains `[RINKU] Off-screen test client mode is active!` when the mode works.

### How it works

- `testing/OffscreenTestClient` reads the environment variable. The mode only works in a development environment.
- `MixinRenderSystem` makes SDL run the game as macOS background app, so it gets no Dock icon and can't get activated.
  The JCEF helper processes stay out of the Dock on their own.
- Minecraft creates its window hidden and shows it in `Window#show()` once the game is set up. `MixinWindow` skips the `SDL_ShowWindow`
  call there, and keeps the window windowed, because SDL shows fullscreen windows.
- On NeoForge, `MixinEarlyWindowHandoff` (neoforge module) keeps the game window hidden too. NeoForge shows it earlier, in
  `EarlyWindowHandoff#completeWindowHandoff`, after the early loading window handed over to Minecraft (also when there is no early loading window).
  `Window#show()` still runs on NeoForge afterwards, so both hooks are needed.
- `MixinInputConstants` skips the game's mouse grab and release. SDL would move the real cursor even for the hidden window,
  for example when a test enters or leaves a world.
- `CefUtil` adds the `--mute-audio` switch, and keeps the browser data (cookies, cache) in `<game directory>/rinku-test-cef-cache`
  instead of the browser profile of the user. Chromium lets only one process at a time use a profile, so a running game of the user would
  also block the test client.

### Writing in-game tests

- Rinku has no in-game test hooks. Add temporary test code (for example a hook in `MixinMinecraft#before_runTick_RINKU` that waits for the
  title screen) and remove it afterwards.
- Rinku initializes CEF once the JCEF runtime is ready and the game opens its first screen. Wait for `Rinku.isInitialized()` before you create browsers.
- Use local pages (`data:` URLs or files in the game directory) instead of real websites, so tests stay deterministic and offline.
- Browsers render into textures that the GUI draws like any other texture, so screenshots (`Screenshot.grab()`, `Screenshot.takeScreenshot()`)
  show them as usual. Wait until `RinkuBrowser#isTextureReady()` is true and the page finished loading (`isLoading()` is false).
- The hidden window gets no input from the OS. Simulate input through the game's real input handlers instead,
  for example `KeyboardHandler#keyPress` with the key of the `KeyMapping` you want to trigger, or
  `MouseHandler#onButton(handle, new MouseButtonInfo(button, 0), 1 or 0)` with SDL button numbers (1 is left, 3 is right).
  Screens forward such input to their browsers, like `ExampleScreen` does.
- Never call window or cursor functions of SDL from test code (showing, raising or focusing the window, moving the cursor).
- There is no window to close, so test code has to call `Minecraft#stop()` when it's done. If a run hangs, stop its Gradle process.
