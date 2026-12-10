package duijava;

/**
 * The few OS-level operations dui wraps: opening a URL and showing a native message box.
 *
 * <p>Both are UI-thread-only; the message box blocks until the user dismisses it.
 */
public final class SystemUtil {

    private SystemUtil() {
    }

    /**
     * Open a URL with the system's default handler.
     *
     * @return whether the platform accepted the request.
     */
    public static boolean openUrl(String url) {
        if (url == null) {
            throw new NullPointerException("url");
        }
        return NativeUtils.openUrl(url);
    }

    /**
     * Show a native modal message box. Blocks until the user dismisses it.
     *
     * @param content the message body.
     * @param title the window title.
     * @param parent the parent window, or {@code null} for an application-modal box.
     */
    public static void showMessageBox(String content, String title, Window parent) {
        if (content == null) {
            throw new NullPointerException("content");
        }
        if (title == null) {
            throw new NullPointerException("title");
        }
        NativeUtils.showMessageBox(parent == null ? 0L : parent.handle(), content, title);
    }

    /** Show an application-modal message box. */
    public static void showMessageBox(String content, String title) {
        showMessageBox(content, title, null);
    }
}
