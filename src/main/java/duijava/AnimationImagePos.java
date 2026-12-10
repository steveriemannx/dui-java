package duijava;

/**
 * Which frame of an animated image to use.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum AnimationImagePos {

    /** The first frame. */
    FrameFirst(0),

    /** The current frame. */
    FrameCurrent(1),

    /** The last frame. */
    FrameLast(2);

    /** The value dui uses for this member. */
    public final int value;

    AnimationImagePos(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static AnimationImagePos fromValue(int value) {
        for (AnimationImagePos e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown AnimationImagePos value: " + value);
    }
}
