package duijavagen;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One entry of dui's control factory (WindowBuilder.cpp's createControlMap). */
record ControlClass(String typeName, String cxxName) {
    /** The C++ name the factory constructs, e.g. "CheckBox" (an alias of a template). */
    String qualified() {
        return "ui::" + cxxName;
    }
}

/** A type as written in a declaration: a name plus any template arguments. */
record TypeRef(String name, List<String> args) {
    TypeRef {
        args = List.copyOf(args);
    }

    /** The identity key used by the hierarchy tables (template arguments included). */
    String key() {
        return args.isEmpty() ? name : name + "<" + String.join(",", args) + ">";
    }

    @Override
    public String toString() {
        return key();
    }
}

/** One parameter of a method declaration. */
record ParamDecl(String type, String name, String defaultValue) {
}

/** One public method declaration inside a class body. */
record MethodDecl(String declaringClass, String name, String returns, List<ParamDecl> params,
                  boolean isConst, boolean isStatic, String access) {
    MethodDecl {
        params = List.copyOf(params);
    }
}

/**
 * An {@code Attach*} event binder declared by a class.
 *
 * @param name the binder name, e.g. "AttachClick"
 * @param declaredInline whether the body is in the header (no symbol to look up)
 */
record EventDecl(String name, boolean declaredInline) {
}

/** A named enumerator: its source name and the expression dui gave it. */
record EnumValue(String name, String expression) {
}

/**
 * The C++ inheritance graph, flattened enough to answer three questions the generator asks
 * constantly: what is a type's name, what are its direct C++ bases, and which ancestors
 * does it have (nearest first).
 *
 * <p>Ported from ruby_dui/tools/dui_parse.rb's Hierarchy, including the template
 * substitution rules; see that file's comments for why each rule exists.
 */
final class Hierarchy {
    /** A class template's parameter names and the bases they mention symbolically. */
    record Template(List<String> parameters, List<TypeRef> bases) {
        Template {
            parameters = List.copyOf(parameters);
            bases = List.copyOf(bases);
        }
    }

    private final Map<String, TypeRef> typedefs;
    private final Map<String, List<TypeRef>> bases;
    private final Map<String, Template> templates;
    private final Map<String, String> instantiations;

    Hierarchy(Map<String, TypeRef> typedefs,
              Map<String, List<TypeRef>> bases,
              Map<String, Template> templates,
              Map<String, String> instantiations) {
        this.typedefs = typedefs;
        this.bases = bases;
        this.templates = templates;
        this.instantiations = instantiations;
    }

    Map<String, TypeRef> typedefs() {
        return typedefs;
    }

    /** The name this type is known by, if it is a name at all. */
    String nameOf(TypeRef reference) {
        if (reference.args().isEmpty()) {
            return reference.name();
        }

        return instantiations.get(reference.key());
    }

    /** The direct bases of a type, with template arguments substituted. */
    List<TypeRef> expand(TypeRef reference) {
        if (reference.args().isEmpty()) {
            TypeRef alias = typedefs.get(reference.name());
            if (alias != null) {
                reference = alias;
            }
        }

        Template template = templates.get(reference.name());
        if (template == null) {
            List<TypeRef> direct = bases.get(reference.name());
            return direct != null ? direct : List.of();
        }

        Map<String, String> mapping = new HashMap<>();
        for (int index = 0; index < template.parameters().size(); index++) {
            mapping.put(template.parameters().get(index),
                    index < reference.args().size() ? reference.args().get(index) : "");
        }

        List<TypeRef> expanded = new ArrayList<>(template.bases().size());
        for (TypeRef basis : template.bases()) {
            expanded.add(substitute(basis, mapping));
        }

        return expanded;
    }

    private static TypeRef substitute(TypeRef reference, Map<String, String> mapping) {
        // One level of alias inside an argument (e.g. `std::vector<InheritType>`) is enough:
        // dui never nests its own template parameters deeper than that.
        String mappedName = mapping.get(reference.name());
        String name = mapName(reference.name(), mappedName);
        List<String> args = new ArrayList<>(reference.args().size());
        for (String argument : reference.args()) {
            args.add(mapName(argument, mapping.get(argument)));
        }

        return new TypeRef(name, args);
    }

    private static String mapName(String name, String mapped) {
        return mapped != null ? mapped : name;
    }

    /**
     * Every ancestor's name, nearest-first, as C++ name lookup would see them.
     *
     * <p>Breadth-first so a nearer ancestor wins; a type that is reachable through two paths
     * is reported once. {@code name} itself is not included.
     */
    List<String> ancestorChain(String name) {
        List<String> ordered = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Deque<TypeRef> queue = new ArrayDeque<>();
        queue.addLast(new TypeRef(name, List.of()));

        while (!queue.isEmpty()) {
            TypeRef reference = queue.removeFirst();
            if (!seen.add(reference.key())) {
                continue;
            }

            for (TypeRef parent : expand(reference)) {
                if (!ordered.contains(parent.name())) {
                    ordered.add(parent.name());
                }

                queue.addLast(parent);
            }
        }

        return ordered;
    }

