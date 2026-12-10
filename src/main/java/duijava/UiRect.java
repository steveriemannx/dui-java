package duijava;

/**
 * A rectangular area: left/top/right/bottom in DIPs.
 *
 * <p>Mirrors dui's {@code ui::UiRect}. Four public {@code int} fields in dui's own order;
 * right/bottom are exclusive edges, so {@link #width()} is {@code right - left}.</p>
 */
public final class UiRect {

    /** The left edge. */
    public int left;

    /** The top edge. */
    public int top;

    /** The right edge (exclusive). */
    public int right;

    /** The bottom edge (exclusive). */
    public int bottom;

    /** Creates an all-zero rectangle. */
    public UiRect() {
    }

    /**
     * Creates a rectangle from its four edges.
     *
     * @param left   the left edge
     * @param top    the top edge
     * @param right  the right edge (exclusive)
     * @param bottom the bottom edge (exclusive)
     */
    public UiRect(int left, int top, int right, int bottom) {
        this.left = left;
        this.top = top;
        this.right = right;
        this.bottom = bottom;
    }

    /** An all-zero rectangle. */
    public static UiRect zero() {
        return new UiRect();
    }

    /** Width in DIPs ({@code right - left}). */
    public int width() {
        return right - left;
    }

    /** Height in DIPs ({@code bottom - top}). */
    public int height() {
        return bottom - top;
    }

    /** The X coordinate of the centre. */
    public int centerX() {
        return (left + right) / 2;
    }

    /** The Y coordinate of the centre. */
    public int centerY() {
        return (top + bottom) / 2;
    }

    /** The centre point. */
    public UiPoint center() {
        return new UiPoint(centerX(), centerY());
    }

    /** Whether every field is zero. */
    public boolean isZero() {
        return left == 0 && top == 0 && right == 0 && bottom == 0;
    }

    /** Whether the width or height is non-positive, i.e. there is nothing to draw. */
    public boolean isEmpty() {
        return width() <= 0 || height() <= 0;
    }

    /** Sets all four edges to zero. */
    public void clear() {
        left = top = right = bottom = 0;
    }

    /**
     * Moves the rectangle by the given offset.
     *
     * @param cx the horizontal delta
     * @param cy the vertical delta
     */
    public void offset(int cx, int cy) {
        left += cx;
        right += cx;
        top += cy;
        bottom += cy;
    }

    /**
     * Moves the rectangle by the given offset.
     *
     * @param offset the delta
     */
    public void offset(UiPoint offset) {
        offset(offset.x, offset.y);
    }

    /** Clamps right/bottom so the rectangle is not inverted. */
    public void validate() {
        if (right < left) {
            right = left;
        }
        if (bottom < top) {
            bottom = top;
        }
    }

    /** Two rectangles are equal when all four edges match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiRect r)) {
            return false;
        }
        return left == r.left && top == r.top && right == r.right && bottom == r.bottom;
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
        return "UiRect(" + left + ", " + top + ", " + right + ", " + bottom + ")";
    }
}
