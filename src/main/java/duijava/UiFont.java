package duijava;

/**
 * A font description: a name, a size and four style flags.
 *
 * <p>Mirrors dui's {@code ui::UiFont}, but not its layout: dui's font holds a
 * {@code UiString}, which cannot cross the C ABI as a plain value, so the native side
 * carries the name as a borrowed UTF-8 string instead. This is the plain-Java equivalent,
 * and a default {@code UiFont} means "no font information": empty name, zero size.</p>
 */
public final class UiFont {

    /** The font name; empty or {@code null} means the control's inherited font is kept. */
    public String name;

    /** The font size in pixels; 0 means no size information is included. */
    public int size;

    /** Whether the font is bold. */
    public boolean bold;

    /** Whether the font is underlined. */
    public boolean underline;

    /** Whether the font is italic. */
    public boolean italic;

    /** Whether the font is struck through. */
    public boolean strikeOut;

    /** Creates an empty font description. */
    public UiFont() {
    }

    /**
     * Creates a font description.
     *
     * @param name      the font name; empty for "keep the inherited font"
     * @param size      the font size in pixels; 0 for "no size information"
     * @param bold      whether the font is bold
     * @param underline whether the font is underlined
     * @param italic    whether the font is italic
     * @param strikeOut whether the font is struck through
     */
    public UiFont(String name, int size, boolean bold, boolean underline, boolean italic,
            boolean strikeOut) {
        this.name = name;
        this.size = size;
        this.bold = bold;
        this.underline = underline;
        this.italic = italic;
        this.strikeOut = strikeOut;
    }

    /**
     * Creates a font description consisting of a name only.
     *
     * @param name the font name
     */
    public UiFont(String name) {
        this(name, 0, false, false, false, false);
    }

    /** An empty font description. */
    public static UiFont zero() {
        return new UiFont();
    }

    /** An empty font description. */
    public static UiFont empty() {
        return new UiFont();
    }

    /**
     * A font description consisting of a name only.
     *
     * @param name the font name
     * @return the font description
     */
    public static UiFont fromName(String name) {
        return new UiFont(name);
    }

    /** Whether this carries no information at all. */
    public boolean isEmpty() {
        return (name == null || name.isEmpty())
                && size == 0 && !bold && !underline && !italic && !strikeOut;
    }

    /** Two font descriptions are equal when every field matches. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UiFont f)) {
            return false;
        }
        return nameOrEmpty().equals(f.nameOrEmpty())
                && size == f.size
                && bold == f.bold
                && underline == f.underline
                && italic == f.italic
                && strikeOut == f.strikeOut;
    }

    @Override
    public int hashCode() {
        int hash = nameOrEmpty().hashCode();
        hash = 31 * hash + size;
        hash = 31 * hash + Boolean.hashCode(bold);
        hash = 31 * hash + Boolean.hashCode(underline);
        hash = 31 * hash + Boolean.hashCode(italic);
        hash = 31 * hash + Boolean.hashCode(strikeOut);
        return hash;
    }

    @Override
    public String toString() {
        return "UiFont(" + nameOrEmpty() + " " + size + ")";
    }

    /** C# compares a null name as the empty string; so does Java here. */
    private String nameOrEmpty() {
        return name == null ? "" : name;
    }
}
