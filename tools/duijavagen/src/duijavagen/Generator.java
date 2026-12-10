package duijavagen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Turns parsed dui declarations into the per-class binding model, then hands that model to
 * the C++ emitter (and, later, to the Java one).
 *
 * <p>The interesting work here is member resolution. dui's controls are CRTP templates: the
 * class a factory entry names is usually a typedef of a template instantiation
 * ({@code CheckBox} = {@code CheckBoxTemplate<Control>}), so its API is spread over the
 * template body and the bodies of every template/interface ancestor down to Control or Box.
 * The managed classes are flat (they derive only from Control or Box), so the generator has
 * to *aggregate* those ancestors onto each class, nearest declaration first, the way C++
 * name lookup would resolve them.
 */
final class Generator {
    // Members the hand-written managed core already exposes. A generated method with one of
    // these names would be a duplicate definition; the hand-written one is canonical.
    private static final Map<String, Set<String>> HAND_WRITTEN_MEMBERS;

    // Methods every managed object has. Binding dui's `GetType`/`ToString` as ordinary
    // members makes the wrapper awkward to use (and `GetType` would hide reflection's), so
    // they are skipped rather than renamed.
    private static final Set<String> OBJECT_MEMBERS;

    // C symbols the hand-written shim already exports. A generated shim with one of these
    // names would be a duplicate at link time, so the method is skipped and reported.
    private static final Set<String> HAND_WRITTEN_SYMBOLS;

    static {
        Map<String, Set<String>> handWritten = new LinkedHashMap<>();
        handWritten.put("Control", names("Type", "Name", "SetAttribute", "SendEvent", "AttachEvent",
                "DetachEvent", "Click"));
        handWritten.put("Box", names("AddItem", "RemoveItem", "RemoveAllItems", "ItemCount", "GetLayout",
                "ResetLayout", "FreeLayout"));
        handWritten.put("Label", names("SetText", "Text"));
        handWritten.put("Button", names("SetText"));
        handWritten.put("HBox", names());
        handWritten.put("VBox", names());
        HAND_WRITTEN_MEMBERS = java.util.Collections.unmodifiableMap(handWritten);

        OBJECT_MEMBERS = names("GetType", "ToString", "Equals", "GetHashCode", "MemberwiseClone", "Finalize");

        HAND_WRITTEN_SYMBOLS = names(
                "dui_java_control_type",
                "dui_java_control_name",
                "dui_java_control_set_name",
                "dui_java_control_set_attribute",
                "dui_java_control_send_event",
                "dui_java_control_attach_event",
                "dui_java_control_attach_click",
                "dui_java_control_detach_event",
                "dui_java_control_create_by_name",
                "dui_java_box_add_item",
                "dui_java_box_remove_item",
                "dui_java_box_remove_all_items",
                "dui_java_box_item_count");
    }

    private final DuiSource source;
    private final Path outputRoot;
    private final boolean stringArrayFreeAvailable;

    Generator(DuiSource source, String outputRoot) throws IOException {
        this.source = source;
        this.outputRoot = Path.of(outputRoot).toAbsolutePath().normalize();
        this.stringArrayFreeAvailable = NativeHelpers.stringArrayFreeAvailable(this.outputRoot);
    }

    GenerateResult generate(String platform, boolean check) throws IOException {
        DuiSource.PlatformSources sources = source.loadPlatform(platform);
        PlatformModel model = resolve(sources);
        SortedMap<String, String> outputs = new TreeMap<>();

        outputs.putAll(CppEmitter.emit(model, sources));

        // The Java emitter produces the generated half of src/main/java. It goes into the
        // same key-sorted map, so --check covers it and identical files are not rewritten.
        for (Map.Entry<String, String> file : JavaEmitter.emit(model).entrySet()) {
            outputs.put(file.getKey(), file.getValue());
        }

        List<String> written = new ArrayList<>();
        List<String> stale = new ArrayList<>();
        for (Map.Entry<String, String> entry : outputs.entrySet()) {
            String relativePath = entry.getKey();
            String content = entry.getValue();
            Path path = outputRoot.resolve(relativePath);
            if (check) {
                if (!Files.exists(path) || !DuiSource.readText(path).equals(content)) {
                    stale.add(relativePath);
                }

                continue;
            }

            // Only touch a file whose content changed: the generated sources are inputs to
            // the C++ build, and rewriting identical files would rebuild for nothing.
            if (Files.exists(path) && DuiSource.readText(path).equals(content)) {
                continue;
            }

            Files.createDirectories(path.getParent());
            Files.writeString(path, content, StandardCharsets.UTF_8);
            written.add(relativePath);
        }

        return new GenerateResult(
                written,
                stale,
                model.fullClasses().size(),
                model.emittedMethodCount(),
                model.controlEvents().size(),
                model.windowEventCount(),
                model.classEventCount());
    }

