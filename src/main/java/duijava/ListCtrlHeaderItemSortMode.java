package duijava;

/**
 * The sort indicator of a {@code ListCtrl} column header.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ListCtrlHeaderItemSortMode {

    /** Sorting is not supported for this column. */
    NoSort(0),

    /** Ascending. */
    Up(1),

    /** Descending. */
    Down(2);

    /** The value dui uses for this member. */
    public final int value;

    ListCtrlHeaderItemSortMode(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ListCtrlHeaderItemSortMode fromValue(int value) {
        for (ListCtrlHeaderItemSortMode e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ListCtrlHeaderItemSortMode value: " + value);
    }
}
