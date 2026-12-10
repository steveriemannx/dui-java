package duijava;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Window plumbing shared by every window type. This mirrors dui's own chain
 * ({@code WindowBase -> Window -> WindowImplBase}); application code normally subclasses
 * {@link WindowImplBase} and never constructs this class directly.
 *
 * <p>This file also carries the 36 window events. dui's {@code WindowBase} exposes one
 * {@code AttachWindow*} method per native window message; each becomes an ordinary
 * add/remove-handler pair here. Unlike a generated control event, whose add/remove only
 * touch the managed registry, a window event also installs (and removes) a native bridge:
 * dui's callbacks cannot be added through a generic "attach by name" entry point, so the
 * shim exports one attach function per message and this class removes it again through
 * {@code dui_java_window_detach_event}.</p>
 *
 * <p>The division of work is the same as everywhere else in this library: the native side
 * stores a {@code long} callback id, the handler itself lives in {@link DuiRuntime}'s
 * registry, and a handler that throws is reported through the runtime's callback exception
 * handler instead of unwinding into dui.</p>
 *
 * <p>Windows are created, shown and destroyed on the UI thread only, so the handler maps
 * below need no locking.</p>
 */
public class WindowBase extends DuiObject
{
    WindowBase(long handle)
    {
        super(handle);
    }

    @Override
    public int kind()
    {
        return NativeAbi.KIND_WINDOW;
    }

    @Override
    public int parentKind()
    {
        return NativeAbi.KIND_WINDOW;
    }

    // ---------------------------------------------------------------------
    // Creation and visibility
    // ---------------------------------------------------------------------

    /**
     * Create the native window. Runs {@link WindowImplBase#onInitWindow()} before
     * returning.
     */
    public boolean createWnd(String title)
    {
        return createWnd(title, 0, 0, true);
    }

    /**
     * Create the native window, optionally centring it on its screen. Runs
     * {@link WindowImplBase#onInitWindow()} before returning.
     */
    public boolean createWnd(String title, boolean center)
    {
        return createWnd(title, 0, 0, center);
    }

    /**
     * Create the native window at an initial client size. Runs
     * {@link WindowImplBase#onInitWindow()} before returning.
     *
     * <p>{@code width} and {@code height} are a creation parameter, not a resize: pass the
     * size the layout is built for. On Wayland that is the only way to choose a size at
     * all, because the compositor owns a toplevel's size once it is mapped and
     * {@link #setWindowSize(int, int)} cannot change it there. A non-positive pair keeps
     * dui's 800x600 default.</p>
     */
    public boolean createWnd(String title, int width, int height)
    {
        return createWnd(title, width, height, true);
    }

    /**
     * Create the native window at an initial client size, optionally centring it. See
     * {@link #createWnd(String, int, int)} for the Wayland size rule.
     */
    public boolean createWnd(String title, int width, int height, boolean center)
    {
        return NativeMethods.windowCreateWnd(handle(), title, center, width, height);
    }

    /** Show the window normally. */
    public boolean showWindow()
    {
        return NativeMethods.windowShow(handle());
    }

    /** Show the window with an explicit native show command. */
    public boolean showWindow(int showCommand)
    {
        return NativeMethods.windowShowCommand(handle(), showCommand);
    }

    /** Show the window with an explicit {@link ShowWindowCommands}. */
    public boolean showWindow(ShowWindowCommands showCommand)
    {
        return showWindow(showCommand.value);
    }

    /** Maximise the window (on macOS: zoom). */
    public boolean maximizeWindow()
    {
        return showWindow(ShowWindowCommands.fromValue(SW_SHOW_MAXIMIZED));
    }

    /** Restore the window from maximised or minimised state. */
    public boolean restoreWindow()
    {
        return showWindow(ShowWindowCommands.fromValue(SW_RESTORE));
    }

    /** Minimise the window. */
    public boolean minimizeWindow()
    {
        return showWindow(ShowWindowCommands.fromValue(SW_SHOW_MINIMIZED));
    }

