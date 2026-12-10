package duijava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * The shared machinery of the GUI harness: one {@code startup}/{@code shutdown} pair,
 * ordered scenario execution on the process main thread, the tiny assertion library the
 * scenarios use, the window helper, the hang watchdog and the {@code PASS/FAIL/SKIP}
 * output format.
 *
 * <p>dui owns a message loop and, on macOS, insists that {@code startup()}, window
 * creation and the loop all happen on the process's real main thread. A general-purpose
 * test runner does not promise that, which is why the GUI half of the suite is a plain
 * console program that runs on the thread {@code main} runs on.
 *
 * <p>Output is line-oriented so both a human and ctest can read it:
 * <pre>
 *   PASS name (12 ms)
 *   FAIL name: expected X, got Y
 *   SKIP name: reason
 *   SUMMARY pass=12 fail=0 skip=1
 * </pre>
 */
public final class Harness {
    private Harness() {
    }

    /** Exit code when a scenario hung and could not be unwound. */
    static final int EXIT_HUNG = 42;

    /** Startup dui for the whole run. Call once, from the main thread. */
    static void startup() {
        DuiRuntime.startup();
    }

    /** Tear dui down after the whole run. */
    static void shutdown() {
        DuiRuntime.shutdown();
    }

    /** The result a scenario body reports back to the runner. */
    enum Outcome {
        PASSED,
        FAILED,
        SKIPPED,
    }

    /**
     * Run every scenario in order, then shut dui down.
     *
     * @return the process exit code: 0 when nothing failed, 1 when a scenario did
     */
    static int runAll(List<Scenario> scenarios, boolean verbose) {
        System.out.println("GuiHarness: running " + scenarios.size() + " scenario(s) on thread "
                + Thread.currentThread().getName() + " (" + Thread.currentThread().threadId() + ")");
        startup();

        int passed = 0;
        int skipped = 0;
        List<String> failed = new ArrayList<>();
        try {
            for (Scenario scenario : scenarios) {
                switch (run(scenario, verbose)) {
                    case PASSED -> passed++;
                    case SKIPPED -> skipped++;
                    default -> failed.add(scenario.name());
                }
            }
        } finally {
            try {
                shutdown();
            } catch (RuntimeException error) {
                System.err.println("GuiHarness: shutdown failed: " + describe(error));
                failed.add("<shutdown>");
            }
        }

        System.out.println("SUMMARY pass=" + passed + " fail=" + failed.size()
                + " skip=" + skipped + " total=" + scenarios.size());
        if (!failed.isEmpty()) {
            System.out.println("FAILED: " + String.join(", ", failed));
            return 1;
        }
        return 0;
    }

    /** Run one scenario, print its verdict, and clean up any window it leaked. */
    private static Outcome run(Scenario scenario, boolean verbose) {
        long start = System.nanoTime();
        try (HangWatchdog watchdog = new HangWatchdog(60, scenario.name())) {
            scenario.body().run();
            System.out.println("PASS " + scenario.name() + " ("
                    + (System.nanoTime() - start) / 1_000_000L + " ms)");
            return Outcome.PASSED;
        } catch (ScenarioSkippedException skipped) {
            System.out.println("SKIP " + scenario.name() + ": " + skipped.getMessage());
            return Outcome.SKIPPED;
        } catch (ScenarioAssertionException failure) {
            System.out.println("FAIL " + scenario.name() + ": " + failure.getMessage());
            return Outcome.FAILED;
        } catch (Throwable error) {
            System.out.println("FAIL " + scenario.name() + ": unexpected " + describe(error));
            if (verbose) {
                error.printStackTrace(System.out);
            }
            return Outcome.FAILED;
        } finally {
            tryCleanUpWindows(scenario.name());
        }
    }

    /**
     * A scenario is supposed to close its own window; this is the safety net that keeps
     * one leaked window from making every later scenario fail.
     */
    private static void tryCleanUpWindows(String scenarioName) {
        try {
            List<WindowBase> open = DuiRuntime.getOpenWindows();
            if (open.isEmpty()) {
                return;
            }
            System.out.println("WARN " + scenarioName + ": left " + open.size()
                    + " window(s) open; closing them");
            for (WindowBase window : open) {
                try {
                    if (window.isAlive()) {
                        window.close();
                    }
                } catch (DeadObjectException ignored) {
                    // The wrapper was already dead; nothing to close.
                }
            }
            DuiRuntime.setTimer(DuiRuntime::quit, 200);
            DuiRuntime.run();
        } catch (Throwable error) {
            System.out.println("WARN " + scenarioName + ": cleanup failed: " + describe(error));
        }
    }

