package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * The window class Java applications subclass. Override {@link #onInitWindow()} to build
 * the control tree; the rest of the protected methods are optional.
 *
 * <p>The object identity on the native side is a {@code long} token (the C#
 * {@code GCHandle} analogue) installed right after construction -- the Java object does
 * not exist yet while the C++ base constructor runs -- and released from dui's final
 * message, which is the last call the shim makes for a window. Until that happens the
 * token registry keeps the window reachable, so the trampoline can always find it.</p>
 *
 * <p>Two rules differ from ordinary inheritance, and both are inherited from dui
 * itself:</p>
 *
 * <ul>
 *   <li>{@link #onInitWindow()} must not call a base implementation. The native
 *       trampoline runs the Java body first and then always chains to dui's
 *       {@code WindowImplBase::OnInitWindow}, which binds the caption buttons -- those
 *       only exist once the control tree has been built, so the order is not
 *       optional.</li>
 *   <li>A window is destroyed by dui, not by the caller. There is no dispose method: after
 *       the final message a wrapper reports {@code isAlive()} false and any use raises
 *       {@link DeadObjectException}. The final message is not user-overridable either --
 *       it is what releases the managed identity, and one Java hook contains its own
 *       failure so a Java exception can never unwind into dui.</li>
 * </ul>
 *
 * <p>The eight upcall stubs are created once, in {@link NativeLibrary#globalArena()}, and
 * shared by every window: the per-window state travels as the {@code user_data} pointer,
 * which the shim sets with {@code dui_java_window_set_managed_token}.</p>
 */
public class WindowImplBase extends Window
{
    /** The FFM linker; only used to build the upcall stubs (all downcalls are in NativeMethods). */
    private static final Linker LINKER = Linker.nativeLinker();

    /** Used to resolve the upcall bodies below without exposing them as public API. */
    private static final MethodHandles.Lookup LOOKUP = MethodHandles.lookup();

    /**
     * {@code DuiJavaWindowCallbacks} (see {@code abi.h}): a {@code void* user_data}
     * followed by the eight function pointers. The shim copies the struct, so the segment
     * may stay in the global arena for the process lifetime.
     */
    private static final MemoryLayout CALLBACKS_LAYOUT = MemoryLayout.structLayout(
        ValueLayout.ADDRESS.withName("user_data"),
        ValueLayout.ADDRESS.withName("on_init_window"),
        ValueLayout.ADDRESS.withName("on_init_layout"),
        ValueLayout.ADDRESS.withName("on_pre_close_window"),
        ValueLayout.ADDRESS.withName("on_close_window"),
        ValueLayout.ADDRESS.withName("on_final_message"),
        ValueLayout.ADDRESS.withName("get_skin_folder"),
        ValueLayout.ADDRESS.withName("get_skin_file"),
        ValueLayout.ADDRESS.withName("create_control"));

    /** The struct handed to every {@code dui_java_managed_window_create} call. */
    private static final MemorySegment CALLBACKS = buildCallbacks();

    /** Tokens are never reused, so a stale token can never resolve to a new window. */
    private static final AtomicLong NEXT_TOKEN = new AtomicLong(1L);

    /** How far {@code create_control}'s class-name pointer is trusted to be readable. */
    private static final long MAX_CLASS_NAME = 1024L;

    private final long managedToken;
    private boolean bindingReleased;
    private String skinFolder = "";
    private String skinFile = "";

    /**
     * Create a window. Call {@link WindowBase#createWnd(String)} to show it.
     */
    // Registering `this` before the subclass constructor has run is deliberate and safe
    // here: nothing can dispatch a virtual into the window before createWnd(), and that
    // only happens after construction.
    @SuppressWarnings("this-escape")
    protected WindowImplBase()
    {
        super(createManagedWindow());

        final long token = NEXT_TOKEN.getAndIncrement();
        this.managedToken = token;
        // The window object cannot pass `this` through the C++ constructor -- it does not
        // exist yet at the point the base constructor runs -- so the identity is installed
        // immediately afterwards, before anything can call createWnd, which is the first
        // moment a virtual is dispatched.
        NativeMethods.windowSetManagedToken(handle(), token);
        WindowRegistry.registerToken(token, this);
        // Let APIs that hand a window back (the open-window list, events) find this object
        // instead of wrapping the same native window a second time.
        WindowRegistry.register(this);
    }

    // ---------------------------------------------------------------------
    // Skin: dui's XML layout mode
    // ---------------------------------------------------------------------

    /**
     * Use dui's XML layout mode: create the control tree from a skin XML file instead of
     * from {@link #onInitWindow()}.
     *
     * <p>This is the convenient form for the common case; the two protected getters below
     * can still be overridden when the values are computed. Call it from the subclass
     * constructor, before {@link WindowBase#createWnd(String)}.</p>
     *
     * @param skinFolder the resource folder the XML and its images are looked up in; empty
     *     means the resource root
     * @param skinFile the XML file name, relative to {@code skinFolder}
     */
    protected void setSkin(String skinFolder, String skinFile)
    {
        this.skinFolder = Objects.requireNonNull(skinFolder, "skinFolder");
        this.skinFile = Objects.requireNonNull(skinFile, "skinFile");
    }

    /** Use dui's XML layout mode with a file relative to the resource root. */
    protected void setSkin(String skinFile)
    {
        setSkin("", skinFile);
    }

    /** The skin resource folder. Empty for a pure-code window. */
    protected String getSkinFolder()
    {
        return skinFolder;
    }

    /**
     * The skin XML file. Empty for a pure-code window; return a file path or inline XML to
     * use dui's XML layout mode instead.
     */
    protected String getSkinFile()
    {
        return skinFile;
    }

    // ---------------------------------------------------------------------
    // Virtuals
    // ---------------------------------------------------------------------

    /** Called once the window exists. Build the control tree here. */
    protected void onInitWindow()
    {
    }

    /** Called once the layout is initialised. */
    protected void onInitLayout()
    {
    }

    /** Called just before the window closes. */
    protected void onPreCloseWindow()
    {
    }

    /** Called after the window has closed. */
    protected void onCloseWindow()
    {
    }

    /**
     * Create a control for a class name dui's own factory does not know. Return
     * {@code null} to fall back to dui's factory. This is the managed counterpart of
     * overriding {@code WindowImplBase::CreateControl}.
     */
    protected Control createControl(String className)
    {
        return null;
    }

    // ---------------------------------------------------------------------
    // Dispatch (called only from the native trampoline)
    // ---------------------------------------------------------------------

    void dispatchOnInitWindow()
    {
        onInitWindow();
    }

    void dispatchOnInitLayout()
    {
        onInitLayout();
    }

    void dispatchOnPreCloseWindow()
    {
        onPreCloseWindow();
    }

    void dispatchOnCloseWindow()
    {
        onCloseWindow();
    }

    /**
     * Drop the managed identity of a window dui has destroyed. Called from the final
     * message only; the C++ base runs afterwards and deletes the window.
     */
    private void releaseManagedBinding()
    {
        if (bindingReleased)
        {
            return;
        }
        bindingReleased = true;

        // The window is gone: drop the managed lookup before releasing the identity that
        // keeps this object reachable, so a later wrap cannot resurrect a dead window.
        WindowRegistry.unregister(handle());
        WindowRegistry.unregisterToken(managedToken);
    }

    // ---------------------------------------------------------------------
    // Upcall wiring: built once in the global arena
    // ---------------------------------------------------------------------

    private static MemorySegment buildCallbacks()
    {
        try
        {
            Arena arena = NativeLibrary.globalArena();
            MemorySegment callbacks = arena.allocate(CALLBACKS_LAYOUT);

            // user_data is null here: the Java object does not exist yet. The token is
            // installed with dui_java_window_set_managed_token right after creation, and
            // the shim stores it in its own copy of this struct.
            callbacks.set(ValueLayout.ADDRESS, memberOffset("user_data"), MemorySegment.NULL);

            callbacks.set(ValueLayout.ADDRESS, memberOffset("on_init_window"), upcall(arena,
                "onInitWindowUpcall",
                MethodType.methodType(void.class, MemorySegment.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("on_init_layout"), upcall(arena,
                "onInitLayoutUpcall",
                MethodType.methodType(void.class, MemorySegment.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("on_pre_close_window"), upcall(arena,
                "onPreCloseWindowUpcall",
                MethodType.methodType(void.class, MemorySegment.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("on_close_window"), upcall(arena,
                "onCloseWindowUpcall",
                MethodType.methodType(void.class, MemorySegment.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("on_final_message"), upcall(arena,
                "onFinalMessageUpcall",
                MethodType.methodType(void.class, MemorySegment.class),
                FunctionDescriptor.ofVoid(ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("get_skin_folder"), upcall(arena,
                "getSkinFolderUpcall",
                MethodType.methodType(MemorySegment.class, MemorySegment.class),
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("get_skin_file"), upcall(arena,
                "getSkinFileUpcall",
                MethodType.methodType(MemorySegment.class, MemorySegment.class),
                FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS)));

            callbacks.set(ValueLayout.ADDRESS, memberOffset("create_control"), upcall(arena,
                "createControlUpcall",
                MethodType.methodType(long.class, MemorySegment.class, MemorySegment.class),
                FunctionDescriptor.of(ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS)));

            return callbacks;
        }
        catch (ReflectiveOperationException e)
        {
            // The upcall bodies are compiled into this class, so this can only be a broken
            // build: fail loudly at class initialisation instead of at the first window.
            throw new ExceptionInInitializerError(e);
        }
    }

    private static MemorySegment upcall(Arena arena, String method, MethodType type,
        FunctionDescriptor descriptor) throws NoSuchMethodException, IllegalAccessException
    {
        MethodHandle target = LOOKUP.findStatic(WindowImplBase.class, method, type);
        return LINKER.upcallStub(target, descriptor, arena);
    }

    private static long memberOffset(String member)
    {
        return CALLBACKS_LAYOUT.byteOffset(MemoryLayout.PathElement.groupElement(member));
    }

    private static long createManagedWindow()
    {
        long handle = NativeMethods.managedWindowCreate(CALLBACKS);
        if (handle == 0)
        {
            throw new DuiException("dui: managed_window_create returned a null window handle");
        }
        return handle;
    }

    /** The window for a {@code user_data} pointer, or {@code null} once it is gone. */
    private static WindowImplBase fromUserData(MemorySegment userData)
    {
        if (userData == null)
        {
            return null;
        }
        // The shim passes user_data as a zero-length segment whose address is the managed
        // token; read the address and ignore the (empty) bounds.
        return WindowRegistry.byToken(userData.address());
    }

    // ---------------------------------------------------------------------
    // Upcall bodies
    // ---------------------------------------------------------------------

    private static void onInitWindowUpcall(MemorySegment userData)
    {
        WindowImplBase window = fromUserData(userData);
        if (window == null)
        {
            return;
        }
        try
        {
            window.dispatchOnInitWindow();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("on_init_window", failure);
        }
    }

    private static void onInitLayoutUpcall(MemorySegment userData)
    {
        WindowImplBase window = fromUserData(userData);
        if (window == null)
        {
            return;
        }
        try
        {
            window.dispatchOnInitLayout();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("on_init_layout", failure);
        }
    }

    private static void onPreCloseWindowUpcall(MemorySegment userData)
    {
        WindowImplBase window = fromUserData(userData);
        if (window == null)
        {
            return;
        }
        try
        {
            window.dispatchOnPreCloseWindow();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("on_pre_close_window", failure);
        }
    }

    private static void onCloseWindowUpcall(MemorySegment userData)
    {
        WindowImplBase window = fromUserData(userData);
        if (window == null)
        {
            return;
        }
        try
        {
            window.dispatchOnCloseWindow();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("on_close_window", failure);
        }
    }

    private static void onFinalMessageUpcall(MemorySegment userData)
    {
        WindowImplBase window = fromUserData(userData);
        if (window == null)
        {
            return;
        }
        try
        {
            window.releaseManagedBinding();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("on_final_message", failure);
        }
    }

    private static MemorySegment getSkinFolderUpcall(MemorySegment userData)
    {
        try
        {
            WindowImplBase window = fromUserData(userData);
            return window == null ? MemorySegment.NULL : skinString(window.getSkinFolder());
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("get_skin_folder", failure);
            return MemorySegment.NULL;
        }
    }

    private static MemorySegment getSkinFileUpcall(MemorySegment userData)
    {
        try
        {
            WindowImplBase window = fromUserData(userData);
            return window == null ? MemorySegment.NULL : skinString(window.getSkinFile());
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("get_skin_file", failure);
            return MemorySegment.NULL;
        }
    }

    private static long createControlUpcall(MemorySegment userData, MemorySegment className)
    {
        try
        {
            WindowImplBase window = fromUserData(userData);
            if (window == null)
            {
                return 0L;
            }
            if (className == null || className.address() == 0)
            {
                return 0L;
            }
            // A plain `const char*`: the shim keeps the string alive for the call, so the
            // segment's own (empty) bounds say nothing about what is readable behind it.
            String name = className.reinterpret(MAX_CLASS_NAME).getString(0);
            Control control = window.createControl(name);
            return control == null ? 0L : control.handle();
        }
        catch (Throwable failure)
        {
            reportUpcallFailure("create_control", failure);
            return 0L;
        }
    }

    /**
     * Hand a skin string back to the shim, which copies and frees it. {@code null} means
     * "no managed value", which makes the shim fall back to dui's base implementation.
     */
    private static MemorySegment skinString(String value)
    {
        if (value == null || value.isEmpty())
        {
            return MemorySegment.NULL;
        }
        return NativeMethods.stringDup(value);
    }

    /**
     * Report a failure thrown by a Java upcall.
     *
     * <p>A Java exception must never unwind through dui's C++ frames, so every upcall
     * contains its own failure. Events have {@code DuiRuntime}'s callback-exception handler
     * as a funnel; a window virtual has no such thing, so it is reported on stderr.</p>
     */
    private static void reportUpcallFailure(String callback, Throwable failure)
    {
        System.err.println("duijava: window callback " + callback + " failed: " + failure);
        failure.printStackTrace(System.err);
    }
}
