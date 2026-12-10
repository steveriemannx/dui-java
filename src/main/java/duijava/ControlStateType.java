package duijava;

/**
 * The visual state of a control, as dui reports it while drawing.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ControlStateType {

    /** Normal state. */
    Normal(0),

    /** Mouse-hover state. */
    Hot(1),

    /** Pushed state. */
    Pushed(2),

    /** Disabled state. */
    Disabled(3);

    /** The value dui uses for this member. */
    public final int value;

    ControlStateType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ControlStateType fromValue(int value) {
        for (ControlStateType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ControlStateType value: " + value);
    }
}
