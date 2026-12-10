package duijavagen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The platforms this generator knows, and the macros dui's headers switch on. */
record Platform(String name, List<String> macros) {
    Platform {
        macros = List.copyOf(macros);
    }
}

/**
 * The parsers for dui's source tree.
 *
 * <p>The bindings are generated from dui's own sources rather than hand-written, because dui
 * has over a hundred bindable control classes and the list changes as the library grows.
 * Each parser here reads one authoritative table and asserts a hard count, so a change in
 * dui shows up as a build failure rather than as bindings quietly missing a class.
 *
 * <p>This is a Java port of DuiSharpGen's DuiSource.cs (itself a port of
 * ruby_dui/tools/dui_parse.rb, itself a port of pydui's parser); the comments here explain
 * the decisions the other versions document, so they can be compared line for line. Nothing
 * here writes anything; {@link Generator} consumes it.
 */
final class DuiSource {
    // Expected sizes, from the dui revision these bindings are generated against. A mismatch
    // means dui changed: re-run the generator and review the diff rather than editing these
    // numbers, which exist to make the change loud.
    static final int EXPECTED_MACROS = 131;
    static final int EXPECTED_FACTORY_ENTRIES = 115;

    // Factory entries that the hand-written managed core already owns. They are still
    // factory entries (a layout file can name them), but their Java class is written by
    // hand, so the generator only contributes members to them.
    static final Set<String> HAND_WRITTEN_MANAGED_CLASSES = new LinkedHashSet<>(
            List.of("Control", "Box", "HBox", "VBox", "Label", "Button"));

    //    #define  DUI_CTR_OPTIONBOX   ("OptionBox")
    // Indented, and with more than one space after `#define`, in the real file.
    private static final Pattern MACRO = Pattern.compile(
            "^\\s*#define\\s+(DUI_CTR_[A-Z0-9_]+)\\s+\\(\"([^\"]*)\"\\)",
            Pattern.MULTILINE);

    // {DUI_CTR_BOX,  [](Window* pWindow) { return new Box(pWindow); }},
    private static final Pattern FACTORY_ENTRY = Pattern.compile(
            "\\{\\s*(DUI_CTR_[A-Z0-9_]+)\\s*,\\s*\\[\\]\\s*\\(\\s*Window\\s*\\*\\s*\\w+\\s*\\)\\s*\\{\\s*return\\s+new\\s+([A-Za-z_]\\w*)\\s*\\(");

    // typedef LabelTemplate<Control> Label;
    private static final Pattern TYPEDEF = Pattern.compile(
            "typedef\\s+(\\w+)\\s*<([^<>]*(?:<[^<>]*>[^<>]*)*)>\\s*(\\w+)\\s*;");

    // class DUI_API X : public A, public B<T> {
    private static final Pattern CLASS_KEYWORD = Pattern.compile(
            "\\b(class|struct)\\s+(?:\\w+_API\\s+)?(\\w+)\\s*(?::([^{;]*))?\\{");

    // void AttachClick(const EventCallback& callback, EventCallbackID callbackID = 0)
    // `{` means the body is inline here, `;` means it is defined in a .cpp somewhere -- or
    // not at all, which is what the implementation scan below is for.
    private static final Pattern ATTACH = Pattern.compile(
            "^[ \\t]+void\\s+(Attach\\w+)\\s*\\(\\s*const\\s+EventCallback\\s*&[^;{]*?\\)\\s*(\\{|;)",
            Pattern.MULTILINE);

    // One public method declaration inside a class body. The tail is `;` (a declaration),
    // `{` (an inline body on the same line) or the end of the line -- the last one matters
    // because dui writes some inline bodies with the brace on the next line.
    private static final Pattern METHOD_DECL = Pattern.compile(
            "^(?<indent>\\s{4})(?!template|typedef|using|friend|enum|struct|class|public|private|protected)"
                    + "(?<static>static\\s+)?(?<ret>[A-Za-z_][\\w:<>,\\s\\*&]*?)\\s+(?<name>[A-Z]\\w+)\\s*\\((?<params>[^;{]*)\\)"
                    + "\\s*(?<quals>(?:(?:const|noexcept|override|final|volatile)\\b\\s*)*)\\s*(?:=\\s*0\\s*)?(?<tail>[;{=]|$)",
            Pattern.MULTILINE);

    private static final Pattern CONDITION_DIRECTIVE = Pattern.compile(
            "^\\s*#\\s*(if|ifdef|ifndef|elif|else|endif)\\b(.*)$");

    private static final Pattern DEFINED = Pattern.compile("defined\\s*\\(?\\s*(\\w+)\\s*\\)?");

    private static final Pattern INCLUDE = Pattern.compile(
            "^\\s*#\\s*include\\s+\"([^\"]+)\"", Pattern.MULTILINE);

    private static final Pattern TEMPLATE = Pattern.compile(
            "template\\s*<([^<>]*(?:<[^<>]*>[^<>]*)*)>");

