package duijava;

/**
 * An outer margin: the space <em>outside</em> a control's rectangle.
 *
 * <p>Mirrors dui's {@code ui::UiMargin}. Shaped like {@link UiRect} but it is not a
 * rectangle -- there is no width or height to ask for. dui does not accept negative
 * margins, hence {@link #validate()}.</p>
 */
public final class UiMargin {

    /** Space on the left side. */
    public int left;

    /** Space above. */
    public int top;

    /** Space on the right side. */
    public int right;

    /** Space below. */
    public int bottom;

    /** Creates an all-zero margin. */
    public UiMargin() {
    }

    /**
     * Creates a margin from its four edges.
     *
     * @param left   space on the left
     * @param top    space above
     * @param right  space on the right
     * @param bottom space below
     */
    public UiMargin(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    /**
     * Creates a margin with the same value on every side.
     *
     * <p>This is the Java spelling of the C# implicit conversion from a bare
     * {@code int}, so {@code new UiMargin(10)} matches dui's {@code (10, 10, 10, 10)}.</p>
     *
     * @param uniform the space on every side
     */
    public UiMargin(int uniform) {
        this(uniform, uniform, uniform, uniform);
    }

    /**
     * Creates a margin with the same value on every side.
     *
     * @param uniform the space on every side
     * @return a margin of {@code uniform} on all four sides
     */
    public static UiMargin of(int uniform) {
        return new UiMargin(uniform);
    }

    /**
     * Creates a margin from vertical and horizontal values, in the CSS shorthand order.
     *
     * @param vertical   space above and below
     * @param horizontal space on the left and right
     * @return a margin of {@code (horizontal, vertical, horizontal, vertical)}
     */
    public static UiMargin of(int vertical, int horizontal) {
        return new UiMargin(horizontal, vertical, horizontal, vertical);
    }

    /** An all-zero margin. */
    public static UiMargin zero() {
        return new UiMargin();
    }

    /** Whether every edge is zero. */
    public boolean isEmpty() {
        return left == 0 && top == 0 && right == 0 && bottom == 0;
    }

    /** Sets all four edges to zero. */
    public void clear() {
        left = top = right = bottom = 0;
    }

    /** Clamps negative edges to zero (dui does not accept negative margins). */
    public void validate() {
        if (left < 0) {
            left = 0;
        }
        if (top < 0) {
            top = 0;
        }
        if (right < 0) {
            right = 0;
        }
        if (bottom < 0) {
            bottom = 0;
        }
    }

    /** Two margins are equal when all four edges match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiMargin m)) {
            return false;
        }
        return left == m.left && top == m.top && right == m.right && bottom == m.bottom;
    }

    @Override
    public int hashCode() {
        int hash = left;
        hash = 31 * hash + top;
        hash = 31 * hash + right;
        hash = 31 * hash + bottom;
        return hash;
    }

    @Override
    public String toString() {
        return "UiMargin(" + left + ", " + top + ", " + right + ", " + bottom + ")";
    }
}
