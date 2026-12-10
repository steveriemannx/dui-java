package duijava;

/**
 * A width/height pair in DIPs.
 *
 * <p>Mirrors dui's {@code ui::UiSize}; the field names are dui's own ({@code cx}/{@code cy}).</p>
 */
public final class UiSize {

    /** Width. */
    public int cx;

    /** Height. */
    public int cy;

    /** Creates a zero size. */
    public UiSize() {
    }

    /**
     * Creates a size.
     *
     * @param cx width
     * @param cy height
     */
    public UiSize(int cx, int cy) {
        this.cx = cx;
        this.cy = cy;
    }

    /**
     * Creates a square size.
     *
     * <p>This is the Java spelling of the C# implicit conversion from a bare
     * {@code int}.</p>
     *
     * @param side the width and height
     */
    public UiSize(int side) {
        this(side, side);
    }

    /**
     * Creates a square size.
     *
     * @param side the width and height
     * @return a size of {@code (side, side)}
     */
    public static UiSize of(int side) {
        return new UiSize(side);
    }

    /** A zero size. */
    public static UiSize zero() {
        return new UiSize();
    }

    /** Width, as dui names it on {@code UiSize}. */
    public int width() {
        return cx;
    }

    /** Height, as dui names it on {@code UiSize}. */
    public int height() {
        return cy;
    }

    /** Whether both values are zero. */
    public boolean isEmpty() {
        return cx == 0 && cy == 0;
    }

    /** Whether both values are non-negative. */
    public boolean isValid() {
        return cx >= 0 && cy >= 0;
    }

    /** Clamps negative components to zero. */
    public void validate() {
        if (cx < 0) {
            cx = 0;
        }
        if (cy < 0) {
            cy = 0;
        }
    }

    /** Two sizes are equal when width and height match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiSize s)) {
            return false;
        }
        return cx == s.cx && cy == s.cy;
    }

    @Override
    public int hashCode() {
        return 31 * cx + cy;
    }

    @Override
    public String toString() {
        return "UiSize(" + cx + ", " + cy + ")";
    }
}