    private static final Pattern TYPE_REF = Pattern.compile("\\A(\\w+)\\s*(?:<(.+)>)?\\z", Pattern.DOTALL);
    private static final Pattern ACCESS_PREFIX = Pattern.compile("\\A(?:public|protected|private)\\s+");
    private static final Pattern VIRTUAL_PREFIX = Pattern.compile("\\Avirtual\\s+");
    private static final Pattern PREPROCESSOR_SAFE = Pattern.compile("\\A[\\s0-9A-Za-z_()!&|]*\\z");
    private static final Pattern ONE = Pattern.compile("\\b1\\b");
    private static final Pattern ZERO = Pattern.compile("\\b0\\b");
    private static final Pattern IDENTIFIER = Pattern.compile("[A-Za-z_]\\w*");
    private static final Pattern ENUMERATOR_NAME = Pattern.compile("\\A\\w+\\z");
    private static final Pattern PARAMETER_SPLIT = Pattern.compile("\\A(.*?)(\\w+)\\z", Pattern.DOTALL);
    private static final Pattern RETURN_PREFIX = Pattern.compile("\\A(?:virtual|inline|explicit)\\s+");

    /** The platform names this generator knows, mirroring dui's own backend names. */
    static final Map<String, Platform> PLATFORMS;

    /** Spelling conveniences for the command line and for CMake values. */
    static final Map<String, String> PLATFORM_ALIASES;

    static {
        Map<String, Platform> platforms = new LinkedHashMap<>();
        platforms.put("macos", new Platform("macos", List.of("__APPLE__", "__MACH__", "DUI_BUILD_FOR_MACOS")));
        platforms.put("windows", new Platform("windows", List.of("_WIN32", "DUI_BUILD_FOR_WIN")));
        platforms.put("linux-x11", new Platform("linux-x11",
                List.of("__linux__", "DUI_BUILD_FOR_LINUX", "DUI_BUILD_FOR_X11")));
        platforms.put("linux-wayland", new Platform("linux-wayland",
                List.of("__linux__", "DUI_BUILD_FOR_LINUX", "DUI_WAYLAND", "DUI_BUILD_FOR_WAYLAND")));
        platforms.put("freebsd-x11", new Platform("freebsd-x11",
                List.of("__FreeBSD__", "DUI_BUILD_FOR_FREEBSD", "DUI_BUILD_FOR_X11")));
        platforms.put("freebsd-wayland", new Platform("freebsd-wayland",
                List.of("__FreeBSD__", "DUI_BUILD_FOR_FREEBSD", "DUI_WAYLAND", "DUI_BUILD_FOR_WAYLAND")));
        PLATFORMS = java.util.Collections.unmodifiableMap(platforms);

        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("macos", "macos");
        aliases.put("mac", "macos");
        aliases.put("darwin", "macos");
        aliases.put("windows", "windows");
        aliases.put("win", "windows");
        aliases.put("linux-x11", "linux-x11");
        aliases.put("linux", "linux-x11");
        aliases.put("x11", "linux-x11");
        aliases.put("linux-wayland", "linux-wayland");
        aliases.put("wayland", "linux-wayland");
        aliases.put("freebsd", "freebsd-wayland");
        aliases.put("freebsd-x11", "freebsd-x11");
        aliases.put("freebsd-wayland", "freebsd-wayland");
        PLATFORM_ALIASES = java.util.Collections.unmodifiableMap(aliases);
    }

    /** Platform-independent parse results, computed once and shared by all six runs. */
    record Shared(List<ControlClass> classes, Hierarchy hierarchy, List<EnumValue> eventTypeValues,
                  Set<String> implementedMethods) {
        Shared {
            classes = List.copyOf(classes);
            eventTypeValues = List.copyOf(eventTypeValues);
        }
    }

    /** Everything one platform's run needs from dui's sources. */
    record PlatformSources(String platform,
                           List<ControlClass> classes,
                           Hierarchy hierarchy,
                           List<EnumValue> eventTypeValues,
                           Map<String, List<MethodDecl>> methods,
                           List<EventDecl> controlEvents,
                           List<EventDecl> windowEvents,
                           List<EventDecl> controlEventDeclarations,
                           List<EventDecl> windowEventDeclarations,
                           Map<String, List<EventDecl>> classEvents,
                           int classEventDeclarationCount,
                           Set<String> implementedMethods) {
        PlatformSources {
            classes = List.copyOf(classes);
            eventTypeValues = List.copyOf(eventTypeValues);
            controlEvents = List.copyOf(controlEvents);
            windowEvents = List.copyOf(windowEvents);
            controlEventDeclarations = List.copyOf(controlEventDeclarations);
            windowEventDeclarations = List.copyOf(windowEventDeclarations);
        }
    }

    private final Path duiSrc;
    private final Path includeRoot;
    private final Map<String, String> strippedCache = new HashMap<>();
    private final Map<String, Set<Path>> reachableCache = new HashMap<>();
    private final Map<String, Map<String, List<MethodDecl>>> methodCache = new HashMap<>();
    private final Map<String, Map<String, List<EventDecl>>> classEventCache = new HashMap<>();
    private Shared shared;

    DuiSource(String duiSrc) {
        this.duiSrc = Path.of(duiSrc).toAbsolutePath().normalize();
        this.includeRoot = this.duiSrc.resolve("include");
        if (!Files.exists(includeRoot.resolve("dui").resolve("dui.h"))) {
            throw new GeneratorException(
                    "dui source tree not found at " + this.duiSrc + " (expected include/dui/dui.h)");
        }
    }

    Path root() {
        return duiSrc;
    }

    Path includeRoot() {
        return includeRoot;
    }

