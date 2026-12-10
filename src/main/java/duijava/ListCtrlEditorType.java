package duijava;

/**
 * The editor a {@code ListCtrl} cell uses when it goes into edit mode.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ListCtrlEditorType {

    /** Plain text editor. */
    EditText(0),

    /** Number editor. */
    EditNumber(1),

    /** Date editor. */
    EditDate(2),

    /** Combo-box editor with per-column candidates. */
    EditCombo(3);

    /** The value dui uses for this member. */
    public final int value;

    ListCtrlEditorType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ListCtrlEditorType fromValue(int value) {
        for (ListCtrlEditorType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ListCtrlEditorType value: " + value);
    }
}
