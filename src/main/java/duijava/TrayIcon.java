package duijava;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * A tray icon (a menu-bar status item on macOS).
 *
 * <p>Unlike controls this object is <b>owned by Java</b>: dui creates tray icons as a
 * {@code unique_ptr} and never destroys them itself, so {@link #close()} (or
 * {@link #remove()}) is how the icon goes away.
 *
 * <p>Messages are routed through the same integer-callback scheme as every other event:
 * the native side stores an id, the handler lives in {@code DuiRuntime}'s registry, and an
 * exception thrown by a handler is reported through the runtime's callback-exception
 * handler instead of unwinding into dui.
 *
 * <p>All methods are UI-thread-only.
 */
public final class TrayIcon implements AutoCloseable {

    private final Object gate = new Object();
    private final List<TrayIconMessageHandler> handlers = new ArrayList<>();

    private long handle;
    private long callbackId;
    private boolean disposed;

    private TrayIcon(long handle) {
        this.handle = handle;
    }

    /**
     * Create and show a tray icon.
     *
     * @param window the window that owns the icon and whose loop receives its messages.
     * @param iconPath path to the icon image; ICO is recommended.
     * @param tooltip the tooltip text.
     */
    public static TrayIcon create(Window window, String iconPath, String tooltip) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(iconPath, "iconPath");
        return new TrayIcon(NativeMedia.trayIconCreate(window.handle(), iconPath,
            tooltip == null ? "" : tooltip));
    }

    /** Create and show a tray icon with an empty tooltip. */
    public static TrayIcon create(Window window, String iconPath) {
        return create(window, iconPath, "");
    }

    /**
     * Replace the icon image.
     *
     * @return whether the platform accepted the new image.
     */
    public boolean setIcon(Window window, String iconPath) {
        Objects.requireNonNull(window, "window");
        Objects.requireNonNull(iconPath, "iconPath");
        requireLive();
        return NativeMedia.trayIconSetIcon(handle, window.handle(), iconPath);
    }

    /** Change the tooltip text. */
    public void setTooltip(String tooltip) {
        requireLive();
        NativeMedia.trayIconSetTooltip(handle, tooltip);
    }

    /**
     * Show a balloon notification next to the icon.
     *
     * @param title the notification title.
     * @param content the notification body.
     * @param timeoutMs how long it stays up, in milliseconds (0 = platform default).
     */
    public void showBalloon(String title, String content, int timeoutMs) {
        requireLive();
        NativeMedia.trayIconShowBalloon(handle, title, content, timeoutMs);
    }

    /** Show a balloon notification with the platform default timeout. */
    public void showBalloon(String title, String content) {
        showBalloon(title, content, 3000);
    }

    /** Show a hidden icon. */
    public void show() {
        requireLive();
        NativeMedia.trayIconShow(handle);
    }

    /** Hide the icon without destroying it. */
    public void hide() {
        requireLive();
        NativeMedia.trayIconHide(handle);
    }

    /** Whether the icon is currently visible. */
    public boolean isVisible() {
        requireLive();
        return NativeMedia.trayIconIsVisible(handle);
    }

    /**
     * Messages from the icon. Handlers are invoked on the UI thread; an exception they
     * throw is reported through the runtime's callback-exception handler, never propagated
     * into dui.
     */
    public void addMessageHandler(TrayIconMessageHandler handler) {
        if (handler == null) {
            return;
        }
        requireLive();
        synchronized (gate) {
            if (handlers.contains(handler)) {
                return;
            }

            if (handlers.isEmpty()) {
                // The platform keeps one callback per icon, so a single managed id fans
                // out to every subscribed handler.
                long id = DuiRuntime.addTrayMessageCallback(this::dispatch);
                try {
                    NativeMedia.trayIconSetMessageCallback(handle, id);
                } catch (RuntimeException error) {
                    DuiRuntime.removeTrayMessageCallback(id);
                    throw error;
                }
                callbackId = id;
            }

            handlers.add(handler);
        }
    }

    /** Drop a handler added with {@link #addMessageHandler}. */
    public void removeMessageHandler(TrayIconMessageHandler handler) {
        if (handler == null) {
            return;
        }
        synchronized (gate) {
            handlers.remove(handler);
        }
    }

    /**
     * Remove the icon from the tray and release it. Terminal: the object is unusable
     * afterwards.
     */
    public void remove() {
        if (disposed) {
            return;
        }
        requireLive();
        NativeMedia.trayIconRemove(handle);
    }

    /** Remove the icon from the tray and release it. Terminal, like {@link #remove()}. */
    @Override
    public void close() {
        if (disposed) {
            return;
        }
        disposed = true;

        synchronized (gate) {
            if (callbackId != 0) {
                DuiRuntime.removeTrayMessageCallback(callbackId);
                callbackId = 0;
            }
            handlers.clear();
        }

        long released = handle;
        handle = 0;
        if (released != 0) {
            // The icon is ours: dui never destroys it, so this is the only release path.
            NativeMedia.trayIconDestroy(released);
        }
    }

    @Override
    public String toString() {
        return disposed ? "TrayIcon(released)" : "TrayIcon(0x" + Long.toHexString(handle) + ")";
    }

    private void dispatch(TrayIconMessageType messageType, int x, int y) {
        TrayIconMessageHandler[] snapshot;
        synchronized (gate) {
            if (handlers.isEmpty()) {
                return;
            }
            snapshot = handlers.toArray(new TrayIconMessageHandler[0]);
        }

        RuntimeException firstFailure = null;
        for (TrayIconMessageHandler handler : snapshot) {
            // One failing handler must not silence the others.
            try {
                handler.onMessage(messageType, x, y);
            } catch (RuntimeException error) {
                if (firstFailure == null) {
                    firstFailure = error;
                }
            }
        }

        // Re-thrown outside the loop so the tray dispatcher reports it through the
        // runtime's callback-exception handler, exactly like any other callback failure.
        if (firstFailure != null) {
            throw firstFailure;
        }
    }

    private void requireLive() {
        if (disposed || handle == 0) {
            throw new IllegalStateException("dui: this tray icon has been released");
        }
    }
}