    /** Parse everything that does not depend on the target platform. */
    Shared loadShared() throws IOException {
        if (shared != null) {
            return shared;
        }

        Map<String, String> macros = readMacros(includeRoot.resolve("dui").resolve("dui_defs.h"));
        List<ControlClass> classes = readFactory(duiSrc.resolve("src").resolve("Core").resolve("WindowBuilder.cpp"), macros);
        Hierarchy hierarchy = readHierarchy(includeRoot.resolve("dui"));
        List<EnumValue> eventType = readEnumValues(includeRoot.resolve("dui").resolve("dui_defs.h"), "EventType");

        // The declared-but-not-implemented scan needs the candidate names, and those are
        // platform dependent; scanning the union once is cheaper than six scans and the
        // result is a superset that each platform filters by its own candidates.
        Set<String> candidates = new LinkedHashSet<>();
        for (String platform : PLATFORMS.keySet()) {
            for (EventDecl declaration : readEventMethods(includeRoot.resolve("dui").resolve("Core").resolve("Control.h"))) {
                if (!declaration.declaredInline()) {
                    candidates.add(declaration.name());
                }
            }

            for (EventDecl declaration : readEventMethods(includeRoot.resolve("dui").resolve("Core").resolve("WindowBase.h"))) {
                if (!declaration.declaredInline()) {
                    candidates.add(declaration.name());
                }
            }

            for (List<EventDecl> found : readClassEventsRaw(platform).values()) {
                for (EventDecl declaration : found) {
                    if (!declaration.declaredInline()) {
                        candidates.add(declaration.name());
                    }
                }
            }
        }

        Set<String> implemented = readImplementedMethods(candidates);
        shared = new Shared(classes, hierarchy, eventType, implemented);
        return shared;
    }

    /** Parse the platform-dependent parts (methods and class-declared events). */
    PlatformSources loadPlatform(String platformName) throws IOException {
        Platform platform = PLATFORMS.get(platformName);
        if (platform == null) {
            throw new GeneratorException(
                    "unknown platform '" + platformName + "'; known: " + String.join(", ", PLATFORMS.keySet()));
        }

        Shared sharedSources = loadShared();
        Set<String> macros = new LinkedHashSet<>(platform.macros());

        Map<String, List<MethodDecl>> methods = readMethods(platformName, macros);
        List<EventDecl> controlEventDeclarations =
                readEventMethods(includeRoot.resolve("dui").resolve("Core").resolve("Control.h"));
        List<EventDecl> windowEventDeclarations =
                readEventMethods(includeRoot.resolve("dui").resolve("Core").resolve("WindowBase.h"));
        List<EventDecl> controlEvents = dropUnimplemented(controlEventDeclarations, sharedSources.implementedMethods());
        List<EventDecl> windowEvents = dropUnimplemented(windowEventDeclarations, sharedSources.implementedMethods());

        // Class-declared events, filtered to those that are either inline or have a definition
        // somewhere in dui's sources: a header declaration is not a promise.
        Map<String, List<EventDecl>> classEvents = new LinkedHashMap<>();
        Map<String, List<EventDecl>> rawClassEvents = readClassEventsRaw(platformName);
        int classEventDeclarationCount = 0;
        for (List<EventDecl> list : rawClassEvents.values()) {
            classEventDeclarationCount += list.size();
        }

        for (Map.Entry<String, List<EventDecl>> entry : rawClassEvents.entrySet()) {
            List<EventDecl> kept = new ArrayList<>();
            for (EventDecl declaration : entry.getValue()) {
                if (declaration.declaredInline() || sharedSources.implementedMethods().contains(declaration.name())) {
                    kept.add(declaration);
                }
            }

            if (!kept.isEmpty()) {
                classEvents.put(entry.getKey(), kept);
            }
        }

        return new PlatformSources(
                platformName,
                sharedSources.classes(),
                sharedSources.hierarchy(),
                sharedSources.eventTypeValues(),
                methods,
                controlEvents,
                windowEvents,
                controlEventDeclarations,
                windowEventDeclarations,
                classEvents,
                classEventDeclarationCount,
                sharedSources.implementedMethods());
    }

    // -------------------------------------------------------------------------
    // dui_defs.h and the control factory
    // -------------------------------------------------------------------------

    /** DUI_CTR_* macro name -&gt; the class-name string it expands to. */
    static Map<String, String> readMacros(Path defsHeader) throws IOException {
        String text = readText(defsHeader);
        List<String[]> matches = new ArrayList<>();
        Matcher matcher = MACRO.matcher(text);
        while (matcher.find()) {
            matches.add(new String[] {matcher.group(1), matcher.group(2)});
        }

        if (matches.size() != EXPECTED_MACROS) {
            throw new GeneratorException(
                    defsHeader + ": parsed " + matches.size() + " DUI_CTR_* macros, expected " + EXPECTED_MACROS + ". "
                            + "dui's control list changed -- regenerate and review.");
        }

        Map<String, String> macros = new LinkedHashMap<>();
        for (String[] match : matches) {
            macros.put(match[0], match[1]);
        }

        return macros;
    }

    /**
     * The text of the createControlMap initializer.
     *
     * <p>Sliced by brace depth rather than by a closing-pattern regex, because the file
     * contains further DUI_CTR_* uses elsewhere and a lazy match would stop early.
     */
    private static String extractFactoryMap(String text) {
        String marker = "createControlMap";
        int start = text.indexOf(marker);
        if (start < 0) {
            throw new GeneratorException("createControlMap not found in WindowBuilder.cpp");
        }

        int equals = text.indexOf('=', start);
        if (equals < 0) {
            throw new GeneratorException("createControlMap initializer not found");
        }

        int openBrace = text.indexOf('{', equals);
        if (openBrace < 0) {
            throw new GeneratorException("createControlMap initializer not found");
        }

        return text.substring(openBrace, Text.braceEnd(text, openBrace));
    }

