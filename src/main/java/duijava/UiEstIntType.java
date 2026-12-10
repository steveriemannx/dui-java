package duijava;

/**
 * How an estimated length is interpreted.
 *
 * <p>The Java name of dui's nested {@code ui::UiEstInt::Type}. Kept top-level so generated
 * method signatures can name it directly; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum UiEstIntType {

    /** A literal length in DIPs. */
    Int32(0),

    /** A share of the parent container's space; the value is a percentage in (0, 100]. */
    Stretch(1);

    /** The value dui uses for this member. */
    public final int value;

    UiEstIntType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static UiEstIntType fromValue(int value) {
        for (UiEstIntType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown UiEstIntType value: " + value);
    }
}
