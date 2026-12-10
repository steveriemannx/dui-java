package duijava;

import java.util.List;

/**
 * The native open/save dialogs. All methods block until the user answers and must be
 * called on the UI thread; a cancelled dialog returns {@code null}.
 */
public final class FileDialog {

    private FileDialog() {
    }

    /** One filter entry in a file dialog: a label and a wildcard pattern. */
    public record FileType(String label, String pattern) {

        public FileType {
            if (label == null) {
                throw new NullPointerException("label");
            }
            if (pattern == null) {
                throw new NullPointerException("pattern");
            }
        }
    }

    /** Ask for a file to open. Returns the path, or {@code null} when cancelled. */
    public static String openFile() {
        return openFile(null, null);
    }

    /** Ask for a file to open. Returns the path, or {@code null} when cancelled. */
    public static String openFile(Window window) {
        return openFile(window, null);
    }

    /** Ask for a file to open. Returns the path, or {@code null} when cancelled. */
    public static String openFile(Window window, List<FileType> fileTypes) {
        return openFile(window, fileTypes, "", "", "");
    }

    /** Ask for a file to open. Returns the path, or {@code null} when cancelled. */
    public static String openFile(Window window, List<FileType> fileTypes,
                                  String defaultExtension, String fileName,
                                  String startDirectory) {
        return NativeUtils.fileDialogOpenFile(handleOf(window), labels(fileTypes),
            patterns(fileTypes), orEmpty(defaultExtension), orEmpty(fileName),
            orEmpty(startDirectory));
    }

    /** Ask for a file to save to. Returns the path, or {@code null} when cancelled. */
    public static String saveFile() {
        return saveFile(null, null);
    }

    /** Ask for a file to save to. Returns the path, or {@code null} when cancelled. */
    public static String saveFile(Window window) {
        return saveFile(window, null);
    }

    /** Ask for a file to save to. Returns the path, or {@code null} when cancelled. */
    public static String saveFile(Window window, List<FileType> fileTypes) {
        return saveFile(window, fileTypes, "", "", "");
    }

    /** Ask for a file to save to. Returns the path, or {@code null} when cancelled. */
    public static String saveFile(Window window, List<FileType> fileTypes,
                                  String defaultExtension, String fileName,
                                  String startDirectory) {
        return NativeUtils.fileDialogSaveFile(handleOf(window), labels(fileTypes),
            patterns(fileTypes), orEmpty(defaultExtension), orEmpty(fileName),
            orEmpty(startDirectory));
    }

    /** Ask for several files to open. Returns the paths, or {@code null} when cancelled. */
    public static String[] openFiles() {
        return openFiles(null, null);
    }

    /** Ask for several files to open. Returns the paths, or {@code null} when cancelled. */
    public static String[] openFiles(Window window, List<FileType> fileTypes) {
        return openFiles(window, fileTypes, "", "");
    }

    /** Ask for several files to open. Returns the paths, or {@code null} when cancelled. */
    public static String[] openFiles(Window window, List<FileType> fileTypes,
                                     String defaultExtension, String startDirectory) {
        return NativeUtils.fileDialogOpenFiles(handleOf(window), labels(fileTypes),
            patterns(fileTypes), orEmpty(defaultExtension), orEmpty(startDirectory));
    }

    /** Ask for a folder. Returns the path, or {@code null} when cancelled. */
    public static String browseFolder() {
        return browseFolder(null, "");
    }

    /** Ask for a folder. Returns the path, or {@code null} when cancelled. */
    public static String browseFolder(Window window) {
        return browseFolder(window, "");
    }

    /** Ask for a folder. Returns the path, or {@code null} when cancelled. */
    public static String browseFolder(Window window, String startDirectory) {
        return NativeUtils.fileDialogBrowseFolder(handleOf(window), orEmpty(startDirectory));
    }

    /** Ask for several folders. Returns the paths, or {@code null} when cancelled. */
    public static String[] browseFolders() {
        return browseFolders(null, "");
    }

    /** Ask for several folders. Returns the paths, or {@code null} when cancelled. */
    public static String[] browseFolders(Window window) {
        return browseFolders(window, "");
    }

    /** Ask for several folders. Returns the paths, or {@code null} when cancelled. */
    public static String[] browseFolders(Window window, String startDirectory) {
        return NativeUtils.fileDialogBrowseFolders(handleOf(window), orEmpty(startDirectory));
    }

    private static long handleOf(Window window) {
        return window == null ? 0L : window.handle();
    }

    private static String orEmpty(String text) {
        return text == null ? "" : text;
    }

    /** The filter labels, in the parallel array the ABI takes. */
    private static String[] labels(List<FileType> fileTypes) {
        if (fileTypes == null || fileTypes.isEmpty()) {
            return null;
        }
        String[] labels = new String[fileTypes.size()];
        for (int index = 0; index < labels.length; index++) {
            labels[index] = fileTypes.get(index).label();
        }
        return labels;
    }

    /** The filter wildcards, in the parallel array the ABI takes. */
    private static String[] patterns(List<FileType> fileTypes) {
        if (fileTypes == null || fileTypes.isEmpty()) {
            return null;
        }
        String[] patterns = new String[fileTypes.size()];
        for (int index = 0; index < patterns.length; index++) {
            patterns[index] = fileTypes.get(index).pattern();
        }
        return patterns;
    }
}
