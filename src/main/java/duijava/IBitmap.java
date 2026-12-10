package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;

/**
 * A decoded bitmap, as dui's image decoders produce one.
 *
 * <p>This is one of the few <b>owning</b> wrappers in the library: dui hands the bitmap
 * back as a reference-counted object and never destroys it itself, so the Java side
 * releases it with {@link #close()}. A wrapper whose bitmap was released is dead, and
 * every accessor raises a dead-object error -- the shim answers liveness for bitmaps too,
 * so this is checked rather than assumed.
 *
 * <p>Pixels are exposed as a copy, never as a live pointer: the bitmap may also be in use
 * by the renderer, and holding its lock past the call would stall drawing. The channel
 * order of the copy is the platform's native one (on macOS it has been verified as
 * R-G-B-A byte order), so code that reads channels should check the platform rather than
 * assume a fixed order.
 */
public final class IBitmap extends DuiObject implements AutoCloseable {

    private boolean released;

    private IBitmap(long handle) {
        super(handle);
    }

    @Override
    public int kind() {
        return NativeAbi.KIND_BITMAP;
    }

    // A bitmap is not a parent; the base class needs a value but never uses it.
    @Override
    public int parentKind() {
        return NativeAbi.KIND_CONTROL;
    }

    /**
     * Decode an image file at a UI scale. dui picks the decoder from the file header, so
     * the format follows from the content rather than the extension.
     *
     * @param path path to the image; dui resolves it against the resource root when it is
     *     relative.
     * @param scale the UI scale to decode at; 1.0 is the image's natural size.
     */
    public static IBitmap decode(String path, float scale) {
        if (path == null) {
            throw new NullPointerException("path");
        }
        return new IBitmap(NativeMedia.decodeImagePath(path, scale));
    }

    /** Decode an image file at its natural size (scale 1.0). */
    public static IBitmap decode(String path) {
        return decode(path, 1.0f);
    }

    /**
     * Decode an image from bytes in memory at a UI scale. dui picks the decoder from the
     * data's header, so no format argument is needed.
     *
     * @param data the encoded image bytes.
     * @param scale the UI scale to decode at; 1.0 is the image's natural size.
     */
    public static IBitmap decode(byte[] data, float scale) {
        return new IBitmap(NativeMedia.decodeImageData(data, scale));
    }

    /** Decode an image from bytes in memory at its natural size (scale 1.0). */
    public static IBitmap decode(byte[] data) {
        return decode(data, 1.0f);
    }

    /** The bitmap's width in pixels. */
    public int width() {
        return NativeMedia.bitmapWidth(handle());
    }

    /** The bitmap's height in pixels. */
    public int height() {
        return NativeMedia.bitmapHeight(handle());
    }

    /** The bitmap's size in pixels. */
    public UiSize size() {
        try (Arena arena = Arena.ofConfined()) {
            // Allocate the out-parameter from the ABI layout, so the struct stays described
            // in exactly one place (NativeAbi).
            MemorySegment out = arena.allocate(NativeAbi.SIZE);
            NativeMedia.bitmapSize(handle(), out);
            return NativeAbi.readUiSize(out);
        }
    }

    /**
     * A copy of the pixel data: {@code width * height * 4} bytes in the platform's native
     * channel order.
     *
     * @throws DuiException the bitmap has no pixel data.
     */
    public byte[] pixels() {
        return NativeMedia.bitmapPixels(handle());
    }

    /**
     * Create an independent copy of the bitmap. The returned bitmap is the caller's to
     * {@link #close()}.
     */
    @Override
    public IBitmap clone() {
        return new IBitmap(NativeMedia.bitmapClone(handle()));
    }

    /**
     * Release the bitmap. Terminal: the wrapper is dead afterwards.
     *
     * <p>Releasing a bitmap dui already took back would be an error; the shim reports it as
     * a status and there is nothing useful to do with it here, so {@code close()} stays
     * idempotent and silent.
     */
    @Override
    public void close() {
        if (released) {
            return;
        }
        released = true;
        NativeMedia.bitmapRelease(handle());
    }

    @Override
    public String toString() {
        return isAlive() ? "IBitmap(" + width() + "x" + height() + ")" : "IBitmap(released)";
    }
}
