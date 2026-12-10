package duijava;

/**
 * The themed icon table.
 *
 * <p>The icon manager is a process-wide singleton, so this is a static utility class. The
 * call is UI-thread-only.
 */
public final class Icons {

    private Icons() {
    }

    /**
     * Register a themed image string (e.g. {@code "public/filesystem/folder.svg"}) as an
     * icon and return its numeric id, for attributes that take an icon id.
     *
     * @return the icon id, or 0 when registration failed.
     */
    public static int add(String imageString) {
        if (imageString == null) {
            throw new NullPointerException("imageString");
        }
        return NativeManagers.iconAdd(imageString);
    }
}
