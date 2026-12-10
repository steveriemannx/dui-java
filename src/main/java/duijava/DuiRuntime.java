package duijava;

import java.lang.foreign.MemorySegment;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Application lifetime, the callback registry, and the dispatchers dui calls into.
 *
 * <p>The registry is the Java half of the design both sibling bindings use: the C++ side
 * stores a lambda that captures an integer id and nothing else, and the handler lives
 * here, keyed by that id. A Java object is therefore never destroyed from inside dui's
 * message loop, and a handler that has been detached is unreachable from C++ immediately.
 *
 * <p><b>Threading.</b> dui is single-threaded: the UI thread is the thread that calls
 * {@link #run()}, and windows and controls may only be touched from it. Unlike the Python
 * and Ruby bindings there is no interpreter lock to release, so callbacks simply re-enter
 * Java on the UI thread. On macOS the process must be started with
 * {@code -XstartOnFirstThread}: AppKit requires the real main thread, and an ordinary JVM
 * main thread is not it.
 */
public final class DuiRuntime {
    private DuiRuntime() {
    }

    private static final Object GATE = new Object();
    private static final Map<Long, DuiEventHandler> EVENT_HANDLERS = new LinkedHashMap<>();
    private static final Map<Long, Runnable> TIMER_HANDLERS = new LinkedHashMap<>();
    private static final Map<Long, Runnable> POSTED_TASKS = new LinkedHashMap<>();
    private static final Map<Long, Long> TIMER_CALLBACK_IDS = new LinkedHashMap<>();
    private static final Map<Long, TrayIconMessageHandler> TRAY_HANDLERS = new LinkedHashMap<>();
    private static final AtomicLong NEXT_CALLBACK_ID = new AtomicLong();
    private static volatile boolean s_started;
    private static volatile boolean s_shutDown;
    private static volatile Consumer<Throwable> s_callbackExceptionHandler;
    private static String s_platform;

    // ---------------------------------------------------------------------
    // State queries
    // ---------------------------------------------------------------------

    /** Whether dui has been started and not yet shut down. */
    public static boolean isStarted() {
        synchronized (GATE) {
            return s_started;
        }
    }

    /** Whether the calling thread is dui's UI thread. */
    public static boolean isUIThread() {
        return NativeMethods.isUiThread();
    }

    /**
     * The backend this shim was built for: {@code macos}, {@code windows},
     * {@code linux-x11}, {@code linux-wayland}, {@code freebsd-x11} or
     * {@code freebsd-wayland}.
     *
     * <p>dui's backends are not feature-equal and the OS does not name the backend: Linux
     * and FreeBSD each have an X11 and a Wayland one. Wayland, for instance, has no
     * clipboard write and cannot resize a window from the client side. Answerable without
     * {@link #startup()}.
     */
    public static String platform() {
        String platform = s_platform;
        if (platform == null) {
            platform = NativeMethods.platformString();
            s_platform = platform == null ? "unknown" : platform;
        }
        return s_platform;
    }

    // ---------------------------------------------------------------------
    // Lifecycle
    // ---------------------------------------------------------------------

    /** Initialise dui's global state, using the resources staged next to the build. */
    public static void startup() {
        startup(null);
    }

    /**
     * Initialise dui's global state. Call once, from the main thread, before any window.
     *
     * @param resourceDir the resource directory; null means the {@code artifacts/resources}
     *                    directory the build stages, found by walking up from the working
     *                    directory, or the {@code DUIJAVA_RESOURCES} override.
     */
    public static void startup(String resourceDir) {
        synchronized (GATE) {
            if (s_shutDown) {
                throw new IllegalStateException(
                        "dui.shutdown() is terminal; this process cannot start dui again");
            }
            if (s_started) {
                throw new IllegalStateException("dui.startup() has already been called");
            }
        }

        String directory = resourceDir != null ? resourceDir : defaultResourceDir();
        try {
            NativeMethods.startup(directory);
        } catch (IllegalStateException error) {
            if (isMacOs() && String.valueOf(error.getMessage()).contains("main thread")) {
                throw new DuiException(
                        "dui.startup() must run on the process main thread. On macOS start the "
                                + "JVM with -XstartOnFirstThread (AppKit requires the real main thread). "
                                + "Original error: " + error.getMessage(), error);
            }
            throw error;
        }

        synchronized (GATE) {
            s_started = true;
        }
    }

    /**
     * Pump the message loop until the last window closes or {@link #quit()} is called.
     * Blocks the calling thread for as long as the application is open.
     */
    public static void run() {
        synchronized (GATE) {
            if (!s_started) {
                throw new IllegalStateException("dui.run() called before dui.startup()");
            }
        }
        NativeMethods.run();
    }

    /** Ask the message loop to stop. */
    public static void quit() {
        NativeMethods.quit();
    }

    /** Tear down dui's global state. Terminal: nothing works afterwards. */
    public static void shutdown() {
        synchronized (GATE) {
            if (!s_started) {
                return;
            }
        }

        NativeMethods.shutdown();

        synchronized (GATE) {
            s_started = false;
            s_shutDown = true;
            EVENT_HANDLERS.clear();
            TIMER_HANDLERS.clear();
            POSTED_TASKS.clear();
            TIMER_CALLBACK_IDS.clear();
            TRAY_HANDLERS.clear();
        }
    }

    /**
     * Open a window of the given class and run the whole application in one call --
     * startup, create, show, pump, shut down.
     */
    public static void runWindow(Supplier<? extends WindowImplBase> windowFactory, String title) {
        runWindow(windowFactory, title, null);
    }

    public static void runWindow(Supplier<? extends WindowImplBase> windowFactory, String title,
                                 String resourceDir) {
        if (windowFactory == null) {
            throw new NullPointerException("windowFactory");
        }
        startup(resourceDir);
        try {
            showAndRun(windowFactory.get(), title == null ? "dui" : title);
        } finally {
            shutdown();
        }
    }

    /**
     * Open a plain window and run a builder callback against it, for windows that need no
     * subclass of their own.
     */
    public static void runWindow(String title, Consumer<WindowImplBase> build) {
        runWindow(title, build, null);
    }

    public static void runWindow(String title, Consumer<WindowImplBase> build, String resourceDir) {
        if (build == null) {
            throw new NullPointerException("build");
        }
        startup(resourceDir);
        try {
            showAndRun(new BuiltWindow(build), title == null ? "dui" : title);
        } finally {
            shutdown();
        }
    }

    /**
     * Show a window that has already been constructed and run until it closes. This is the
     * form to use when the window needs constructor arguments.
     */
    public static void runWindow(WindowImplBase window, String title) {
        runWindow(window, title, null);
    }

    public static void runWindow(WindowImplBase window, String title, String resourceDir) {
        if (window == null) {
            throw new NullPointerException("window");
        }
        startup(resourceDir);
        try {
            showAndRun(window, title == null ? "dui" : title);
        } finally {
            shutdown();
        }
    }

    private static void showAndRun(WindowImplBase form, String title) {
        if (!form.createWnd(title)) {
            throw new DuiException("dui: could not create the window '" + title + "'");
        }

        // Both of these are what ui::RunWindow does, and both matter: without the first
        // the loop never ends, and without the second the first frame can come up blank.
        form.postQuitMsgWhenClosed(true);
        form.showWindow();
        form.invalidateAll();
        form.updateWindow();
        run();
    }

    // ---------------------------------------------------------------------
    // Timers and posted tasks
    // ---------------------------------------------------------------------

    /** Call {@code callback} once after {@code intervalMs} on the UI thread. */
    public static long setTimer(Runnable callback, int intervalMs) {
        return setTimer(callback, intervalMs, false, null);
    }

    /**
     * Call {@code callback} every {@code intervalMs} on the UI thread.
     *
     * @param owner if given, the object the timer dies with
     * @return the timer id, for {@link #killTimer}
     */
    public static long setTimer(Runnable callback, int intervalMs, boolean repeat, DuiObject owner) {
        if (callback == null) {
            throw new NullPointerException("callback");
        }
        if (intervalMs <= 0) {
            throw new IllegalArgumentException("intervalMs must be positive");
        }

        long callbackId = addTimerCallback(callback);
        long timerId;
        try {
            timerId = NativeMethods.setTimer(callbackId, intervalMs, repeat,
                    owner == null ? 0 : owner.handle(),
                    owner == null ? NativeAbi.KIND_WINDOW : owner.kind());
        } catch (RuntimeException error) {
            removeTimerCallback(callbackId);
            throw error;
        }
        synchronized (GATE) {
            TIMER_CALLBACK_IDS.put(timerId, callbackId);
        }
        return timerId;
    }

    /** Stop a timer started by {@link #setTimer}. An unknown id is a no-op. */
    public static void killTimer(long timerId) {
        NativeMethods.killTimer(timerId);
        Long callbackId;
        synchronized (GATE) {
            callbackId = TIMER_CALLBACK_IDS.remove(timerId);
        }
        if (callbackId != null) {
            removeTimerCallback(callbackId);
        }
    }

    /**
     * Queue {@code callback} to run on the UI thread.
     *
     * <p>The message loop must already be running (call it from an event, a timer or
     * another posted task): dui's UI task queue only exists while the loop is pumping.
     */
    public static void postToUI(Runnable callback) {
        if (callback == null) {
            throw new NullPointerException("callback");
        }

        long callbackId = addPostedTask(callback);
        try {
            NativeMethods.postToUi(callbackId);
        } catch (RuntimeException error) {
            synchronized (GATE) {
                POSTED_TASKS.remove(callbackId);
            }
            throw error;
        }
    }

    // ---------------------------------------------------------------------
    // Windows
    // ---------------------------------------------------------------------

    /** Wrap a control handle as its dynamic Java class, or null for a null handle. */
    public static Control wrapControl(long handle) {
        return handle == 0 ? null : ControlRegistry.wrap(handle);
    }

    /**
     * Every open window, wrapped as the Java object that created it when there is one.
     * The framework owns the windows; do not close them through the returned list.
     */
    public static List<WindowBase> getOpenWindows() {
        long[] handles = NativeMethods.windows();
        List<WindowBase> windows = new ArrayList<>(handles.length);
        for (long handle : handles) {
            if (handle == 0) {
                continue;
            }
            try {
                windows.add(WindowRegistry.wrap(handle));
            } catch (DeadObjectException ignored) {
                // The window went away while the list was being built; skip it.
            }
        }
        return windows;
    }

    /**
     * Report an exception that escaped an event, timer or posted handler.
     *
     * <p>The event is then reported to dui as unhandled, which is also how dui's dispatcher
     * treats a handler that returns false. Such an exception cannot be allowed to unwind
     * through dui's frames: the C++ dispatcher is a plain loop over {@code std::function}
     * with no try around it, and unwinding through it is undefined behaviour.
     */
    public static void setCallbackExceptionHandler(Consumer<Throwable> handler) {
        s_callbackExceptionHandler = handler;
    }

    // ---------------------------------------------------------------------
    // Native entry points (called only through the upcall stubs installed at load)
    // ---------------------------------------------------------------------

    /** Event dispatcher. Installed once by {@link NativeBootstrap}; called on the UI thread. */
    static int onNativeEvent(long callbackId, MemorySegment args) {
        DuiEventHandler handler;
        synchronized (GATE) {
            handler = EVENT_HANDLERS.get(callbackId);
        }
        if (handler == null) {
            return 0;
        }

        try {
            return handler.handleEvent(new DuiEventArgs(args)) ? 1 : 0;
        } catch (Throwable error) {
            reportCallbackException(error);
            return 0;
        }
    }

    /** Task dispatcher for timers and posted tasks. */
    static int onNativeTask(long callbackId) {
        Runnable action;
        boolean oneShot = false;
        synchronized (GATE) {
            action = POSTED_TASKS.get(callbackId);
            if (action != null) {
                oneShot = true;
            } else {
                action = TIMER_HANDLERS.get(callbackId);
            }
        }
        if (action == null) {
            return 0;
        }

        try {
            action.run();
        } catch (Throwable error) {
            reportCallbackException(error);
        } finally {
            if (oneShot) {
                synchronized (GATE) {
                    POSTED_TASKS.remove(callbackId);
                }
            }
        }
        return 1;
    }

    /** Tray-icon dispatcher. */
    static void onNativeTrayMessage(long callbackId, int messageType, int x, int y) {
        TrayIconMessageHandler handler;
        synchronized (GATE) {
            handler = TRAY_HANDLERS.get(callbackId);
        }
        if (handler == null) {
            // The icon was closed while a message was in flight: safe no-op.
            return;
        }

        try {
            handler.onMessage(TrayIconMessageType.fromValue(messageType), x, y);
        } catch (Throwable error) {
            reportCallbackException(error);
        }
    }

    // ---------------------------------------------------------------------
    // Registry plumbing (also used by the generated event binders)
    // ---------------------------------------------------------------------

    static long addEventCallback(DuiEventHandler handler) {
        long id = NEXT_CALLBACK_ID.incrementAndGet();
        synchronized (GATE) {
            EVENT_HANDLERS.put(id, handler);
        }
        return id;
    }

    static void removeEventCallback(long callbackId) {
        synchronized (GATE) {
            EVENT_HANDLERS.remove(callbackId);
        }
    }

    static long addTrayMessageCallback(TrayIconMessageHandler handler) {
        long id = NEXT_CALLBACK_ID.incrementAndGet();
        synchronized (GATE) {
            TRAY_HANDLERS.put(id, handler);
        }
        return id;
    }

    static void removeTrayMessageCallback(long callbackId) {
        synchronized (GATE) {
            TRAY_HANDLERS.remove(callbackId);
        }
    }

    private static long addTimerCallback(Runnable callback) {
        long id = NEXT_CALLBACK_ID.incrementAndGet();
        synchronized (GATE) {
            TIMER_HANDLERS.put(id, callback);
        }
        return id;
    }

    private static void removeTimerCallback(long callbackId) {
        synchronized (GATE) {
            TIMER_HANDLERS.remove(callbackId);
        }
    }

    private static long addPostedTask(Runnable callback) {
        long id = NEXT_CALLBACK_ID.incrementAndGet();
        synchronized (GATE) {
            POSTED_TASKS.put(id, callback);
        }
        return id;
    }

    private static void reportCallbackException(Throwable error) {
        Consumer<Throwable> handler = s_callbackExceptionHandler;
        if (handler != null) {
            try {
                handler.accept(error);
                return;
            } catch (Throwable ignored) {
                // A reporting handler that throws must not take the UI thread down.
            }
        }
        System.err.println("[dui-java] unhandled exception in a dui callback: " + error);
        error.printStackTrace(System.err);
    }

    // ---------------------------------------------------------------------
    // Resource directory
    // ---------------------------------------------------------------------

    private static String defaultResourceDir() {
        String explicit = System.getenv("DUIJAVA_RESOURCES");
        if (explicit != null && !explicit.isBlank() && Files.isDirectory(Path.of(explicit))) {
            return Path.of(explicit).toAbsolutePath().normalize().toString();
        }

        Path start = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath();
        for (Path directory = start; directory != null; directory = directory.getParent()) {
            Path candidate = directory.resolve("artifacts").resolve("resources");
            if (Files.isDirectory(candidate)) {
                return candidate.toString();
            }
        }

        Path fallback = start.resolve("resources");
        if (Files.isDirectory(fallback)) {
            return fallback.toString();
        }

        throw new DuiException(
                "dui-java: could not find dui's resources. Build the project first "
                        + "(cmake --build build stages artifacts/resources), or set "
                        + "DUIJAVA_RESOURCES to the resource directory.");
    }

    private static boolean isMacOs() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }

    /** The window used by the builder-callback form of {@link #runWindow(String, Consumer)}. */
    private static final class BuiltWindow extends WindowImplBase {
        private final Consumer<WindowImplBase> build;

        BuiltWindow(Consumer<WindowImplBase> build) {
            this.build = build;
        }

        @Override
        protected void onInitWindow() {
            build.accept(this);
        }
    }
}
