package duijava;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.ValueLayout;

/**
 * Guard for parts of the API that may not exist in this build.
 *
 * <p>Java has no assembly-wide type lookup, so a scenario asks by class name; that is the
 * equivalent of the C# harness's {@code typeof(DuiObject).Assembly.GetType(...)}.
 */
final class Skip {
    private Skip() {
    }

    /** Skip the scenario when {@code condition} is false, with a reason. */
    static void unless(boolean condition, String reason) {
        if (!condition) {
            throw new ScenarioSkippedException(reason);
        }
    }

    /** Skip the scenario unconditionally. */
    static void now(String reason) {
        throw new ScenarioSkippedException(reason);
    }

    /** Whether a class with this name is on the class path (generated bindings). */
    static boolean hasType(String fullName) {
        return findType(fullName) != null;
    }

    /** Look a class up on the class path, or null. */
    static Class<?> findType(String fullName) {
        try {
            return Class.forName(fullName);
        } catch (ClassNotFoundException | LinkageError notThere) {
            return null;
        }
    }

    /**
     * Whether the shim targets a Wayland backend.
     *
     * <p>The Wayland backends are the ones that leave features out: dui's
     * {@code Clipboard_Wayland.cpp} is a stub that reports false, and the Wayland native
     * window has no {@code SetWindowSize}, so a window keeps the size the compositor gave
     * it. Scenarios that need those features say so instead of failing.
     */
    static boolean isWayland() {
        return DuiRuntime.platform().endsWith("-wayland");
    }

    static boolean isMacOs() {
        return DuiRuntime.platform().equals("macos");
    }

    static boolean isWindows() {
        return DuiRuntime.platform().equals("windows");
    }

    static boolean isLinux() {
        return DuiRuntime.platform().startsWith("linux-");
    }

    /**
     * Whether the tray icon is a real implementation on this backend. It is a stub on
     * macOS (dui's {@code TrayIcon_macOS} compiles the API but paints nothing), so a
     * scenario that needs a visible tray icon must skip there. The C# suite has no tray
     * scenario either; this helper keeps the reason with the platform rule.
     */
    static boolean trayIconSupported() {
        return !isMacOs();
    }

    /**
     * Whether the loaded shim exports the generated control functions. A shim built without
     * them (an intermediate build while the generator is being worked on) cannot create
     * generated controls, so the generated-binding scenarios skip rather than report a
     * hundred misleading failures.
     *
     * <p>Java resolves a symbol eagerly and raises {@link DuiException} when it is missing,
     * which is the equivalent of the C# harness's {@code NativeLibrary.TryGetExport}.
     */
    static boolean hasGeneratedControlsInShim() {
        try {
            NativeLibrary.handle("dui_java_check_box_attach_select",
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG,
                            ValueLayout.JAVA_LONG));
            return true;
        } catch (RuntimeException | LinkageError missing) {
            return false;
        }
    }
}