    /** Resolve the parsed declarations into the binding model for one platform. */
    PlatformModel resolve(DuiSource.PlatformSources sources) {
        return new Resolver(sources, stringArrayFreeAvailable).resolve();
    }

    /**
     * The member-resolution pass for one platform. This is an object rather than a set of
     * locals because the emitters only see the finished {@link PlatformModel}; everything
     * mutable during resolution (skip counters, the members already emitted on the
     * hand-written core) is private to one run.
     */
    private static final class Resolver {
        private final DuiSource.PlatformSources sources;
        private final Hierarchy hierarchy;
        private final Set<String> controlNames;
        private final Map<String, Integer> skipReasons = new TreeMap<>();
        private final List<String> skipSamples = new ArrayList<>();
        private final Set<String> controlEventNames = new LinkedHashSet<>();
        private final Set<String> windowEventNames = new LinkedHashSet<>();
        private final boolean stringArrayFreeAvailable;

        // Members emitted on the hand-written core classes, filled in while resolving them
        // because every derived class's inherited-name set depends on them.
        private Set<String> emittedControlMembers = new LinkedHashSet<>();
        private Set<String> emittedBoxMembers = new LinkedHashSet<>();

        Resolver(DuiSource.PlatformSources sources, boolean stringArrayFreeAvailable) {
            this.sources = sources;
            this.hierarchy = sources.hierarchy();
            this.stringArrayFreeAvailable = stringArrayFreeAvailable;
            this.controlNames = new LinkedHashSet<>();
            for (ControlClass entry : sources.classes()) {
                controlNames.add(entry.cxxName());
            }

            controlNames.add("Control");
            controlNames.add("Box");

            // Shared control events are bound on the partial Control by every platform, so a
            // class-declared binder with the same name is left to Control. The window events
            // belong to the hand-written window layer and are never generated.
            for (EventDecl declaration : sources.controlEvents()) {
                controlEventNames.add(eventCSharpName(declaration.name()));
            }

            for (EventDecl declaration : sources.windowEvents()) {
                windowEventNames.add(eventCSharpName(declaration.name()));
            }
        }