    /** {@code Type: message}, the spelling the C# harness uses in its output. */
    static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    /** Read a text file, returning {@code null} when it does not exist. */
    static String readTextOrNull(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException error) {
            return null;
        }
    }
}

/**
 * The assertions a scenario uses. Deliberately tiny and dependency-free: the messages it
 * prints are what a failing ctest run shows, so they name the property that was expected
 * and the value that was observed.
 */
final class Check {
    private Check() {
    }

    static void isTrue(boolean condition, String what) {
        if (!condition) {
            throw new ScenarioAssertionException("expected true: " + what);
        }
    }

    static void isFalse(boolean condition, String what) {
        isTrue(!condition, what);
    }

    static void equal(Object expected, Object actual, String what) {
        if (!Objects.equals(expected, actual)) {
            throw new ScenarioAssertionException(
                    what + ": expected " + format(expected) + ", got " + format(actual));
        }
    }

    static void notEqual(Object unexpected, Object actual, String what) {
        if (Objects.equals(unexpected, actual)) {
            throw new ScenarioAssertionException(what + ": did not expect " + format(unexpected));
        }
    }

    static void notNull(Object value, String what) {
        if (value == null) {
            throw new ScenarioAssertionException(what + ": expected a value, got null");
        }
    }

    static void isNull(Object value, String what) {
        if (value != null) {
            throw new ScenarioAssertionException(what + ": expected null, got " + format(value));
        }
    }

    static void same(Object expected, Object actual, String what) {
        if (expected != actual) {
            throw new ScenarioAssertionException(
                    what + ": expected the same instance, got " + format(actual));
        }
    }

    static void contains(String expectedSubstring, String actual, String what) {
        if (actual == null || !actual.contains(expectedSubstring)) {
            throw new ScenarioAssertionException(what + ": expected a string containing '"
                    + expectedSubstring + "', got " + format(actual));
        }
    }

    static void between(int minimum, int maximum, int actual, String what) {
        if (actual < minimum || actual > maximum) {
            throw new ScenarioAssertionException(
                    what + ": expected " + minimum + ".." + maximum + ", got " + actual);
        }
    }

    static <T extends Throwable> T throwsException(Class<T> expected, Runnable action, String what) {
        try {
            action.run();
        } catch (Throwable error) {
            if (expected.isInstance(error)) {
                return expected.cast(error);
            }
            throw new ScenarioAssertionException(what + ": expected " + expected.getSimpleName()
                    + ", got " + Harness.describe(error));
        }
        throw new ScenarioAssertionException(
                what + ": expected " + expected.getSimpleName() + ", nothing was thrown");
    }

    /** Assert that a wrapper still names a live dui object. */
    static void alive(DuiObject value, String what) {
        notNull(value, what);
        isTrue(value.isAlive(), what + " should be alive");
    }

    /** Assert that a wrapper reports its dui object as destroyed. */
    static void dead(DuiObject value, String what) {
        notNull(value, what);
        isFalse(value.isAlive(), what + " should be dead");
    }

    private static String format(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof String text) {
            return "\"" + text + "\"";
        }
        return String.valueOf(value);
    }
}

/**
 * Shared helpers for building and tearing down the window a scenario uses.
 *
 * <p>A scenario that leaves its window open would poison every later scenario (the message
 * loop outlives one scenario), so the helpers here always close what they create.
 */
final class Win {
    private Win() {
    }

    /**
     * A {@link WindowImplBase} whose {@code onInitWindow} runs the supplied builder. An
     * optional skin pair turns it into an XML-mode window.
     */
    static final class TestForm extends WindowImplBase {
        private final Consumer<TestForm> build;
        private final String skinFolder;
        private final String skinFile;

        TestForm(Consumer<TestForm> build, String skinFolder, String skinFile) {
            this.build = build;
            this.skinFolder = skinFolder;
            this.skinFile = skinFile;
        }

        @Override
        protected String getSkinFolder() {
            return skinFolder == null ? "" : skinFolder;
        }

        @Override
        protected String getSkinFile() {
            return skinFile == null ? "" : skinFile;
        }

        @Override
        protected void onInitWindow() {
            if (build != null) {
                build.accept(this);
            }
        }
    }

    static TestForm create(String title) {
        return create(title, null, null, null);
    }

    static TestForm create(String title, Consumer<TestForm> build) {
        return create(title, build, null, null);
    }

    /** Create the native window and fail the scenario if dui refuses. */
    static TestForm create(String title, Consumer<TestForm> build, String skinFolder,
                           String skinFile) {
        TestForm form = new TestForm(build, skinFolder, skinFile);
        Check.isTrue(form.createWnd(title), "createWnd(\"" + title + "\")");
        Check.alive(form, "the window wrapper right after createWnd");
        return form;
    }