    /** Hide the window without destroying it. */
    public boolean hideWindow()
    {
        return showWindow(ShowWindowCommands.fromValue(SW_HIDE));
    }

    // ---------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------

    /** Resize the window's client area. */
    public void setWindowSize(int width, int height)
    {
        NativeMethods.windowSetSize(handle(), width, height);
    }

    /** Set the window title. */
    public void setText(String text)
    {
        NativeMethods.windowSetText(handle(), text);
    }

    /** Flush pending paints. */
    public void updateWindow()
    {
        NativeMethods.windowUpdate(handle());
    }

    /**
     * Ask the window to close. The window is not destroyed here; dui destroys it later, on
     * the message loop.
     */
    public void close()
    {
        close(0);
    }

    /**
     * Ask the window to close with an exit code. The window is not destroyed here; dui
     * destroys it later, on the message loop.
     */
    public void close(int returnValue)
    {
        NativeMethods.windowClose(handle(), returnValue);
    }

    // ---------------------------------------------------------------------
    // Appearance
    //
    // These are the calls a pure-code window makes while it builds itself, and they are
    // what make a managed window look like the C++ examples: a caption title, an attached
    // shadow, resize borders and a caption hit area.
    // ---------------------------------------------------------------------

    /**
     * Show the framework's caption title text.
     *
     * <p>On macOS {@code WindowImplBase} draws the caption bar and its traffic lights
     * itself and centres the window text on it; without this call the framework adds no
     * title.</p>
     */
    public void setShowCaptionTitle(boolean show)
    {
        NativeMethods.windowSetShowCaptionTitle(handle(), show);
    }

    /**
     * Make the window layered. Self-drawn shadows require a layered window for alpha
     * compositing on some backends.
     */
    public boolean setLayeredWindow(boolean layered)
    {
        return setLayeredWindow(layered, true);
    }

    /**
     * Make the window layered, optionally repainting it immediately.
     */
    public boolean setLayeredWindow(boolean layered, boolean redraw)
    {
        return NativeMethods.windowSetLayeredWindow(handle(), layered, redraw);
    }

    /** Set the alpha of a layered window (0-255). */
    public void setLayeredWindowAlpha(int alpha)
    {
        NativeMethods.windowSetLayeredWindowAlpha(handle(), alpha);
    }

    /** Set the resize-border hit widths, e.g. {@code new UiRect(4, 4, 4, 4)}. */
    public void setSizeBox(UiRect sizeBox)
    {
        setSizeBox(sizeBox, true);
    }

    /**
     * Set the resize-border hit widths, with an explicit DPI-scaling flag.
     */
    public void setSizeBox(UiRect sizeBox, boolean needDpiScale)
    {
        NativeMethods.windowSetSizeBox(handle(), sizeBox, needDpiScale);
    }

    /** Set the caption drag area, e.g. {@code new UiRect(0, 0, 0, 36)}. */
    public void setCaptionRect(UiRect captionRect)
    {
        setCaptionRect(captionRect, true);
    }

    /**
     * Set the caption drag area, with an explicit DPI-scaling flag.
     */
    public void setCaptionRect(UiRect captionRect, boolean needDpiScale)
    {
        NativeMethods.windowSetCaptionRect(handle(), captionRect, needDpiScale);
    }

    /** Load the window icon from a file path. */
    public boolean setWindowIcon(String iconPath)
    {
        return NativeMethods.windowSetWindowIcon(handle(), iconPath);
    }

    /** Whether the window draws an attached shadow. */
    public void setShadowAttached(boolean attached)
    {
        NativeMethods.windowSetShadowAttached(handle(), attached);
    }

    /** Which shadow to draw (system-drawn or self-drawn). */
    public void setShadowType(ShadowType shadowType)
    {
        NativeMethods.windowSetShadowType(handle(), shadowType.value);
    }