    /**
     * dui's control factory, in source order.
     *
     * <p>This is the authoritative list of what can be constructed and what it is called: the
     * map keys are the same strings Control::GetType() returns and the same ones XML uses for
     * the class attribute. It is a function-local static inside a private method, so parsing
     * is the only way to enumerate it.
     */
    static List<ControlClass> readFactory(Path windowBuilder, Map<String, String> macros) throws IOException {
        String text = Text.stripComments(readText(windowBuilder));
        List<String[]> entries = new ArrayList<>();
        Matcher matcher = FACTORY_ENTRY.matcher(extractFactoryMap(text));
        while (matcher.find()) {
            entries.add(new String[] {matcher.group(1), matcher.group(2)});
        }

        if (entries.size() != EXPECTED_FACTORY_ENTRIES) {
            throw new GeneratorException(
                    windowBuilder + ": parsed " + entries.size() + " factory entries, expected "
                            + EXPECTED_FACTORY_ENTRIES + ". dui's control list changed -- regenerate and review.");
        }

        List<ControlClass> classes = new ArrayList<>(entries.size());
        Set<String> seen = new LinkedHashSet<>();
        for (String[] entry : entries) {
            String macro = entry[0];
            String cxxName = entry[1];
            String typeName = macros.get(macro);
            if (typeName == null) {
                throw new GeneratorException(macro + " is used by the factory but never defined in dui_defs.h");
            }

            if (!seen.add(typeName)) {
                throw new GeneratorException("duplicate control type name \"" + typeName + "\"");
            }

            classes.add(new ControlClass(typeName, cxxName));
        }

        return classes;
    }

    // -------------------------------------------------------------------------
    // C++ type hierarchy
    //
    // dui builds most of its controls from CRTP mixins, so the class a factory entry
    // constructs is often a typedef of a template instantiation:
    //
    //     template<typename T = Control> class LabelTemplate : public T, public LabelOwner;
    //     typedef LabelTemplate<Control> Label;
    //     typedef ButtonTemplate<Control> Button;      // ButtonTemplate : LabelTemplate<T>
    //
    // Resolving "what is Button's base?" therefore means expanding typedefs, substituting
    // template arguments, and mapping instantiations back to the names dui actually exposes.
    // Discarding the arguments at any step loses the substitution and leaks a bare "T" as if
    // it were a class name, so TypeRef carries them throughout.
    // -------------------------------------------------------------------------

    /** The C++ inheritance graph, built from dui's public headers. */
    static Hierarchy readHierarchy(Path includeRoot) throws IOException {
        Map<String, TypeRef> typedefs = new LinkedHashMap<>();
        Map<String, List<TypeRef>> bases = new LinkedHashMap<>();
        Map<String, Hierarchy.Template> templates = new LinkedHashMap<>();
        Map<String, String> instantiations = new LinkedHashMap<>();

        for (Path header : filesWithSuffix(includeRoot, ".h")) {
            String raw = Text.stripComments(readText(header));
            String text = Text.blankClassBodies(raw);

            Matcher typedefMatcher = TYPEDEF.matcher(text);
            while (typedefMatcher.find()) {
                TypeRef reference = new TypeRef(typedefMatcher.group(1), Text.splitTopLevel(typedefMatcher.group(2)));
                String alias = typedefMatcher.group(3);
                typedefs.put(alias, reference);
                instantiations.putIfAbsent(reference.key(), alias);
            }

            Matcher classMatcher = CLASS_KEYWORD.matcher(text);
            while (classMatcher.find()) {
                String name = classMatcher.group(2);
                String clause = classMatcher.group(3) != null ? classMatcher.group(3) : "";
                List<TypeRef> parsed = parseBaseClause(clause);
                List<String> parameters = templateParametersBefore(text, classMatcher.start());
                if (parameters == null) {
                    bases.put(name, parsed);
                } else {
                    // Symbolic: these bases mention the template's own parameters and are
                    // only meaningful once an instantiation supplies arguments.
                    templates.put(name, new Hierarchy.Template(parameters, parsed));
                }
            }
        }

        return new Hierarchy(typedefs, bases, templates, instantiations);
    }

    private static TypeRef parseTypeRef(String text) {
        String trimmed = text.trim();
        Matcher match = TYPE_REF.matcher(trimmed);
        if (!match.matches()) {
            return null;
        }

        String name = match.group(1);
        List<String> args = match.group(2) != null ? Text.splitTopLevel(match.group(2)) : new ArrayList<>();
        return new TypeRef(name, args);
    }

    /**
     * Base types from a {@code : public A, public B<T>} clause.
     *
     * <p>Internal interfaces (LabelOwner, SupportWeakCallback, ...) are deliberately kept
     * here: they are how a class acquires a capability -- LabelOwner is what gives a control
     * its text API -- so deciding whether to bind set_text means seeing them in the graph.
     * The filtering happens where a base is chosen instead.
     */
    private static List<TypeRef> parseBaseClause(String clause) {
        List<TypeRef> parsed = new ArrayList<>();
        for (String part : Text.splitTopLevel(clause)) {
            String cleaned = ACCESS_PREFIX.matcher(part.trim()).replaceAll("").trim();
            cleaned = VIRTUAL_PREFIX.matcher(cleaned).replaceAll("").trim();
            TypeRef reference = parseTypeRef(cleaned);
            if (reference != null) {
                parsed.add(reference);
            }
        }

        return parsed;
    }

