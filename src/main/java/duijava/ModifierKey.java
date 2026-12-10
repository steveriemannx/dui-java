package duijava;

/**
 * Keyboard modifier / key-event flags, as carried by mouse and key events.
 *
 * <p>This is a flag enum: dui reports combinations of these bits in one value.
 * {@link #fromValue(int)} therefore accepts only the named single-bit members (and
 * {@link #NoModifier}); test combinations against {@link #value} with bit operations.</p>
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum ModifierKey {

    /** No modifier. */
    NoModifier(0),

    /** The Shift key is held down. */
    Shift(1 << 0),

    /** The Control key is held down. */
    Control(1 << 1),

    /** The Alt key is held down. */
    Alt(1 << 2),

    /** The Win/Command key is held down. */
    Win(1 << 3),

    /** The key was not pressed before this message (the first press). */
    FirstPress(1 << 4),

    /** The message is a WM_SYSCHAR/WM_SYSKEYDOWN/WM_SYSKEYUP (Windows only). */
    IsSystemKey(1 << 5);

    /** The value dui uses for this member. */
    public final int value;

    ModifierKey(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static ModifierKey fromValue(int value) {
        for (ModifierKey e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown ModifierKey value: " + value);
    }
}