    /** Whether a maximized window snaps to the screen edges with its shadow. */
    public void setEnableShadowSnap(boolean enable)
    {
        NativeMethods.windowSetEnableShadowSnap(handle(), enable);
    }

    /** Set the self-drawn shadow border thickness. */
    public void setShadowBorderSize(int size)
    {
        NativeMethods.windowSetShadowBorderSize(handle(), size);
    }

    /** Centre the window on its screen. */
    public void centerWindow()
    {
        NativeMethods.windowCenter(handle());
    }

    /** Convert a client-area point to screen coordinates. */
    public UiPoint clientToScreen(UiPoint point)
    {
        return NativeMethods.windowClientToScreen(handle(), point);
    }

    /** Convert a screen point to client-area coordinates. */
    public UiPoint screenToClient(UiPoint point)
    {
        return NativeMethods.windowScreenToClient(handle(), point);
    }

    // ---------------------------------------------------------------------
    // ui::ShowWindowCommands values used by the convenience methods above.
    //
    // The enum is a Java enum with `value`/`fromValue`; the value is spelled here so the
    // convenience methods do not depend on the generated member spelling.
    // ---------------------------------------------------------------------

    private static final int SW_HIDE = 0;
    private static final int SW_SHOW_MINIMIZED = 2;
    private static final int SW_SHOW_MAXIMIZED = 3;
    private static final int SW_RESTORE = 9;

    // =====================================================================
    // Window events
    //
    // Table-driven: one static array describes each event (Java handler name, the shim
    // attach symbol, the documentation), and one generic add/remove pair does the work.
    // The add/removeHandler methods further down are a thin facade over that pair, which
    // keeps the 36 events in one reviewable table.
    //
    // Handler maps are per window instance, keyed by event index. One callback id per
    // handler (rather than one per event) keeps removal exact and makes double
    // subscription a no-op, matching the generated control events.
    // =====================================================================

    /** One window message: the Java event name, the shim attach symbol, and its doc. */
    private record EventInfo(String name, String attachSymbol, String summary)
    {
    }

    private static EventInfo event(String name, String snake, String summary)
    {
        return new EventInfo(name, "dui_java_window_attach_" + snake, summary);
    }

    // The event indices. They are the array positions in EVENTS below.
    private static final int EV_CREATE_MSG = 0;
    private static final int EV_CLOSE_MSG = 1;
    private static final int EV_FIRST_SHOWN = 2;
    private static final int EV_SHOW_WINDOW_MSG = 3;
    private static final int EV_PAINT_MSG = 4;
    private static final int EV_ENTER_FULLSCREEN_MSG = 5;
    private static final int EV_EXIT_FULLSCREEN_MSG = 6;
    private static final int EV_MAXIMIZED_MSG = 7;
    private static final int EV_MINIMIZED_MSG = 8;
    private static final int EV_RESTORED_MSG = 9;
    private static final int EV_POS_CHANGED_MSG = 10;
    private static final int EV_SIZE_MSG = 11;
    private static final int EV_MOVE_MSG = 12;
    private static final int EV_SET_FOCUS_MSG = 13;
    private static final int EV_KILL_FOCUS_MSG = 14;
    private static final int EV_SET_CURSOR_MSG = 15;
    private static final int EV_KEY_DOWN_MSG = 16;
    private static final int EV_KEY_UP_MSG = 17;
    private static final int EV_MOUSE_WHEEL_MSG = 18;
    private static final int EV_MOUSE_MOVE_MSG = 19;
    private static final int EV_MOUSE_HOVER_MSG = 20;
    private static final int EV_MOUSE_LEAVE_MSG = 21;
    private static final int EV_L_BUTTON_DOWN_MSG = 22;
    private static final int EV_L_BUTTON_UP_MSG = 23;
    private static final int EV_L_BUTTON_DBL_CLICK_MSG = 24;
    private static final int EV_R_BUTTON_DOWN_MSG = 25;
    private static final int EV_R_BUTTON_UP_MSG = 26;
    private static final int EV_R_BUTTON_DBL_CLICK_MSG = 27;
    private static final int EV_M_BUTTON_DOWN_MSG = 28;
    private static final int EV_M_BUTTON_UP_MSG = 29;
    private static final int EV_M_BUTTON_DBL_CLICK_MSG = 30;
    private static final int EV_CAPTURE_CHANGED_MSG = 31;
    private static final int EV_DROP_ENTER_MSG = 32;
    private static final int EV_DROP_OVER_MSG = 33;
    private static final int EV_DROP_MSG = 34;
    private static final int EV_DROP_LEAVE_MSG = 35;

