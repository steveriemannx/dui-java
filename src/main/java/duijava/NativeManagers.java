package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hand-written FFM bindings for the manager exports of {@code abi_media.h}:
 * {@code dui_java_color_*}, {@code dui_java_parse_color}, {@code dui_java_language_*},
 * {@code dui_java_windows}, {@code dui_java_font_has}, {@code dui_java_icon_add} and
 * {@code dui_java_dpi_*}.
 *
 * <p>dui's managers are process-wide statics reached through a singleton, which is why the
 * Java surface is a set of static utility classes ({@link Colors}, {@link Language},
 * {@link Fonts}, {@link Icons}, {@link Dpi}) rather than manager objects.
 *
 * <p>They need {@code DuiRuntime.startup()} (that is what populates them) and are
 * UI-thread-only, like the dui calls they wrap -- except {@code dpi_set}, which is a
 * process-level request that has to happen before startup to take effect.
 */
final class NativeManagers {

    private NativeManagers() {
    }

    private static final MethodHandle M_COLOR_GET =
        NativeLibrary.handle("dui_java_color_get",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_COLOR_ADD =
        NativeLibrary.handle("dui_java_color_add",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));

    private static final MethodHandle M_PARSE_COLOR =
        NativeLibrary.handle("dui_java_parse_color",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_LANGUAGE_LOAD =
        NativeLibrary.handle("dui_java_language_load",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_LANGUAGE_TRANSLATE =
        NativeLibrary.handle("dui_java_language_translate",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_WINDOWS =
        NativeLibrary.handle("dui_java_windows",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_FONT_HAS =
        NativeLibrary.handle("dui_java_font_has",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_ICON_ADD =
        NativeLibrary.handle("dui_java_icon_add",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_DPI_IS_AWARE =
        NativeLibrary.handle("dui_java_dpi_is_aware",
            FunctionDescriptor.of(JAVA_INT, ADDRESS));

    private static final MethodHandle M_DPI_AWARENESS =
        NativeLibrary.handle("dui_java_dpi_awareness",
            FunctionDescriptor.of(JAVA_INT, ADDRESS));

    private static final MethodHandle M_DPI_SET =
        NativeLibrary.handle("dui_java_dpi_set",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS));

    /** Look up a named colour; the result is a packed {@code 0xAARRGGBB} word. */
    static int colorGet(String name) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_COLOR_GET,
                NativeLibrary.utf8OrNull(arena, name), out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Register a named colour from a packed {@code 0xAARRGGBB} word. */
    static void colorAdd(String name, int argb) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_COLOR_ADD,
                NativeLibrary.utf8OrNull(arena, name), argb));
        }
    }

    /** Parse a colour the way an attribute does; the result is {@code 0xAARRGGBB}. */
    static int parseColor(String text) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_PARSE_COLOR,
                NativeLibrary.utf8OrNull(arena, text), out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Switch to another language table; whether the load succeeded. */
    static boolean languageLoad(String fileName) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_LANGUAGE_LOAD,
                NativeLibrary.utf8OrNull(arena, fileName), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** The string registered under an id; an empty string when there is none. */
    static String languageTranslate(String id) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ADDRESS);
            NativeCall.check(NativeLibrary.callInt(M_LANGUAGE_TRANSLATE,
                NativeLibrary.utf8OrNull(arena, id), out));
            return NativeCall.takeStringOrEmpty(out.get(ADDRESS, 0));
        }
    }

    /**
     * Every open window, as handles.
     *
     * <p>The framework owns the windows and the array is a shim allocation, so it is
     * copied out and released here.
     */
    static long[] windows() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment outWindows = arena.allocate(ADDRESS);
            MemorySegment outCount = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_WINDOWS, outWindows, outCount));

            int count = outCount.get(JAVA_INT, 0);
            MemorySegment array = outWindows.get(ADDRESS, 0);
            if (count <= 0 || array.address() == 0) {
                return new long[0];
            }

            long[] handles = new long[count];
            MemorySegment view = array.reinterpret((long) count * JAVA_LONG.byteSize());
            for (int index = 0; index < count; index++) {
                handles[index] = view.getAtIndex(JAVA_LONG, index);
            }
            NativeCall.free(array);
            return handles;
        }
    }

    /** Whether a font id exists (e.g. {@code "system_12"}). */
    static boolean fontHas(String fontId) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_FONT_HAS,
                NativeLibrary.utf8OrNull(arena, fontId), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /**
     * Register a themed image string as an icon.
     *
     * @return the icon id, or 0 when registration failed.
     */
    static int iconAdd(String imageString) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_ICON_ADD,
                NativeLibrary.utf8OrNull(arena, imageString), out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Whether the process is DPI aware (took over DPI handling). */
    static boolean dpiIsAware() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_DPI_IS_AWARE, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Which {@code ui::DpiAwarenessMode} is in effect. */
    static int dpiAwareness() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_DPI_AWARENESS, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Ask for a DPI awareness mode; reports the mode actually in effect. */
    static int dpiSet(int mode) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_DPI_SET, mode, out));
            return out.get(JAVA_INT, 0);
        }
    }
}
