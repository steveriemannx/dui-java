package duijava;

/**
 * The type of a {@code Combo}: a fixed drop list or an editable drop-down.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ComboType {

    /** Drop-down list; the value cannot be edited. */
    DropList(0),

    /** Editable list; the value can be typed. */
    DropDown(1);

    /** The value dui uses for this member. */
    public final int value;

    ComboType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ComboType fromValue(int value) {
        for (ComboType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ComboType value: " + value);
    }
}