    /**
     * The 36 window messages, in the shim's order (see {@code abi.h}). Keep this table and
     * the {@code EV_*} constants in step; each entry's index is its constant.
     */
    private static final EventInfo[] EVENTS = {
        /* 0  */ event("CreateMsg", "create_msg", "the window has been created; wParam is 1 for a modal dialog and 0 for a normal window"),
        /* 1  */ event("CloseMsg", "close_msg", "the window closes; wParam is the exit code"),
        /* 2  */ event("FirstShown", "first_shown", "the window is shown for the first time, once the layout is complete"),
        /* 3  */ event("ShowWindowMsg", "show_window_msg", "the window's visibility changed; wParam is 1 for shown, 0 for hidden"),
        /* 4  */ event("PaintMsg", "paint_msg", "the window needs repainting"),
        /* 5  */ event("EnterFullscreenMsg", "enter_fullscreen_msg", "the window entered full-screen mode"),
        /* 6  */ event("ExitFullscreenMsg", "exit_fullscreen_msg", "the window left full-screen mode"),
        /* 7  */ event("MaximizedMsg", "maximized_msg", "the window was maximised"),
        /* 8  */ event("MinimizedMsg", "minimized_msg", "the window was minimised"),
        /* 9  */ event("RestoredMsg", "restored_msg", "the window was restored from minimised or maximised state"),
        /* 10 */ event("PosChangedMsg", "pos_changed_msg", "the window's position or size changed"),
        /* 11 */ event("SizeMsg", "size_msg", "the window was resized; wParam is a ui::WindowSizeType value"),
        /* 12 */ event("MoveMsg", "move_msg", "the window was moved"),
        /* 13 */ event("SetFocusMsg", "set_focus_msg", "the window gained keyboard focus"),
        /* 14 */ event("KillFocusMsg", "kill_focus_msg", "the window lost keyboard focus"),
        /* 15 */ event("SetCursorMsg", "set_cursor_msg", "a handler may choose the mouse cursor"),
        /* 16 */ event("KeyDownMsg", "key_down_msg", "a key was pressed; virtualKeyCode and modifierKey are filled in"),
        /* 17 */ event("KeyUpMsg", "key_up_msg", "a key was released; virtualKeyCode and modifierKey are filled in"),
        /* 18 */ event("MouseWheelMsg", "mouse_wheel_msg", "the mouse wheel turned; mouseX, mouseY and eventData (the wheel delta) are filled in"),
        /* 19 */ event("MouseMoveMsg", "mouse_move_msg", "the mouse moved over the window"),
        /* 20 */ event("MouseHoverMsg", "mouse_hover_msg", "the mouse hovered over the window"),
        /* 21 */ event("MouseLeaveMsg", "mouse_leave_msg", "the mouse left the window"),
        /* 22 */ event("LButtonDownMsg", "l_button_down_msg", "the left mouse button was pressed"),
        /* 23 */ event("LButtonUpMsg", "l_button_up_msg", "the left mouse button was released"),
        /* 24 */ event("LButtonDoubleClickMsg", "l_button_dbl_click_msg", "the left mouse button was double-clicked"),
        /* 25 */ event("RButtonDownMsg", "r_button_down_msg", "the right mouse button was pressed"),
        /* 26 */ event("RButtonUpMsg", "r_button_up_msg", "the right mouse button was released"),
        /* 27 */ event("RButtonDoubleClickMsg", "r_button_dbl_click_msg", "the right mouse button was double-clicked"),
        /* 28 */ event("MButtonDownMsg", "m_button_down_msg", "the middle mouse button was pressed"),
        /* 29 */ event("MButtonUpMsg", "m_button_up_msg", "the middle mouse button was released"),
        /* 30 */ event("MButtonDoubleClickMsg", "m_button_dbl_click_msg", "the middle mouse button was double-clicked"),
        /* 31 */ event("CaptureChangedMsg", "capture_changed_msg", "the window lost the mouse capture"),
        /* 32 */ event("DropEnterMsg", "drop_enter_msg", "a drag-and-drop operation entered the window"),
        /* 33 */ event("DropOverMsg", "drop_over_msg", "a drag-and-drop operation hovers over the window"),
        /* 34 */ event("DropMsg", "drop_msg", "data was dropped on the window; wParam/lParam point at the platform's drop data"),
        /* 35 */ event("DropLeaveMsg", "drop_leave_msg", "a drag-and-drop operation left the window"),
    };

