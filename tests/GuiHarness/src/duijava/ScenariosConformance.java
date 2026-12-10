package duijava;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Control-factory conformance across every generated control class.
 *
 * <p>The generator emits one Java class per dui control class, and the failure modes worth
 * guarding against all stay invisible until somebody happens to use that one control: a
 * class registered under the wrong name, a constructor that creates a different dui class
 * than its Java type, or a class missing from the dynamic wrapper registry (so {@code find}
 * hands back a bare {@code Control}). This scenario constructs every control class it can,
 * checks that dui reports the class's own name, and checks that {@code find} wraps it back
 * as the same Java type.
 *
 * <p>Classes that are not constructible from a plain parent are reported as *skipped with a
 * reason*; the scenario only fails when a class that was constructed disagrees with itself.
 */
final class ScenariosConformance {
    private ScenariosConformance() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("conformance.control_classes",
                ScenariosConformance::controlClasses));
        scenarios.add(new Scenario("conformance.control_dll_imports",
                ScenariosConformance::controlImports));
    }

    private static void controlClasses() {
        List<Class<?>> controlTypes = controlClassesList();
        Skip.unless(Skip.hasGeneratedControlsInShim(),
                "the loaded native shim was built without the generated controls");
        List<Class<?>> generated = new ArrayList<>();
        for (Class<?> type : controlTypes) {
            if (!HAND_WRITTEN.contains(type.getSimpleName())) {
                generated.add(type);
            }
        }
        Skip.unless(!generated.isEmpty(),
                "no generated control classes are present yet (the generator has not emitted "
                        + "them into src/main/java/duijava/generated)");

        Win.TestForm form = Win.create("conformance", f -> {
            VBox root = new VBox(f, "name", "conformance_root");
            f.attachBox(root);
            f.setWindowSize(1024, 768);
        });

        int constructed = 0;
        List<String> skipped = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        try {
            Control rootControl = form.find("conformance_root");
            Check.notNull(rootControl, "the conformance root box");
            if (!(rootControl instanceof Box rootBox)) {
                throw new ScenarioAssertionException("the conformance root is not a Box");
            }
            int index = 0;
            for (Class<?> type : controlTypes) {
                Constructor<?> constructor = constructibleConstructor(type);
                if (constructor == null) {
                    skipped.add(type.getSimpleName() + " (no constructor taking a parent)");
                    continue;
                }

                String name = "conf_" + index++;
                Object instance;
                try {
                    instance = constructor.newInstance(rootControl, new String[0]);
                } catch (InvocationTargetException error) {
                    failures.add(type.getSimpleName() + ": constructor threw "
                            + Harness.describe(error.getCause() == null ? error : error.getCause()));
                    continue;
                } catch (ReflectiveOperationException error) {
                    failures.add(type.getSimpleName() + ": constructor could not be invoked: "
                            + Harness.describe(error));
                    continue;
                }

                if (!(instance instanceof Control control)) {
                    failures.add(type.getSimpleName() + ": constructor returned "
                            + (instance == null ? "null" : instance.getClass().getSimpleName())
                            + ", not a Control");
                    continue;
                }

                constructed++;
                if (!control.isAlive()) {
                    failures.add(type.getSimpleName() + ": the created wrapper is already dead");
                    continue;
                }

                // dui's own name for the object must be the Java class name: that is what the
                // factory was asked for, and what generated methods rely on.
                String reported;
                try {
                    reported = control.type();
                } catch (DuiException error) {
                    failures.add(type.getSimpleName() + ": reading type() threw "
                            + Harness.describe(error));
                    continue;
                }
                if (!reported.equals(type.getSimpleName())) {
                    failures.add(type.getSimpleName() + ": type() reports '" + reported + "'");
                    continue;
                }

                // The dynamic wrapper registry must map the dui name back to this class, which
                // is what Window.find uses. find walks the window's tree, so the control has
                // to be parented before it can be found.
                control.name(name);
                if (!rootBox.addItem(control)) {
                    failures.add(type.getSimpleName() + ": addItem under the root box failed");
                    continue;
                }
                Control found = form.find(name);
                if (found == null) {
                    failures.add(type.getSimpleName() + ": find returned null for its own name");
                    continue;
                }
                if (found.getClass() != type) {
                    failures.add(type.getSimpleName() + ": find wrapped it as "
                            + found.getClass().getSimpleName());
                }
            }
        } finally {
            Win.closeAndPump(form);
        }

        String summary = constructed == 0
                ? "no control class could be constructed"
                : constructed + " control classes constructed and verified";
        if (!skipped.isEmpty()) {
            summary += "; skipped " + skipped.size() + ": "
                    + String.join(", ", skipped.subList(0, Math.min(20, skipped.size())))
                    + (skipped.size() > 20 ? ", ..." : "");
        }
        System.out.println("INFO conformance.control_classes: " + summary);

        if (!failures.isEmpty()) {
            throw new ScenarioAssertionException(failures.size() + " of " + controlTypes.size()
                    + " control classes are inconsistent: "
                    + String.join(" | ",
                    failures.subList(0, Math.min(20, failures.size()))));
        }
        Check.isTrue(constructed > 0, "at least one generated control class was constructed");
    }

    /**
     * The public constructor that takes a parent and optional attribute pairs, which is the
     * shape every generated control class is emitted with. In Java the varargs
     * {@code String... attributes} parameter compiles to {@code String[]}.
     */
    private static Constructor<?> constructibleConstructor(Class<?> type) {
        Constructor<?> best = null;
        for (Constructor<?> constructor : type.getConstructors()) {
            Class<?>[] parameters = constructor.getParameterTypes();
            if (parameters.length == 0) {
                continue;
            }
            if (!parameters[0].isAssignableFrom(DuiObject.class)) {
                continue;
            }
            boolean usable = parameters.length == 1
                    || (parameters.length == 2 && parameters[1].isArray()
                    && parameters[1].getComponentType() == String.class);
            if (usable && (best == null
                    || parameters.length < best.getParameterCount())) {
                best = constructor;
            }
        }
        return best;
    }

    /**
     * Generated classes resolve their native method handles in static initialisers, so
     * loading the class is the Java equivalent of the C# harness's DllImport scan: a
     * declaration whose export is missing raises {@link DuiException} (or fails the class)
     * instead of waiting for the method's first call.
     */
    private static void controlImports() {
        Skip.unless(Skip.hasGeneratedControlsInShim(),
                "the loaded native shim was built without the generated controls");
        List<Class<?>> controlTypes = controlClassesList();
        Skip.unless(!controlTypes.isEmpty(),
                "no generated control classes are present yet (the generator has not emitted "
                        + "them into src/main/java/duijava/generated)");

        List<String> missing = new ArrayList<>();
        int members = 0;
        for (Class<?> type : controlTypes) {
            try {
                Class.forName(type.getName(), true, type.getClassLoader());
                members += type.getMethods().length;
            } catch (Throwable error) {
                Throwable cause = error.getCause() == null ? error : error.getCause();
                missing.add(type.getSimpleName() + ": " + Harness.describe(cause));
            }
        }

        if (!missing.isEmpty()) {
            throw new ScenarioAssertionException(missing.size()
                    + " control class(es) declare native imports the shim does not resolve: "
                    + String.join(" | ", missing.subList(0, Math.min(15, missing.size()))));
        }
        System.out.println("INFO conformance.control_dll_imports: " + controlTypes.size()
                + " control classes initialised; " + members + " members bound");
    }

    /** The public, concrete {@link Control} subclasses (generated and hand-written alike). */
    private static List<Class<?>> controlClassesList() {
        List<Class<?>> result = new ArrayList<>();
        for (String name : packageClassNames()) {
            try {
                Class<?> type = Class.forName(name);
                if (Control.class.isAssignableFrom(type) && type != Control.class
                        && !type.isInterface()
                        && !Modifier.isAbstract(type.getModifiers())
                        && Modifier.isPublic(type.getModifiers())) {
                    result.add(type);
                }
            } catch (ClassNotFoundException | LinkageError ignored) {
                // A class that cannot even load is reported by the import scenario instead.
            }
        }
        result.sort(Comparator.comparing(Class::getSimpleName));
        return result;
    }

    private static final Set<String> HAND_WRITTEN =
            Set.of("Box", "HBox", "VBox", "Label", "Button");

    /**
     * The class names in the {@code duijava} package.
     *
     * <p>Java has no assembly-level type enumeration, so the class path entry the library
     * was loaded from is listed instead (a directory in the build, a jar when packaged).
     * This is best effort: when it cannot be listed the scenarios skip with their own
     * messages.
     */
    private static List<String> packageClassNames() {
        List<String> names = new ArrayList<>();
        CodeSource source = Control.class.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) {
            return names;
        }
        try {
            Path location = Path.of(source.getLocation().toURI());
            if (Files.isDirectory(location)) {
                Path directory = location.resolve("duijava");
                if (!Files.isDirectory(directory)) {
                    return names;
                }
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, "*.class")) {
                    for (Path entry : entries) {
                        addClassName(names, entry.getFileName().toString());
                    }
                }
            } else {
                try (JarFile jar = new JarFile(location.toFile())) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        String entry = entries.nextElement().getName();
                        if (entry.startsWith("duijava/") && entry.endsWith(".class")) {
                            addClassName(names, entry.substring("duijava/".length()));
                        }
                    }
                }
            }
        } catch (Exception error) {
            // Best effort: an unlistable class path makes the scenarios skip, not fail.
        }
        return names;
    }

    private static void addClassName(List<String> names, String fileName) {
        if (!fileName.endsWith(".class") || fileName.contains("$")) {
            return;
        }
        names.add("duijava." + fileName.substring(0, fileName.length() - ".class".length()));
    }
}
