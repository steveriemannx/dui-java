package duijava;

/**
 * How a {@code DateTime} control edits its value.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum DateTimeEditFormat {

    /** Year-month-day, edited through a drop-down calendar. */
    DateCalendar(0),

    /** Year-month-day, edited with an up/down control. */
    DateUpDown(1),

    /** Year-month-day hour:minute:second, edited with an up/down control. */
    DateTimeUpDown(2),

    /** Year-month-day hour:minute, edited with an up/down control. */
    DateMinuteUpDown(3),

    /** Hour:minute:second only. */
    TimeUpDown(4),

    /** Hour:minute only. */
    MinuteUpDown(5);

    /** The value dui uses for this member. */
    public final int value;

    DateTimeEditFormat(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static DateTimeEditFormat fromValue(int value) {
        for (DateTimeEditFormat e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown DateTimeEditFormat value: " + value);
    }
}
