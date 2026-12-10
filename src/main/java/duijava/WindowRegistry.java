package duijava;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Maps native window handles back to the managed window objects that created them.
 *
 * <p>Windows are created from Java ({@link WindowImplBase}), so when a native API hands a
 * window back -- {@code DuiRuntime.getOpenWindows()} does -- the wrapper should be the
 * object the application already holds, not a second handle for the same window. A window
 * created outside Java (a menu, or a window dui owns itself) has no entry and is wrapped
 * as the closest plain type.</p>
 *
 * <p>There are two tables, because the two directions need different reachability:</p>
 *
 * <ul>
 *   <li>{@code MANAGED} is handle -&gt; object, held weakly: the application's own
 *       reference keeps a window alive, and the registry must not.</li>
 *   <li>{@code TOKENS} is managed token -&gt; object, held strongly: the token is the
 *       C# {@code GCHandle} analogue, and it is all the native trampoline has to find the
 *       window again. It is released from dui's final message, which is the last call the
 *       shim makes for a window.</li>
 * </ul>
 *
 * <p>The gate is a plain monitor: the maps are touched from the UI thread and, for a
 * lookup, from an event dispatch that also runs on the UI thread. It is here so a future
 * background query cannot corrupt a {@code HashMap}.</p>
 */
final class WindowRegistry
{
    private static final Object GATE = new Object();

    /** Native window handle -&gt; the window object that created it, weakly. */
    private static final Map<Long, WeakReference<WindowBase>> MANAGED = new HashMap<>();

    /** Managed window token -&gt; the window object, strongly (the C# GCHandle analogue). */
    private static final Map<Long, WindowImplBase> TOKENS = new HashMap<>();

    private WindowRegistry()
    {
    }

    /** Remember the managed object for a window it just created. */
    static void register(WindowBase window)
    {
        Objects.requireNonNull(window, "window");
        synchronized (GATE)
        {
            MANAGED.put(window.handle(), new WeakReference<>(window));
        }
    }

    /** Forget a window that dui destroyed (called from its final message). */
    static void unregister(long handle)
    {
        synchronized (GATE)
        {
            MANAGED.remove(handle);
        }
    }

    /**
     * Bind a managed token to the window it identifies. The token is what the shim passes
     * back as {@code user_data}, so this table is how an upcall finds its window.
     */
    static void registerToken(long token, WindowImplBase window)
    {
        Objects.requireNonNull(window, "window");
        if (token == 0)
        {
            throw new IllegalArgumentException("dui: the managed window token is null");
        }
        synchronized (GATE)
        {
            TOKENS.put(token, window);
        }
    }

    /**
     * The window registered for a managed token, or {@code null} when the token is unknown
     * (a window that already saw its final message).
     */
    static WindowImplBase byToken(long token)
    {
        if (token == 0)
        {
            return null;
        }
        synchronized (GATE)
        {
            return TOKENS.get(token);
        }
    }

    /** Release a window's managed identity; called from dui's final message. */
    static void unregisterToken(long token)
    {
        synchronized (GATE)
        {
            TOKENS.remove(token);
        }
    }

    /**
     * Wrap a window handle as the managed object that created it, or as a plain window.
     */
    static WindowBase wrap(long handle)
    {
        if (handle == 0)
        {
            throw new DeadObjectException("dui: the window handle is null");
        }

        synchronized (GATE)
        {
            WeakReference<WindowBase> reference = MANAGED.get(handle);
            if (reference != null)
            {
                WindowBase window = reference.get();
                if (window != null)
                {
                    return window;
                }
                // Collected: drop the entry so a stale reference cannot linger.
                MANAGED.remove(handle);
            }
        }

        // Not one of ours: decide from the native kind so a menu does not come back as a
        // plain Window (its kind-specific API would be lost).
        int kind = NativeMethods.objectKind(handle);
        return kind == NativeAbi.KIND_MENU ? Menu.fromHandle(handle) : new Window(handle);
    }
}
