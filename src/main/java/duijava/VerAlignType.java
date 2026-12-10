package duijava;

/**
 * Vertical alignment inside a container or of a control's text.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum VerAlignType {

    /** Top aligned. */
    Top(0),

    /** Vertically centred. */
    Center(1),

    /** Bottom aligned. */
    Bottom(2);

    /** The value dui uses for this member. */
    public final int value;

    VerAlignType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static VerAlignType fromValue(int value) {
        for (VerAlignType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown VerAlignType value: " + value);
    }
}
