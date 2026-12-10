package duijava;

/**
 * A fixed length (width or height) that is a number, a stretch, or auto.
 *
 * <p>Mirrors dui's {@code ui::UiFixedInt}. A bare integer is a literal length &mdash;
 * {@link #UiFixedInt(int)} is the Java spelling of the C# implicit conversion, so
 * {@code setFixedWidth(120)} reads like the C++ call; use {@link #makeStretch()} or
 * {@link #makeAuto()} for the other two kinds.</p>
 */
public final class UiFixedInt {

    /** How {@link #value} is interpreted. */
    public UiFixedIntType type;

    /** The number: a DIP length or a percentage, depending on {@link #type}. */
    public int value;

    /** Creates a zero literal length. */
    public UiFixedInt() {
        this.type = UiFixedIntType.Int32;
    }

    /**
     * Creates a literal length.
     *
     * @param value the length in DIPs
     */
    public UiFixedInt(int value) {
        this.type = UiFixedIntType.Int32;
        this.value = value;
    }

    /**
     * Creates a value of an explicit kind.
     *
     * @param type  how {@code value} is interpreted
     * @param value the length or the stretch percentage
     */
    public UiFixedInt(UiFixedIntType type, int value) {
        this.type = type;
        this.value = value;
    }

    /** A zero literal length. */
    public static UiFixedInt zero() {
        return new UiFixedInt();
    }

    /** A stretch of 100%: all remaining space. */
    public static UiFixedInt makeStretch() {
        return new UiFixedInt(UiFixedIntType.Stretch, 100);
    }

    /**
     * A stretch of the given percentage, clamped to 1..100.
     *
     * @param percent the share of the available space
     * @return a stretch value
     */
    public static UiFixedInt makeStretch(int percent) {
        return new UiFixedInt(UiFixedIntType.Stretch, clampPercent(percent));
    }

    /** A length determined by the control's content. */
    public static UiFixedInt makeAuto() {
        return new UiFixedInt(UiFixedIntType.Auto, 0);
    }

    /**
     * A literal length.
     *
     * @param value the length in DIPs
     * @return a literal value
     */
    public static UiFixedInt makeInt(int value) {
        return new UiFixedInt(value);
    }

    /** Whether this is a stretch. */
    public boolean isStretch() {
        return type == UiFixedIntType.Stretch;
    }

    /** Whether this is auto-sized. */
    public boolean isAuto() {
        return type == UiFixedIntType.Auto;
    }

    /** Whether this is a literal length. */
    public boolean isInt32() {
        return type == UiFixedIntType.Int32;
    }

    /** Whether the value is usable (literal lengths may not be negative). */
    public boolean isValid() {
        return type != UiFixedIntType.Int32 || value >= 0;
    }

    /** The literal length; 0 when this is not a literal. */
    public int getInt32() {
        return type == UiFixedIntType.Int32 ? Math.max(value, 0) : 0;
    }

    /** The stretch percentage; 0 when this is not a stretch. */
    public int getStretchPercentValue() {
        return type == UiFixedIntType.Stretch ? clampPercent(value) : 0;
    }

    /** Makes this a stretch of 100%. */
    public void setStretch() {
        type = UiFixedIntType.Stretch;
        value = 100;
    }

    /**
     * Makes this a stretch of the given percentage, clamped to 1..100.
     *
     * @param percent the share of the available space
     */
    public void setStretch(int percent) {
        type = UiFixedIntType.Stretch;
        value = clampPercent(percent);
    }

    /** Makes this auto-sized. */
    public void setAuto() {
        type = UiFixedIntType.Auto;
        value = 0;
    }

    /**
     * Makes this a literal length, clamped to zero.
     *
     * @param value the length in DIPs
     */
    public void setInt32(int value) {
        type = UiFixedIntType.Int32;
        this.value = Math.max(value, 0);
    }

    /** Two values are equal when they mean the same length. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiFixedInt f)) {
            return false;
        }
        return type == f.type && (type == UiFixedIntType.Auto || value == f.value);
    }

    @Override
    public int hashCode() {
        return type == UiFixedIntType.Auto ? type.value : 31 * type.value + value;
    }

    @Override
    public String toString() {
        return switch (type) {
            case Stretch -> "UiFixedInt(stretch " + getStretchPercentValue() + "%)";
            case Auto -> "UiFixedInt(auto)";
            case Int32 -> "UiFixedInt(" + value + ")";
        };
    }

    private static int clampPercent(int percent) {
        return percent > 0 && percent <= 100 ? percent : 100;
    }
}