        PlatformModel resolve() {
            List<BaseDecision> baseDecisions = new ArrayList<>();

            // The hand-written core classes also get generated members (Control's own methods
            // are dui's PlaceHolder API, which no one wants to write by hand). They are
            // resolved first because every other class's inherited-name set depends on them.
            ClassModel controlModel = resolveClass(
                    new ControlClass("Control", "Control"), true, takenFor("Control", null));
            emittedControlMembers = memberNames(controlModel);
            baseDecisions.add(new BaseDecision("Control", "DuiObject",
                    "hand-written root class; no generated base"));

            ClassModel boxModel = resolveClass(new ControlClass("Box", "Box"), true, takenFor("Box", "Control"));
            emittedBoxMembers = memberNames(boxModel);
            baseDecisions.add(new BaseDecision("Box", "Control",
                    "ui::Box : ui::Control (hand-written chain)"));

            List<ClassModel> classModels = new ArrayList<>();
            classModels.add(boxModel);
            for (ControlClass control : sources.classes()) {
                if (control.cxxName().equals("Control") || control.cxxName().equals("Box")) {
                    continue;
                }

                boolean membersOnly = DuiSource.HAND_WRITTEN_MANAGED_CLASSES.contains(control.cxxName());
                String baseClass = membersOnly
                        ? (control.cxxName().equals("HBox") || control.cxxName().equals("VBox") ? "Box" : "Control")
                        : (hierarchy.reaches(control.cxxName(), "Box") ? "Box" : "Control");
                ClassModel resolved = resolveClass(control, membersOnly, takenFor(control.cxxName(), baseClass));
                classModels.add(resolved);
                boolean reachesBox = hierarchy.reaches(control.cxxName(), "Box");
                String evidence = reachesBox
                        ? "inheritance graph reaches ui::Box (nearest managed base is Box)"
                        : "inheritance graph does not reach ui::Box (nearest managed base is Control)";
                baseDecisions.add(new BaseDecision(
                        control.typeName(),
                        membersOnly ? "Control (members-only)" : baseClass,
                        evidence));
            }

            List<ClassModel> withControl = new ArrayList<>(classModels);
            withControl.add(controlModel);

            // Self-check, as a hard failure rather than a silent misclassification: what the
            // hierarchy walk decided and what the model will emit must agree. The generated
            // C++ static_asserts are the second line of defence.
            for (ClassModel classModel : withControl) {
                if (classModel.membersOnly() || classModel.typeName().equals("Box")) {
                    continue;
                }

                boolean expected = hierarchy.reaches(classModel.cxxName(), "Box");
                if (expected != classModel.baseIsBox()) {
                    throw new GeneratorException(
                            "base classification mismatch for " + classModel.typeName() + ": hierarchy says "
                                    + (expected ? "Box" : "Control") + " but the model emits "
                                    + (classModel.baseIsBox() ? "Box" : "Control"));
                }
            }

            List<ClassModel> fullClasses = new ArrayList<>();
            for (ClassModel classModel : classModels) {
                if (!classModel.membersOnly()) {
                    fullClasses.add(classModel);
                }
            }

            List<ClassModel> membersOnlyClasses = new ArrayList<>();
            membersOnlyClasses.add(controlModel);
            for (ClassModel classModel : classModels) {
                if (classModel.membersOnly()) {
                    membersOnlyClasses.add(classModel);
                }
            }

            int declaredMethodCount = 0;
            for (List<MethodDecl> list : sources.methods().values()) {
                declaredMethodCount += list.size();
            }

            int ownMethodCount = 0;
            int emittedMethodCount = 0;
            for (ClassModel classModel : withControl) {
                ownMethodCount += classModel.ownMethodCount();
                emittedMethodCount += classModel.methods().size();
            }

            int classEventCount = 0;
            for (ClassModel classModel : classModels) {
                classEventCount += classModel.events().size();
            }

            List<ClassModel> classes = new ArrayList<>();
            classes.add(controlModel);
            classes.addAll(classModels);

            return new PlatformModel(
                    sources.platform(),
                    classes,
                    fullClasses,
                    membersOnlyClasses,
                    controlModel.events(),
                    sources.eventTypeValues(),
                    skipReasons,
                    skipSamples,
                    baseDecisions,
                    declaredMethodCount,
                    ownMethodCount,
                    emittedMethodCount,
                    classEventCount,
                    sources.windowEvents().size());
        }

        private void skip(String reason, String sample) {
            skipReasons.merge(reason, 1, Integer::sum);
            if (skipSamples.size() < 100 && !skipSamples.contains(sample)) {
                skipSamples.add(sample);
            }
        }

        /**
         * The inherited-name set: members already emitted on the managed base class. A
         * derived class must not redeclare them (a generated method with the same name would
         * either shadow the base one or not compile at all).
         */
        private Set<String> takenFor(String className, String baseClassName) {
            Set<String> taken = new LinkedHashSet<>(OBJECT_MEMBERS);
            Set<String> own = HAND_WRITTEN_MEMBERS.get(className);
            if (own != null) {
                taken.addAll(own);
            }

            if ("Box".equals(baseClassName)) {
                taken.addAll(HAND_WRITTEN_MEMBERS.get("Control"));
                taken.addAll(HAND_WRITTEN_MEMBERS.get("Box"));
                taken.addAll(emittedControlMembers);
                taken.addAll(emittedBoxMembers);
            } else if ("Control".equals(baseClassName)) {
                taken.addAll(HAND_WRITTEN_MEMBERS.get("Control"));
                taken.addAll(emittedControlMembers);
            }

            return taken;
        }

