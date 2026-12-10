package duijava;

/**
 * dui's string tables and the translation of ids to text.
 *
 * <p>The language manager is a process-wide singleton, so this is a static utility class.
 * Both calls are UI-thread-only.
 */
public final class Language {

    private Language() {
    }

    /**
     * Switch to another language table, e.g. {@code "en_US.txt"}. dui's startup already
     * loads {@code zh_CN.txt}; a failed load leaves the table empty, so check the result.
     */
    public static boolean load(String fileName) {
        if (fileName == null) {
            throw new NullPointerException("fileName");
        }
        return NativeManagers.languageLoad(fileName);
    }

    /**
     * The string registered under this id, or an empty string when there is none. dui
     * does <b>not</b> fall back to the id itself, so check the result.
     */
    public static String translate(String id) {
        if (id == null) {
            throw new NullPointerException("id");
        }
        return NativeManagers.languageTranslate(id);
    }
}
