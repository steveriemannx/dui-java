package duijava;

/**
 * A point with floating-point coordinates.
 *
 * <p>Mirrors dui's {@code ui::UiPointF}; the animation, transform, shadow and renderer
 * APIs use it. Equality follows C# {@code float.Equals}: {@code NaN} equals {@code NaN}
 * and {@code -0.0f} equals {@code 0.0f}.</p>
 */
public final class UiPointF {

    /** The X coordinate. */
    public float x;

    /** The Y coordinate. */
    public float y;

    /** Creates the origin. */
    public UiPointF() {
    }

    /**
     * Creates a point.
     *
     * @param x the X coordinate
     * @param y the Y coordinate
     */
    public UiPointF(float x, float y) {
        this.x = x;
        this.y = y;
    }

    /**
     * Widens an integer point to a float point, losslessly.
     *
     * <p>This is the Java spelling of the C# implicit conversion from {@link UiPoint}.</p>
     *
     * @param point the integer point
     */
    public UiPointF(UiPoint point) {
        this(point.x, point.y);
    }

    /** The origin. */
    public static UiPointF zero() {
        return new UiPointF();
    }

    /** Whether both coordinates are zero. */
    public boolean isZero() {
        return x == 0f && y == 0f;
    }

    /** Two points are equal when both coordinates match. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiPointF p)) {
            return false;
        }
        return same(x, p.x) && same(y, p.y);
    }

    @Override
    public int hashCode() {
        return 31 * hash(x) + hash(y);
    }

    @Override
    public String toString() {
        return "UiPointF(" + x + ", " + y + ")";
    }

    /** C# {@code float.Equals}: NaN matches NaN, and -0.0 matches 0.0. */
    private static boolean same(float a, float b) {
        return a == b || (Float.isNaN(a) && Float.isNaN(b));
    }

    /** A hash consistent with {@link #same}: NaN has one hash, and -0.0 hashes as 0.0. */
    private static int hash(float value) {
        return Float.hashCode(value == 0f ? 0f : value);
    }
}