    /** Every ancestor's name, registered or not. */
    Set<String> ancestors(String name) {
        return new LinkedHashSet<>(ancestorChain(name));
    }

    /** Whether {@code target} is anywhere in this type's hierarchy. */
    boolean reaches(String name, String target) {
        Set<String> seen = new LinkedHashSet<>();
        Deque<TypeRef> queue = new ArrayDeque<>();
        queue.addLast(new TypeRef(name, List.of()));

        while (!queue.isEmpty()) {
            TypeRef reference = queue.removeFirst();
            if (!seen.add(reference.key())) {
                continue;
            }

            if (reference.name().equals(target)) {
                return true;
            }

            if (reference.args().isEmpty()) {
                TypeRef alias = typedefs.get(reference.name());
                if (alias != null) {
                    if (alias.name().equals(target)) {
                        return true;
                    }

                    queue.addLast(alias);
                }
            }

            for (TypeRef parent : expand(reference)) {
                if (parent.name().equals(target)) {
                    return true;
                }

                queue.addLast(parent);
            }
        }

        return false;
    }
}

// -------------------------------------------------------------------------
// The resolved binding model (what Generator hands to the emitters).
// -------------------------------------------------------------------------

/**
 * One resolved C++ parameter of a generated method.
 *
 * @param source the dui declaration this came from
 * @param info the classified type
 * @param csharpName the managed parameter name (dui's, sanitised); the Java emitter reuses
 *     it and will rename the accessor only
 * @param isOut true for a non-const reference, i.e. an output through the call
 */
record ParamModel(ParamDecl source, TypeInfo info, String csharpName, boolean isOut) {
}

/** One generated method: the dui declaration and the shim names for it. */
record MethodModel(String duiName, String csharpName, String cppName, TypeInfo returnType,
                   List<ParamModel> params, List<ParamModel> outParams, List<ParamModel> inParams) {
    MethodModel {
        params = List.copyOf(params);
        outParams = List.copyOf(outParams);
        inParams = List.copyOf(inParams);
    }

    boolean returnsBool() {
        return returnType.kind() == TypeKind.NATIVE && "bool".equals(returnType.base());
    }

    boolean hasResult() {
        return returnType.kind() != TypeKind.VOID;
    }

    boolean returnsVector() {
        return returnType.kind() == TypeKind.VECTOR;
    }
}

/** One generated event: the dui Attach* binder and the managed event name. */
record EventModel(String duiName, String csharpName, String cppName) {
}

/** A class the generator contributes to, resolved into members and names. */
record ClassModel(ControlClass control, String receiverCpp, boolean membersOnly, boolean baseIsBox,
                  List<MethodModel> methods, List<EventModel> events, int ownMethodCount) {
    ClassModel {
        methods = List.copyOf(methods);
        events = List.copyOf(events);
    }

    String typeName() {
        return control.typeName();
    }

    String cxxName() {
        return control.cxxName();
    }

    /** The managed base class the emitter must declare, or null for a members-only class. */
    String csharpBase() {
        return membersOnly ? null : baseIsBox ? "Box" : "Control";
    }
}

/** Why a class got the managed base it got: (class, base, evidence). */
record BaseDecision(String typeName, String managedBase, String evidence) {
}

/** Everything one platform's generation needs, after member resolution. */
record PlatformModel(String platform,
                     List<ClassModel> classes,
                     List<ClassModel> fullClasses,
                     List<ClassModel> membersOnlyClasses,
                     List<EventModel> controlEvents,
                     List<EnumValue> eventTypeValues,
                     Map<String, Integer> skipReasons,
                     List<String> skipSamples,
                     List<BaseDecision> baseDecisions,
                     int declaredMethodCount,
                     int ownMethodCount,
                     int emittedMethodCount,
                     int classEventCount,
                     int windowEventCount) {
    PlatformModel {
        classes = List.copyOf(classes);
        fullClasses = List.copyOf(fullClasses);
        membersOnlyClasses = List.copyOf(membersOnlyClasses);
        controlEvents = List.copyOf(controlEvents);
        eventTypeValues = List.copyOf(eventTypeValues);
        skipSamples = List.copyOf(skipSamples);
        baseDecisions = List.copyOf(baseDecisions);
    }
}

/** The files and counters one platform's generation run produced. */
record GenerateResult(List<String> filesWritten, List<String> staleFiles, int classCount,
                      int methodCount, int controlEventCount, int windowEventCount,
                      int classEventCount) {
    GenerateResult {
        filesWritten = List.copyOf(filesWritten);
        staleFiles = List.copyOf(staleFiles);
    }
}
