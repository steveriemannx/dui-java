package duijava;

/**
 * An ARGB colour: {@code 0xAARRGGBB}, the layout dui stores everywhere.
 *
 * <p>Mirrors dui's {@code ui::UiColor}, which is a single {@code uint32_t}. Java has no
 * unsigned types, so the packed word is carried in an {@code int}; the channel accessors
 * return 0..255 so callers never have to mask. Channel order is dui's, not the platform's:
 * alpha in the top byte, so the same value means the same colour on every backend.</p>
 */
public final class UiColor {

    /** The packed 0xAARRGGBB word, as a 32-bit two's-complement int. */
    public int argb;

    /** Creates transparent black (dui's "no colour"). */
    public UiColor() {
    }

    /**
     * Creates a colour from a packed 0xAARRGGBB word.
     *
     * <p>{@code new UiColor(0xFF0000FF)} is the Java spelling of the C# implicit
     * conversion from {@code uint}.</p>
     *
     * @param argb the packed word
     */
    public UiColor(int argb) {
        this.argb = argb;
    }

    /**
     * Creates an opaque colour from red/green/blue components.
     *
     * @param r the red channel, 0..255
     * @param g the green channel, 0..255
     * @param b the blue channel, 0..255
     */
    public UiColor(int r, int g, int b) {
        this(0xFF, r, g, b);
    }

    /**
     * Creates a colour from alpha/red/green/blue components.
     *
     * @param a the alpha channel, 0..255
     * @param r the red channel, 0..255
     * @param g the green channel, 0..255
     * @param b the blue channel, 0..255
     */
    public UiColor(int a, int r, int g, int b) {
        this.argb = ((a & 0xFF) << 24) | ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /** Transparent black, dui's "no colour" value. */
    public static UiColor zero() {
        return new UiColor();
    }

    /** Transparent black, dui's "no colour" value. */
    public static UiColor empty() {
        return new UiColor();
    }

    /** The alpha channel, 0..255. */
    public int a() {
        return (argb >>> 24) & 0xFF;
    }

    /** The red channel, 0..255. */
    public int r() {
        return (argb >>> 16) & 0xFF;
    }

    /** The green channel, 0..255. */
    public int g() {
        return (argb >>> 8) & 0xFF;
    }

    /** The blue channel, 0..255. */
    public int b() {
        return argb & 0xFF;
    }

    /** Whether the packed word is zero. */
    public boolean isEmpty() {
        return argb == 0;
    }

    /**
     * The packed word as an unsigned value, 0..2<sup>32</sup>-1.
     *
     * <p>Useful when the word has to be compared or logged without sign extension.</p>
     */
    public long unsignedArgb() {
        return Integer.toUnsignedLong(argb);
    }

    /**
     * An opaque colour from its components.
     *
     * @param r the red channel, 0..255
     * @param g the green channel, 0..255
     * @param b the blue channel, 0..255
     * @return the colour
     */
    public static UiColor fromRgb(int r, int g, int b) {
        return new UiColor(r, g, b);
    }

    /**
     * A colour from its components.
     *
     * @param a the alpha channel, 0..255
     * @param r the red channel, 0..255
     * @param g the green channel, 0..255
     * @param b the blue channel, 0..255
     * @return the colour
     */
    public static UiColor fromArgb(int a, int r, int g, int b) {
        return new UiColor(a, r, g, b);
    }

    /** Two colours are equal when the packed words match. */
    @Override
    public boolean equals(Object other) {
        return this == other || (other instanceof UiColor c && argb == c.argb);
    }

    @Override
    public int hashCode() {
        return Integer.hashCode(argb);
    }

    @Override
    public String toString() {
        return String.format("UiColor(#%08X)", argb);
    }
}
