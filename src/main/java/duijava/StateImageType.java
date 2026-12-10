package duijava;

/**
 * Which state image of a control to set or query.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum StateImageType {

    /** Background image. */
    Bk(0),

    /** Foreground image. */
    Fore(1),

    /** Background image for the selected state. */
    SelectedBk(2),

    /** Foreground image for the selected state. */
    SelectedFore(3),

    /** Background image for the partially selected state. */
    PartSelectedBk(4),

    /** Foreground image for the partially selected state. */
    PartSelectedFore(5),

    /** Arrow image for the expanded state (Panel). */
    PanelArrowExpanded(6),

    /** Arrow image for the collapsed state (Panel). */
    PanelArrowCollapsed(7);

    /** The value dui uses for this member. */
    public final int value;

    StateImageType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static StateImageType fromValue(int value) {
        for (StateImageType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown StateImageType value: " + value);
    }
}
