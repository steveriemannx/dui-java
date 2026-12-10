package duijava;

/**
 * The reason a window reported a size change.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum WindowSizeType {

    /** Resized, but neither minimised nor maximised. */
    Restored(0),

    /** The window was minimised. */
    Minimized(1),

    /** The window was maximised. */
    Maximized(2),

    /** Another window was restored to its previous size (sent to popups). */
    MaxShow(3),

    /** Another window was maximised (sent to popups). */
    MaxHide(4);

    /** The value dui uses for this member. */
    public final int value;

    WindowSizeType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static WindowSizeType fromValue(int value) {
        for (WindowSizeType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown WindowSizeType value: " + value);
    }
}
