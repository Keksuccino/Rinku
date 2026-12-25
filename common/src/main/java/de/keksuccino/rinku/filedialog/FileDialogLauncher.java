package de.keksuccino.rinku.filedialog;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Shows file dialogs in a separate Java process.
 *
 * <p>File dialogs load parts of the Windows shell and the shell extensions of other installed programs into the process
 * that shows them. A crash in any of these libraries takes down the whole process, which must never be the game.
 */
final class FileDialogLauncher implements RinkuDialogHandler.FileDialog {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String OUTPUT_FILE = "output.txt";
    private static final int MAX_LOGGED_OUTPUT_BYTES = 4096;
    private static final long ABANDONED_CHECK_INTERVAL_MILLIS = 250L;
    /** All classes the dialog process needs, starting with its main class. */
    static final List<Class<?>> PROCESS_CLASSES = List.of(FileDialogProcess.class, FileDialogRequest.class, FileDialogRequest.Mode.class, FileDialogRequest.Filter.class);
    private static final List<String> JVM_OPTIONS = List.of("-Xmx256m", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-Djava.awt.headless=false");
    /** Launchers use these to pass options like agents and memory settings to the game. Every other JVM would apply them too. */
    private static final List<String> JVM_OPTION_VARIABLES = List.of("JAVA_TOOL_OPTIONS", "_JAVA_OPTIONS", "JDK_JAVA_OPTIONS");

    private final List<Class<?>> processClasses;
    private final List<String> jvmOptions;

    FileDialogLauncher() {
        this(PROCESS_CLASSES, JVM_OPTIONS);
    }

    FileDialogLauncher(List<Class<?>> processClasses, List<String> jvmOptions) {
        this.processClasses = processClasses;
        this.jvmOptions = jvmOptions;
    }

    @Override
    public List<String> show(FileDialogRequest request, BooleanSupplier abandoned) throws IOException, InterruptedException {
        Path directory = Files.createTempDirectory("rinku-file-dialog");
        try {
            copyProcessClasses(directory);
            request.write(directory.resolve(FileDialogProcess.REQUEST_FILE));
            // The look and feel of Windows uses native shell code for its icons. If that crashes, the one of Java still works.
            if (run(directory, true, abandoned) || run(directory, false, abandoned)) {
                return FileDialogProcess.readSelection(directory.resolve(FileDialogProcess.SELECTION_FILE));
            }
            throw new IOException("The file dialog process failed with every look and feel");
        } finally {
            delete(directory);
        }
    }

    /** Mod classes can be inside of nested or virtual JARs, which a plain JVM can't load, so they get copied to a normal directory. */
    private void copyProcessClasses(Path directory) throws IOException {
        for (Class<?> processClass : processClasses) {
            String resource = processClass.getName().replace('.', '/') + ".class";
            Path target = directory.resolve(resource);
            Files.createDirectories(target.getParent());
            try (InputStream input = processClass.getResourceAsStream("/" + resource)) {
                if (input == null) throw new FileNotFoundException(resource);
                Files.copy(input, target);
            }
        }
    }

    /** Returns whether the dialog worked, which includes canceled and abandoned dialogs. */
    private boolean run(Path directory, boolean systemLookAndFeel, BooleanSupplier abandoned) throws IOException, InterruptedException {
        List<String> command = new ArrayList<>();
        command.add(findJavaExecutable().toString());
        command.addAll(jvmOptions);
        // Never pass paths as arguments. The Java launcher of Windows breaks characters that are not part of the system's code
        // page, for example in user names, so the process finds everything through its working directory instead.
        command.addAll(List.of("-cp", ".", processClasses.get(0).getName(), Boolean.toString(systemLookAndFeel), Long.toString(ProcessHandle.current().pid())));

        // The output goes to a file because a full pipe would block the process
        Path outputFile = directory.resolve(OUTPUT_FILE);
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).redirectOutput(outputFile.toFile());
        JVM_OPTION_VARIABLES.forEach(builder.environment()::remove);
        Process process = builder.start();
        try {
            while (!process.waitFor(ABANDONED_CHECK_INTERVAL_MILLIS, TimeUnit.MILLISECONDS)) {
                if (abandoned.getAsBoolean()) return true;
            }
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor();
        }
        if (process.exitValue() == 0) return true;
        LOGGER.warn("[RINKU] The file dialog process failed with exit code {} (system look and feel: {}): {}", process.exitValue(), systemLookAndFeel, readOutput(outputFile));
        return false;
    }

    private static Path findJavaExecutable() throws IOException {
        Path directory = Path.of(System.getProperty("java.home"), "bin");
        // javaw.exe never opens a console window
        for (String name : List.of("javaw.exe", "java.exe", "java")) {
            Path executable = directory.resolve(name);
            if (Files.isRegularFile(executable)) return executable;
        }
        throw new FileNotFoundException("No Java executable in " + directory);
    }

    private static String readOutput(Path file) throws IOException {
        try (InputStream input = Files.newInputStream(file)) {
            return new String(input.readNBytes(MAX_LOGGED_OUTPUT_BYTES), StandardCharsets.UTF_8).strip();
        }
    }

    private static void delete(Path directory) {
        try (Stream<Path> files = Files.walk(directory)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        } catch (IOException | UncheckedIOException failure) {
            LOGGER.warn("[RINKU] Failed to delete the temporary directory of a file dialog: {}", directory, failure);
        }
    }

}
