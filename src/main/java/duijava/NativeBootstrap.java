package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.function.LongSupplier;

/**
 * Installs the three callback entry points the C++ shim calls into Java with, once, before
 * any dui object exists.
 *
 * <p>A callback is never captured across the boundary as a Java object: the C++ side only
 * ever stores an integer id (an event handler, a timer/posted task, or a tray icon
 * message), and the Java side keeps the actual handler in {@link DuiRuntime}'s registry.
 * The three dispatchers below are the only reverse entry points, and they live in the
 * process-wide {@linkplain NativeLibrary#globalArena() global arena} because their upcall
 * stubs must outlive every window.
 */
final class NativeBootstrap {
    private NativeBootstrap() {
    }

    private static boolean s_initialized;

    /** Install the dispatchers. Idempotent; called from {@link NativeLibrary}'s initialiser. */
    private static MethodHandle setterHandle(String symbol) {
        return NativeLibrary.handle(symbol, FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    }

    static synchronized void initialize() {
        if (s_initialized) {
            return;
        }
        s_initialized = true;

        Arena arena = NativeLibrary.globalArena();
        Linker linker = Linker.nativeLinker();

        // Resolve the three installers here rather than through NativeMethods: this method
        // runs from NativeLibrary's static initialiser, which is often reached from
        // NativeMethods' own static initialiser -- calling back into NativeMethods would
        // find its static handle fields still null. NativeLibrary.handle is safe to use
        // because the symbol lookup and handle cache are already assigned at that point.
        MethodHandle setEventHandler = setterHandle("dui_java_set_event_handler");
        MethodHandle setTaskHandler = setterHandle("dui_java_set_task_handler");
        MethodHandle setTrayIconHandler = setterHandle("dui_java_set_tray_icon_handler");
        try {
            MethodHandle eventTarget = MethodHandles.lookup().findStatic(
                    DuiRuntime.class, "onNativeEvent",
                    MethodType.methodType(int.class, long.class, MemorySegment.class));
            MemorySegment eventStub = linker.upcallStub(eventTarget,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS),
                    arena);
            NativeLibrary.callVoid(setEventHandler, eventStub);

            MethodHandle taskTarget = MethodHandles.lookup().findStatic(
                    DuiRuntime.class, "onNativeTask",
                    MethodType.methodType(int.class, long.class));
            MemorySegment taskStub = linker.upcallStub(taskTarget,
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG), arena);
            NativeLibrary.callVoid(setTaskHandler, taskStub);

            MethodHandle trayTarget = MethodHandles.lookup().findStatic(
                    DuiRuntime.class, "onNativeTrayMessage",
                    MethodType.methodType(void.class, long.class, int.class, int.class, int.class));
            MemorySegment trayStub = linker.upcallStub(trayTarget,
                    FunctionDescriptor.ofVoid(ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT, ValueLayout.JAVA_INT), arena);
            NativeLibrary.callVoid(setTrayIconHandler, trayStub);
        } catch (NoSuchMethodException | IllegalAccessException error) {
            throw new DuiException("dui-java: could not install the native callback dispatchers", error);
        }
    }
}
