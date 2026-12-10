package duijava;

/**
 * The kind of message a tray icon reported.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum TrayIconMessageType {

    /** Left button click. */
    LeftClick(0),

    /** Left button double-click (not reported by every native backend). */
    LeftDoubleClick(1),

    /** Right button click. */
    RightClick(2),

    /** Right button double-click (not reported by every native backend). */
    RightDoubleClick(3),

    /** Middle button click. */
    MiddleClick(4),

    /** Mouse moved over the icon (not reported by every native backend). */
    MouseMove(5),

    /** The balloon notification was clicked (not reported by every native backend). */
    ShowBalloon(6);

    /** The value dui uses for this member. */
    public final int value;

    TrayIconMessageType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static TrayIconMessageType fromValue(int value) {
        for (TrayIconMessageType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown TrayIconMessageType value: " + value);
    }
}