    /** Per-event handler maps, allocated on first use and then kept by event index. */
    private WindowEventHandlerMap[] eventMaps;

    /**
     * Attach one handler to a window message, then remember its callback id.
     *
     * <p>One callback id per handler (rather than one per event) keeps removal exact and
     * makes double subscription a no-op, matching the generated control events.</p>
     */
    private void addHandler(int eventIndex, DuiEventHandler handler)
    {
        if (handler == null)
        {
            return;
        }
        eventMap(eventIndex).add(handler);
    }

    /** Detach one handler, both natively and from the managed registry. */
    private void removeHandler(int eventIndex, DuiEventHandler handler)
    {
        if (handler == null)
        {
            return;
        }
        WindowEventHandlerMap[] maps = eventMaps;
        if (maps == null || maps[eventIndex] == null)
        {
            return;
        }
        maps[eventIndex].remove(handler);
    }

    /** The handler map for one event index, allocated on first use. */
    private WindowEventHandlerMap eventMap(int eventIndex)
    {
        WindowEventHandlerMap[] maps = eventMaps;
        if (maps == null)
        {
            maps = new WindowEventHandlerMap[EVENTS.length];
            eventMaps = maps;
        }
        WindowEventHandlerMap map = maps[eventIndex];
        if (map == null)
        {
            map = new WindowEventHandlerMap(eventIndex);
            maps[eventIndex] = map;
        }
        return map;
    }

    /**
     * The native side of one window event: its attach symbol, its handler map, and the
     * attach/detach pair. A window event is not just a registry entry -- the native bridge
     * has to be installed and removed too, which is why this helper exists.
     */
    private final class WindowEventHandlerMap
    {
        private final int eventIndex;
        private Map<DuiEventHandler, Long> handlers;

        private WindowEventHandlerMap(int eventIndex)
        {
            this.eventIndex = eventIndex;
        }

        private EventInfo info()
        {
            return EVENTS[eventIndex];
        }

        private void add(DuiEventHandler handler)
        {
            if (handlers == null)
            {
                handlers = new LinkedHashMap<>();
            }
            if (handlers.containsKey(handler))
            {
                return;
            }

            long callbackId = DuiRuntime.addEventCallback(handler);
            try
            {
                NativeMethods.windowAttachEvent(info().attachSymbol(), handle(), callbackId);
            }
            catch (RuntimeException e)
            {
                DuiRuntime.removeEventCallback(callbackId);
                throw e;
            }
            handlers.put(handler, callbackId);
        }

