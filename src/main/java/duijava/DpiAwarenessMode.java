package duijava;

/**
 * Which DPI awareness mode the process runs in.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum DpiAwarenessMode {

    /** Read from the executable's manifest (Windows); per-monitor V2 on the other platforms. */
    FromManifest(-1),

    /** Not DPI aware: the UI is stretched when the screen DPI changes. */
    Unaware(0),

    /** System DPI aware. */
    SystemAware(1),

    /** Per-monitor DPI aware. */
    PerMonitorAware(2),

    /** Per-monitor DPI aware, V2. */
    PerMonitorAwareV2(3);

    /** The value dui uses for this member. */
    public final int value;

    DpiAwarenessMode(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static DpiAwarenessMode fromValue(int value) {
        for (DpiAwarenessMode e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown DpiAwarenessMode value: " + value);
    }
}
