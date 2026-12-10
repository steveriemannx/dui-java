package duijava;

/**
 * The reason a window closed, carried in the close event's {@code wParam}.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum WindowCloseParam {

    /** The close button (or equivalent) was used. */
    Normal(0),

    /** An OK button closed the window. */
    Ok(1),

    /** A Cancel button closed the window. */
    Cancel(2);

    /** The value dui uses for this member. */
    public final int value;

    WindowCloseParam(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static WindowCloseParam fromValue(int value) {
        for (WindowCloseParam e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown WindowCloseParam value: " + value);
    }
}
