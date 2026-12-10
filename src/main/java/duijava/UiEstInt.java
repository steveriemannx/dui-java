package duijava;

/**
 * An estimated length, as reported by auto-sizing controls.
 *
 * <p>Mirrors dui's {@code ui::UiEstInt}. dui packs the kind into two bits of a bit-field;
 * the ABI carries the two parts as plain ints instead, so the fields here are the two
 * logical values and not the C++ bit-field layout.</p>
 */
public final class UiEstInt {

    /** How {@link #value} is interpreted. */
    public UiEstIntType type;

    /** The number: a DIP length or a percentage, depending on {@link #type}. */
    public int value;

    /** Creates a zero literal length. */
    public UiEstInt() {
        this.type = UiEstIntType.Int32;
    }

    /**
     * Creates a literal length.
     *
     * @param value the length in DIPs
     */
    public UiEstInt(int value) {
        this.type = UiEstIntType.Int32;
        this.value = value;
    }

    /**
     * Creates a value of an explicit kind.
     *
     * @param type  how {@code value} is interpreted
     * @param value the length or the stretch percentage
     */
    public UiEstInt(UiEstIntType type, int value) {
        this.type = type;
        this.value = value;
    }

    /** A zero literal length. */
    public static UiEstInt zero() {
        return new UiEstInt();
    }

    /** A stretch of 100%: all remaining space. */
    public static UiEstInt makeStretch() {
        return new UiEstInt(UiEstIntType.Stretch, 100);
    }

    /**
     * A stretch of the given percentage, clamped to 1..100.
     *
     * @param percent the share of the available space
     * @return a stretch value
     */
    public static UiEstInt makeStretch(int percent) {
        return new UiEstInt(UiEstIntType.Stretch, clampPercent(percent));
    }

    /**
     * A literal length.
     *
     * @param value the length in DIPs
     * @return a literal value
     */
    public static UiEstInt makeInt(int value) {
        return new UiEstInt(value);
    }

    /** Whether this is a stretch. */
    public boolean isStretch() {
        return type == UiEstIntType.Stretch;
    }

    /** Whether this is a literal length. */
    public boolean isInt32() {
        return type == UiEstIntType.Int32;
    }

    /** Whether the value is usable (literal lengths may not be negative). */
    public boolean isValid() {
        return type != UiEstIntType.Int32 || value >= 0;
    }

    /** The literal length; 0 when this is not a literal. */
    public int getInt32() {
        return type == UiEstIntType.Int32 ? Math.max(value, 0) : 0;
    }

    /** The stretch percentage; 0 when this is not a stretch. */
    public int getStretchPercentValue() {
        return type == UiEstIntType.Stretch ? clampPercent(value) : 0;
    }

    /** Makes this a stretch of 100%. */
    public void setStretch() {
        type = UiEstIntType.Stretch;
        value = 100;
    }

    /**
     * Makes this a stretch of the given percentage, clamped to 1..100.
     *
     * @param percent the share of the available space
     */
    public void setStretch(int percent) {
        type = UiEstIntType.Stretch;
        value = clampPercent(percent);
    }

    /**
     * Makes this a literal length, clamped to zero.
     *
     * @param value the length in DIPs
     */
    public void setInt32(int value) {
        type = UiEstIntType.Int32;
        this.value = Math.max(value, 0);
    }

    /** Two values are equal when they mean the same length. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiEstInt e)) {
            return false;
        }
        return type == e.type && value == e.value;
    }

    @Override
    public int hashCode() {
        return 31 * type.value + value;
    }

    @Override
    public String toString() {
        return type == UiEstIntType.Stretch
                ? "UiEstInt(stretch " + getStretchPercentValue() + "%)"
                : "UiEstInt(" + value + ")";
    }

    private static int clampPercent(int percent) {
        return percent > 0 && percent <= 100 ? percent : 100;
    }
}