        /**
         * The declaration site of a factory class: a typedef of a template instantiation
         * declares its methods in the template body, under the template's name.
         */
        private String declarationScope(String cxxName) {
            TypeRef alias = hierarchy.typedefs().get(cxxName);
            if (alias != null && !alias.args().isEmpty()) {
                return alias.name();
            }

            return cxxName;
        }

        private List<String> memberChain(ControlClass control, String managedBase) {
            List<String> chain = new ArrayList<>();
            chain.add(declarationScope(control.cxxName()));
            chain.addAll(hierarchy.ancestorChain(control.cxxName()));
            if (managedBase != null) {
                Set<String> stop = new LinkedHashSet<>(hierarchy.ancestorChain(managedBase));
                stop.add(managedBase);
                List<String> filtered = new ArrayList<>();
                for (String name : chain) {
                    if (!stop.contains(name)) {
                        filtered.add(name);
                    }
                }

                chain = filtered;
            }

            return new ArrayList<>(new LinkedHashSet<>(chain));
        }

        private ClassModel resolveClass(ControlClass control, boolean membersOnly, Set<String> taken) {
            String managedBase;
            if (membersOnly) {
                managedBase = switch (control.cxxName()) {
                    case "Control" -> null;
                    case "Box" -> "Control";
                    case "HBox", "VBox" -> "Box";
                    default -> "Control";
                };
            } else {
                managedBase = hierarchy.reaches(control.cxxName(), "Box") ? "Box" : "Control";
            }

            boolean baseIsBox = "Box".equals(managedBase);
            List<String> chain = memberChain(control, managedBase);
            String firstScope = chain.get(0);

            Set<String> cppNames = new LinkedHashSet<>(HAND_WRITTEN_SYMBOLS);
            Set<String> emittedNames = new LinkedHashSet<>();
            Set<String> emittedSignatures = new LinkedHashSet<>();
            List<MethodModel> methods = new ArrayList<>();
            String classSnake = Text.camelToSnake(control.cxxName());
            int ownMethodCount = 0;

            // Events first: an event occupies a member name, so a method of the same name has
            // to be skipped rather than collide.
            List<EventModel> events = new ArrayList<>();
            Set<String> emittedEventNames = new LinkedHashSet<>();
            boolean isControlModel = control.typeName().equals("Control");
            for (String name : chain) {
                List<EventDecl> declarations = sources.classEvents().get(name);
                if (declarations == null) {
                    continue;
                }

                for (EventDecl declaration : declarations) {
                    String csharpName = eventCSharpName(declaration.name());

                    // Shared Control events are emitted once, on Control itself; every other
                    // control inherits them. Window events belong to the hand-written layer.
                    if (!isControlModel && controlEventNames.contains(csharpName)) {
                        continue;
                    }

                    if (windowEventNames.contains(csharpName)) {
                        continue;
                    }

                    if (emittedEventNames.contains(csharpName)) {
                        continue;
                    }

                    // An event must not collide with a member: Control's hand-written Click
                    // and the object members are the real cases. Skipping is the policy for
                    // collisions (the hand-written member is canonical); the skip report lists
                    // every one.
                    if (taken.contains(csharpName) || OBJECT_MEMBERS.contains(csharpName)) {
                        skip("event name collides with a member",
                                control.typeName() + "." + declaration.name() + " -> " + csharpName);
                        continue;
                    }

                    String cppName = "dui_java_" + classSnake + "_attach_"
                            + Text.camelToSnake(declaration.name().substring("Attach".length()));
                    if (!cppNames.add(cppName)) {
                        skip("event shim name already taken", control.typeName() + "." + declaration.name());
                        continue;
                    }

                    emittedEventNames.add(csharpName);
                    events.add(new EventModel(declaration.name(), csharpName, cppName));
                }
            }

            for (String name : chain) {
                List<MethodDecl> declarations = sources.methods().get(name);
                if (declarations == null) {
                    continue;
                }

                for (MethodDecl declaration : declarations) {
                    // C++ name hiding: the nearest declaration of a name hides every overload
                    // further up. Emitting a hidden overload would not compile, because the
                    // shim's call resolves the name against the nearest class.
                    if (emittedNames.contains(declaration.name())) {
                        continue;
                    }

                    if (taken.contains(declaration.name()) || emittedEventNames.contains(declaration.name())) {
                        continue;
                    }

                    if (!declaration.access().equals("public")) {
                        skip("declared " + declaration.access(), control.typeName() + "." + declaration.name());
                        continue;
                    }

                    if (declaration.isStatic()) {
                        skip("static method", control.typeName() + "." + declaration.name());
                        continue;
                    }

                    MethodModel method = resolveMethod(control, declaration, classSnake, cppNames);
                    if (method == null) {
                        continue;
                    }

                    // Two dui overloads can map to the same managed signature (int vs int32_t,
                    // std::string vs const std::string&); a flat managed API has no way to
                    // declare both, so the second is skipped and reported.
                    StringBuilder signatureBuilder = new StringBuilder(method.csharpName()).append('(');
                    for (int index = 0; index < method.params().size(); index++) {
                        if (index > 0) {
                            signatureBuilder.append(',');
                        }

                        ParamModel parameter = method.params().get(index);
                        if (parameter.isOut()) {
                            signatureBuilder.append("out ");
                        }

                        signatureBuilder.append(wrapperTypeName(parameter.info()));
                    }

                    String signature = signatureBuilder.append(')').toString();
                    if (!emittedSignatures.add(signature)) {
                        skip("duplicate managed signature", control.typeName() + "." + signature);
                        continue;
                    }

                    if (name.equals(firstScope)) {
                        ownMethodCount++;
                    }

                    methods.add(method);
                }

                // Claim every name this declaration site declares, whether or not all its
                // overloads were convertible: C++ hiding is per name, not per signature.
                for (MethodDecl declaration : declarations) {
                    emittedNames.add(declaration.name());
                }
            }

            return new ClassModel(
                    control,
                    "ui::" + control.cxxName(),
                    membersOnly,
                    baseIsBox,
                    methods,
                    events,
                    ownMethodCount);
        }

