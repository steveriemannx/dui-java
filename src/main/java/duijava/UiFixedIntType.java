package duijava;

/**
 * How a fixed length (width/height) is interpreted.
 *
 * <p>The Java name of dui's nested {@code ui::UiFixedInt::Type}. Kept top-level so
 * generated method signatures can name it directly; the numeric values are dui's own and
 * cross the native boundary as int32.</p>
 */
public enum UiFixedIntType {

    /** A literal length in DIPs. */
    Int32(0),

    /** A share of the parent container's space; the value is a percentage in (0, 100]. */
    Stretch(1),

    /** Determined by the control's own content: text width, background image size, ... */
    Auto(2);

    /** The value dui uses for this member. */
    public final int value;

    UiFixedIntType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static UiFixedIntType fromValue(int value) {
        for (UiFixedIntType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown UiFixedIntType value: " + value);
    }
}
