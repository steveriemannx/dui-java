package duijava;

/**
 * An inner padding: the space <em>inside</em> a container, around its children.
 *
 * <p>Mirrors dui's {@code ui::UiPadding}. Padding is a layout attribute: only containers
 * with a layout use it.</p>
 */
public final class UiPadding {

    /** Space on the left side. */
    public int left;

    /** Space above. */
    public int top;

    /** Space on the right side. */
    public int right;

    /** Space below. */
    public int bottom;

    /** Creates an all-zero padding. */
    public UiPadding() {
    }

    /**
     * Creates a padding from its four edges.
     *
     * @param left   space on the left
     * @param top    space above
     * @param right  space on the right
     * @param bottom space below
     */
    public UiPadding(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    /**
     * Creates a padding with the same value on every side.
     *
     * <p>This is the Java spelling of the C# implicit conversion from a bare
     * {@code int}, so {@code new UiPadding(10)} matches dui's {@code (10, 10, 10, 10)}.</p>
     *
     * @param uniform the space on every side
     */
    public UiPadding(int uniform) {
        this(uniform, uniform, uniform, uniform);
    }

    /**
     * Creates a padding with the same value on every side.
     *
     * @param uniform the space on every side
     * @return a padding of {@code uniform} on all four sides
     */
    public static UiPadding of(int uniform) {
        return new UiPadding(uniform);
    }

    /**
     * Creates a padding from vertical and horizontal values, in the CSS shorthand order.
     *
     * @param vertical   space above and below
     * @param horizontal space on the left and right
     * @return a padding of {@code (horizontal, vertical, horizontal, vertical)}
     */
    public static UiPadding of(int vertical, int horizontal) {
        return new UiPadding(horizontal, vertical, horizontal, vertical);
    }

    /** An all-zero padding. */
    public static UiPadding zero() {
        return new UiPadding();
    }

    /** Whether every edge is zero. */
    public boolean isEmpty() {
        return left == 0 && top == 0 && right == 0 && bottom == 0;
    }

    /** Sets all four edges to zero. */
    public void clear() {
        left = top = right = bottom = 0;
    }

    /** Clamps negative edges to zero. */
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

    /** Two paddings are equal when all four edges match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiPadding p)) {
            return false;
        }
        return left == p.left && top == p.top && right == p.right && bottom == p.bottom;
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
        return "UiPadding(" + left + ", " + top + ", " + right + ", " + bottom + ")";
    }
}
