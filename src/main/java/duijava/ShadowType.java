package duijava;

/**
 * How a window draws its shadow.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ShadowType {

    /** Large self-drawn shadow, square corners (normal windows). */
    DrawBig(0),

    /** Large self-drawn shadow, rounded corners (normal windows). */
    DrawBigRound(1),

    /** Small self-drawn shadow, square corners (normal windows). */
    DrawSmall(2),

    /** Small self-drawn shadow, rounded corners (normal windows). */
    DrawSmallRound(3),

    /** Small self-drawn shadow, square corners (popup windows such as menus). */
    DrawMenu(4),

    /** Small self-drawn shadow, rounded corners (popup windows such as menus). */
    DrawMenuRound(5),

    /** No shadow, with a border, square corners. */
    DrawNone(6),

    /** No shadow, with a border, rounded corners. */
    DrawNoneRound(7),

    /** User-defined shadow: the caller sets its image, corner and border roundness. */
    DrawCustom(8),

    /** The OS default shadow (requires a non-layered window). */
    SystemDefault(9),

    /** OS shadow with square corners. */
    SystemDoNotRound(10),

    /** OS shadow with rounded corners. */
    SystemRound(11),

    /** OS shadow with small rounded corners. */
    SystemSmallRound(12);

    /** The value dui uses for this member. */
    public final int value;

    ShadowType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ShadowType fromValue(int value) {
        for (ShadowType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ShadowType value: " + value);
    }
}
