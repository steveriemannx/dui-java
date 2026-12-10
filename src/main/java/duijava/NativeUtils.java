package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hand-written FFM bindings for the utility half of {@code abi_media.h}:
 * {@code dui_java_filepath_*}, the clipboard, {@code dui_java_open_url},
 * {@code dui_java_show_message_box} and the {@code dui_java_file_dialog_*} family.
 *
 * <p>{@code FilePath} has no object handle: every export takes a UTF-8 path string and
 * does the work on a stack value, which is why {@link FilePath} is a value-like class and
 * not a {@link DuiObject}. Those calls touch no dui state and may run on any thread.
 *
 * <p>Everything else here is UI-thread-only: the dialogs block until the user answers and
 * a cancelled dialog is reported as status {@code OK} with {@code out_ok = 0}, not as an
 * error, so the wrapper methods return {@code null}.
 */
final class NativeUtils {

    private NativeUtils() {
    }

    // ---- dui_java_filepath_* ----------------------------------------------

    private static final MethodHandle M_FILEPATH_FLAGS =
        NativeLibrary.handle("dui_java_filepath_flags",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_TO_STRING =
        NativeLibrary.handle("dui_java_filepath_to_string",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_FILE_NAME =
        NativeLibrary.handle("dui_java_filepath_file_name",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_FILE_EXTENSION =
        NativeLibrary.handle("dui_java_filepath_file_extension",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_PARENT_PATH =
        NativeLibrary.handle("dui_java_filepath_parent_path",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_JOIN =
        NativeLibrary.handle("dui_java_filepath_join",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_ABSOLUTE =
        NativeLibrary.handle("dui_java_filepath_absolute",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILEPATH_CREATE_DIRECTORIES =
        NativeLibrary.handle("dui_java_filepath_create_directories",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    // ---- clipboard and system utilities -----------------------------------

    private static final MethodHandle M_CLIPBOARD_GET_TEXT =
        NativeLibrary.handle("dui_java_clipboard_get_text",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_CLIPBOARD_SET_TEXT =
        NativeLibrary.handle("dui_java_clipboard_set_text",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_OPEN_URL =
        NativeLibrary.handle("dui_java_open_url",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_SHOW_MESSAGE_BOX =
        NativeLibrary.handle("dui_java_show_message_box",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS));

    // ---- file dialogs -----------------------------------------------------

    private static final MethodHandle M_FILE_DIALOG_OPEN_FILE =
        NativeLibrary.handle("dui_java_file_dialog_open_file",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILE_DIALOG_SAVE_FILE =
        NativeLibrary.handle("dui_java_file_dialog_save_file",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILE_DIALOG_OPEN_FILES =
        NativeLibrary.handle("dui_java_file_dialog_open_files",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS, JAVA_INT, ADDRESS, ADDRESS, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_FILE_DIALOG_BROWSE_FOLDER =
        NativeLibrary.handle("dui_java_file_dialog_browse_folder",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS, ADDRESS));

    private static final MethodHandle M_FILE_DIALOG_BROWSE_FOLDERS =
        NativeLibrary.handle("dui_java_file_dialog_browse_folders",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS,
                ADDRESS, ADDRESS, ADDRESS));

    // ---- FilePath ---------------------------------------------------------

    /** All path predicates at once, as a {@code DuiJavaFilePathFlags} bit mask. */
    static int filepathFlags(String path) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_FILEPATH_FLAGS,
                NativeLibrary.utf8OrNull(arena, path), out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** The path in dui's lexically normalised form. */
    static String filepathToString(String path) {
        return takeText(M_FILEPATH_TO_STRING, path);
    }

    /** The file name component, including its extension. */
    static String filepathFileName(String path) {
        return takeText(M_FILEPATH_FILE_NAME, path);
    }

    /** The file extension, including the leading dot. */
    static String filepathFileExtension(String path) {
        return takeText(M_FILEPATH_FILE_EXTENSION, path);
    }

    /** The parent directory of the normalised path; empty when there is no parent. */
    static String filepathParentPath(String path) {
        return takeText(M_FILEPATH_PARENT_PATH, path);
    }

    /** Join two paths with dui's own joiner; either side may be empty. */
    static String filepathJoin(String left, String right) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ADDRESS);
            NativeCall.check(NativeLibrary.callInt(M_FILEPATH_JOIN,
                NativeLibrary.utf8OrNull(arena, left),
                NativeLibrary.utf8OrNull(arena, right), out));
            return NativeCall.takeStringOrEmpty(out.get(ADDRESS, 0));
        }
    }

    /** Make a path absolute against the process's working directory. */
    static String filepathAbsolute(String path) {
        return takeText(M_FILEPATH_ABSOLUTE, path);
    }

    /**
     * Create a directory and every missing parent.
     *
     * @return whether the directories exist afterwards.
     */
    static boolean filepathCreateDirectories(String path) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_FILEPATH_CREATE_DIRECTORIES,
                NativeLibrary.utf8OrNull(arena, path), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    // ---- clipboard and system utilities -----------------------------------

    /**
     * The clipboard's text.
     *
     * @return {@code null} when the clipboard is empty or holds a non-text format (dui
     *     does not distinguish those two cases).
     */
    static String clipboardGetText() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment outText = arena.allocate(ADDRESS);
            MemorySegment outHasText = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_CLIPBOARD_GET_TEXT, outText, outHasText));
            if (outHasText.get(JAVA_INT, 0) == 0) {
                return null;
            }
            return NativeCall.takeStringOrEmpty(outText.get(ADDRESS, 0));
        }
    }

    /** Put UTF-8 text on the clipboard; whether the platform accepted it. */
    static boolean clipboardSetText(String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_CLIPBOARD_SET_TEXT,
                NativeLibrary.utf8OrNull(arena, text), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Open a URL with the system's default handler. */
    static boolean openUrl(String url) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_OPEN_URL,
                NativeLibrary.utf8OrNull(arena, url), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Show a native modal message box owned by {@code parentWindow} (0 = application). */
    static void showMessageBox(long parentWindow, String content, String title) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_SHOW_MESSAGE_BOX, parentWindow,
                NativeLibrary.utf8OrNull(arena, content),
                NativeLibrary.utf8OrNull(arena, title)));
        }
    }

    // ---- file dialogs -----------------------------------------------------

    /** Ask for one file to open; {@code null} when cancelled. */
    static String fileDialogOpenFile(long parentWindow, String[] names, String[] patterns,
                                     String defaultExtension, String fileName,
                                     String startDirectory) {
        return singlePath(M_FILE_DIALOG_OPEN_FILE, parentWindow, names, patterns,
            defaultExtension, fileName, startDirectory);
    }

    /** Ask for the file to save to; {@code null} when cancelled. */
    static String fileDialogSaveFile(long parentWindow, String[] names, String[] patterns,
                                     String defaultExtension, String fileName,
                                     String startDirectory) {
        return singlePath(M_FILE_DIALOG_SAVE_FILE, parentWindow, names, patterns,
            defaultExtension, fileName, startDirectory);
    }

    /** Ask for several files to open; {@code null} when cancelled. */
    static String[] fileDialogOpenFiles(long parentWindow, String[] names, String[] patterns,
                                        String defaultExtension, String startDirectory) {
        return multiplePaths(M_FILE_DIALOG_OPEN_FILES, parentWindow, names, patterns,
            defaultExtension, startDirectory);
    }

    /** Ask for one folder; {@code null} when cancelled. */
    static String fileDialogBrowseFolder(long parentWindow, String startDirectory) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment outPath = arena.allocate(ADDRESS);
            MemorySegment outOk = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_FILE_DIALOG_BROWSE_FOLDER, parentWindow,
                NativeLibrary.utf8OrNull(arena, startDirectory), outPath, outOk));
            if (outOk.get(JAVA_INT, 0) == 0) {
                return null;
            }
            return NativeCall.takeString(outPath.get(ADDRESS, 0));
        }
    }

    /** Ask for several folders; {@code null} when cancelled. */
    static String[] fileDialogBrowseFolders(long parentWindow, String startDirectory) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment outPaths = arena.allocate(ADDRESS);
            MemorySegment outCount = arena.allocate(JAVA_INT);
            MemorySegment outOk = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_FILE_DIALOG_BROWSE_FOLDERS, parentWindow,
                NativeLibrary.utf8OrNull(arena, startDirectory), outPaths, outCount, outOk));
            if (outOk.get(JAVA_INT, 0) == 0) {
                return null;
            }
            return NativeCall.takeStringArray(outPaths.get(ADDRESS, 0),
                outCount.get(JAVA_INT, 0));
        }
    }

    // ---- helpers ----------------------------------------------------------

    /** The shared body of {@code open_file} and {@code save_file}. */
    private static String singlePath(MethodHandle handle, long parentWindow, String[] names,
                                     String[] patterns, String defaultExtension,
                                     String fileName, String startDirectory) {
        try (Arena arena = Arena.ofConfined()) {
            int count = names == null ? 0 : names.length;
            MemorySegment outPath = arena.allocate(ADDRESS);
            MemorySegment outOk = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(handle, parentWindow,
                writeStringArray(arena, names), writeStringArray(arena, patterns), count,
                NativeLibrary.utf8OrNull(arena, defaultExtension),
                NativeLibrary.utf8OrNull(arena, fileName),
                NativeLibrary.utf8OrNull(arena, startDirectory), outPath, outOk));
            if (outOk.get(JAVA_INT, 0) == 0) {
                return null;
            }
            return NativeCall.takeString(outPath.get(ADDRESS, 0));
        }
    }

    /** The shared body of {@code open_files} (the only multi-file dialog). */
    private static String[] multiplePaths(MethodHandle handle, long parentWindow,
                                          String[] names, String[] patterns,
                                          String defaultExtension, String startDirectory) {
        try (Arena arena = Arena.ofConfined()) {
            int count = names == null ? 0 : names.length;
            MemorySegment outPaths = arena.allocate(ADDRESS);
            MemorySegment outCount = arena.allocate(JAVA_INT);
            MemorySegment outOk = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(handle, parentWindow,
                writeStringArray(arena, names), writeStringArray(arena, patterns), count,
                NativeLibrary.utf8OrNull(arena, defaultExtension),
                NativeLibrary.utf8OrNull(arena, startDirectory), outPaths, outCount, outOk));
            if (outOk.get(JAVA_INT, 0) == 0) {
                return null;
            }
            return NativeCall.takeStringArray(outPaths.get(ADDRESS, 0),
                outCount.get(JAVA_INT, 0));
        }
    }

    /**
     * Write a {@code const char*[]} for the dialog filter arrays.
     *
     * @return the array, or {@code MemorySegment.NULL} when there is no filter.
     */
    private static MemorySegment writeStringArray(Arena arena, String[] values) {
        if (values == null || values.length == 0) {
            return MemorySegment.NULL;
        }
        MemorySegment array = arena.allocate(ADDRESS, values.length);
        for (int index = 0; index < values.length; index++) {
            array.setAtIndex(ADDRESS, index, NativeLibrary.utf8OrNull(arena, values[index]));
        }
        return array;
    }

    /** Call a {@code (path, char**) -> int} query and take its owned string. */
    private static String takeText(MethodHandle handle, String path) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ADDRESS);
            NativeCall.check(NativeLibrary.callInt(handle,
                NativeLibrary.utf8OrNull(arena, path), out));
            return NativeCall.takeStringOrEmpty(out.get(ADDRESS, 0));
        }
    }
}
