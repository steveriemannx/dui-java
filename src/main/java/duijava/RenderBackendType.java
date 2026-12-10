package duijava;

/**
 * The render backend a window draws with.
 * <p>Mirrors dui's enum of the same name; the numeric values are dui's own and cross the
 * native boundary as int32.</p>
 */
public enum RenderBackendType {

    /** CPU rasterisation. */
    Raster(0),

    /** OpenGL. */
    NativeGL(1),

    /** Metal (macOS native only). */
    Metal(2);

    /** The value dui uses for this member. */
    public final int value;

    RenderBackendType(int value) {
        this.value = value;
    }

    /**
     * Returns the member with the given numeric value.
     *
     * @param value the value as it crosses the native boundary
     * @return the matching member
     * @throws IllegalArgumentException if no member has that value
     */
    public static RenderBackendType fromValue(int value) {
        for (RenderBackendType e : values()) {
            if (e.value == value) {
                return e;
            }
        }
        throw new IllegalArgumentException("Unknown RenderBackendType value: " + value);
    }
}