        private MethodModel resolveMethod(ControlClass control, MethodDecl declaration, String classSnake,
                                          Set<String> cppNames) {
            TypeInfo returns = TypeVocabulary.classify(declaration.returns(), controlNames);
            if (returns.kind() == TypeKind.UNSUPPORTED
                    || (returns.kind() == TypeKind.VOID && !returns.suffix().isEmpty())) {
                skip("return: " + (returns.reason() != null ? returns.reason() : "unsupported"),
                        control.typeName() + "." + declaration.name() + " -> " + declaration.returns());
                return null;
            }

            List<ParamModel> parameters = new ArrayList<>();
            List<ParamModel> outParameters = new ArrayList<>();
            List<ParamModel> inParameters = new ArrayList<>();
            for (int index = 0; index < declaration.params().size(); index++) {
                ParamDecl parameter = declaration.params().get(index);
                TypeInfo info = TypeVocabulary.classify(parameter.type(), controlNames);
                String name = parameterName(parameter.name(), index);

                if (info.kind() == TypeKind.UNSUPPORTED) {
                    skip("parameter: " + info.reason(),
                            control.typeName() + "." + declaration.name() + " (" + parameter.type() + ")");
                    return null;
                }

                if (info.kind() == TypeKind.VECTOR) {
                    skip("vector parameter",
                            control.typeName() + "." + declaration.name() + " (" + parameter.type() + ")");
                    return null;
                }

                if (info.kind() == TypeKind.CONTROL && info.isOutputReference()) {
                    skip("control out-parameter",
                            control.typeName() + "." + declaration.name() + " (" + parameter.type() + ")");
                    return null;
                }

                boolean isOut = info.isOutputReference()
                        && (info.kind() == TypeKind.NATIVE || info.kind() == TypeKind.STRING
                        || info.kind() == TypeKind.ENUM || info.kind() == TypeKind.STRUCT);
                if (isOut && info.kind() == TypeKind.STRUCT && info.isFont()) {
                    // A returned UiFont owns a malloc'd name; the ABI already has one ownership
                    // rule for it, and out-parameters would need a second.
                    skip("UiFont out-parameter",
                            control.typeName() + "." + declaration.name() + " (" + parameter.type() + ")");
                    return null;
                }

                if (info.isOutputReference() && !isOut) {
                    skip("unsupported output parameter",
                            control.typeName() + "." + declaration.name() + " (" + parameter.type() + ")");
                    return null;
                }

                ParamModel model = new ParamModel(parameter, info, name, isOut);
                parameters.add(model);
                (isOut ? outParameters : inParameters).add(model);
            }

            if (returns.kind() == TypeKind.VECTOR && !vectorReturnSupported(returns)) {
                skip("vector return element",
                        control.typeName() + "." + declaration.name() + " -> " + declaration.returns());
                return null;
            }

            String cppName = "dui_java_" + classSnake + "_" + Text.camelToSnake(declaration.name());
            if (!cppNames.add(cppName)) {
                // Overload: a deterministic suffix, in source order (the parser keeps the
                // declarations in source order, so reruns assign the same suffixes).
                int suffix = 2;
                while (!cppNames.add(cppName + "_" + suffix)) {
                    suffix++;
                }

                cppName = cppName + "_" + suffix;
            }

            return new MethodModel(declaration.name(), declaration.name(), cppName, returns,
                    parameters, outParameters, inParameters);
        }

