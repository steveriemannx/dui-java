package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Locates and loads the native shim ({@code libdui_java}) and the FFM bridge over it.
 *
 * <p>The shim is the C ABI that {@code native/include/dui_java/abi.h} declares, the same
 * flat surface the sibling DuiSharp binding uses for .NET's P/Invoke. Java's analogue is
 * the Foreign Function &amp; Memory API: every export is one {@link MethodHandle} built
 * from a {@link FunctionDescriptor}, and the handles are cached by symbol name because
 * generated bindings ask for them once per class.
 *
 * <p>The library is looked up, in order, from:
 * <ol>
 *   <li>the {@code DUIJAVA_NATIVE} environment variable (full path);</li>
 *   <li>{@code artifacts/native/} in the working directory or any of its parents (the
 *       development layout the build produces);</li>
 *   <li>{@code java.library.path}, as a last resort.</li>
 * </ol>
 */
public final class NativeLibrary {
    private NativeLibrary() {
    }

    private static final String LIBRARY_NAME = libraryFileName();
    private static final Linker LINKER = Linker.nativeLinker();
    private static final Arena GLOBAL = Arena.global();
    private static final SymbolLookup LOOKUP;
    private static final Map<String, MethodHandle> HANDLES = new ConcurrentHashMap<>();

    static {
        LOOKUP = SymbolLookup.libraryLookup(findLibrary(), GLOBAL);
        NativeBootstrap.initialize();
    }

    /** The process-wide arena used for upcall stubs and other process-lifetime memory. */
    public static Arena globalArena() {
        return GLOBAL;
    }

    /** The platform-dependent file name of the shim. */
    public static String libraryName() {
        return LIBRARY_NAME;
    }

    /**
     * Resolve one ABI symbol and cache its downcall handle.
     *
     * <p>The handle is cached by symbol name: generated bindings call this from static
     * initialisers, once per method, with the descriptor that method actually needs.
     */
    public static MethodHandle handle(String symbol, FunctionDescriptor descriptor) {
        MethodHandle existing = HANDLES.get(symbol);
        if (existing != null) {
            return existing;
        }
        MemorySegment address = LOOKUP.find(symbol).orElseThrow(() -> new DuiException(
                "dui-java: the native shim does not export '" + symbol
                        + "'. It is probably stale: rebuild it with cmake --build build"));
        return HANDLES.computeIfAbsent(symbol, key -> LINKER.downcallHandle(address, descriptor));
    }

    // ---------------------------------------------------------------------
    // Invocation helpers used by generated and hand-written bindings
    // ---------------------------------------------------------------------

    /** Invoke a downcall whose result is {@code int32_t}. */
    public static int callInt(MethodHandle handle, Object... arguments) {
        try {
            return (int) handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** Invoke a downcall whose result is a 64-bit integer or a handle. */
    public static long callLong(MethodHandle handle, Object... arguments) {
        try {
            return (long) handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** Invoke a downcall whose result is {@code float}. */
    public static float callFloat(MethodHandle handle, Object... arguments) {
        try {
            return (float) handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** Invoke a downcall whose result is {@code double}. */
    public static double callDouble(MethodHandle handle, Object... arguments) {
        try {
            return (double) handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** Invoke a downcall whose result is a pointer, as a {@link MemorySegment}. */
    public static MemorySegment callSegment(MethodHandle handle, Object... arguments) {
        try {
            return (MemorySegment) handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** Invoke a downcall whose result is {@code void}. */
    public static void callVoid(MethodHandle handle, Object... arguments) {
        try {
            handle.invokeWithArguments(arguments);
        } catch (Throwable error) {
            throw rethrow(error);
        }
    }

    /** True when the pointer is null. */
    public static boolean isNull(MemorySegment segment) {
        return segment == null || segment.address() == 0;
    }

    /**
     * Read a NUL-terminated UTF-8 string from a native pointer.
     *
     * <p>The segment a native call returns has no bounds, so it is re-interpreted with a
     * generous bound before the read; the pointer is owned by whoever the caller says.
     */
    public static String utf8(MemorySegment pointer) {
        if (isNull(pointer)) {
            return null;
        }
        return pointer.reinterpret(Long.MAX_VALUE).getString(0);
    }

    /** Allocate a NUL-terminated UTF-8 copy for the duration of the arena, or NULL for null. */
    public static MemorySegment utf8OrNull(Arena arena, String text) {
        return text == null ? MemorySegment.NULL : arena.allocateFrom(text);
    }

    /** Re-throw a {@link Throwable} thrown by a method handle as a Java runtime exception. */
    public static RuntimeException rethrow(Throwable error) {
        if (error instanceof RuntimeException runtime) {
            return runtime;
        }
        if (error instanceof Error fatal) {
            throw fatal;
        }
        return new DuiException("dui-java: the native call failed: " + error.getMessage(), error);
    }

    // ---------------------------------------------------------------------
    // Library discovery
    // ---------------------------------------------------------------------

    private static String libraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return "dui_java.dll";
        }
        if (os.contains("mac")) {
            return "libdui_java.dylib";
        }
        return "libdui_java.so";
    }

    private static Path findLibrary() {
        List<String> searched = new ArrayList<>();

        String explicit = System.getenv("DUIJAVA_NATIVE");
        if (explicit != null && !explicit.isBlank()) {
            Path path = Path.of(explicit).toAbsolutePath();
            if (Files.isRegularFile(path)) {
                return path;
            }
            searched.add(path.toString());
        }

        Path start = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath();
        for (Path directory = start; directory != null; directory = directory.getParent()) {
            Path candidate = directory.resolve("artifacts").resolve("native").resolve(LIBRARY_NAME);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            searched.add(candidate.toString());
        }

        for (String entry : System.getProperty("java.library.path", "").split(java.io.File.pathSeparator)) {
            if (entry.isEmpty()) {
                continue;
            }
            Path candidate = Path.of(entry).resolve(LIBRARY_NAME);
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            searched.add(candidate.toString());
        }

        throw new DuiException(
                "dui-java: could not locate " + LIBRARY_NAME + ". Build the native shim first "
                        + "(cmake -S . -B build && cmake --build build), or set DUIJAVA_NATIVE "
                        + "to its full path. Searched: " + String.join(", ", searched));
    }

    /**
     * A convenience for tests and tools: the raw address of a symbol, for a downcall whose
     * descriptor the caller builds itself.
     */
    public static MemorySegment symbolAddress(String symbol) {
        return LOOKUP.find(symbol).orElseThrow(() -> new DuiException(
                "dui-java: the native shim does not export '" + symbol + "'"));
    }

    /** The layout of a C {@code int32_t}. */
    public static final ValueLayout.OfInt INT32 = ValueLayout.JAVA_INT;

    /** The layout of a C pointer / 64-bit handle. */
    public static final ValueLayout.OfLong INT64 = ValueLayout.JAVA_LONG;

    /** The layout of a C pointer. */
    public static final MemoryLayout POINTER = ValueLayout.ADDRESS;
}
