package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hand-written FFM bindings for the layout half of {@code abi.h}:
 * {@code dui_java_layout_*} and the three container-layout handover calls
 * {@code dui_java_box_*_layout}.
 *
 * <p>The three {@code box*} methods are the pinned interface the generated {@code Box}
 * class calls, so their Java names and shapes are fixed:
 * {@link #boxGetLayout(long)}, {@link #boxResetLayout(long, long)} and
 * {@link #boxFreeLayout(long, long)}. The rest is used by {@link Layout} and its
 * subclasses.
 *
 * <p>Ownership is dui's and mixed, so it is spelled out here rather than smoothed over:
 * a created layout is detached and owned by the caller; {@code boxGetLayout} only
 * <em>lends</em> the container's current layout; {@code boxResetLayout} installs the new
 * layout and hands the previous one back, whose ownership passes to the caller; and
 * freeing a layout that a live container still installs is refused by the shim with
 * {@code ERR_ARG} instead of dangling.
 *
 * <p>Every method is UI-thread-only, exactly like the dui calls it wraps.
 */
final class NativeLayouts {

    private NativeLayouts() {
    }

    // ---- dui_java_layout_* ------------------------------------------------

    private static final MethodHandle M_LAYOUT_CREATE =
        NativeLibrary.handle("dui_java_layout_create",
            FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS));

    private static final MethodHandle M_LAYOUT_FREE =
        NativeLibrary.handle("dui_java_layout_free",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_LAYOUT_TYPE =
        NativeLibrary.handle("dui_java_layout_type",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_IS_V =
        NativeLibrary.handle("dui_java_layout_is_v",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_IS_H =
        NativeLibrary.handle("dui_java_layout_is_h",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_IS_TILE =
        NativeLibrary.handle("dui_java_layout_is_tile",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_GET_OWNER =
        NativeLibrary.handle("dui_java_layout_get_owner",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_SET_ATTRIBUTE =
        NativeLibrary.handle("dui_java_layout_set_attribute",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS, ADDRESS));

    private static final MethodHandle M_LAYOUT_SET_CHILD_MARGIN =
        NativeLibrary.handle("dui_java_layout_set_child_margin",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT));

    private static final MethodHandle M_LAYOUT_SET_CHILD_MARGIN_X =
        NativeLibrary.handle("dui_java_layout_set_child_margin_x",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT));

    private static final MethodHandle M_LAYOUT_SET_CHILD_MARGIN_Y =
        NativeLibrary.handle("dui_java_layout_set_child_margin_y",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT));

    private static final MethodHandle M_LAYOUT_GET_CHILD_MARGIN_X =
        NativeLibrary.handle("dui_java_layout_get_child_margin_x",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_GET_CHILD_MARGIN_Y =
        NativeLibrary.handle("dui_java_layout_get_child_margin_y",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_LAYOUT_SET_CHILD_HALIGN =
        NativeLibrary.handle("dui_java_layout_set_child_halign",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT));

    private static final MethodHandle M_LAYOUT_SET_CHILD_VALIGN =
        NativeLibrary.handle("dui_java_layout_set_child_valign",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT));

    // ---- dui_java_box_*_layout -------------------------------------------

    private static final MethodHandle M_BOX_GET_LAYOUT =
        NativeLibrary.handle("dui_java_box_get_layout",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BOX_RESET_LAYOUT =
        NativeLibrary.handle("dui_java_box_reset_layout",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_BOX_FREE_LAYOUT =
        NativeLibrary.handle("dui_java_box_free_layout",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG));

    // ---- layout ----------------------------------------------------------

    /**
     * Create a detached layout.
     *
     * @param layoutType a {@code ui::LayoutType} value: 0 Float, 1 HLayout, 2 VLayout,
     *     3 HTileLayout, 4 VTileLayout, 5 HFlowLayout, 6 VFlowLayout, 11 GridLayout.
     * @return the new handle; the caller owns it until it installs or frees it.
     */
    static long create(int layoutType) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_CREATE, layoutType, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Delete a detached layout and invalidate its handle. Refused ({@code ERR_ARG}) while
     * the layout is still the current layout of a live container.
     */
    static void free(long layout) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_FREE, layout));
    }

    /** The layout's {@code ui::LayoutType} value. */
    static int type(long layout) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_TYPE, layout, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** {@code Layout::IsVLayout}. */
    static boolean isV(long layout) {
        return queryBoolean(M_LAYOUT_IS_V, layout);
    }

    /** {@code Layout::IsHLayout}. */
    static boolean isH(long layout) {
        return queryBoolean(M_LAYOUT_IS_H, layout);
    }

    /** {@code Layout::IsTileLayout}. */
    static boolean isTile(long layout) {
        return queryBoolean(M_LAYOUT_IS_TILE, layout);
    }

    /** The Box this layout is installed in, or 0 when it is detached. */
    static long getOwner(long layout) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_GET_OWNER, layout, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Apply one XML-vocabulary layout attribute ({@code child_margin}, {@code child_halign},
     * ...).
     *
     * <p>Only valid while the layout is installed: the values are DPI-scaled and the DPI
     * comes from the owning window, so a detached layout reports {@code ERR_ARG}.
     *
     * @return whether the attribute exists (dui reports an unknown name as false).
     */
    static boolean setAttribute(long layout, String name, String value) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_ATTRIBUTE, layout,
                NativeLibrary.utf8OrNull(arena, name),
                NativeLibrary.utf8OrNull(arena, value), out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** {@code Layout::SetChildMargin}: the same spacing in both directions. */
    static void setChildMargin(long layout, int margin) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_CHILD_MARGIN, layout, margin));
    }

    /** Extra space between children along X. */
    static void setChildMarginX(long layout, int margin) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_CHILD_MARGIN_X, layout, margin));
    }

    /** Extra space between children along Y. */
    static void setChildMarginY(long layout, int margin) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_CHILD_MARGIN_Y, layout, margin));
    }

    /** Extra space between children along X, already DPI-scaled. */
    static int childMarginX(long layout) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_GET_CHILD_MARGIN_X, layout, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** Extra space between children along Y, already DPI-scaled. */
    static int childMarginY(long layout) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_LAYOUT_GET_CHILD_MARGIN_Y, layout, out));
            return out.get(JAVA_INT, 0);
        }
    }

    /** How children are aligned horizontally inside their slot. */
    static void setChildHAlign(long layout, int align) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_CHILD_HALIGN, layout, align));
    }

    /** How children are aligned vertically inside their slot. */
    static void setChildVAlign(long layout, int align) {
        NativeCall.check(NativeLibrary.callInt(M_LAYOUT_SET_CHILD_VALIGN, layout, align));
    }

    // ---- container side (the generated Box calls these) -------------------

    /**
     * The layout this container arranges its children with, or 0 when it has none.
     *
     * <p>The container still owns the layout: this only lends the handle back.
     */
    static long boxGetLayout(long boxHandle) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_BOX_GET_LAYOUT, boxHandle, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Install a layout, replacing the current one. The container takes over
     * {@code newLayoutHandle}.
     *
     * @param newLayoutHandle the layout to install, or 0 to reset to dui's default
     *     (floating) layout.
     * @return the previous layout, whose ownership is now the caller's -- release it
     *     with {@link #boxFreeLayout(long, long)} or deliberately let it leak. 0 when
     *     there was none.
     */
    static long boxResetLayout(long boxHandle, long newLayoutHandle) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_BOX_RESET_LAYOUT, boxHandle,
                newLayoutHandle, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /**
     * Release a layout the caller owns -- normally the one a previous
     * {@link #boxResetLayout(long, long)} handed back. The handle is dead afterwards and
     * every use raises a {@code DeadObjectException} instead of touching freed memory.
     */
    static void boxFreeLayout(long boxHandle, long layoutHandle) {
        NativeCall.check(NativeLibrary.callInt(M_BOX_FREE_LAYOUT, boxHandle, layoutHandle));
    }

    // ---- helpers ---------------------------------------------------------

    private static boolean queryBoolean(MethodHandle handle, long layout) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(handle, layout, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }
}
