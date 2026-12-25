package de.keksuccino.rinku.filedialog;

import javax.swing.JDialog;
import javax.swing.JFileChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Window;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Main class of the separate Java process that shows a file dialog. {@link FileDialogLauncher} starts it.
 *
 * <p>The process has nothing but the JDK on its classpath. Never use Minecraft, CEF or library classes in here, and add
 * every class this one needs to {@link FileDialogLauncher}, including nested and anonymous ones.
 */
public final class FileDialogProcess {

    static final String REQUEST_FILE = "request.bin";
    static final String SELECTION_FILE = "selection.bin";
    private static final int MAX_DESCRIBED_EXTENSIONS = 6;

    private FileDialogProcess() {
    }

    /** Reads the request from the working directory and writes the selection to it. Arguments: whether to use the look and feel of the OS, and the PID of the game. */
    public static void main(String[] args) {
        try {
            boolean systemLookAndFeel = Boolean.parseBoolean(args[0]);
            exitWithGame(Long.parseLong(args[1]));
            FileDialogRequest request = FileDialogRequest.read(Path.of(REQUEST_FILE));
            UIManager.setLookAndFeel(systemLookAndFeel ? UIManager.getSystemLookAndFeelClassName() : UIManager.getCrossPlatformLookAndFeelClassName());
            SwingUtilities.invokeAndWait(() -> show(createChooser(request), request));
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    /** Without this, the dialog would stay open after the game got closed or crashed. */
    private static void exitWithGame(long gamePid) {
        ProcessHandle.of(gamePid).ifPresentOrElse(game -> game.onExit().thenRun(() -> Runtime.getRuntime().halt(1)), () -> Runtime.getRuntime().halt(1));
    }

    static JFileChooser createChooser(FileDialogRequest request) {
        JFileChooser chooser = new JFileChooser();
        chooser.setPreferredSize(new Dimension(820, 520));
        chooser.setDialogType(request.mode() == FileDialogRequest.Mode.SAVE ? JFileChooser.SAVE_DIALOG : JFileChooser.OPEN_DIALOG);
        chooser.setFileSelectionMode(request.mode() == FileDialogRequest.Mode.OPEN_FOLDER ? JFileChooser.DIRECTORIES_ONLY : JFileChooser.FILES_ONLY);
        chooser.setMultiSelectionEnabled(request.mode() == FileDialogRequest.Mode.OPEN_MULTIPLE);
        if (!request.title().isBlank()) chooser.setDialogTitle(request.title());
        applyFilters(chooser, request);
        applyDefaultPath(chooser, request);
        return chooser;
    }

    private static void applyFilters(JFileChooser chooser, FileDialogRequest request) {
        // Pages only suggest file types, so "All Files" always stays available, as the last entry
        chooser.setAcceptAllFileFilterUsed(false);
        for (FileDialogRequest.Filter filter : request.filters()) {
            chooser.addChoosableFileFilter(new FileNameExtensionFilter(describe(filter), filter.extensions().toArray(String[]::new)));
        }
        chooser.addChoosableFileFilter(chooser.getAcceptAllFileFilter());
        chooser.setFileFilter(request.preferAllFiles() ? chooser.getAcceptAllFileFilter() : chooser.getChoosableFileFilters()[0]);
    }

    private static String describe(FileDialogRequest.Filter filter) {
        if (!filter.description().isBlank()) return filter.description();
        String extensions = filter.extensions().stream().limit(MAX_DESCRIBED_EXTENSIONS).map(extension -> "*." + extension).collect(Collectors.joining(", "));
        return filter.extensions().size() > MAX_DESCRIBED_EXTENSIONS ? extensions + ", …" : extensions;
    }

    private static void applyDefaultPath(JFileChooser chooser, FileDialogRequest request) {
        if (request.defaultPath().isBlank()) return;
        File path = new File(request.defaultPath());
        File directory = path.isDirectory() ? path : path.getParentFile();
        if (directory != null && directory.isDirectory()) chooser.setCurrentDirectory(directory);
        if (request.mode() == FileDialogRequest.Mode.SAVE && !path.isDirectory()) {
            chooser.setSelectedFile(new File(chooser.getCurrentDirectory(), path.getName()));
        }
    }

    private static void show(JFileChooser chooser, FileDialogRequest request) {
        String title = chooser.getUI().getDialogTitle(chooser);
        // Having no owner gives the dialog its own taskbar entry. It has to stay on top because it doesn't belong to the
        // window of the game, which would cover it otherwise.
        JDialog dialog = new JDialog((Window) null, title, Dialog.ModalityType.MODELESS);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        dialog.setAlwaysOnTop(true);
        dialog.setContentPane(chooser);
        dialog.getRootPane().setDefaultButton(chooser.getUI().getDefaultButton(chooser));
        chooser.addActionListener(event -> {
            if (JFileChooser.APPROVE_SELECTION.equals(event.getActionCommand())) {
                if (!isUsable(chooser, request)) {
                    UIManager.getLookAndFeel().provideErrorFeedback(chooser);
                    return;
                }
                if (!confirmOverwrite(chooser, request, title)) return;
                try {
                    writeSelection(Path.of(SELECTION_FILE), getSelection(chooser));
                } catch (IOException failure) {
                    fail(failure);
                }
            }
            dialog.dispose();
        });
        dialog.pack();
        dialog.setLocationRelativeTo(null);
        // The process only exists for this dialog, no matter how it gets closed
        dialog.addHierarchyListener(event -> {
            if (!dialog.isDisplayable()) System.exit(0);
        });
        dialog.setVisible(true);
        dialog.toFront();
        chooser.requestFocusInWindow();
    }

    /** The chooser also approves typed names, so the selection doesn't have to exist. */
    static boolean isUsable(JFileChooser chooser, FileDialogRequest request) {
        List<String> selection = getSelection(chooser);
        if (selection.isEmpty()) return false;
        return selection.stream().map(File::new).allMatch(file -> {
            if (request.mode() == FileDialogRequest.Mode.OPEN_FOLDER) return file.isDirectory();
            if (request.mode() == FileDialogRequest.Mode.SAVE) return !file.isDirectory() && file.getParentFile() != null && file.getParentFile().isDirectory();
            return file.isFile();
        });
    }

    private static boolean confirmOverwrite(JFileChooser chooser, FileDialogRequest request, String title) {
        if (request.mode() != FileDialogRequest.Mode.SAVE || !chooser.getSelectedFile().exists()) return true;
        return JOptionPane.showConfirmDialog(chooser, request.overwriteMessage(), title, JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE) == JOptionPane.YES_OPTION;
    }

    static List<String> getSelection(JFileChooser chooser) {
        Stream<File> files = chooser.isMultiSelectionEnabled() ? Stream.of(chooser.getSelectedFiles()) : Stream.ofNullable(chooser.getSelectedFile());
        return files.map(File::getAbsolutePath).toList();
    }

    static void writeSelection(Path file, List<String> paths) throws IOException {
        try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            FileDialogRequest.writeStrings(output, paths);
        }
    }

    /** Returns an empty list if there is no selection, which means that the dialog got canceled. */
    static List<String> readSelection(Path file) throws IOException {
        if (!Files.exists(file)) return List.of();
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            return FileDialogRequest.readStrings(input);
        }
    }

    private static void fail(Throwable failure) {
        // Ends up in the log of the game, see FileDialogLauncher
        failure.printStackTrace();
        Runtime.getRuntime().halt(1);
    }

}
