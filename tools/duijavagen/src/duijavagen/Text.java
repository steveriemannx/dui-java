package duijavagen;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Text-level helpers shared by every parser.
 *
 * <p>The generator reads C++ headers as text rather than compiling them: it has to be able
 * to generate bindings for six platforms from one checkout, including platforms whose
 * headers will not compile on the host (Windows' RichEdit implementation on macOS, say).
 * Everything here is therefore a careful textual reduction of C++ -- comment stripping,
 * brace matching, comma splitting at template depth -- and nothing here evaluates C++.
 *
 * <p>All helpers are pure functions so a parser run is deterministic and the source caches
 * in {@link DuiSource} stay the only mutable state.
 */
final class Text {
    private Text() {
    }

    /** One {@code class}/{@code struct} declaration: the keyword and the index of its '{'. */
    record ClassDeclaration(String kind, int openBrace) {
    }

    /**
     * The regex tolerates dui's {@code class DUI_API X} spelling (export macro between the
     * keyword and the name) and captures the keyword so the parsers can apply C++'s
     * default access rule: class bodies start private, struct bodies start public.
     */
    private static final Pattern CLASS_DECLARATION = Pattern.compile(
            "\\b(class|struct)\\s+(?:\\w+_API\\s+)?(\\w+)\\s*(?::([^{;]*))?\\{");

    /**
     * Blank out comments, keeping every byte offset and every newline.
     *
     * <p>Offsets matter because the parsers report positions back into the comment-stripped
     * text and expect those positions to line up with the raw text when platform guards are
     * applied later. Replacing a comment with spaces instead of removing it keeps both line
     * numbers and {@code #if} regions stable.
     */
    static String stripComments(String text) {
        char[] output = text.toCharArray();
        int index = 0;
        while (index < text.length()) {
            if (text.charAt(index) != '/' || index + 1 >= text.length()) {
                index++;
                continue;
            }

            char following = text.charAt(index + 1);
            int end;
            if (following == '/') {
                int newline = text.indexOf('\n', index);
                end = newline < 0 ? text.length() : newline;
            } else if (following == '*') {
                int close = text.indexOf("*/", index + 2);
                end = close < 0 ? text.length() : close + 2;
            } else {
                index++;
                continue;
            }

            for (int position = index; position < end; position++) {
                if (output[position] != '\n') {
                    output[position] = ' ';
                }
            }

            index = end;
        }

        return new String(output);
    }

    /**
     * The index just past the brace that closes the one at {@code openBrace}.
     *
     * <p>Used instead of a lazy regex for every block in dui's sources, because the sources
     * contain nested braces (inline bodies, template specialisations) that a non-counting
     * match would stop at too early.
     */
    static int braceEnd(String text, int openBrace) {
        int depth = 0;
        for (int index = openBrace; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '{') {
                depth++;
            } else if (character == '}') {
                depth--;
                if (depth == 0) {
                    return index + 1;
                }
            }
        }

        return text.length();
    }

    /** The text between the braces at {@code openBrace} (exclusive). */
    static String braceBody(String text, int openBrace) {
        int end = braceEnd(text, openBrace);
        int bodyEnd = end == text.length() ? text.length() : end - 1;
        return text.substring(openBrace + 1, bodyEnd);
    }

    /**
     * Split on commas that are not inside angle brackets.
     *
     * <p>This is what separates {@code std::map<std::string, int> a, int b} into two
     * parameters instead of three, and template arguments into their own list.
     */
    static List<String> splitTopLevel(String text) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        StringBuilder current = new StringBuilder();
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (character == '<') {
                depth++;
            } else if (character == '>') {
                depth--;
            }

            if (character == ',' && depth <= 0) {
                parts.add(current.toString());
                current.setLength(0);
            } else {
                current.append(character);
            }
        }

        parts.add(current.toString());

        List<String> kept = new ArrayList<>(parts.size());
        for (String part : parts) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                kept.add(trimmed);
            }
        }

        return kept;
    }

    /**
     * Blank the interior of every class/struct body, keeping the declarations.
     *
     * <p>Only namespace-scope declarations are wanted when building the inheritance graph:
     * dui's CRTP classes each carry a member {@code typedef LabelTemplate<HBox> BaseClass;}
     * naming their own base, and if that were visible it would compete with the real public
     * aliases and win by file order. Class bodies specifically, not "anything inside
     * braces", because every declaration in dui sits inside {@code namespace ui { ... }}.
     */
    static String blankClassBodies(String text) {
        char[] output = text.toCharArray();
        for (ClassDeclaration declaration : classDeclarations(text)) {
            int end = braceEnd(text, declaration.openBrace());
            for (int position = declaration.openBrace() + 1;
                 position < end - 1 && position < text.length();
                 position++) {
                if (output[position] != '\n') {
                    output[position] = ' ';
                }
            }
        }

        return new String(output);
    }

    /** {@code (kind, open brace index)} for every {@code class}/{@code struct} with a body. */
    static List<ClassDeclaration> classDeclarations(String text) {
        List<ClassDeclaration> found = new ArrayList<>();
        Matcher matcher = CLASS_DECLARATION.matcher(text);
        while (matcher.find()) {
            found.add(new ClassDeclaration(matcher.group(1), matcher.end() - 1));
        }

        return found;
    }

    /**
     * AttachRButtonDown -&gt; attach_r_button_down, SetBkIconID -&gt; set_bk_icon_id.
     *
     * <p>The two lookarounds keep an acronym together: splitting on every capital would turn
     * SetBkIconID into set_bk_icon_i_d, which no longer matches dui's own event names in the
     * event-name table.
     */
    static String camelToSnake(String name) {
        StringBuilder builder = new StringBuilder(name.length() + 8);
        for (int index = 0; index < name.length(); index++) {
            char character = name.charAt(index);
            if (index > 0 && Character.isUpperCase(character)) {
                char previous = name.charAt(index - 1);
                boolean nextIsLower = index + 1 < name.length() && Character.isLowerCase(name.charAt(index + 1));
                if (Character.isLowerCase(previous) || Character.isDigit(previous)
                        || (Character.isUpperCase(previous) && nextIsLower)) {
                    builder.append('_');
                }
            }

            builder.append(Character.toLowerCase(character));
        }

        return builder.toString();
    }
}
