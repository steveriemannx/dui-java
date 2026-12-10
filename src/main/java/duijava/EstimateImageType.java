package duijava;

/**
 * Which dimension(s) to estimate for an image.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum EstimateImageType {

    /** Estimate both width and height. */
    Both(0),

    /** Estimate only the width. */
    WidthOnly(1),

    /** Estimate only the height. */
    HeightOnly(2);

    /** The value dui uses for this member. */
    public final int value;

    EstimateImageType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static EstimateImageType fromValue(int value) {
        for (EstimateImageType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown EstimateImageType value: " + value);
    }
}