        private boolean vectorReturnSupported(TypeInfo vector) {
            TypeInfo element = vector.element();
            if (element.kind() == TypeKind.STRING) {
                // Needs dui_java_string_array_free, which lands with the native media ABI; the
                // generator emits these once the helper exists (detected from the repo).
                return stringArrayFreeAvailable;
            }

            if (element.kind() == TypeKind.STRUCT && element.isFont()) {
                return false;
            }

            return element.kind() == TypeKind.NATIVE || element.kind() == TypeKind.ENUM
                    || element.kind() == TypeKind.CONTROL || element.kind() == TypeKind.STRUCT;
        }
    }

    /** AttachRButtonDown -&gt; RButtonDown, AttachDestroy -&gt; Destroy. */
    static String eventCSharpName(String attachName) {
        return attachName.startsWith("Attach") ? attachName.substring(6) : attachName;
    }

    /** dui does not name every parameter, so a missing one becomes argN. */
    private static String parameterName(String name, int index) {
        if (name.isEmpty() || name.equals("self") || name.equals("cls") || !isIdentifier(name)) {
            return "arg" + index;
        }

        return name;
    }

    /** The managed type name a parameter maps to, used only to detect duplicates. */
    private static String wrapperTypeName(TypeInfo info) {
        return switch (info.kind()) {
            case NATIVE -> info.base().equals("bool") ? "bool" : info.csharp();
            case STRING -> "string";
            case ENUM -> info.csharp();
            case STRUCT -> info.csharp();
            case CONTROL -> "Control";
            default -> "object";
        };
    }

    private static boolean isIdentifier(String text) {
        if (text.isEmpty() || (!Character.isLetter(text.charAt(0)) && text.charAt(0) != '_')) {
            return false;
        }

        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (!Character.isLetterOrDigit(character) && character != '_') {
                return false;
            }
        }

        return true;
    }

    private static Set<String> memberNames(ClassModel model) {
        Set<String> names = new LinkedHashSet<>();
        for (MethodModel method : model.methods()) {
            names.add(method.csharpName());
        }

        for (EventModel eventModel : model.events()) {
            names.add(eventModel.csharpName());
        }

        Set<String> written = HAND_WRITTEN_MEMBERS.get(model.typeName());
        if (written != null) {
            names.addAll(written);
        }

        return names;
    }

    private static Set<String> names(String... values) {
        return new LinkedHashSet<>(List.of(values));
    }
}
