package de.keksuccino.rinku;

import com.mojang.logging.LogUtils;
import org.slf4j.Logger;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Terminates JCEF helper processes that outlived the game process which started them.
 * <p>
 * On Windows, Chromium relies on the job object of its sandbox to end helpers together with their browser process. JCEF always runs
 * without that sandbox, so helpers of a crashed or killed game can stay alive and keep whole CPU cores busy. On all other platforms,
 * helpers end themselves as soon as they lose their browser process, so nothing needs to be cleaned up there.
 */
public final class RinkuHelperProcessCleaner {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String HELPER_EXECUTABLE_NAME = "jcef_helper.exe";

    private RinkuHelperProcessCleaner() {}

    /**
     * Terminates helpers left behind by dead game processes. Helpers of other running game instances stay untouched, even if these
     * instances share the libraries directory with this one. Inspects all processes of the system, so call it from a background thread.
     */
    public static void terminateOrphanedHelpers() {
        int terminated = cleanUp(ProcessHandle::allProcesses, RinkuHelperProcessCleaner::isOrphaned);
        if (terminated > 0) LOGGER.warn("[RINKU] Terminated {} JCEF helper process(es) left behind by an earlier game session.", terminated);
    }

    /** Terminates all helpers of this game process. Only call this after CEF was shut down, because running browsers need their helpers. */
    static void terminateOwnHelpers() {
        int terminated = cleanUp(ProcessHandle.current()::children, helper -> true);
        if (terminated > 0) LOGGER.warn("[RINKU] Terminated {} JCEF helper process(es) that were still running after the CEF shutdown.", terminated);
    }

    private static int cleanUp(Supplier<Stream<ProcessHandle>> processes, Predicate<ProcessHandle> condition) {
        if (!OSPlatform.getPlatform().isWindows()) return 0;
        String librariesDirectory = System.getProperty("rinku.libraries.path");
        if (librariesDirectory == null || librariesDirectory.isBlank()) return 0;
        try {
            return terminateHelpers(processes.get(), Path.of(librariesDirectory), condition);
        } catch (RuntimeException failure) {
            // Leftover helpers are not worth breaking the start or shutdown of the game
            LOGGER.warn("[RINKU] Failed to clean up leftover JCEF helper processes!", failure);
            return 0;
        }
    }

    static int terminateHelpers(Stream<ProcessHandle> processes, Path librariesDirectory, Predicate<ProcessHandle> condition) {
        int terminated = 0;
        for (ProcessHandle process : (Iterable<ProcessHandle>) processes::iterator) {
            if (isHelper(process, librariesDirectory) && condition.test(process) && process.destroyForcibly()) terminated++;
        }
        return terminated;
    }

    /**
     * Windows never assigns a new parent to a process whose parent died, and it reuses the PIDs of dead processes.
     * {@link ProcessHandle#parent()} covers both on Windows: it returns nothing if the parent is dead, or if its PID now belongs to a
     * process that started after the given one.
     */
    static boolean isOrphaned(ProcessHandle process) {
        return process.parent().isEmpty();
    }

    private static boolean isHelper(ProcessHandle process, Path librariesDirectory) {
        String command = process.info().command().orElse(null);
        if (command == null) return false;
        try {
            Path executable = Path.of(command);
            return executable.endsWith(HELPER_EXECUTABLE_NAME) && executable.startsWith(librariesDirectory);
        } catch (InvalidPathException ignored) {
            return false;
        }
    }

}
