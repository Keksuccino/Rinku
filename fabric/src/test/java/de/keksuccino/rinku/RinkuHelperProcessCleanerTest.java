package de.keksuccino.rinku;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RinkuHelperProcessCleanerTest {

    private static final Path LIBRARIES = Path.of("game", "rinku-libraries").toAbsolutePath();
    private static final Path HELPER = LIBRARIES.resolve("jcef-v1").resolve("windows_amd64").resolve("commit").resolve("jcef_helper.exe");

    private final List<String> terminated = new ArrayList<>();

    @Test
    void terminatesHelpersOfDeadGamesButKeepsHelpersOfRunningGames() {
        ProcessHandle runningGame = process("game", Path.of("javaw.exe"), null, true);

        int count = terminateOrphans(process("orphan 1", HELPER, null, true), process("running", HELPER, runningGame, true), process("orphan 2", HELPER, null, true));

        assertEquals(List.of("orphan 1", "orphan 2"), terminated);
        assertEquals(2, count);
    }

    @Test
    void neverTouchesProcessesThatAreNotHelpersOfThisLibrariesDirectory() {
        Path otherLibraries = LIBRARIES.resolveSibling("rinku-libraries-2").resolve("jcef_helper.exe");

        int count = terminateOrphans(process("other executable", HELPER.resolveSibling("other.exe"), null, true), process("other directory", otherLibraries, null, true), process("unknown executable", null, null, true));

        assertEquals(List.of(), terminated);
        assertEquals(0, count);
    }

    @Test
    void countsOnlyHelpersThatCouldBeTerminated() {
        assertEquals(1, terminateOrphans(process("protected", HELPER, null, false), process("orphan", HELPER, null, true)));
    }

    private int terminateOrphans(ProcessHandle... processes) {
        return RinkuHelperProcessCleaner.terminateHelpers(Stream.of(processes), LIBRARIES, RinkuHelperProcessCleaner::isOrphaned);
    }

    private ProcessHandle process(String name, Path executable, ProcessHandle parent, boolean terminable) {
        ProcessHandle.Info info = (ProcessHandle.Info) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ProcessHandle.Info.class}, (proxy, method, arguments) -> switch (method.getName()) {
            case "command" -> Optional.ofNullable(executable).map(Path::toString);
            default -> throw new UnsupportedOperationException(method.getName());
        });
        return (ProcessHandle) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{ProcessHandle.class}, (proxy, method, arguments) -> switch (method.getName()) {
            case "info" -> info;
            case "parent" -> Optional.ofNullable(parent);
            case "destroyForcibly" -> {
                if (terminable) terminated.add(name);
                yield terminable;
            }
            default -> throw new UnsupportedOperationException(method.getName());
        });
    }

}
