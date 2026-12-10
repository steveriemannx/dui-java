package duijava;

/**
 * Which component of a colour a {@code ColorSlider} adjusts.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ColorAdjustMode {

    /** ARGB mode, alpha channel. */
    ARGB_A(0),

    /** ARGB mode, red channel. */
    ARGB_R(1),

    /** ARGB mode, green channel. */
    ARGB_G(2),

    /** ARGB mode, blue channel. */
    ARGB_B(3),

    /** HSV mode, hue. */
    HSV_H(4),

    /** HSV mode, saturation. */
    HSV_S(5),

    /** HSV mode, value. */
    HSV_V(6),

    /** HSL mode, hue. */
    HSL_H(7),

    /** HSL mode, saturation. */
    HSL_S(8),

    /** HSL mode, lightness. */
    HSL_L(9);

    /** The value dui uses for this member. */
    public final int value;

    ColorAdjustMode(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ColorAdjustMode fromValue(int value) {
        for (ColorAdjustMode e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ColorAdjustMode value: " + value);
    }
}
