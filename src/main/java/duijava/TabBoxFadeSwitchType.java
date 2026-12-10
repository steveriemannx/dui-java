package duijava;

/**
 * How a {@code TabBox} animates a page switch.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum TabBoxFadeSwitchType {

    /** No animation. */
    NoFade(0),

    /** The content area slides horizontally. */
    FadeInOutX(1),

    /** The content area fades in and out. */
    FadeInOut(2);

    /** The value dui uses for this member. */
    public final int value;

    TabBoxFadeSwitchType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static TabBoxFadeSwitchType fromValue(int value) {
        for (TabBoxFadeSwitchType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown TabBoxFadeSwitchType value: " + value);
    }
}
