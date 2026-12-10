package duijava;

/**
 * Horizontal alignment inside a container or of a control's text.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum HorAlignType {

    /** Left aligned. */
    Left(0),

    /** Horizontally centred. */
    Center(1),

    /** Right aligned. */
    Right(2);

    /** The value dui uses for this member. */
    public final int value;

    HorAlignType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static HorAlignType fromValue(int value) {
        for (HorAlignType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown HorAlignType value: " + value);
    }
}
