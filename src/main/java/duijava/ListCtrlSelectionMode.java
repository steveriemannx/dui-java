package duijava;

/**
 * The selection granularity of a {@code ListCtrl}.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ListCtrlSelectionMode {

    /** Whole rows are selected. */
    Row(0),

    /** Individual cells are selected. */
    Cell(1);

    /** The value dui uses for this member. */
    public final int value;

    ListCtrlSelectionMode(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ListCtrlSelectionMode fromValue(int value) {
        for (ListCtrlSelectionMode e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ListCtrlSelectionMode value: " + value);
    }
}