    /**
     * Template parameter names, if a {@code template<...>} clause immediately precedes.
     *
     * <p>"Immediately" is the point: a plain {@code class X : public Y} further down a file
     * must not be mistaken for a template because some earlier declaration had parameters.
     */
    private static List<String> templateParametersBefore(String text, int position) {
        Matcher matcher = TEMPLATE.matcher(text.substring(0, position));
        int lastEnd = -1;
        String lastArguments = null;
        while (matcher.find()) {
            lastEnd = matcher.end();
            lastArguments = matcher.group(1);
        }

        if (lastEnd < 0 || !text.substring(lastEnd, position).trim().isEmpty()) {
            return null;
        }

        List<String> parameters = new ArrayList<>();
        for (String part : Text.splitTopLevel(lastArguments)) {
            String withoutDefault = part.split("=", -1)[0].trim();
            String[] pieces = withoutDefault.split(" ", -1);
            String lastPiece = withoutDefault;
            for (int index = pieces.length - 1; index >= 0; index--) {
                if (!pieces[index].isEmpty()) {
                    lastPiece = pieces[index];
                    break;
                }
            }

            if (!lastPiece.isEmpty()) {
                parameters.add(lastPiece);
            }
        }

        return parameters;
    }

    // -------------------------------------------------------------------------
    // Platform guards
    // -------------------------------------------------------------------------

    /** One entry of the preprocessor condition stack. */
    private static final class Frame {
        boolean active;
        boolean taken;

        Frame(boolean active) {
            this.active = active;
            this.taken = active;
        }
    }

    /**
     * Blank the regions the target platform does not compile.
     *
     * <p>dui dispatches whole classes by platform -- RichEdit.h includes one of three
     * implementation headers depending on DUI_BUILD_FOR_*. Without this, every variant's
     * methods get attributed to the same class name, and the bindings reference members that
     * the build never compiled.
     */
    static String applyPlatformGuards(String text, Set<String> defined) {
        char[] characters = text.toCharArray();
        List<Frame> stack = new ArrayList<>();
        int position = 0;
        String[] lines = text.split("\n", -1);
        for (String line : lines) {
            Matcher match = CONDITION_DIRECTIVE.matcher(line);
            if (match.matches()) {
                String directive = match.group(1);
                String rest = match.group(2).trim();
                switch (directive) {
                    case "if", "ifdef", "ifndef" -> {
                        boolean active;
                        if (directive.equals("ifdef")) {
                            active = defined.contains(rest);
                        } else if (directive.equals("ifndef")) {
                            active = !defined.contains(rest);
                        } else {
                            active = evaluateCondition(rest, defined);
                        }

                        stack.add(new Frame(active));
                    }

                    case "elif" -> {
                        if (!stack.isEmpty()) {
                            Frame frame = stack.get(stack.size() - 1);
                            if (frame.taken) {
                                frame.active = false;
                            } else {
                                frame.active = evaluateCondition(rest, defined);
                                frame.taken = frame.taken || frame.active;
                            }
                        }
                    }

                    case "else" -> {
                        if (!stack.isEmpty()) {
                            Frame frame = stack.get(stack.size() - 1);
                            frame.active = !frame.taken;
                            frame.taken = true;
                        }
                    }

                    case "endif" -> {
                        if (!stack.isEmpty()) {
                            stack.remove(stack.size() - 1);
                        }
                    }

                    default -> {
                    }
                }
            } else {
                boolean inactive = false;
                for (Frame frame : stack) {
                    if (!frame.active) {
                        inactive = true;
                        break;
                    }
                }

                if (inactive) {
                    for (int index = position; index < position + line.length(); index++) {
                        if (characters[index] != '\n') {
                            characters[index] = ' ';
                        }
                    }
                }
            }

            position += line.length() + 1; // + the '\n' that split removed
        }

        return new String(characters);
    }

    /**
     * Evaluate the subset of #if conditions dui uses, keeping code when unsure.
     *
     * <p>dui's guards are almost entirely {@code defined(X)}, {@code !}, {@code &&} and
     * {@code ||} over platform and feature macros, plus bare feature switches such as
     * {@code #if (DUI_WAYLAND)}. A macro the target does not define is 0 -- that is what
     * makes X11 and Wayland generate different bindings rather than both at once. Anything
     * more elaborate (comparisons, arithmetic, __has_include) is treated as true, which errs
     * towards parsing a declaration that may not be compiled; a duplicate binding is easier
     * to notice than a missing one.
     */
    private static boolean evaluateCondition(String expression, Set<String> defined) {
        String text = DEFINED.matcher(expression).replaceAll(
                match -> defined.contains(match.group(1)) ? "1" : "0");
        if (text.trim().isEmpty()) {
            return true;
        }

        // Comparisons and arithmetic are not modelled: keep the block rather than guess.
        if (!PREPROCESSOR_SAFE.matcher(text).matches()) {
            return true;
        }

        // The defined() substitution above produced 1/0, and a bare macro name below becomes
        // true/false; the parser below understands booleans only (like the Ruby generator,
        // which rewrites to true/false before calling eval).
        text = ONE.matcher(text).replaceAll("true");
        text = ZERO.matcher(text).replaceAll("false");

        String substituted = IDENTIFIER.matcher(text).replaceAll(match -> {
            String identifier = match.group();
            if (identifier.equals("true") || identifier.equals("false")) {
                return identifier;
            }

            return defined.contains(identifier) ? "true" : "false";
        });

        // Like the Ruby version, the substituted 1/0 become booleans before evaluation; this
        // tiny parser is the equivalent of that file's `eval`, without the eval.
        try {
            int[] cursor = {0};
            boolean value = parseOr(substituted, cursor);
            while (cursor[0] < substituted.length() && Character.isWhitespace(substituted.charAt(cursor[0]))) {
                cursor[0]++;
            }

            return cursor[0] == substituted.length() ? value : true;
        } catch (PreprocessorException error) {
            return true;
        }
    }

