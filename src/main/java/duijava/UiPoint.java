package duijava;

/**
 * A point in DIPs.
 *
 * <p>Mirrors dui's {@code ui::UiPoint}.</p>
 */
public final class UiPoint {

    /** The X coordinate. */
    public int x;

    /** The Y coordinate. */
    public int y;

    /** Creates the origin. */
    public UiPoint() {
    }

    /**
     * Creates a point.
     *
     * @param x the X coordinate
     * @param y the Y coordinate
     */
    public UiPoint(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /** The origin. */
    public static UiPoint zero() {
        return new UiPoint();
    }

    /** Whether both coordinates are zero. */
    public boolean isZero() {
        return x == 0 && y == 0;
    }

    /**
     * Moves the point by the given offset.
     *
     * @param offsetX the horizontal delta
     * @param offsetY the vertical delta
     */
    public void offset(int offsetX, int offsetY) {
        x += offsetX;
        y += offsetY;
    }

    /** Two points are equal when both coordinates match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiPoint p)) {
            return false;
        }
        return x == p.x && y == p.y;
    }

    @Override
    public int hashCode() {
        return 31 * x + y;
    }

    @Override
    public String toString() {
        return "UiPoint(" + x + ", " + y + ")";
    }
}
