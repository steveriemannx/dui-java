package duijava;

/**
 * Which mouse cursor a control asks for.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum CursorType {

    /** Arrow: normal selection. */
    Arrow(0),

    /** "I" beam: text selection. */
    IBeam(1),

    /** Hand: link selection. */
    Hand(2),

    /** Busy/wait. */
    Wait(3),

    /** Crosshair. */
    Cross(4),

    /** Horizontal resize. */
    SizeWE(5),

    /** Vertical resize. */
    SizeNS(6),

    /** Diagonal resize (north-west/south-east). */
    SizeNWSE(7),

    /** Diagonal resize (north-east/south-west). */
    SizeNESW(8),

    /** Move: four-direction resize. */
    SizeAll(9),

    /** Forbidden. */
    No(10),

    /** Application-start progress. */
    Progress(11);

    /** The value dui uses for this member. */
    public final int value;

    CursorType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static CursorType fromValue(int value) {
        for (CursorType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown CursorType value: " + value);
    }
}