    private static boolean parseOr(String text, int[] cursor) {
        boolean value = parseAnd(text, cursor);
        while (true) {
            skipWhitespace(text, cursor);
            if (!text.startsWith("||", cursor[0])) {
                return value;
            }

            cursor[0] += 2;
            boolean right = parseAnd(text, cursor);
            value = value || right;
        }
    }

    private static boolean parseAnd(String text, int[] cursor) {
        boolean value = parseUnary(text, cursor);
        while (true) {
            skipWhitespace(text, cursor);
            if (!text.startsWith("&&", cursor[0])) {
                return value;
            }

            cursor[0] += 2;
            boolean right = parseUnary(text, cursor);
            value = value && right;
        }
    }

    private static boolean parseUnary(String text, int[] cursor) {
        skipWhitespace(text, cursor);
        if (cursor[0] < text.length() && text.charAt(cursor[0]) == '!') {
            cursor[0]++;
            return !parseUnary(text, cursor);
        }

        return parsePrimary(text, cursor);
    }

    private static boolean parsePrimary(String text, int[] cursor) {
        skipWhitespace(text, cursor);
        if (cursor[0] >= text.length()) {
            throw new PreprocessorException("unexpected end of preprocessor expression");
        }

        if (text.charAt(cursor[0]) == '(') {
            cursor[0]++;
            boolean value = parseOr(text, cursor);
            skipWhitespace(text, cursor);
            if (cursor[0] >= text.length() || text.charAt(cursor[0]) != ')') {
                throw new PreprocessorException("missing ')'");
            }

            cursor[0]++;
            return value;
        }

        if (text.startsWith("true", cursor[0])) {
            cursor[0] += 4;
            return true;
        }

        if (text.startsWith("false", cursor[0])) {
            cursor[0] += 5;
            return false;
        }

        throw new PreprocessorException("unexpected token in preprocessor expression");
    }

    private static void skipWhitespace(String text, int[] cursor) {
        while (cursor[0] < text.length() && Character.isWhitespace(text.charAt(cursor[0]))) {
            cursor[0]++;
        }
    }

    /** A malformed #if expression; the caller keeps the guarded code instead of guessing. */
    private static final class PreprocessorException extends RuntimeException {
        PreprocessorException(String message) {
            super(message);
        }
    }

    // -------------------------------------------------------------------------
    // Headers, methods, events
    // -------------------------------------------------------------------------

    /** The comment-stripped text of a file, cached for one generator run. */
    private String stripped(Path path) throws IOException {
        String key = path.toString();
        String text = strippedCache.get(key);
        if (text == null) {
            text = Text.stripComments(readText(path));
            strippedCache.put(key, text);
        }

        return text;
    }

    /**
     * Headers actually included from {@code entry}, following platform guards.
     *
     * <p>The point is the include lines inside a guarded block: dui's dispatcher headers name
     * all three platform implementations, and only one of them is compiled.
     */
    private Set<Path> reachableHeaders(String platformName) throws IOException {
        Set<Path> cached = reachableCache.get(platformName);
        if (cached != null) {
            return cached;
        }

        Set<String> defined = new LinkedHashSet<>(PLATFORMS.get(platformName).macros());
        Set<Path> seen = new LinkedHashSet<>();
        Deque<Path> queue = new ArrayDeque<>();
        queue.push(includeRoot.resolve("dui").resolve("dui.h"));

        while (!queue.isEmpty()) {
            Path path = queue.pop();
            if (!seen.add(path) || !Files.exists(path)) {
                continue;
            }

            String text = applyPlatformGuards(stripped(path), defined);
            Matcher matcher = INCLUDE.matcher(text);
            while (matcher.find()) {
                String target = matcher.group(1);
                // dui headers are included as "dui/..." from the include root, and as bare
                // names relative to the includer.
                Path[] candidates = {
                        includeRoot.resolve(target),
                        path.getParent().resolve(target),
                };
                for (Path candidate : candidates) {
                    if (Files.exists(candidate)) {
                        queue.push(candidate);
                        break;
                    }
                }
            }
        }

        reachableCache.put(platformName, seen);
        return seen;
    }

