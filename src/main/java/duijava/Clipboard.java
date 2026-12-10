package duijava;

/**
 * The system clipboard. dui's {@code Clipboard} is a bundle of statics, so this is a
 * static utility class rather than an object nobody would hold.
 *
 * <p>Both calls are UI-thread-only: the platform pasteboard is not free-threaded.
 */
public final class Clipboard {

    private Clipboard() {
    }

    /**
     * The clipboard's text, or {@code null} when the clipboard is empty or holds something
     * that is not text. (dui does not distinguish those two cases.)
     */
    public static String getText() {
        return NativeUtils.clipboardGetText();
    }

    /**
     * Put text on the clipboard.
     *
     * @return whether the platform accepted the text.
     */
    public static boolean setText(String text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        return NativeUtils.clipboardSetText(text);
    }
}
