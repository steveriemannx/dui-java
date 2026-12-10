package duijava;

/**
 * Flags controlling how a {@code ListCtrl} sorts its rows.
 *
 * <p>This is a flag enum: dui accepts combinations of these bits in one value.
 * {@link #fromValue(int)} therefore accepts only the named single-bit members (and
 * {@link #Default}); test combinations against {@link #value} with bit operations.</p>
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ListCtrlSubItemSortFlag {

    /** No flags. */
    Default(0),

    /** Sort within groups (by the row's sort-group field). */
    ByGroup(1),

    /** Compare strings case-insensitively. */
    NoCase(2),

    /** Sort by the cell text (the default). */
    ByText(4),

    /** Sort by the cell's integer user data. */
    ByUserDataN(8),

    /** Sort by the cell's string user data. */
    ByUserDataS(16),

    /** Sort by the cell's progress value. */
    ByProgress(32),

    /** Compare text as numbers ("10" after "9"). */
    ByTextAsNumber(64),

    /** Compare text as dates/times. */
    ByTextAsDate(128);

    /** The value dui uses for this member. */
    public final int value;

    ListCtrlSubItemSortFlag(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ListCtrlSubItemSortFlag fromValue(int value) {
        for (ListCtrlSubItemSortFlag e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ListCtrlSubItemSortFlag value: " + value);
    }
}
