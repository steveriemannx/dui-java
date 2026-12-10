package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The hand-written FFM bindings for the core of the C ABI ({@code abi.h}).
 *
 * <p>Each method is a semantic wrapper over one {@code dui_java_*} export: it allocates the
 * out-parameters it needs, checks the returned status through {@link NativeCall#check}, and
 * returns the values the caller wants. The generated bindings do this inline (they cannot
 * know every combination of parameters), but the hand-written core is small enough that
 * one method per operation keeps the calling code readable.
 *
 * <p>Layouts, menus, media, managers and utilities live in their own classes
 * ({@code NativeLayouts}, {@code NativeMenus}, {@code NativeMedia}, {@code NativeManagers},
 * {@code NativeUtils}) so this file stays the core contract.
 */
final class NativeMethods {
    private NativeMethods() {
    }

    // ---------------------------------------------------------------------
    // Descriptors
    // ---------------------------------------------------------------------
    private static final FunctionDescriptor FD_VOID = FunctionDescriptor.ofVoid();
    private static final FunctionDescriptor FD_INT = FunctionDescriptor.of(ValueLayout.JAVA_INT);
    private static final FunctionDescriptor FD_INT_ADDR = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
    private static final FunctionDescriptor FD_INT_ADDR2 = FunctionDescriptor.of(
            ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);

    // ---------------------------------------------------------------------
    // Diagnostics and memory
    // ---------------------------------------------------------------------

    private static final MethodHandle SET_EVENT_HANDLER = NativeLibrary.handle(
            "dui_java_set_event_handler", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    private static final MethodHandle SET_TASK_HANDLER = NativeLibrary.handle(
            "dui_java_set_task_handler", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    private static final MethodHandle SET_TRAY_HANDLER = NativeLibrary.handle(
            "dui_java_set_tray_icon_handler", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));
    private static final MethodHandle STRING_DUP = NativeLibrary.handle(
            "dui_java_string_dup", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle STRING_ARRAY_FREE = NativeLibrary.handle(
            "dui_java_string_array_free", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle OBJECT_ALIVE = NativeLibrary.handle(
            "dui_java_object_alive", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle OBJECT_KIND = NativeLibrary.handle(
            "dui_java_object_kind", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle EVENT_TYPE_NAME = NativeLibrary.handle(
            "dui_java_event_type_name", FunctionDescriptor.of(ValueLayout.ADDRESS, ValueLayout.JAVA_INT));
    private static final MethodHandle VALUE_SIZE = NativeLibrary.handle(
            "dui_java_value_size", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle VALUE_ROUNDTRIP = NativeLibrary.handle(
            "dui_java_value_roundtrip", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOWS = NativeLibrary.handle(
            "dui_java_windows", FD_INT_ADDR2);

    static void setEventHandler(MemorySegment handler) {
        NativeLibrary.callVoid(SET_EVENT_HANDLER, handler);
    }

    static void setTaskHandler(MemorySegment handler) {
        NativeLibrary.callVoid(SET_TASK_HANDLER, handler);
    }

    static void setTrayIconHandler(MemorySegment handler) {
        NativeLibrary.callVoid(SET_TRAY_HANDLER, handler);
    }

    /** Copy a UTF-8 string into shim-owned memory (used by callbacks that return strings). */
    static MemorySegment stringDup(String text) {
        try (Arena arena = Arena.ofConfined()) {
            return NativeLibrary.callSegment(STRING_DUP, NativeLibrary.utf8OrNull(arena, text));
        }
    }

    static void freeStringArray(MemorySegment array, int count) {
        NativeLibrary.callVoid(STRING_ARRAY_FREE, array, count);
    }

    /** Whether the object named by the handle is still alive. */
    static boolean objectAlive(long handle, int kind) {
        return NativeLibrary.callInt(OBJECT_ALIVE, handle, kind) != 0;
    }

    /** The kind recorded for a handle, or -1 when the handle is unknown. */
    static int objectKind(long handle) {
        return NativeLibrary.callInt(OBJECT_KIND, handle);
    }

    /** The display name for a {@code ui::EventType} value, e.g. {@code kEventClick}. */
    static String eventTypeName(int eventType) {
        return NativeCall.takeStringOrEmpty(NativeLibrary.callSegment(EVENT_TYPE_NAME, eventType));
    }

    /** The ABI size of one value struct, or -1 when the type id is unknown. */
    static int valueSize(int valueType) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            int status = NativeLibrary.callInt(VALUE_SIZE, valueType, out);
            if (status != NativeAbi.OK) {
                return -1;
            }
            return out.get(ValueLayout.JAVA_INT, 0);
        }
    }

    /** Marshal a value blob to its dui class and back; true when the values came back equal. */
    static boolean valueRoundtrip(int valueType, MemorySegment in, int inSize,
                                  MemorySegment out, int outSize) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment ok = arena.allocate(ValueLayout.JAVA_INT);
            int status = NativeLibrary.callInt(VALUE_ROUNDTRIP,
                    valueType, in, inSize, out, outSize, ok);
            NativeCall.check(status);
            return ok.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    // ---------------------------------------------------------------------
    // Application lifetime
    // ---------------------------------------------------------------------

    private static final MethodHandle STARTUP = NativeLibrary.handle(
            "dui_java_startup", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle RUN = NativeLibrary.handle("dui_java_run", FD_INT);
    private static final MethodHandle QUIT = NativeLibrary.handle("dui_java_quit", FD_INT);
    private static final MethodHandle SHUTDOWN = NativeLibrary.handle("dui_java_shutdown", FD_INT);
    private static final MethodHandle IS_UI_THREAD = NativeLibrary.handle("dui_java_is_ui_thread", FD_INT_ADDR);
    private static final MethodHandle PLATFORM_STRING = NativeLibrary.handle(
            "dui_java_platform_string", FunctionDescriptor.of(ValueLayout.ADDRESS));
    private static final MethodHandle SET_TIMER = NativeLibrary.handle(
            "dui_java_set_timer", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle KILL_TIMER = NativeLibrary.handle(
            "dui_java_kill_timer", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle POST_TO_UI = NativeLibrary.handle(
            "dui_java_post_to_ui", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));

    static void startup(String resourceDir) {
        String directory = Path.of(resourceDir).toAbsolutePath().normalize().toString();
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(STARTUP, arena.allocateFrom(directory)));
        }
    }

    static void run() {
        NativeCall.check(NativeLibrary.callInt(RUN));
    }

    static void quit() {
        NativeCall.check(NativeLibrary.callInt(QUIT));
    }

    static void shutdown() {
        NativeCall.check(NativeLibrary.callInt(SHUTDOWN));
    }

    static boolean isUiThread() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(IS_UI_THREAD, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    /** The backend this shim was built for ("macos", "linux-x11", ...). Never freed. */
    static String platformString() {
        return NativeLibrary.utf8(NativeLibrary.callSegment(PLATFORM_STRING));
    }

    /** Start a timer; the callback id is dispatched through the task handler. */
    static long setTimer(long callbackId, int intervalMs, boolean repeat, long owner, int ownerKind) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            int status = NativeLibrary.callInt(SET_TIMER, callbackId, intervalMs, repeat ? -1 : 1,
                    owner, ownerKind, out);
            NativeCall.check(status);
            return out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    static void killTimer(long timerId) {
        NativeCall.check(NativeLibrary.callInt(KILL_TIMER, timerId));
    }

    static void postToUi(long callbackId) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(POST_TO_UI, callbackId, out));
        }
    }

    // ---------------------------------------------------------------------
    // Windows
    // ---------------------------------------------------------------------

    private static final MethodHandle MANAGED_WINDOW_CREATE = NativeLibrary.handle(
            "dui_java_managed_window_create", FD_INT_ADDR2);
    private static final MethodHandle WINDOW_CREATE_WND = NativeLibrary.handle(
            "dui_java_window_create_wnd", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SHOW = NativeLibrary.handle(
            "dui_java_window_show", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SHOW_COMMAND = NativeLibrary.handle(
            "dui_java_window_show_command", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SET_SHOW_CAPTION_TITLE = NativeLibrary.handle(
            "dui_java_window_set_show_caption_title", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_LAYERED = NativeLibrary.handle(
            "dui_java_window_set_layered_window", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SET_LAYERED_ALPHA = NativeLibrary.handle(
            "dui_java_window_set_layered_window_alpha", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_SIZE_BOX = NativeLibrary.handle(
            "dui_java_window_set_size_box", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, NativeAbi.RECT, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_CAPTION_RECT = NativeLibrary.handle(
            "dui_java_window_set_caption_rect", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, NativeAbi.RECT, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_WINDOW_ICON = NativeLibrary.handle(
            "dui_java_window_set_window_icon", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SET_SHADOW_ATTACHED = NativeLibrary.handle(
            "dui_java_window_set_shadow_attached", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_SHADOW_TYPE = NativeLibrary.handle(
            "dui_java_window_set_shadow_type", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_ENABLE_SHADOW_SNAP = NativeLibrary.handle(
            "dui_java_window_set_enable_shadow_snap", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_SHADOW_BORDER_SIZE = NativeLibrary.handle(
            "dui_java_window_set_shadow_border_size", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_CENTER = NativeLibrary.handle(
            "dui_java_window_center", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle WINDOW_CLIENT_TO_SCREEN = NativeLibrary.handle(
            "dui_java_window_client_to_screen", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, NativeAbi.POINT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SCREEN_TO_CLIENT = NativeLibrary.handle(
            "dui_java_window_screen_to_client", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, NativeAbi.POINT, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_POST_QUIT_WHEN_CLOSED = NativeLibrary.handle(
            "dui_java_window_post_quit_msg_when_closed", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_INVALIDATE_ALL = NativeLibrary.handle(
            "dui_java_window_invalidate_all", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle WINDOW_UPDATE = NativeLibrary.handle(
            "dui_java_window_update", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle WINDOW_SET_SIZE = NativeLibrary.handle(
            "dui_java_window_set_size", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_SET_TEXT = NativeLibrary.handle(
            "dui_java_window_set_text", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_CLOSE = NativeLibrary.handle(
            "dui_java_window_close", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT));
    private static final MethodHandle WINDOW_FIND_CONTROL = NativeLibrary.handle(
            "dui_java_window_find_control", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_ATTACH_BOX = NativeLibrary.handle(
            "dui_java_window_attach_box", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_MANAGED_TOKEN = NativeLibrary.handle(
            "dui_java_window_managed_token", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle WINDOW_SET_MANAGED_TOKEN = NativeLibrary.handle(
            "dui_java_window_set_managed_token", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
    private static final MethodHandle WINDOW_DETACH_EVENT = NativeLibrary.handle(
            "dui_java_window_detach_event", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));

    /** Create a window whose virtuals dispatch into the Java callbacks struct. */
    static long managedWindowCreate(MemorySegment callbacks) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(MANAGED_WINDOW_CREATE, callbacks, out));
            return out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    static boolean windowCreateWnd(long window, String title, boolean center, int width, int height) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            MemorySegment titleSegment = NativeLibrary.utf8OrNull(call, title);
            NativeCall.check(NativeLibrary.callInt(WINDOW_CREATE_WND, window, titleSegment,
                    center ? 1 : 0, width, height, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static boolean windowShow(long window) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_SHOW, window, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static boolean windowShowCommand(long window, int showCommand) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_SHOW_COMMAND, window, showCommand, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static void windowSetShowCaptionTitle(long window, boolean show) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SHOW_CAPTION_TITLE, window, show ? 1 : 0));
    }

    static boolean windowSetLayeredWindow(long window, boolean layered, boolean redraw) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_SET_LAYERED, window,
                    layered ? 1 : 0, redraw ? 1 : 0, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static void windowSetLayeredWindowAlpha(long window, int alpha) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_LAYERED_ALPHA, window, alpha));
    }

    static void windowSetSizeBox(long window, UiRect sizeBox, boolean needDpiScale) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SIZE_BOX, window,
                    NativeAbi.writeUiRect(arena, sizeBox), needDpiScale ? 1 : 0));
        }
    }

    static void windowSetCaptionRect(long window, UiRect captionRect, boolean needDpiScale) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(WINDOW_SET_CAPTION_RECT, window,
                    NativeAbi.writeUiRect(arena, captionRect), needDpiScale ? 1 : 0));
        }
    }

    static boolean windowSetWindowIcon(long window, String iconPath) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_SET_WINDOW_ICON, window,
                    NativeLibrary.utf8OrNull(call, iconPath), out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static void windowSetShadowAttached(long window, boolean attached) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SHADOW_ATTACHED, window, attached ? 1 : 0));
    }

    static void windowSetShadowType(long window, int shadowType) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SHADOW_TYPE, window, shadowType));
    }

    static void windowSetEnableShadowSnap(long window, boolean enable) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_ENABLE_SHADOW_SNAP, window, enable ? 1 : 0));
    }

    static void windowSetShadowBorderSize(long window, int size) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SHADOW_BORDER_SIZE, window, size));
    }

    static void windowCenter(long window) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_CENTER, window));
    }

    static UiPoint windowClientToScreen(long window, UiPoint point) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(NativeAbi.POINT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_CLIENT_TO_SCREEN, window,
                    NativeAbi.writeUiPoint(call, point), out));
            return NativeAbi.readUiPoint(out);
        }
    }

    static UiPoint windowScreenToClient(long window, UiPoint point) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(NativeAbi.POINT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_SCREEN_TO_CLIENT, window,
                    NativeAbi.writeUiPoint(call, point), out));
            return NativeAbi.readUiPoint(out);
        }
    }

    static void windowPostQuitMsgWhenClosed(long window, boolean enabled) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_POST_QUIT_WHEN_CLOSED, window, enabled ? 1 : 0));
    }

    static void windowInvalidateAll(long window) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_INVALIDATE_ALL, window));
    }

    static void windowUpdate(long window) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_UPDATE, window));
    }

    static void windowSetSize(long window, int width, int height) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_SIZE, window, width, height));
    }

    static void windowSetText(long window, String text) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(WINDOW_SET_TEXT, window,
                    NativeLibrary.utf8OrNull(arena, text)));
        }
    }

    static void windowClose(long window, int returnValue) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_CLOSE, window, returnValue));
    }

    /** Find a control by its name attribute; 0 when there is no match. */
    static long windowFindControl(long window, String name) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(WINDOW_FIND_CONTROL, window,
                    NativeLibrary.utf8OrNull(call, name), out));
            return out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    static boolean windowAttachBox(long window, long boxHandle) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOW_ATTACH_BOX, window, boxHandle, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    /** The managed identity token registered for a window, or 0. */
    static long windowManagedToken(long window) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(WINDOW_MANAGED_TOKEN, window, out));
            return out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    /** Bind the managed identity token to a window (the C# {@code GCHandle} analogue). */
    static void windowSetManagedToken(long window, long token) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_SET_MANAGED_TOKEN, window, token));
    }

    private static final Map<String, MethodHandle> WINDOW_ATTACHES = new ConcurrentHashMap<>();

    /** Attach a window-event bridge by its full export symbol. */
    static void windowAttachEvent(String attachSymbol, long window, long callbackId) {
        MethodHandle handle = WINDOW_ATTACHES.computeIfAbsent(attachSymbol, symbol ->
                NativeLibrary.handle(symbol, FunctionDescriptor.of(ValueLayout.JAVA_INT,
                        ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG)));
        NativeCall.check(NativeLibrary.callInt(handle, window, callbackId));
    }

    /** Remove every window-event bridge carrying this callback id. */
    static void windowDetachEvent(long window, long callbackId) {
        NativeCall.check(NativeLibrary.callInt(WINDOW_DETACH_EVENT, window, callbackId));
    }

    // ---------------------------------------------------------------------
    // Controls
    // ---------------------------------------------------------------------

    private static final MethodHandle CONTROL_CREATE_BY_NAME = NativeLibrary.handle(
            "dui_java_control_create_by_name", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_TYPE = NativeLibrary.handle(
            "dui_java_control_type", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_NAME = NativeLibrary.handle(
            "dui_java_control_name", FunctionDescriptor.of(
                    ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_SET_NAME = NativeLibrary.handle(
            "dui_java_control_set_name", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_SET_ATTRIBUTE = NativeLibrary.handle(
            "dui_java_control_set_attribute", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.ADDRESS));
    private static final MethodHandle BOX_ADD_ITEM = NativeLibrary.handle(
            "dui_java_box_add_item", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle BOX_REMOVE_ITEM = NativeLibrary.handle(
            "dui_java_box_remove_item", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle BOX_REMOVE_ALL_ITEMS = NativeLibrary.handle(
            "dui_java_box_remove_all_items", FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG));
    private static final MethodHandle BOX_ITEM_COUNT = NativeLibrary.handle(
            "dui_java_box_item_count", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_ATTACH_CLICK = NativeLibrary.handle(
            "dui_java_control_attach_click", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));
    private static final MethodHandle CONTROL_ATTACH_EVENT = NativeLibrary.handle(
            "dui_java_control_attach_event", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS, ValueLayout.JAVA_LONG));
    private static final MethodHandle CONTROL_SEND_EVENT = NativeLibrary.handle(
            "dui_java_control_send_event", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.ADDRESS));
    private static final MethodHandle CONTROL_DETACH_EVENT = NativeLibrary.handle(
            "dui_java_control_detach_event", FunctionDescriptor.of(ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_LONG, ValueLayout.JAVA_LONG));

    /** Create a control by its dui class name against a window or a control parent. */
    static long controlCreateByName(long parent, int parentKind, String className) {
        try (Arena arena = Arena.ofConfined(); Arena call = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(CONTROL_CREATE_BY_NAME, parent, parentKind,
                    NativeLibrary.utf8OrNull(call, className), out));
            return out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    static String controlType(long control) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
            NativeCall.check(NativeLibrary.callInt(CONTROL_TYPE, control, out));
            return NativeCall.takeStringOrEmpty(out.get(ValueLayout.ADDRESS, 0));
        }
    }

    static String controlName(long control) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.ADDRESS);
            NativeCall.check(NativeLibrary.callInt(CONTROL_NAME, control, out));
            return NativeCall.takeStringOrEmpty(out.get(ValueLayout.ADDRESS, 0));
        }
    }

    static void controlSetName(long control, String name) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(CONTROL_SET_NAME, control,
                    NativeLibrary.utf8OrNull(arena, name)));
        }
    }

    static void controlSetAttribute(long control, String name, String value) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(CONTROL_SET_ATTRIBUTE, control,
                    NativeLibrary.utf8OrNull(arena, name), NativeLibrary.utf8OrNull(arena, value)));
        }
    }

    static boolean boxAddItem(long box, long item) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(BOX_ADD_ITEM, box, item, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static boolean boxRemoveItem(long box, long item) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(BOX_REMOVE_ITEM, box, item, out));
            return out.get(ValueLayout.JAVA_INT, 0) != 0;
        }
    }

    static void boxRemoveAllItems(long box) {
        NativeCall.check(NativeLibrary.callInt(BOX_REMOVE_ALL_ITEMS, box));
    }

    static int boxItemCount(long box) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(ValueLayout.JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(BOX_ITEM_COUNT, box, out));
            return (int) out.get(ValueLayout.JAVA_LONG, 0);
        }
    }

    static void controlAttachClick(long control, long callbackId) {
        NativeCall.check(NativeLibrary.callInt(CONTROL_ATTACH_CLICK, control, callbackId));
    }

    static void controlAttachEvent(long control, String eventName, long callbackId) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(CONTROL_ATTACH_EVENT, control,
                    NativeLibrary.utf8OrNull(arena, eventName), callbackId));
        }
    }

    static void controlSendEvent(long control, String eventName) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(CONTROL_SEND_EVENT, control,
                    NativeLibrary.utf8OrNull(arena, eventName)));
        }
    }

    static void controlDetachEvent(long control, long callbackId) {
        NativeCall.check(NativeLibrary.callInt(CONTROL_DETACH_EVENT, control, callbackId));
    }

    // ---------------------------------------------------------------------
    // Open windows (the manager lives in abi_media.h but the runtime needs it)
    // ---------------------------------------------------------------------

    /** Every open window handle, in dui's order. */
    static long[] windows() {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment handles = arena.allocate(ValueLayout.ADDRESS);
            MemorySegment count = arena.allocate(ValueLayout.JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(WINDOWS, handles, count));
            MemorySegment pointer = handles.get(ValueLayout.ADDRESS, 0);
            int length = count.get(ValueLayout.JAVA_INT, 0);
            if (NativeLibrary.isNull(pointer) || length <= 0) {
                if (!NativeLibrary.isNull(pointer)) {
                    NativeCall.free(pointer);
                }
                return new long[0];
            }
            try {
                MemorySegment array = pointer.reinterpret((long) length * ValueLayout.JAVA_LONG.byteSize());
                long[] result = new long[length];
                for (int index = 0; index < length; index++) {
                    result[index] = array.get(ValueLayout.JAVA_LONG, (long) index * ValueLayout.JAVA_LONG.byteSize());
                }
                return result;
            } finally {
                NativeCall.free(pointer);
            }
        }
    }
}
