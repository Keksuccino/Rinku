package de.keksuccino.rinku.filedialog;

import com.mojang.logging.LogUtils;
import de.keksuccino.rinku.OSPlatform;
import de.keksuccino.rinku.Rinku;
import net.minecraft.client.resources.language.I18n;
import org.cef.browser.CefBrowser;
import org.cef.callback.CefFileDialogCallback;
import org.cef.handler.CefDialogHandler;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Vector;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Handles the file dialogs of all browsers, like the ones of file inputs and downloads.
 *
 * <p>Registered handlers come first, and the first one that returns {@code true} owns the callback. Without one, Windows
 * dialogs run in a separate process, because the built-in dialog of CEF loads the Windows shell into the game and can crash
 * it. All other platforms use the dialog of CEF.
 */
public final class RinkuDialogHandler implements CefDialogHandler {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final List<CefDialogHandler> handlers = new CopyOnWriteArrayList<>();
    private final AtomicBoolean dialogOpen = new AtomicBoolean();
    private final boolean replaceCefDialog;
    private final FileDialog fileDialog;
    private final BooleanSupplier cefRunning;
    private final Supplier<String> overwriteMessage;
    private final Executor executor;

    public RinkuDialogHandler() {
        this(OSPlatform.getPlatform().isWindows(), new FileDialogLauncher(), Rinku::isInitialized, () -> I18n.get("rinku.file_dialog.overwrite"), RinkuDialogHandler::startThread);
    }

    RinkuDialogHandler(boolean replaceCefDialog, FileDialog fileDialog, BooleanSupplier cefRunning, Supplier<String> overwriteMessage, Executor executor) {
        this.replaceCefDialog = replaceCefDialog;
        this.fileDialog = fileDialog;
        this.cefRunning = cefRunning;
        this.overwriteMessage = overwriteMessage;
        this.executor = executor;
    }

    private static void startThread(Runnable task) {
        Thread thread = new Thread(task, "Rinku-File-Dialog");
        thread.setDaemon(true);
        thread.start();
    }

    public void addHandler(@NotNull CefDialogHandler handler) {
        handlers.add(handler);
    }

    @Override
    public boolean onFileDialog(CefBrowser browser, FileDialogMode mode, String title, String defaultFilePath, Vector<String> acceptFilters, Vector<String> acceptExtensions, Vector<String> acceptDescriptions, CefFileDialogCallback callback) {
        for (CefDialogHandler handler : handlers) {
            if (handler.onFileDialog(browser, mode, title, defaultFilePath, acceptFilters, acceptExtensions, acceptDescriptions, callback)) return true;
        }
        if (!replaceCefDialog) return false;
        // This runs on CEF's UI thread, which has to keep going while the dialog is open. CEF also isn't ready for the
        // result before this method returned, so even failures have to reach the callback from another thread.
        executor.execute(() -> runDialog(browser, () -> createRequest(mode, title, defaultFilePath, acceptFilters, acceptExtensions, acceptDescriptions), callback));
        return true;
    }

    private void runDialog(CefBrowser browser, Supplier<FileDialogRequest> request, CefFileDialogCallback callback) {
        List<String> paths = List.of();
        // Like CEF, cancel additional dialogs while one is open
        if (dialogOpen.compareAndSet(false, true)) {
            try {
                paths = fileDialog.show(request.get(), () -> !cefRunning.getAsBoolean() || !browser.isValid());
            } catch (IOException | RuntimeException failure) {
                LOGGER.error("[RINKU] Failed to show a file dialog!", failure);
            } catch (InterruptedException interruption) {
                Thread.currentThread().interrupt();
            } finally {
                dialogOpen.set(false);
            }
        }
        // Native callbacks are off-limits once CEF shuts down
        if (!cefRunning.getAsBoolean()) return;
        if (paths.isEmpty()) {
            callback.Cancel();
        } else {
            callback.Continue(new Vector<>(paths));
        }
    }

    private FileDialogRequest createRequest(FileDialogMode mode, @Nullable String title, @Nullable String defaultFilePath, @Nullable List<String> acceptFilters, @Nullable List<String> acceptExtensions, @Nullable List<String> acceptDescriptions) {
        FileDialogRequest.Mode requestMode = switch (mode) {
            case FILE_DIALOG_OPEN -> FileDialogRequest.Mode.OPEN;
            case FILE_DIALOG_OPEN_MULTIPLE -> FileDialogRequest.Mode.OPEN_MULTIPLE;
            case FILE_DIALOG_OPEN_FOLDER -> FileDialogRequest.Mode.OPEN_FOLDER;
            case FILE_DIALOG_SAVE -> FileDialogRequest.Mode.SAVE;
        };
        List<FileDialogRequest.Filter> filters = new ArrayList<>();
        int filterCount = acceptFilters == null ? 0 : acceptFilters.size();
        for (int i = 0; i < filterCount; i++) {
            // CEF filters are MIME types, extensions (".png"), or descriptions with extensions ("Images|.png;.jpg")
            String acceptFilter = getOrEmpty(acceptFilters, i);
            List<String> extensions = parseExtensions(getOrEmpty(acceptExtensions, i));
            if (extensions.isEmpty()) extensions = parseExtensions(acceptFilter);
            if (extensions.isEmpty()) continue;
            String description = getOrEmpty(acceptDescriptions, i);
            if (description.isBlank()) description = acceptFilter.substring(0, Math.max(acceptFilter.lastIndexOf('|'), 0));
            filters.add(new FileDialogRequest.Filter(description, extensions));
        }
        // Don't hide files of types that CEF accepts but doesn't know the extensions of
        boolean preferAllFiles = filters.isEmpty() || filters.size() < filterCount;
        if (filters.size() > 1) {
            filters.add(0, new FileDialogRequest.Filter("", filters.stream().flatMap(filter -> filter.extensions().stream()).distinct().toList()));
        }
        return new FileDialogRequest(requestMode, title == null ? "" : title, defaultFilePath == null ? "" : defaultFilePath, filters, preferAllFiles, overwriteMessage.get());
    }

    /** Parses lists like {@code ".png;.jpg"} or {@code "Images|.png;.jpg"}. Only the last part of extensions like {@code ".tar.gz"} is kept, because Java's file filters don't support more. */
    private static List<String> parseExtensions(String extensions) {
        List<String> parsed = new ArrayList<>();
        for (String extension : extensions.substring(extensions.lastIndexOf('|') + 1).split(";")) {
            String trimmed = extension.trim();
            String name = trimmed.substring(trimmed.lastIndexOf('.') + 1);
            if (trimmed.startsWith(".") && !name.isEmpty()) parsed.add(name);
        }
        return parsed;
    }

    private static String getOrEmpty(@Nullable List<String> values, int index) {
        String value = values != null && index < values.size() ? values.get(index) : null;
        return value == null ? "" : value;
    }

    interface FileDialog {

        /**
         * Shows the dialog and blocks until it's closed.
         *
         * @param abandoned Returns {@code true} once nothing waits for the result anymore, which closes the dialog.
         * @return The absolute paths of the selected files, or an empty list if the dialog got canceled.
         */
        List<String> show(FileDialogRequest request, BooleanSupplier abandoned) throws IOException, InterruptedException;

    }

}
