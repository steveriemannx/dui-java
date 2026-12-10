package duijavagen;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Command-line entry point.
 *
 * <pre>
 *   java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --platform macos
 *   java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --all
 *   java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --all --check
 *   java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --dump
 * </pre>
 *
 * <p>{@code --out} is the repository root: generated files go to
 * {@code native/gen/<platform>/} (and, once the Java emitter lands,
 * {@code src/main/java/duijava/generated/<platform>/}) beneath it, which is where
 * CMakeLists.txt looks for them.
 */
public final class Main {
    private static final String USAGE =
            "usage: duijavagen --dui-src <dui> --out <repo> [--platform <p>] [--all] [--check] [--dump]";

    private Main() {
    }

    public static void main(String[] args) {
        System.exit(run(args));
    }

    // Exit codes are the tool's contract with CI: 0 ok, 1 drift, 2 error.
    private static int run(String[] args) {
        try {
            return execute(args);
        } catch (GeneratorException error) {
            System.err.println("duijavagen: " + error.getMessage());
            return 2;
        } catch (IOException error) {
            System.err.println("duijavagen: " + error.getMessage());
            return 2;
        }
    }

    private static int execute(String[] args) throws IOException {
        Options options = Options.parse(args);
        if (options.help) {
            return 0;
        }

        DuiSource source = new DuiSource(options.duiSrc);
        long start = System.nanoTime();

        if (options.platforms.isEmpty()) {
            options.platforms.add("macos");
        }

        if (options.dump) {
            dump(source, options.platforms, options.out != null ? options.out : Path.of("").toAbsolutePath());
            return 0;
        }

        if (options.out == null) {
            throw new GeneratorException("--out is required (unless only --dump was asked for)");
        }

        Generator generator = new Generator(source, options.out.toString());
        List<String> drift = new ArrayList<>();
        for (String platform : options.platforms) {
            GenerateResult result = generator.generate(platform, options.check);
            drift.addAll(result.staleFiles());
            if (!options.check) {
                System.out.println(platform + ": " + result.filesWritten().size() + " file(s) written, "
                        + result.classCount() + " control class(es), " + result.methodCount() + " method(s), "
                        + result.controlEventCount() + " control / " + result.windowEventCount() + " window / "
                        + result.classEventCount() + " class event(s)");
            }
        }

        long elapsed = (System.nanoTime() - start) / 1_000_000;
        if (options.check) {
            if (!drift.isEmpty()) {
                System.err.println("generated bindings are out of date:");
                for (String file : drift) {
                    System.err.println("  " + file);
                }

                System.err.println(
                        "run: java -cp build/tools/duijavagen duijavagen.Main --dui-src " + source.root()
                                + " --out " + options.out
                                + (options.platforms.size() > 1 ? " --all" : " --platform " + options.platforms.get(0)));
                return 1;
            }

            System.out.println(
                    "generated bindings are up to date (" + options.platforms.size() + " platform(s), "
                            + elapsed + " ms)");
            return 0;
        }

        System.out.println("done in " + elapsed + " ms");
        return 0;
    }

