package duijava;

/**
 * How the process handles DPI changes.
 *
 * <p>dui's DPI manager is process-wide, so this is a static utility class.
 */
public final class Dpi {

    private Dpi() {
    }

    /** Whether the process took over DPI handling. */
    public static boolean isAware() {
        return NativeManagers.dpiIsAware();
    }

    /** Which DPI awareness mode is in effect. */
    public static DpiAwarenessMode awareness() {
        return DpiAwarenessMode.fromValue(NativeManagers.dpiAwareness());
    }

    /**
     * Switch the process's DPI awareness mode. Call before {@code DuiRuntime.startup()}:
     * some platforms only accept the change before any window exists.
     *
     * @return the mode that is actually in effect after the call (the platform may refuse
     *     the requested one).
     */
    public static DpiAwarenessMode set(DpiAwarenessMode mode) {
        if (mode == null) {
            throw new NullPointerException("mode");
        }
        return DpiAwarenessMode.fromValue(NativeManagers.dpiSet(mode.value));
    }
}
