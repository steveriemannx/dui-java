package duijava;

/**
 * How dui arranges the children of a container.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum LayoutType {

    /** Free (floating) layout: children keep their own positions. */
    Float(0),

    /** Children side by side. */
    Horizontal(1),

    /** Children stacked vertically. */
    Vertical(2),

    /** Horizontal tile grid. */
    HorizontalTile(3),

    /** Vertical tile grid. */
    VerticalTile(4),

    /** Horizontal rows that wrap. */
    HorizontalFlow(5),

    /** Vertical columns that wrap. */
    VerticalFlow(6),

    /** Virtualised horizontal layout (takes a viewport). */
    VirtualHorizontal(7),

    /** Virtualised vertical layout (takes a viewport). */
    VirtualVertical(8),

    /** Virtualised horizontal tile layout. */
    VirtualHorizontalTile(9),

    /** Virtualised vertical tile layout. */
    VirtualVerticalTile(10),

    /** Explicit row/column grid. */
    Grid(11),

    /** Report-mode layout of ListCtrl (internal use). */
    ListCtrlReport(12);

    /** The value dui uses for this member. */
    public final int value;

    LayoutType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static LayoutType fromValue(int value) {
        for (LayoutType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown LayoutType value: " + value);
    }
}
