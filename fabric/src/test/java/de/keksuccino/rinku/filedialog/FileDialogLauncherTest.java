package de.keksuccino.rinku.filedialog;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JFileChooser;
import java.awt.GraphicsEnvironment;
import java.awt.HeadlessException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Runs the launcher with real processes, but replaces the dialog with {@link FakeDialogMain}. */
@Timeout(60)
class FileDialogLauncherTest {

    private static final String SELECTED = "C:\\Users\\Тест\\日本語 \"a\".png";

    @TempDir
    Path directory;

    @Test
    void returnsTheSelectionOfTheProcess() throws Exception {
        assertEquals(List.of("true", SELECTED), show("select"));
        assertEquals(List.of(), show("cancel"));
    }

    @Test
    void retriesACrashedDialogWithoutTheSystemLookAndFeel() throws Exception {
        assertEquals(List.of("false", SELECTED), show("crash-with-system-look"));
    }

    @Test
    void survivesADialogThatAlwaysCrashes() {
        assertThrows(IOException.class, () -> show("crash"));
    }

    @Test
    void closesTheProcessOfAnAbandonedDialog() throws Exception {
        List<ProcessHandle> dialogs = new ArrayList<>();
        assertEquals(List.of(), launcher().show(request("wait"), () -> dialogs.addAll(ProcessHandle.current().children().toList())));
        assertTrue(dialogs.stream().noneMatch(ProcessHandle::isAlive));
    }

    /** The process only has the JDK and the copied classes, so a class missing in the list would break the dialog. */
    @Test
    @ExtendWith(SwingEventThreadExtension.class)
    void dialogWorksWithNothingButTheCopiedClasses() throws Exception {
        assertTrue(GraphicsEnvironment.isHeadless(), "Tests must never open windows");
        for (Class<?> processClass : FileDialogLauncher.PROCESS_CLASSES) {
            String resource = processClass.getName().replace('.', '/') + ".class";
            Path target = directory.resolve(resource);
            Files.createDirectories(target.getParent());
            Files.write(target, processClass.getResourceAsStream("/" + resource).readAllBytes());
        }
        Path requestFile = directory.resolve(FileDialogProcess.REQUEST_FILE);
        new FileDialogRequest(FileDialogRequest.Mode.OPEN, "", "", List.of(new FileDialogRequest.Filter("", List.of("png"))), false, "").write(requestFile);

        try (URLClassLoader loader = new URLClassLoader(new URL[]{directory.toUri().toURL()}, ClassLoader.getPlatformClassLoader())) {
            Class<?> requestClass = loader.loadClass(FileDialogRequest.class.getName());
            Class<?> processClass = loader.loadClass(FileDialogProcess.class.getName());
            Object request = method(requestClass, "read", Path.class).invoke(null, requestFile);
            Object chooser = method(processClass, "createChooser", requestClass).invoke(null, request);
            assertEquals(false, method(processClass, "isUsable", JFileChooser.class, requestClass).invoke(null, chooser, request));
            // Tests are headless, so everything works up to the point where the window would open
            Method show = method(processClass, "show", JFileChooser.class, requestClass);
            assertInstanceOf(HeadlessException.class, assertThrows(InvocationTargetException.class, () -> show.invoke(null, chooser, request)).getCause());
        }
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws NoSuchMethodException {
        Method method = owner.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static List<String> show(String behavior) throws IOException, InterruptedException {
        return launcher().show(request(behavior), () -> false);
    }

    private static FileDialogLauncher launcher() {
        List<Class<?>> classes = new ArrayList<>(List.of(FakeDialogMain.class));
        classes.addAll(FileDialogLauncher.PROCESS_CLASSES);
        return new FileDialogLauncher(classes, List.of("-XX:TieredStopAtLevel=1", "-Djava.awt.headless=true"));
    }

    private static FileDialogRequest request(String behavior) {
        return new FileDialogRequest(FileDialogRequest.Mode.OPEN, behavior, SELECTED, List.of(), true, "");
    }

    /** Stands in for {@link FileDialogProcess}. The title of the request selects what it does. */
    public static final class FakeDialogMain {

        public static void main(String[] args) throws Exception {
            FileDialogRequest request = FileDialogRequest.read(Path.of(FileDialogProcess.REQUEST_FILE));
            boolean systemLookAndFeel = Boolean.parseBoolean(args[0]);
            if (request.title().equals("wait")) Thread.sleep(Long.MAX_VALUE);
            if (request.title().equals("crash") || request.title().equals("crash-with-system-look") && systemLookAndFeel) Runtime.getRuntime().halt(134);
            if (!request.title().equals("cancel")) FileDialogProcess.writeSelection(Path.of(FileDialogProcess.SELECTION_FILE), List.of(args[0], request.defaultPath()));
        }

    }

}
