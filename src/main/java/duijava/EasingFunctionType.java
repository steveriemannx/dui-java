package duijava;

/**
 * The interpolating curve of an animation.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum EasingFunctionType {

    /** Linear. */
    EaseLinear(0),

    /** Sine ease-in. */
    EaseInSine(1),

    /** Sine ease-out. */
    EaseOutSine(2),

    /** Sine ease-in-out. */
    EaseInOutSine(3),

    /** Quadratic ease-in. */
    EaseInQuad(4),

    /** Quadratic ease-out. */
    EaseOutQuad(5),

    /** Quadratic ease-in-out. */
    EaseInOutQuad(6),

    /** Cubic ease-in. */
    EaseInCubic(7),

    /** Cubic ease-out. */
    EaseOutCubic(8),

    /** Cubic ease-in-out. */
    EaseInOutCubic(9),

    /** Quartic ease-in. */
    EaseInQuart(10),

    /** Quartic ease-out. */
    EaseOutQuart(11),

    /** Quartic ease-in-out. */
    EaseInOutQuart(12),

    /** Quintic ease-in. */
    EaseInQuint(13),

    /** Quintic ease-out. */
    EaseOutQuint(14),

    /** Quintic ease-in-out. */
    EaseInOutQuint(15),

    /** Exponential ease-in. */
    EaseInExpo(16),

    /** Exponential ease-out. */
    EaseOutExpo(17),

    /** Exponential ease-in-out. */
    EaseInOutExpo(18),

    /** Circular ease-in. */
    EaseInCirc(19),

    /** Circular ease-out. */
    EaseOutCirc(20),

    /** Circular ease-in-out. */
    EaseInOutCirc(21),

    /** Back ease-in: moves backward first, then forward. */
    EaseInBack(22),

    /** Back ease-out: overshoots, then springs back. */
    EaseOutBack(23),

    /** Back ease-in-out. */
    EaseInOutBack(24),

    /** Elastic ease-in. */
    EaseInElastic(25),

    /** Elastic ease-out. */
    EaseOutElastic(26),

    /** Elastic ease-in-out. */
    EaseInOutElastic(27),

    /** Bounce ease-in. */
    EaseInBounce(28),

    /** Bounce ease-out. */
    EaseOutBounce(29),

    /** Bounce ease-in-out. */
    EaseInOutBounce(30);

    /** The value dui uses for this member. */
    public final int value;

    EasingFunctionType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static EasingFunctionType fromValue(int value) {
        for (EasingFunctionType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown EasingFunctionType value: " + value);
    }
}