        private void remove(DuiEventHandler handler)
        {
            if (handlers == null)
            {
                return;
            }
            Long callbackId = handlers.remove(handler);
            if (callbackId == null)
            {
                return;
            }
            try
            {
                NativeMethods.windowDetachEvent(handle(), callbackId);
            }
            catch (DeadObjectException e)
            {
                // Removal is cleanup, so it tolerates a window dui already destroyed: the
                // detach reports a dead object and there is nothing left to detach in that
                // case. The managed registry entry is still dropped below, so a closed
                // window's handlers become unreachable.
            }
            finally
            {
                DuiRuntime.removeEventCallback(callbackId);
            }
        }
    }

    // ---------------------------------------------------------------------
    // The 36 events, each as add/remove-handler methods.
    // ---------------------------------------------------------------------

    /**
     * Raised when the window has been created; {@code wParam()} is 1 for a modal dialog
     * and 0 for a normal window.
     */
    public void addCreateMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_CREATE_MSG, handler);
    }

    /** Remove a {@link #addCreateMsgHandler} handler. */
    public void removeCreateMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_CREATE_MSG, handler);
    }

    /**
     * Raised when the window closes; {@code wParam()} is the exit code (a
     * ui::WindowCloseParam value).
     */
    public void addCloseMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_CLOSE_MSG, handler);
    }

    /** Remove a {@link #addCloseMsgHandler} handler. */
    public void removeCloseMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_CLOSE_MSG, handler);
    }

    /** Raised the first time the window is shown, once the layout is complete. */
    public void addFirstShownHandler(DuiEventHandler handler)
    {
        addHandler(EV_FIRST_SHOWN, handler);
    }

    /** Remove a {@link #addFirstShownHandler} handler. */
    public void removeFirstShownHandler(DuiEventHandler handler)
    {
        removeHandler(EV_FIRST_SHOWN, handler);
    }

    /**
     * Raised when the window's visibility changed; {@code wParam()} is 1 for shown, 0 for
     * hidden.
     */
    public void addShowWindowMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_SHOW_WINDOW_MSG, handler);
    }

    /** Remove a {@link #addShowWindowMsgHandler} handler. */
    public void removeShowWindowMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_SHOW_WINDOW_MSG, handler);
    }

    /** Raised when the window needs repainting. */
    public void addPaintMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_PAINT_MSG, handler);
    }

    /** Remove a {@link #addPaintMsgHandler} handler. */
    public void removePaintMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_PAINT_MSG, handler);
    }

    /** Raised when the window entered full-screen mode. */
    public void addEnterFullscreenMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_ENTER_FULLSCREEN_MSG, handler);
    }

    /** Remove a {@link #addEnterFullscreenMsgHandler} handler. */
    public void removeEnterFullscreenMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_ENTER_FULLSCREEN_MSG, handler);
    }

    /** Raised when the window left full-screen mode. */
    public void addExitFullscreenMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_EXIT_FULLSCREEN_MSG, handler);
    }

    /** Remove a {@link #addExitFullscreenMsgHandler} handler. */
    public void removeExitFullscreenMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_EXIT_FULLSCREEN_MSG, handler);
    }

    /** Raised when the window was maximised. */
    public void addMaximizedMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MAXIMIZED_MSG, handler);
    }

    /** Remove a {@link #addMaximizedMsgHandler} handler. */
    public void removeMaximizedMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MAXIMIZED_MSG, handler);
    }

    /** Raised when the window was minimised. */
    public void addMinimizedMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MINIMIZED_MSG, handler);
    }

    /** Remove a {@link #addMinimizedMsgHandler} handler. */
    public void removeMinimizedMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MINIMIZED_MSG, handler);
    }

    /** Raised when the window was restored from minimised or maximised state. */
    public void addRestoredMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_RESTORED_MSG, handler);
    }

    /** Remove a {@link #addRestoredMsgHandler} handler. */
    public void removeRestoredMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_RESTORED_MSG, handler);
    }

    /** Raised when the window's position or size changed. */
    public void addPosChangedMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_POS_CHANGED_MSG, handler);
    }

    /** Remove a {@link #addPosChangedMsgHandler} handler. */
    public void removePosChangedMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_POS_CHANGED_MSG, handler);
    }

    /**
     * Raised when the window was resized; {@code wParam()} is a ui::WindowSizeType value.
     */
    public void addSizeMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_SIZE_MSG, handler);
    }

    /** Remove a {@link #addSizeMsgHandler} handler. */
    public void removeSizeMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_SIZE_MSG, handler);
    }

    /** Raised when the window was moved. */
    public void addMoveMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MOVE_MSG, handler);
    }

    /** Remove a {@link #addMoveMsgHandler} handler. */
    public void removeMoveMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MOVE_MSG, handler);
    }

    /** Raised when the window gained keyboard focus. */
    public void addSetFocusMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_SET_FOCUS_MSG, handler);
    }

    /** Remove a {@link #addSetFocusMsgHandler} handler. */
    public void removeSetFocusMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_SET_FOCUS_MSG, handler);
    }

    /** Raised when the window lost keyboard focus. */
    public void addKillFocusMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_KILL_FOCUS_MSG, handler);
    }

    /** Remove a {@link #addKillFocusMsgHandler} handler. */
    public void removeKillFocusMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_KILL_FOCUS_MSG, handler);
    }

    /**
     * Raised so a handler can choose the mouse cursor ({@code wParam()}/{@code lParam()}
     * carry the position on the relevant platforms).
     */
    public void addSetCursorMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_SET_CURSOR_MSG, handler);
    }

    /** Remove a {@link #addSetCursorMsgHandler} handler. */
    public void removeSetCursorMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_SET_CURSOR_MSG, handler);
    }

    /**
     * Raised when a key was pressed; {@code virtualKeyCode()} and {@code modifierKey()} are
     * filled in.
     */
    public void addKeyDownMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_KEY_DOWN_MSG, handler);
    }

    /** Remove a {@link #addKeyDownMsgHandler} handler. */
    public void removeKeyDownMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_KEY_DOWN_MSG, handler);
    }

    /**
     * Raised when a key was released; {@code virtualKeyCode()} and {@code modifierKey()}
     * are filled in.
     */
    public void addKeyUpMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_KEY_UP_MSG, handler);
    }

    /** Remove a {@link #addKeyUpMsgHandler} handler. */
    public void removeKeyUpMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_KEY_UP_MSG, handler);
    }

    /**
     * Raised when the mouse wheel turned; {@code mouseX()}/{@code mouseY()} and
     * {@code eventData()} (the wheel delta) are filled in.
     */
    public void addMouseWheelMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MOUSE_WHEEL_MSG, handler);
    }

    /** Remove a {@link #addMouseWheelMsgHandler} handler. */
    public void removeMouseWheelMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MOUSE_WHEEL_MSG, handler);
    }

    /** Raised when the mouse moved over the window. */
    public void addMouseMoveMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MOUSE_MOVE_MSG, handler);
    }

    /** Remove a {@link #addMouseMoveMsgHandler} handler. */
    public void removeMouseMoveMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MOUSE_MOVE_MSG, handler);
    }

    /** Raised when the mouse hovered over the window. */
    public void addMouseHoverMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MOUSE_HOVER_MSG, handler);
    }

    /** Remove a {@link #addMouseHoverMsgHandler} handler. */
    public void removeMouseHoverMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MOUSE_HOVER_MSG, handler);
    }

    /** Raised when the mouse left the window. */
    public void addMouseLeaveMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_MOUSE_LEAVE_MSG, handler);
    }

    /** Remove a {@link #addMouseLeaveMsgHandler} handler. */
    public void removeMouseLeaveMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_MOUSE_LEAVE_MSG, handler);
    }

    /** Raised when the left mouse button was pressed. */
    public void addLButtonDownMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_L_BUTTON_DOWN_MSG, handler);
    }

    /** Remove a {@link #addLButtonDownMsgHandler} handler. */
    public void removeLButtonDownMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_L_BUTTON_DOWN_MSG, handler);
    }

    /** Raised when the left mouse button was released. */
    public void addLButtonUpMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_L_BUTTON_UP_MSG, handler);
    }

    /** Remove a {@link #addLButtonUpMsgHandler} handler. */
    public void removeLButtonUpMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_L_BUTTON_UP_MSG, handler);
    }

    /** Raised when the left mouse button was double-clicked. */
    public void addLButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_L_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Remove a {@link #addLButtonDoubleClickMsgHandler} handler. */
    public void removeLButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_L_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Raised when the right mouse button was pressed. */
    public void addRButtonDownMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_R_BUTTON_DOWN_MSG, handler);
    }

    /** Remove a {@link #addRButtonDownMsgHandler} handler. */
    public void removeRButtonDownMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_R_BUTTON_DOWN_MSG, handler);
    }

    /** Raised when the right mouse button was released. */
    public void addRButtonUpMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_R_BUTTON_UP_MSG, handler);
    }

    /** Remove a {@link #addRButtonUpMsgHandler} handler. */
    public void removeRButtonUpMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_R_BUTTON_UP_MSG, handler);
    }

    /** Raised when the right mouse button was double-clicked. */
    public void addRButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_R_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Remove a {@link #addRButtonDoubleClickMsgHandler} handler. */
    public void removeRButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_R_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Raised when the middle mouse button was pressed. */
    public void addMButtonDownMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_M_BUTTON_DOWN_MSG, handler);
    }

    /** Remove a {@link #addMButtonDownMsgHandler} handler. */
    public void removeMButtonDownMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_M_BUTTON_DOWN_MSG, handler);
    }

    /** Raised when the middle mouse button was released. */
    public void addMButtonUpMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_M_BUTTON_UP_MSG, handler);
    }

    /** Remove a {@link #addMButtonUpMsgHandler} handler. */
    public void removeMButtonUpMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_M_BUTTON_UP_MSG, handler);
    }

    /** Raised when the middle mouse button was double-clicked. */
    public void addMButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_M_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Remove a {@link #addMButtonDoubleClickMsgHandler} handler. */
    public void removeMButtonDoubleClickMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_M_BUTTON_DBL_CLICK_MSG, handler);
    }

    /** Raised when the window lost the mouse capture. */
    public void addCaptureChangedMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_CAPTURE_CHANGED_MSG, handler);
    }

    /** Remove a {@link #addCaptureChangedMsgHandler} handler. */
    public void removeCaptureChangedMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_CAPTURE_CHANGED_MSG, handler);
    }

    /** Raised when a drag-and-drop operation entered the window. */
    public void addDropEnterMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_DROP_ENTER_MSG, handler);
    }

    /** Remove a {@link #addDropEnterMsgHandler} handler. */
    public void removeDropEnterMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_DROP_ENTER_MSG, handler);
    }

    /** Raised while a drag-and-drop operation hovers over the window. */
    public void addDropOverMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_DROP_OVER_MSG, handler);
    }

    /** Remove a {@link #addDropOverMsgHandler} handler. */
    public void removeDropOverMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_DROP_OVER_MSG, handler);
    }

    /**
     * Raised when data was dropped on the window; {@code wParam()}/{@code lParam()} point
     * at the platform's drop data.
     */
    public void addDropMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_DROP_MSG, handler);
    }

    /** Remove a {@link #addDropMsgHandler} handler. */
    public void removeDropMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_DROP_MSG, handler);
    }

    /** Raised when a drag-and-drop operation left the window. */
    public void addDropLeaveMsgHandler(DuiEventHandler handler)
    {
        addHandler(EV_DROP_LEAVE_MSG, handler);
    }

    /** Remove a {@link #addDropLeaveMsgHandler} handler. */
    public void removeDropLeaveMsgHandler(DuiEventHandler handler)
    {
        removeHandler(EV_DROP_LEAVE_MSG, handler);
    }
}
