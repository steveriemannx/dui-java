package duijava;

/**
 * A 64-bit width/height pair.
 *
 * <p>Mirrors dui's {@code ui::UiSize64}. dui uses it for layout results, which can exceed
 * the {@code int} range when a container is very large.</p>
 */
public final class UiSize64 {

    /** Width. */
    public long cx;

    /** Height. */
    public long cy;

    /** Creates a zero size. */
    public UiSize64() {
    }

    /**
     * Creates a size.
     *
     * @param cx width
     * @param cy height
     */
    public UiSize64(long cx, long cy) {
        this.cx = cx;
        this.cy = cy;
    }

    /**
     * Widens an integer size to a 64-bit size, losslessly.
     *
     * <p>This is the Java spelling of the C# implicit conversion from {@link UiSize}.</p>
     *
     * @param size the integer size
     */
    public UiSize64(UiSize size) {
        this(size.cx, size.cy);
    }

    /** A zero size. */
    public static UiSize64 zero() {
        return new UiSize64();
    }

    /** Whether both values are zero. */
    public boolean isEmpty() {
        return cx == 0L && cy == 0L;
    }

    /** Two sizes are equal when width and height match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiSize64 s)) {
            return false;
        }
        return cx == s.cx && cy == s.cy;
    }

    @Override
    public int hashCode() {
        return 31 * Long.hashCode(cx) + Long.hashCode(cy);
    }

    @Override
    public String toString() {
        return "UiSize64(" + cx + ", " + cy + ")";
    }
}
