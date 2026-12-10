package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_FLOAT;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hand-written FFM bindings for the image and tray-icon half of {@code abi_media.h}:
 * {@code dui_java_decode_image_*}, {@code dui_java_bitmap_*} and
 * {@code dui_java_tray_icon_*}.
 *
 * <p>Both handle classes here are <em>shim-owned boxes</em>: the shim holds the dui object
 * behind a keep-alive the liveness table watches, so a released handle reports
 * {@code ERR_DEAD} instead of being dereferenced. A bitmap and a tray icon are therefore
 * the two objects Java really owns -- {@link IBitmap#close()} and
 * {@link TrayIcon#close()} are the only release paths.
 *
 * <p>Decoding and the pure bitmap accessors are safe from any thread (they still need
 * {@code DuiRuntime.startup()}); everything touching a window, the clipboard, a dialog or
 * the tray is UI-thread-only.
 */
final class NativeMedia {

    private NativeMedia() {
    }

    // ---- images -----------------------------------------------------------

    private static final MethodHandle M_DECODE_IMAGE_PATH =
        NativeLibrary.handle("dui_java_decode_image_path",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_FLOAT, ADDRESS));

    private static final MethodHandle M_DECODE_IMAGE_DATA =
        NativeLibrary.handle("dui_java_decode_image_data",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, JAVA_FLOAT, ADDRESS));

    private static final MethodHandle M_DECODE_IMAGE_FILE =
        NativeLibrary.handle("dui_java_decode_image_file",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));

    private static final MethodHandle M_DECODE_IMAGE_MEMORY =
        NativeLibrary.handle("dui_java_decode_image_memory",
            FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS));

    private static final MethodHandle M_BITMAP_WIDTH =
        NativeLibrary.handle("dui_java_bitmap_width",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BITMAP_HEIGHT =
        NativeLibrary.handle("dui_java_bitmap_height",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BITMAP_SIZE =
        NativeLibrary.handle("dui_java_bitmap_size",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BITMAP_PIXELS =
        NativeLibrary.handle("dui_java_bitmap_pixels",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS));

    private static final MethodHandle M_BITMAP_CLONE =
        NativeLibrary.handle("dui_java_bitmap_clone",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BITMAP_RELEASE =
        NativeLibrary.handle("dui_java_bitmap_release",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_BITMAP_FREE =
        NativeLibrary.handle("dui_java_bitmap_free",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    // ---- tray icon --------------------------------------------------------

    private static final MethodHandle M_TRAY_ICON_CREATE =
        NativeLibrary.handle("dui_java_tray_icon_create",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_TRAY_ICON_SET_ICON =
        NativeLibrary.handle("dui_java_tray_icon_set_icon",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS, ADDRESS));

    private static final MethodHandle M_TRAY_ICON_SET_TOOLTIP =
        NativeLibrary.handle("dui_java_tray_icon_set_tooltip",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_TRAY_ICON_SHOW_BALLOON =
        NativeLibrary.handle("dui_java_tray_icon_show_balloon",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS, JAVA_INT));

    private static final MethodHandle M_TRAY_ICON_SHOW =
        NativeLibrary.handle("dui_java_tray_icon_show",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_TRAY_ICON_HIDE =
        NativeLibrary.handle("dui_java_tray_icon_hide",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_TRAY_ICON_IS_VISIBLE =
        NativeLibrary.handle("dui_java_tray_icon_is_visible",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_TRAY_ICON_REMOVE =
        NativeLibrary.handle("dui_java_tray_icon_remove",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_TRAY_ICON_DESTROY =
        NativeLibrary.handle("dui_java_tray_icon_destroy",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_TRAY_ICON_SET_MESSAGE_CALLBACK =
        NativeLibrary.handle("dui_java_tray_icon_set_message_callback",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG));

    // ---- image decoding ---------------------------------------------------

    /**
     * Decode an image file into a new bitmap handle.
     *
     * <p>dui picks the decoder from the file header, so the format follows from the
     * content rather than the extension. A relative path is resolved against dui's
     * resource root.
     */
    static long decodeImagePath(String path, float scale) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_DECODE_IMAGE_PATH,
                NativeLibrary.utf8OrNull(arena, path), scale, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Decode an image file at its natural size (scale 1.0). */
    static long decodeImageFile(String path) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_DECODE_IMAGE_FILE,
                NativeLibrary.utf8OrNull(arena, path), out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Decode an encoded image from memory into a new bitmap handle.
     *
     * <p>The bytes are copied into a native segment for the duration of the call only: the
     * shim copies them again into dui's decode parameter, because dui keeps the buffer
     * rather than copying it.
     */
    static long decodeImageData(byte[] data, float scale) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("the image data is empty");
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(data.length);
            MemorySegment.copy(data, 0, input, JAVA_BYTE, 0, data.length);
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_DECODE_IMAGE_DATA, input, data.length,
                scale, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Decode an encoded image from memory at its natural size (scale 1.0). */
    static long decodeImageMemory(byte[] data) {
        if (data == null || data.length == 0) {
            throw new IllegalArgumentException("the image data is empty");
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(data.length);
            MemorySegment.copy(data, 0, input, JAVA_BYTE, 0, data.length);
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_DECODE_IMAGE_MEMORY, input, data.length,
                out));
            return out.get(JAVA_LONG, 0);
        }
    }

    // ---- bitmap accessors -------------------------------------------------

    /** The bitmap's width in pixels. */
    static int bitmapWidth(long bitmap) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_BITMAP_WIDTH, bitmap, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** The bitmap's height in pixels. */
    static int bitmapHeight(long bitmap) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_BITMAP_HEIGHT, bitmap, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Read the bitmap's size into the caller's {@code DuiJavaUiSize} out-parameter. */
    static void bitmapSize(long bitmap, MemorySegment outSize) {
        NativeCall.check(NativeLibrary.callInt(M_BITMAP_SIZE, bitmap, outSize));
    }

    /**
     * A copy of the pixel data: {@code width * height * 4} bytes in the platform's native
     * channel order and with premultiplied alpha.
     *
     * <p>The bitmap is locked, copied and unlocked inside the call, so the renderer is
     * never left waiting on the lock. The shim's malloc'd copy is handed straight back
     * here -- the pixels are exposed as a copy, never as a live pointer.
     */
    static byte[] bitmapPixels(long bitmap) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment outPixels = arena.allocate(ADDRESS);
            MemorySegment outLength = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_BITMAP_PIXELS, bitmap, outPixels,
                outLength));

            MemorySegment pointer = outPixels.get(ADDRESS, 0);
            long length = outLength.get(JAVA_LONG, 0);
            if (pointer.address() == 0 || length == 0) {
                throw new DuiException("dui: the bitmap has no pixel data");
            }
            if (length > Integer.MAX_VALUE) {
                // Not reachable for any sane bitmap; refuse rather than truncate.
                NativeCall.free(pointer);
                throw new DuiException(
                    "dui: the bitmap is too large to copy (" + length + " bytes)");
            }

            try {
                byte[] pixels = new byte[(int) length];
                MemorySegment.copy(pointer.reinterpret(length), JAVA_BYTE, 0, pixels, 0,
                    pixels.length);
                return pixels;
            } finally {
                // The shim allocated this copy with malloc; hand it back.
                NativeCall.free(pointer);
            }
        }
    }

    /** An independent copy of the bitmap, owned by the caller. */
    static long bitmapClone(long bitmap) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_BITMAP_CLONE, bitmap, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Release a bitmap handle. The handle is dead afterwards.
     *
     * @return the native status; {@link IBitmap#close()} deliberately ignores it, because
     *     there is nothing useful to do about releasing an already-released bitmap.
     */
    static int bitmapRelease(long bitmap) {
        return NativeLibrary.callInt(M_BITMAP_RELEASE, bitmap);
    }

    /** {@code dui_java_bitmap_free}: the ABI alias of {@code bitmap_release}. */
    static int bitmapFree(long bitmap) {
        return NativeLibrary.callInt(M_BITMAP_FREE, bitmap);
    }

    // ---- tray icon --------------------------------------------------------

    /** Create a tray icon owned by {@code window}; the caller owns the handle. */
    static long trayIconCreate(long window, String iconPath, String tooltip) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_CREATE, window,
                NativeLibrary.utf8OrNull(arena, iconPath),
                NativeLibrary.utf8OrNull(arena, tooltip), out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Replace the icon image; {@code window} resolves the path against its resources. */
    static boolean trayIconSetIcon(long icon, long window, String iconPath) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_SET_ICON, icon, window,
                NativeLibrary.utf8OrNull(arena, iconPath), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Change the tooltip text. */
    static void trayIconSetTooltip(long icon, String tooltip) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_SET_TOOLTIP, icon,
                NativeLibrary.utf8OrNull(arena, tooltip)));
        }
    }

    /** Show a balloon notification next to the icon, for {@code timeoutMs} (0 = default). */
    static void trayIconShowBalloon(long icon, String title, String content, int timeoutMs) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_SHOW_BALLOON, icon,
                NativeLibrary.utf8OrNull(arena, title),
                NativeLibrary.utf8OrNull(arena, content), timeoutMs));
        }
    }

    /** Show a hidden icon. */
    static void trayIconShow(long icon) {
        NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_SHOW, icon));
    }

    /** Hide the icon without destroying it. */
    static void trayIconHide(long icon) {
        NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_HIDE, icon));
    }

    /** Whether the icon is currently visible. */
    static boolean trayIconIsVisible(long icon) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_IS_VISIBLE, icon, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove the icon from the system tray (it stays callable until destroyed). */
    static void trayIconRemove(long icon) {
        NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_REMOVE, icon));
    }

    /**
     * Destroy a tray icon: remove it from the tray and delete the shim box. Terminal.
     *
     * @return the native status; {@link TrayIcon#close()} deliberately ignores it, because
     *     a destroyed tray icon is the only release path and a failure has nothing to
     *     retry.
     */
    static int trayIconDestroy(long icon) {
        return NativeLibrary.callInt(M_TRAY_ICON_DESTROY, icon);
    }

    /** Route this icon's messages to the managed callback id. */
    static void trayIconSetMessageCallback(long icon, long callbackId) {
        NativeCall.check(NativeLibrary.callInt(M_TRAY_ICON_SET_MESSAGE_CALLBACK, icon,
            callbackId));
    }
}
