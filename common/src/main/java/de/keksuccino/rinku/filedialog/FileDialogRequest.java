package de.keksuccino.rinku.filedialog;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Everything {@link FileDialogProcess} needs to show one file dialog.
 *
 * <p>This class also gets loaded in the dialog process, which has nothing but the JDK on its classpath.
 * Never use Minecraft, CEF or library classes in here.
 *
 * @param defaultPath The initially selected file or directory, or an empty string.
 * @param filters The selectable file types. The first one is preselected, unless {@code preferAllFiles} is set.
 * @param overwriteMessage The localized question to ask before a save dialog returns an existing file.
 */
record FileDialogRequest(Mode mode, String title, String defaultPath, List<Filter> filters, boolean preferAllFiles, String overwriteMessage) {

    void write(Path file) throws IOException {
        try (DataOutputStream output = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(file)))) {
            output.writeUTF(mode.name());
            output.writeUTF(title);
            output.writeUTF(defaultPath);
            output.writeInt(filters.size());
            for (Filter filter : filters) {
                output.writeUTF(filter.description());
                writeStrings(output, filter.extensions());
            }
            output.writeBoolean(preferAllFiles);
            output.writeUTF(overwriteMessage);
        }
    }

    static FileDialogRequest read(Path file) throws IOException {
        try (DataInputStream input = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            Mode mode = Mode.valueOf(input.readUTF());
            String title = input.readUTF();
            String defaultPath = input.readUTF();
            int filterCount = input.readInt();
            List<Filter> filters = new ArrayList<>();
            for (int i = 0; i < filterCount; i++) filters.add(new Filter(input.readUTF(), readStrings(input)));
            return new FileDialogRequest(mode, title, defaultPath, filters, input.readBoolean(), input.readUTF());
        }
    }

    static void writeStrings(DataOutputStream output, List<String> strings) throws IOException {
        output.writeInt(strings.size());
        for (String string : strings) output.writeUTF(string);
    }

    static List<String> readStrings(DataInputStream input) throws IOException {
        int count = input.readInt();
        List<String> strings = new ArrayList<>();
        for (int i = 0; i < count; i++) strings.add(input.readUTF());
        return strings;
    }

    enum Mode {

        OPEN,
        OPEN_MULTIPLE,
        OPEN_FOLDER,
        SAVE

    }

    /**
     * @param description The localized name of the file type, or an empty string to describe it by its extensions.
     * @param extensions The accepted file extensions without leading dots, never empty.
     */
    record Filter(String description, List<String> extensions) {
    }

}
