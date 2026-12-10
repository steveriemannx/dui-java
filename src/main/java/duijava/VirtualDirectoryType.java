package duijava;

/**
 * A well-known virtual directory, resolved by dui for the current user.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum VirtualDirectoryType {

    /** The user's home directory. */
    UserHome(0),

    /** The desktop directory. */
    Desktop(1),

    /** The documents directory. */
    Documents(2),

    /** The pictures directory. */
    Pictures(3),

    /** The music directory. */
    Music(4),

    /** The videos directory. */
    Videos(5),

    /** The downloads directory. */
    Downloads(6);

    /** The value dui uses for this member. */
    public final int value;

    VirtualDirectoryType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static VirtualDirectoryType fromValue(int value) {
        for (VirtualDirectoryType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown VirtualDirectoryType value: " + value);
    }
}
