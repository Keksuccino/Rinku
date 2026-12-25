package de.keksuccino.rinku.filedialog;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.JFileChooser;
import javax.swing.UIManager;
import java.awt.GraphicsEnvironment;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

@ExtendWith(SwingEventThreadExtension.class)
class FileDialogProcessTest {

    private static final FileDialogRequest.Filter IMAGES = new FileDialogRequest.Filter("Images", List.of("png", "jpg"));

    @TempDir
    Path directory;

    @BeforeAll
    static void useHeadlessLookAndFeel() throws Exception {
        assertTrue(GraphicsEnvironment.isHeadless(), "Tests must never open windows");
        UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
    }

    @Test
    void requestAndSelectionSurviveTheTransfer() throws IOException {
        FileDialogRequest request = new FileDialogRequest(FileDialogRequest.Mode.SAVE, "\"Títle\" & 日本語", "C:\\Users\\Тест\\a b.png", List.of(IMAGES), true, "Replace?");
        request.write(directory.resolve("request"));
        assertEquals(request, FileDialogRequest.read(directory.resolve("request")));

        List<String> paths = List.of("C:\\Users\\Тест\\日本語.png", "C:\\b c.png");
        FileDialogProcess.writeSelection(directory.resolve("selection"), paths);
        assertEquals(paths, FileDialogProcess.readSelection(directory.resolve("selection")));
        assertEquals(List.of(), FileDialogProcess.readSelection(directory.resolve("missing")));
    }

    @Test
    void chooserFollowsTheRequestedMode() {
        JFileChooser multiple = chooser(FileDialogRequest.Mode.OPEN_MULTIPLE, directory.toString());
        assertTrue(multiple.isMultiSelectionEnabled());
        assertEquals(JFileChooser.OPEN_DIALOG, multiple.getDialogType());
        assertEquals(directory.toFile(), multiple.getCurrentDirectory());

        assertEquals(JFileChooser.DIRECTORIES_ONLY, chooser(FileDialogRequest.Mode.OPEN_FOLDER, "").getFileSelectionMode());

        JFileChooser save = chooser(FileDialogRequest.Mode.SAVE, directory.resolve("download.zip").toString());
        assertEquals(JFileChooser.SAVE_DIALOG, save.getDialogType());
        assertEquals(directory.resolve("download.zip").toFile(), save.getSelectedFile());
    }

    @Test
    void preselectsAcceptedTypesButKeepsAllFilesAvailable() {
        JFileChooser filtered = FileDialogProcess.createChooser(new FileDialogRequest(FileDialogRequest.Mode.OPEN, "", "", List.of(IMAGES), false, ""));
        assertTrue(filtered.getFileFilter().accept(new File("a.PNG")));
        assertFalse(filtered.getFileFilter().accept(new File("a.txt")));
        assertSame(filtered.getAcceptAllFileFilter(), filtered.getChoosableFileFilters()[1]);

        JFileChooser unfiltered = FileDialogProcess.createChooser(new FileDialogRequest(FileDialogRequest.Mode.OPEN, "", "", List.of(IMAGES), true, ""));
        assertSame(unfiltered.getAcceptAllFileFilter(), unfiltered.getFileFilter());
    }

    @Test
    void onlyAcceptsSelectionsThatFitTheMode() throws IOException {
        File file = Files.createFile(directory.resolve("file.txt")).toFile();
        File missing = directory.resolve("missing.txt").toFile();

        assertTrue(isUsable(FileDialogRequest.Mode.OPEN, file));
        assertFalse(isUsable(FileDialogRequest.Mode.OPEN, missing));
        assertFalse(isUsable(FileDialogRequest.Mode.OPEN, directory.toFile()));
        assertFalse(isUsable(FileDialogRequest.Mode.OPEN, null));
        assertTrue(isUsable(FileDialogRequest.Mode.OPEN_FOLDER, directory.toFile()));
        assertFalse(isUsable(FileDialogRequest.Mode.OPEN_FOLDER, file));
        assertTrue(isUsable(FileDialogRequest.Mode.SAVE, missing));
        assertFalse(isUsable(FileDialogRequest.Mode.SAVE, directory.toFile()));
        assertFalse(isUsable(FileDialogRequest.Mode.SAVE, directory.resolve("missing/file.txt").toFile()));
    }

    private static JFileChooser chooser(FileDialogRequest.Mode mode, String defaultPath) {
        return FileDialogProcess.createChooser(request(mode, defaultPath));
    }

    private static boolean isUsable(FileDialogRequest.Mode mode, File selection) {
        JFileChooser chooser = chooser(mode, "");
        chooser.setSelectedFile(selection);
        return FileDialogProcess.isUsable(chooser, request(mode, ""));
    }

    private static FileDialogRequest request(FileDialogRequest.Mode mode, String defaultPath) {
        return new FileDialogRequest(mode, "", defaultPath, List.of(), true, "");
    }

}
