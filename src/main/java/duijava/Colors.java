package duijava;

/**
 * Named colours, the ones XML attributes such as {@code bkcolor="bk_wnd_darkcolor"} refer
 * to.
 *
 * <p>dui's colour manager is a process-wide singleton, so this is a static utility class.
 * All calls are UI-thread-only and need {@code DuiRuntime.startup()}.
 */
public final class Colors {

    private Colors() {
    }

    /**
     * Look up a registered colour name. An unknown name yields an empty (transparent
     * black) colour, exactly as dui does -- check {@code UiColor} for emptiness if the
     * name may be wrong.
     */
    public static UiColor get(String name) {
        if (name == null) {
            throw new NullPointerException("name");
        }
        return new UiColor(NativeManagers.colorGet(name));
    }

    /**
     * Parse a colour the way an attribute does: {@code "#AARRGGBB"} or a built-in name
     * such as {@code "blue"}.
     */
    public static UiColor parse(String text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        return new UiColor(NativeManagers.parseColor(text));
    }

    /** Register a colour name so later attributes can refer to it. */
    public static void add(String name, UiColor color) {
        if (name == null) {
            throw new NullPointerException("name");
        }
        if (color == null) {
            throw new NullPointerException("color");
        }
        NativeManagers.colorAdd(name, color.argb);
    }

    /**
     * Register a colour name from the same string an attribute would accept
     * ({@code "#FF6B35"}, {@code "blue"}).
     */
    public static void add(String name, String value) {
        if (value == null) {
            throw new NullPointerException("value");
        }
        add(name, parse(value));
    }
}
