package duijava;

/**
 * Which built-in animation a control should play on a state change.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum AnimationType {

    /** No animation. */
    NoAnimation(0),

    /** Mouse-hover animation. */
    Hot(1),

    /** Opacity gradient animation. */
    Alpha(2),

    /** Height change animation (height must not be a stretch). */
    Height(3),

    /** Width change animation (width must not be a stretch). */
    Width(4),

    /** Size change animation (neither side may be a stretch). */
    Size(5),

    /** X coordinate change, entering from the left. */
    InoutXFromLeft(6),

    /** X coordinate change, entering from the right. */
    InoutXFromRight(7),

    /** Y coordinate change, entering from the top. */
    InoutYFromTop(8),

    /** Y coordinate change, entering from the bottom. */
    InoutYFromBottom(9);

    /** The value dui uses for this member. */
    public final int value;

    AnimationType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static AnimationType fromValue(int value) {
        for (AnimationType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown AnimationType value: " + value);
    }
}
