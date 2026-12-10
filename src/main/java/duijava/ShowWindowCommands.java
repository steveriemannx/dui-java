package duijava;

/**
 * The commands of dui's ShowWindow, matching the platform's own values.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ShowWindowCommands {

    /** Hide the window and activate another one. */
    Hide(0),

    /** Activate and show the window; restores it if minimised/maximised. */
    ShowNormal(1),

    /** Activate the window and show it minimised. */
    ShowMinimized(2),

    /** Activate the window and show it maximised. */
    ShowMaximized(3),

    /** Show the window at its latest position without activating it. */
    ShowNoActivate(4),

    /** Activate the window and show it at its current size/position. */
    Show(5),

    /** Minimise the window and activate the next top-level window. */
    Minimize(6),

    /** Show the window minimised, without activating it. */
    ShowMinNoActive(7),

    /** Show the window at its current position, without activating it. */
    ShowNa(8),

    /** Activate the window and restore it to its normal size/position. */
    Restore(9);

    /** The value dui uses for this member. */
    public final int value;

    ShowWindowCommands(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ShowWindowCommands fromValue(int value) {
        for (ShowWindowCommands e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ShowWindowCommands value: " + value);
    }
}
