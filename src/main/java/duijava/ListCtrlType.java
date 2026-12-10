package duijava;

/**
 * The display mode of a {@code ListCtrl}.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ListCtrlType {

    /** Report (details) view. */
    Report(0),

    /** Large-icon view. */
    Icon(1),

    /** Small-icon / list view. */
    List(2);

    /** The value dui uses for this member. */
    public final int value;

    ListCtrlType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ListCtrlType fromValue(int value) {
        for (ListCtrlType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ListCtrlType value: " + value);
    }
}