    /**
     * Print what the parser found, in enough detail to compare against the sibling project's
     * generator (DuiSharpGen reports 113 classes, 32 control, 36 window and 190
     * class-specific events for the same dui revision).
     */
    private static void dump(DuiSource source, List<String> platforms, Path outputRoot) throws IOException {
        Generator generator = new Generator(source, outputRoot.toString());
        DuiSource.Shared shared = source.loadShared();
        List<ControlClass> all = shared.classes();
        List<ControlClass> handWritten = new ArrayList<>();
        List<ControlClass> full = new ArrayList<>();
        for (ControlClass entry : all) {
            if (DuiSource.HAND_WRITTEN_MANAGED_CLASSES.contains(entry.cxxName())) {
                handWritten.add(entry);
            } else {
                full.add(entry);
            }
        }

        System.out.println("dui source:        " + source.root());
        System.out.println("DUI_CTR_* macros:  "
                + DuiSource.readMacros(source.includeRoot().resolve("dui").resolve("dui_defs.h")).size());
        System.out.println("factory entries:   " + all.size());
        System.out.println("control classes:   " + (all.size() - 2)
                + " (factory entries minus the hand-written Control and Box)");
        System.out.println("  full classes:    " + full.size()
                + " (generated with constructors and registry entries)");
        System.out.println("  members partial: " + (handWritten.size() - 2)
                + " (HBox, VBox, Label, Button: members only)");
        System.out.println("EventType values:  " + shared.eventTypeValues().size());

        StringBuilder controls = new StringBuilder();
        for (ControlClass entry : all) {
            if (controls.length() > 0) {
                controls.append(", ");
            }

            controls.append(entry.typeName());
        }

        System.out.println("controls:          " + controls);
        System.out.println();

        for (String platform : platforms) {
            DuiSource.PlatformSources sources = source.loadPlatform(platform);
            String debugClass = System.getenv("DUISHARP_DUMP_CLASS");
            if (debugClass != null && !debugClass.isEmpty() && sources.methods().containsKey(debugClass)) {
                for (MethodDecl declaration : sources.methods().get(debugClass)) {
                    System.out.println("  METHOD " + debugClass + "." + declaration.name()
                            + " access=" + declaration.access() + " static=" + declaration.isStatic()
                            + " returns=" + declaration.returns());
                }
            } else if (debugClass != null && !debugClass.isEmpty()) {
                System.out.println("  METHOD " + debugClass + ": no class body found");
            }

            PlatformModel model = generator.resolve(sources);
            int skippedSharedEvents = sources.controlEventDeclarations().size()
                    + sources.windowEventDeclarations().size()
                    - sources.controlEvents().size() - sources.windowEvents().size();

            System.out.println("platform " + platform + ":");
            System.out.println("  reachable headers:               " + sources.methods().size()
                    + " class(es) with declarations");
            System.out.println("  method declarations:             " + model.declaredMethodCount());
            System.out.println("  own methods (typedef template):  " + model.ownMethodCount());
            System.out.println("  emitted methods:                 " + model.emittedMethodCount());
            System.out.println("  events:                          " + model.controlEvents().size() + " control, "
                    + model.windowEventCount() + " window, " + model.classEventCount() + " class-specific emitted ("
                    + sources.classEventDeclarationCount() + " declared)");
            System.out.println("  declared-but-unimplemented:      " + skippedSharedEvents
                    + " shared event binder(s)");
            System.out.println("  skip reasons:");
            List<Map.Entry<String, Integer>> ranked = new ArrayList<>(model.skipReasons().entrySet());
            ranked.sort((left, right) -> {
                int byCount = Integer.compare(right.getValue(), left.getValue());
                return byCount != 0 ? byCount : left.getKey().compareTo(right.getKey());
            });

            for (int index = 0; index < Math.min(15, ranked.size()); index++) {
                Map.Entry<String, Integer> pair = ranked.get(index);
                System.out.printf("    %5d  %s\n", pair.getValue(), pair.getKey());
            }

            System.out.println("  generated base classification (class -> managed base, evidence):");
            List<BaseDecision> decisions = new ArrayList<>(model.baseDecisions());
            decisions.sort(Comparator.comparing(BaseDecision::typeName));
            for (BaseDecision decision : decisions) {
                System.out.printf("    %-26s -> %-22s %s\n",
                        decision.typeName(), decision.managedBase(), decision.evidence());
            }

            System.out.println("  largest classes (methods/events):");
            List<ClassModel> largest = new ArrayList<>(model.classes());
            largest.sort((left, right) -> Integer.compare(right.methods().size(), left.methods().size()));
            for (int index = 0; index < Math.min(8, largest.size()); index++) {
                ClassModel classModel = largest.get(index);
                System.out.printf("    %-24s %4d methods, %3d events\n",
                        classModel.typeName(), classModel.methods().size(), classModel.events().size());
            }

            if (!model.skipSamples().isEmpty()) {
                System.out.println("  skip samples:");
                for (int index = 0; index < Math.min(20, model.skipSamples().size()); index++) {
                    System.out.println("    " + model.skipSamples().get(index));
                }
            }
        }
    }

    /** Parsed command line. */
    private static final class Options {
        String duiSrc = "";
        Path out;
        final List<String> platforms = new ArrayList<>();
        boolean all;
        boolean check;
        boolean dump;
        boolean help;

        static Options parse(String[] args) {
            Options options = new Options();
            for (int index = 0; index < args.length; index++) {
                String argument = args[index];
                switch (argument) {
                    case "--dui-src" -> {
                        options.duiSrc = valueAt(args, index, argument);
                        index++;
                    }

                    case "--out" -> {
                        options.out = Path.of(valueAt(args, index, argument)).toAbsolutePath().normalize();
                        index++;
                    }

                    case "--platform" -> {
                        String platform = valueAt(args, index, argument);
                        String resolved = DuiSource.PLATFORM_ALIASES.get(platform);
                        if (resolved == null) {
                            throw new GeneratorException("unknown platform '" + platform + "'; supported: "
                                    + String.join(", ", DuiSource.PLATFORMS.keySet()));
                        }

                        options.platforms.add(resolved);
                        index++;
                    }

                    case "--all" -> {
                        options.all = true;
                        options.platforms.clear();
                        options.platforms.addAll(DuiSource.PLATFORMS.keySet());
                    }

                    case "--check" -> options.check = true;
                    case "--dump" -> options.dump = true;
                    case "-h", "--help" -> {
                        System.out.println(USAGE);
                        options.help = true;
                        return options;
                    }

                    default -> throw new GeneratorException("unknown argument '" + argument + "'");
                }
            }

            if (options.duiSrc.isEmpty()) {
                throw new GeneratorException("--dui-src is required");
            }

            return options;
        }

        private static String valueAt(String[] args, int index, String name) {
            if (index + 1 >= args.length) {
                throw new GeneratorException(name + " needs a value");
            }

            return args[index + 1];
        }
    }
}