    /**
     * Public methods per class, with overloads kept in source order.
     *
     * <p>{@code headers} is the reachable set, so the platform variants dui did not compile
     * are not read; the Ruby generator documents how ui::RichEdit briefly acquired methods
     * belonging to the Windows implementation without this.
     */
    private Map<String, List<MethodDecl>> readMethods(String platformName, Set<String> defined) throws IOException {
        Map<String, List<MethodDecl>> cached = methodCache.get(platformName);
        if (cached != null) {
            return cached;
        }

        Map<String, List<MethodDecl>> methods = new LinkedHashMap<>();
        for (Path header : sortedPaths(reachableHeaders(platformName))) {
            String raw = applyPlatformGuards(stripped(header), defined);
            Matcher classMatcher = CLASS_KEYWORD.matcher(raw);
            while (classMatcher.find()) {
                String kind = classMatcher.group(1);
                String className = classMatcher.group(2);
                int openBrace = classMatcher.end() - 1;
                String body = Text.braceBody(raw, openBrace);
                String access = kind.equals("class") ? "private" : "public";
                for (String line : joinContinuedDeclarations(body)) {
                    String strippedLine = line.trim();
                    if (strippedLine.equals("public:") || strippedLine.equals("private:")
                            || strippedLine.equals("protected:")) {
                        access = strippedLine.substring(0, strippedLine.length() - 1);
                        continue;
                    }

                    // Non-public declarations are recorded too: they take part in C++ name
                    // hiding (a private override in a derived class hides the public one it
                    // overrides) even though they cannot be bound.
                    Matcher declaration = METHOD_DECL.matcher(line);
                    if (!declaration.find()) {
                        continue;
                    }

                    String name = declaration.group("name");
                    // Constructors and destructors: the binding supplies those.
                    if (name.equals(className) || name.startsWith("~")) {
                        continue;
                    }

                    String returns = RETURN_PREFIX.matcher(declaration.group("ret").trim()).replaceAll("");
                    List<ParamDecl> parameters = splitParameters(declaration.group("params"));
                    methods.computeIfAbsent(className, key -> new ArrayList<>())
                            .add(new MethodDecl(
                                    className,
                                    name,
                                    returns,
                                    parameters,
                                    declaration.group("quals").contains("const"),
                                    declaration.group("static") != null,
                                    access));
                }
            }
        }

        methodCache.put(platformName, methods);
        return methods;
    }

    /** Class-body lines, with declarations that span lines collapsed onto one. */
    private static List<String> joinContinuedDeclarations(String body) {
        List<String> joined = new ArrayList<>();
        StringBuilder pending = new StringBuilder();
        int depth = 0;
        for (String line : body.split("\n", -1)) {
            if (pending.length() == 0) {
                pending.append(line);
            } else {
                pending.append(' ').append(line.trim());
            }

            depth += count(line, '(') - count(line, ')');
            if (depth > 0) {
                continue;
            }

            joined.add(pending.toString());
            pending.setLength(0);
            depth = 0;
        }

        if (pending.length() > 0) {
            joined.add(pending.toString());
        }

        return joined;
    }

    private static int count(String text, char character) {
        int found = 0;
        for (int index = 0; index < text.length(); index++) {
            if (text.charAt(index) == character) {
                found++;
            }
        }

        return found;
    }

    /** {@code (type, name, default)} for each parameter; {@code void} yields none. */
    private static List<ParamDecl> splitParameters(String text) {
        if (text.trim().isEmpty() || text.trim().equals("void")) {
            return new ArrayList<>();
        }

        List<ParamDecl> parameters = new ArrayList<>();
        for (String part : Text.splitTopLevel(text)) {
            String defaultValue = null;
            String declaration = part;
            int equals = declaration.indexOf('=');
            if (equals >= 0) {
                defaultValue = declaration.substring(equals + 1).trim();
                declaration = declaration.substring(0, equals);
            }

            declaration = declaration.trim();
            if (declaration.isEmpty()) {
                continue;
            }

            // Split off the trailing identifier as the name, keeping any * or & with the
            // type: matching the separator as `[\s*&]+` would swallow the star, turning
            // `const uint8_t* pData` into a parameter of type uint8_t.
            Matcher match = PARAMETER_SPLIT.matcher(declaration);
            if (match.matches() && !match.group(1).trim().isEmpty()) {
                parameters.add(new ParamDecl(match.group(1).trim(), match.group(2), defaultValue));
            } else {
                parameters.add(new ParamDecl(declaration, "", defaultValue));
            }
        }

        return parameters;
    }

    /** {@code (method name, defined inline)} for each Attach* declared in a header. */
    static List<EventDecl> readEventMethods(Path header) throws IOException {
        String text = Text.stripComments(readText(header));
        List<EventDecl> events = new ArrayList<>();
        Matcher matcher = ATTACH.matcher(text);
        while (matcher.find()) {
            events.add(new EventDecl(matcher.group(1), matcher.group(2).equals("{")));
        }

        return events;
    }

