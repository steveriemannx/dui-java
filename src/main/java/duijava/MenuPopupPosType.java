package duijava;

/**
 * Where a popup menu is placed relative to the requested point.
 *
 * <p>dui's values are a bit pattern (left/top/right/bottom plus an "intelligent"
 * flag that flips the menu when it would fall off the screen); only the eight named
 * combinations are exposed, so {@link #fromValue(int)} accepts exactly those.</p>
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum MenuPopupPosType {

    /** Above-left of the point, flipping near screen edges. */
    LeftTop(2 | 4 | 32),

    /** Below-left of the point, flipping near screen edges. */
    LeftBottom(2 | 16 | 32),

    /** Above-right of the point, flipping near screen edges. */
    RightTop(8 | 4 | 32),

    /** Below-right of the point, flipping near screen edges. */
    RightBottom(8 | 16 | 32),

    /** Above-left of the point, never flipped. */
    LeftTopNoIntelligent(2 | 4),

    /** Below-left of the point, never flipped. */
    LeftBottomNoIntelligent(2 | 16),

    /** Above-right of the point, never flipped. */
    RightTopNoIntelligent(8 | 4),

    /** Below-right of the point, never flipped. */
    RightBottomNoIntelligent(8 | 16);

    /** The value dui uses for this member. */
    public final int value;

    MenuPopupPosType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static MenuPopupPosType fromValue(int value) {
        for (MenuPopupPosType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown MenuPopupPosType value: " + value);
    }
}
