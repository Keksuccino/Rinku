package de.keksuccino.rinku.filedialog;

import org.cef.browser.CefBrowser;
import org.cef.callback.CefFileDialogCallback;
import org.cef.handler.CefDialogHandler;
import org.cef.handler.CefDialogHandler.FileDialogMode;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Vector;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RinkuDialogHandlerTest {

    private final Queue<Runnable> tasks = new ArrayDeque<>();
    private final AtomicBoolean cefRunning = new AtomicBoolean(true);
    private final AtomicBoolean browserValid = new AtomicBoolean(true);
    private final RecordingCallback callback = new RecordingCallback();

    @Test
    void neverFallsBackToTheCefDialogWhenReplacingIt() {
        RinkuDialogHandler handler = handler(true, (request, abandoned) -> {
            throw new IOException("Expected by the test");
        });

        assertTrue(open(handler, callback));
        // CEF only accepts results after the handler returned
        assertEquals(List.of(), callback.results);
        tasks.remove().run();
        assertEquals(List.of(List.of()), callback.results);
    }

    @Test
    void usesTheCefDialogOnOtherPlatforms() {
        assertFalse(open(handler(false, (request, abandoned) -> List.of("/unexpected")), callback));
        assertTrue(tasks.isEmpty());
        assertEquals(List.of(), callback.results);
    }

    @Test
    void returnsTheSelectionToCef() {
        assertTrue(open(handler(true, (request, abandoned) -> List.of("C:\\a.png", "C:\\b.png")), callback));
        tasks.remove().run();
        assertEquals(List.of(List.of("C:\\a.png", "C:\\b.png")), callback.results);
    }

    @Test
    void firstRegisteredHandlerThatAcceptsOwnsTheDialog() {
        List<String> calls = new ArrayList<>();
        RinkuDialogHandler handler = handler(true, (request, abandoned) -> List.of("/unexpected"));
        handler.addHandler(registeredHandler("ignores", false, calls));
        handler.addHandler(registeredHandler("accepts", true, calls));
        handler.addHandler(registeredHandler("late", true, calls));

        assertTrue(open(handler, callback));
        assertEquals(List.of("ignores", "accepts"), calls);
        assertTrue(tasks.isEmpty());
    }

    @Test
    void cancelsAdditionalDialogsWhileOneIsOpen() {
        RecordingCallback second = new RecordingCallback();
        AtomicReference<RinkuDialogHandler> handler = new AtomicReference<>();
        handler.set(handler(true, (request, abandoned) -> {
            open(handler.get(), second);
            tasks.remove().run();
            return List.of("/first");
        }));

        open(handler.get(), callback);
        tasks.remove().run();
        assertEquals(List.of(List.of()), second.results);
        assertEquals(List.of(List.of("/first")), callback.results);
    }

    @Test
    void abandonsTheDialogWhenItsBrowserCloses() {
        AtomicReference<List<Boolean>> states = new AtomicReference<>();
        open(handler(true, (request, abandoned) -> {
            boolean before = abandoned.getAsBoolean();
            browserValid.set(false);
            states.set(List.of(before, abandoned.getAsBoolean()));
            return List.of();
        }), callback);
        tasks.remove().run();
        assertEquals(List.of(false, true), states.get());
        assertEquals(List.of(List.of()), callback.results);
    }

    @Test
    void leavesTheNativeCallbackAloneAfterCefShutDown() {
        open(handler(true, (request, abandoned) -> {
            cefRunning.set(false);
            assertTrue(abandoned.getAsBoolean());
            return List.of("/late");
        }), callback);
        tasks.remove().run();
        assertEquals(List.of(), callback.results);
    }

    @Test
    void convertsCefFiltersToFileTypes() {
        FileDialogRequest request = request(vector("image/*", ".tar.gz", "Text|.txt;.md"), vector(".png;.jpg", ".tar.gz", "Text|.txt;.md"), vector("Images", "", ""));

        assertEquals(List.of(
                new FileDialogRequest.Filter("", List.of("png", "jpg", "gz", "txt", "md")),
                new FileDialogRequest.Filter("Images", List.of("png", "jpg")),
                new FileDialogRequest.Filter("", List.of("gz")),
                new FileDialogRequest.Filter("Text", List.of("txt", "md"))
        ), request.filters());
        assertFalse(request.preferAllFiles());
    }

    @Test
    void showsAllFilesWhenAnExtensionIsUnknown() {
        // CEF passes unknown MIME types as their own "extension"
        FileDialogRequest unknown = request(vector("application/x-unknown", ".png"), vector("application/x-unknown", ".png"), vector());
        assertEquals(List.of(new FileDialogRequest.Filter("", List.of("png"))), unknown.filters());
        assertTrue(unknown.preferAllFiles());

        FileDialogRequest unfiltered = request(vector(), null, null);
        assertEquals(List.of(), unfiltered.filters());
        assertTrue(unfiltered.preferAllFiles());
    }

    private FileDialogRequest request(Vector<String> filters, Vector<String> extensions, Vector<String> descriptions) {
        AtomicReference<FileDialogRequest> received = new AtomicReference<>();
        RinkuDialogHandler handler = handler(true, (request, abandoned) -> {
            received.set(request);
            return List.of();
        });
        handler.onFileDialog(browser(), FileDialogMode.FILE_DIALOG_OPEN, null, null, filters, extensions, descriptions, callback);
        tasks.remove().run();
        return received.get();
    }

    private RinkuDialogHandler handler(boolean replaceCefDialog, RinkuDialogHandler.FileDialog dialog) {
        return new RinkuDialogHandler(replaceCefDialog, dialog, cefRunning::get, () -> "", tasks::add);
    }

    private boolean open(RinkuDialogHandler handler, CefFileDialogCallback callback) {
        return handler.onFileDialog(browser(), FileDialogMode.FILE_DIALOG_OPEN, "", "", vector(), vector(), vector(), callback);
    }

    private CefBrowser browser() {
        return (CefBrowser) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{CefBrowser.class}, (proxy, method, arguments) -> method.getName().equals("isValid") ? browserValid.get() : null);
    }

    private static CefDialogHandler registeredHandler(String name, boolean accepts, List<String> calls) {
        return new CefDialogHandler() {
            @Override
            public boolean onFileDialog(CefBrowser browser, FileDialogMode mode, String title, String defaultFilePath, Vector<String> acceptFilters, Vector<String> acceptExtensions, Vector<String> acceptDescriptions, CefFileDialogCallback callback) {
                calls.add(name);
                return accepts;
            }
        };
    }

    private static Vector<String> vector(String... values) {
        return new Vector<>(List.of(values));
    }

    /** Records an empty list for canceled dialogs. */
    private static final class RecordingCallback implements CefFileDialogCallback {

        private final List<List<String>> results = new ArrayList<>();

        @Override
        public void Continue(Vector<String> filePaths) {
            results.add(List.copyOf(filePaths));
        }

        @Override
        public void Cancel() {
            results.add(List.of());
        }

    }

}