    /**
     * Close {@code form} and pump the message loop until dui has destroyed it and the loop
     * has quit.
     *
     * <p>Two timers, not one: {@code postQuitMsgWhenClosed} posts the quit message before
     * the message that deletes the window is processed, so a loop that ends only because
     * the window closed can return while the window still exists. Quitting a little later
     * is what guarantees {@code isAlive() == false} after {@link DuiRuntime#run()} returns.
     */
    static void closeAndPump(TestForm form) {
        closeAndPump(form, 80, 300);
    }

    static void closeAndPump(TestForm form, int closeDelayMs, int quitDelayMs) {
        DuiRuntime.setTimer(() -> {
            try {
                if (form.isAlive()) {
                    form.close();
                }
            } catch (DeadObjectException ignored) {
                // Already gone: fine, the loop is already quitting.
            }
        }, closeDelayMs);
        DuiRuntime.setTimer(DuiRuntime::quit, quitDelayMs);
        DuiRuntime.run();
    }

    /** Show the window and flush a first frame, so it is a real visible window. */
    static void show(TestForm form) {
        form.postQuitMsgWhenClosed(false);
        Check.isTrue(form.showWindow(), "showWindow()");
        form.invalidateAll();
        form.updateWindow();
    }

    /**
     * Keep a window alive while the loop pumps for a short while, then close it -- for
     * scenarios that need messages to flow (window events, timers) rather than just
     * synchronous calls.
     */
    static void pumpFor(TestForm form, int milliseconds, Runnable duringPump) {
        if (duringPump != null) {
            duringPump.run();
        }
        DuiRuntime.setTimer(() -> {
            if (form.isAlive()) {
                form.close();
            }
        }, milliseconds);
        DuiRuntime.setTimer(DuiRuntime::quit, milliseconds + 250);
        DuiRuntime.run();
    }

    /** Path of a file staged in the harness's own {@code resources/} directory. */
    static Path testResource(String fileName) {
        String explicit = System.getenv("DUIJAVA_GUI_RESOURCES");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit).resolve(fileName);
        }
        Path beside = Path.of("tests", "GuiHarness", "resources").resolve(fileName);
        if (Files.exists(beside)) {
            return beside;
        }
        return Path.of("resources").resolve(fileName);
    }

    /** Absolute path of a file inside dui's staged theme resources. */
    static Path resourceFile(String relativePath) {
        return resourcesDir().resolve(relativePath);
    }

    /**
     * dui's staged resource directory: the {@code DUIJAVA_RESOURCES} override, then
     * {@code artifacts/resources} in the working directory or any parent, then a
     * {@code resources} directory beside the harness.
     */
    static Path resourcesDir() {
        String explicit = System.getenv("DUIJAVA_RESOURCES");
        if (explicit != null && !explicit.isBlank() && Files.isDirectory(Path.of(explicit))) {
            return Path.of(explicit);
        }
        Path start = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath();
        for (Path directory = start; directory != null; directory = directory.getParent()) {
            Path candidate = directory.resolve("artifacts").resolve("resources");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        return start.resolve("resources");
    }
}

/**
 * Kills a scenario that stopped making progress instead of letting the whole harness -- and
 * therefore ctest -- hang.
 *
 * <p>It has to work from another thread and cannot rely on the scenario returning: it first
 * asks the message loop to quit (so a scenario blocked in {@link DuiRuntime#run()} unwinds
 * normally), then, if the scenario still has not returned, terminates the process with the
 * distinctive exit code {@link Harness#EXIT_HUNG}.
 */
final class HangWatchdog implements AutoCloseable {
    private final CountDownLatch finished = new CountDownLatch(1);
    private final Thread thread;

    HangWatchdog(long timeoutSeconds, String scenarioName) {
        thread = new Thread(() -> {
            try {
                if (finished.await(timeoutSeconds, TimeUnit.SECONDS)) {
                    return;
                }
            } catch (InterruptedException interrupted) {
                return;
            }
            System.err.println("HANG " + scenarioName + ": still running after "
                    + timeoutSeconds + " s; asking the message loop to quit");
            try {
                DuiRuntime.quit();
            } catch (Throwable ignored) {
                // Not started, or already shutting down: the hard limit below applies.
            }

            try {
                if (finished.await(15, TimeUnit.SECONDS)) {
                    return;
                }
            } catch (InterruptedException interrupted) {
                return;
            }
            System.err.println("HANG " + scenarioName + ": did not unwind; terminating the harness");
            System.exit(Harness.EXIT_HUNG);
        }, "dui-scenario-watchdog");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void close() {
        finished.countDown();
        try {
            thread.join(1000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
