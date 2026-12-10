package duijava;

/**
 * The font ids the theme defines, e.g. {@code "system_12"}.
 *
 * <p>The font manager is a process-wide singleton, so this is a static utility class. The
 * call is UI-thread-only.
 */
public final class Fonts {

    private Fonts() {
    }

    /** Whether a font id exists. */
    public static boolean has(String fontId) {
        if (fontId == null) {
            throw new NullPointerException("fontId");
        }
        return NativeManagers.fontHas(fontId);
    }
}