    /**
     * Attach* event binders declared by each class, keyed by the declaring class.
     *
     * <p>Separate from {@link #readEventMethods}, which only looks at Control.h and
     * WindowBase.h for the two *shared* sets. Plenty of classes declare their own on top --
     * HyperLink::AttachLinkClick, Slider::AttachValueChanged, and twenty-odd on ListCtrl.
     */
    private Map<String, List<EventDecl>> readClassEventsRaw(String platformName) throws IOException {
        Map<String, List<EventDecl>> cached = classEventCache.get(platformName);
        if (cached != null) {
            return cached;
        }

        Set<String> defined = new LinkedHashSet<>(PLATFORMS.get(platformName).macros());
        Map<String, List<EventDecl>> perClass = new LinkedHashMap<>();
        for (Path header : sortedPaths(reachableHeaders(platformName))) {
            String raw = applyPlatformGuards(stripped(header), defined);
            Matcher classMatcher = CLASS_KEYWORD.matcher(raw);
            while (classMatcher.find()) {
                String className = classMatcher.group(2);
                int openBrace = classMatcher.end() - 1;
                List<EventDecl> found = new ArrayList<>();
                Matcher attachMatcher = ATTACH.matcher(Text.braceBody(raw, openBrace));
                while (attachMatcher.find()) {
                    found.add(new EventDecl(attachMatcher.group(1), attachMatcher.group(2).equals("{")));
                }

                if (found.isEmpty()) {
                    continue;
                }

                List<EventDecl> existing = perClass.computeIfAbsent(className, key -> new ArrayList<>());
                for (EventDecl declaration : found) {
                    boolean known = false;
                    for (EventDecl other : existing) {
                        if (other.name().equals(declaration.name())) {
                            known = true;
                            break;
                        }
                    }

                    if (!known) {
                        existing.add(declaration);
                    }
                }
            }
        }

        classEventCache.put(platformName, perClass);
        return perClass;
    }

    /**
     * Which of these method names actually have a definition in dui's sources.
     *
     * <p>A header declaration is not a promise. dui declares
     * WindowBase::AttachWindowDisplayScaleChangedMsg and never defines it anywhere, so
     * binding it produces a library that fails to *load*: the link succeeds because the shared
     * library resolves lazily, and the missing symbol only surfaces at runtime.
     *
     * <p>This scans dui/src rather than the host's libdui.a: generation has to be possible for
     * every target platform from one checkout, and a symbol table belongs to the host that
     * built it. A declared-but-unimplemented method appears in no .cpp, which is the whole
     * discriminator.
     */
    private Set<String> readImplementedMethods(Set<String> candidates) throws IOException {
        if (candidates.isEmpty()) {
            return new LinkedHashSet<>();
        }

        Path sourceRoot = duiSrc.resolve("src");
        StringBuilder builder = new StringBuilder();
        for (Path path : sourceFiles(sourceRoot)) {
            builder.append(Text.stripComments(readText(path))).append('\n');
        }

        String text = builder.toString();
        Set<String> implemented = new LinkedHashSet<>();
        for (String candidate : candidates) {
            if (Pattern.compile("\\b" + Pattern.quote(candidate) + "\\s*\\(").matcher(text).find()) {
                implemented.add(candidate);
            }
        }

        return implemented;
    }

    private static List<EventDecl> dropUnimplemented(List<EventDecl> events, Set<String> implemented) {
        List<EventDecl> kept = new ArrayList<>();
        for (EventDecl declaration : events) {
            if (declaration.declaredInline() || implemented.contains(declaration.name())) {
                kept.add(declaration);
            }
        }

        return kept;
    }

    /**
     * {@code (name, value)} for each enumerator of a plain enum, in source order.
     *
     * <p>Values may be implicit (the previous one plus one) or an explicit expression. The
     * expression is kept as written: only the C++/Java compilers need to evaluate dui's
     * {@code kEventLast = ...} style entries, and for the generated enum the last explicit
     * value is repeated for the implicit followers.
     */
    static List<EnumValue> readEnumValues(Path header, String enumName) throws IOException {
        String text = Text.stripComments(readText(header));
        Matcher match = Pattern.compile("enum\\s+" + Pattern.quote(enumName) + "\\s*(?::\\s*\\w+)?\\s*\\{").matcher(text);
        if (!match.find()) {
            return new ArrayList<>();
        }

        String body = Text.braceBody(text, match.end() - 1);
        List<EnumValue> values = new ArrayList<>();
        for (String entry : body.split(",", -1)) {
            String trimmed = entry.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            int equals = trimmed.indexOf('=');
            String name = (equals < 0 ? trimmed : trimmed.substring(0, equals)).trim();
            if (!ENUMERATOR_NAME.matcher(name).matches()) {
                continue;
            }

            String expression = equals < 0 ? "" : trimmed.substring(equals + 1).trim();
            values.add(new EnumValue(name, expression));
        }

        return values;
    }

    // -------------------------------------------------------------------------
    // Files
    // -------------------------------------------------------------------------

    /** Read a text file as UTF-8, replacing malformed input like the C# original did. */
    static String readText(Path path) throws IOException {
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
    }

    private static List<Path> sortedPaths(Set<Path> paths) {
        List<Path> sorted = new ArrayList<>(paths);
        sorted.sort(Comparator.comparing(Path::toString));
        return sorted;
    }

    /** Regular files under {@code root} whose name ends with {@code suffix}, sorted by path. */
    private static List<Path> filesWithSuffix(Path root, String suffix) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(suffix))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }
    }

    /** dui's implementation files: everything the declared-but-unimplemented scan reads. */
    private static List<Path> sourceFiles(Path root) throws IOException {
        try (Stream<Path> stream = Files.walk(root)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return name.endsWith(".cpp") || name.endsWith(".cc")
                                || name.endsWith(".cxx") || name.endsWith(".mm");
                    })
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
        }
    }
}

/** An error in dui's sources or in the generator's own contract with them. */
final class GeneratorException extends RuntimeException {
    GeneratorException(String message) {
        super(message);
    }
}
