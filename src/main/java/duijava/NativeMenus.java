package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/**
 * Hand-written FFM bindings for the popup-menu exports of {@code abi.h}:
 * {@code dui_java_menu_*} and {@code dui_java_menu_item_*}.
 *
 * <p>A {@code Menu} is a popup window dui owns and destroys when it closes, and it owns
 * the items added to it; a {@code MenuItem} owns its sub-items. Nothing here frees a menu
 * or an item: dui does, and a stale handle reports {@code ERR_DEAD}.
 *
 * <p>All of this is UI-thread-only.
 */
final class NativeMenus {

    private NativeMenus() {
    }

    // ---- dui_java_menu_* --------------------------------------------------

    private static final MethodHandle M_MENU_CREATE =
        NativeLibrary.handle("dui_java_menu_create",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_SHOW =
        NativeLibrary.handle("dui_java_menu_show",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, JAVA_INT, JAVA_INT,
                JAVA_INT, JAVA_INT));

    private static final MethodHandle M_MENU_SET_SKIN_FOLDER =
        NativeLibrary.handle("dui_java_menu_set_skin_folder",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_SET_SUB_MENU_XML =
        NativeLibrary.handle("dui_java_menu_set_sub_menu_xml",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS, ADDRESS));

    private static final MethodHandle M_MENU_ADD_MENU_ITEM =
        NativeLibrary.handle("dui_java_menu_add_menu_item",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ADD_MENU_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_add_menu_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, JAVA_INT, ADDRESS));

    private static final MethodHandle M_MENU_REMOVE_MENU_ITEM =
        NativeLibrary.handle("dui_java_menu_remove_menu_item",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_REMOVE_MENU_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_remove_menu_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT, ADDRESS));

    private static final MethodHandle M_MENU_ADD_MENU_CONTROL =
        NativeLibrary.handle("dui_java_menu_add_menu_control",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_COUNT =
        NativeLibrary.handle("dui_java_menu_item_count",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_GET_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_get_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_CLOSE =
        NativeLibrary.handle("dui_java_menu_close",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    // ---- dui_java_menu_item_* --------------------------------------------

    private static final MethodHandle M_MENU_ITEM_CREATE =
        NativeLibrary.handle("dui_java_menu_item_create",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_ADD_SUB_MENU_ITEM =
        NativeLibrary.handle("dui_java_menu_item_add_sub_menu_item",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_ADD_SUB_MENU_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_item_add_sub_menu_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, JAVA_INT, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_REMOVE_SUB_MENU_ITEM =
        NativeLibrary.handle("dui_java_menu_item_remove_sub_menu_item",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_REMOVE_SUB_MENU_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_item_remove_sub_menu_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_REMOVE_ALL_SUB_MENU_ITEMS =
        NativeLibrary.handle("dui_java_menu_item_remove_all_sub_menu_items",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG));

    private static final MethodHandle M_MENU_ITEM_SUB_ITEM_COUNT =
        NativeLibrary.handle("dui_java_menu_item_sub_item_count",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    private static final MethodHandle M_MENU_ITEM_GET_SUB_ITEM_AT =
        NativeLibrary.handle("dui_java_menu_item_get_sub_item_at",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_LONG, ADDRESS));

    // ---- menu -------------------------------------------------------------

    /** Create a popup menu owned by dui; {@code relatedControl} 0 means no anchor. */
    static long menuCreate(long parentWindow, long relatedControl) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_CREATE, parentWindow, relatedControl,
                out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Lay the menu out from XML under the resource root and show it at screen x/y. */
    static void menuShow(long menu, String xml, int x, int y, int popupPosType,
                         boolean noFocus) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_MENU_SHOW, menu,
                NativeLibrary.utf8OrNull(arena, xml), x, y, popupPosType,
                noFocus ? 1 : 0));
        }
    }

    /** Where the menu's resources are looked up; dui defaults to {@code "menu"}. */
    static void menuSetSkinFolder(long menu, String folder) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_MENU_SET_SKIN_FOLDER, menu,
                NativeLibrary.utf8OrNull(arena, folder)));
        }
    }

    /** The XML template and node name used for multi-level submenus. */
    static void menuSetSubMenuXml(long menu, String xml, String node) {
        try (Arena arena = Arena.ofConfined()) {
            NativeCall.check(NativeLibrary.callInt(M_MENU_SET_SUB_MENU_XML, menu,
                NativeLibrary.utf8OrNull(arena, xml),
                NativeLibrary.utf8OrNull(arena, node)));
        }
    }

    /** Append a top-level item; the menu takes ownership of it. */
    static boolean menuAddItem(long menu, long item) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ADD_MENU_ITEM, menu, item, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Insert a top-level item at an index; the menu takes ownership of it. */
    static boolean menuAddItemAt(long menu, long item, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ADD_MENU_ITEM_AT, menu, item, index,
                out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove a top-level item; ownership returns to the caller. */
    static boolean menuRemoveItem(long menu, long item) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_REMOVE_MENU_ITEM, menu, item, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove the top-level item at an index; ownership returns to the caller. */
    static boolean menuRemoveItemAt(long menu, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_REMOVE_MENU_ITEM_AT, menu, index, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Add a plain control to the menu (a separator, most often); the menu owns it. */
    static boolean menuAddControl(long menu, long control) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ADD_MENU_CONTROL, menu, control, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** The number of top-level items. */
    static int menuItemCount(long menu) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_COUNT, menu, out));
            return (int) out.get(JAVA_LONG, 0);
        }
    }

    /** The top-level item at an index, or 0 when the index is out of range. */
    static long menuGetItemAt(long menu, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_GET_ITEM_AT, menu, (long) index, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Close the menu (and its submenus); dui destroys the popup afterwards. */
    static void menuClose(long menu) {
        NativeCall.check(NativeLibrary.callInt(M_MENU_CLOSE, menu));
    }

    // ---- menu item --------------------------------------------------------

    /** Create a detached item bound to a window (a Menu handle is a window too). */
    static long menuItemCreate(long window) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_CREATE, window, out));
            return out.get(JAVA_LONG, 0);
        }
    }

    /** Nest a sub-item under this item; the parent item takes ownership of it. */
    static boolean menuItemAddSubItem(long item, long subItem) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_ADD_SUB_MENU_ITEM, item, subItem,
                out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Insert a nested item at an index; the parent item takes ownership of it. */
    static boolean menuItemAddSubItemAt(long item, long subItem, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_ADD_SUB_MENU_ITEM_AT, item,
                subItem, index, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove a nested item; ownership returns to the caller. */
    static boolean menuItemRemoveSubItem(long item, long subItem) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_REMOVE_SUB_MENU_ITEM, item,
                subItem, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove the nested item at an index; ownership returns to the caller. */
    static boolean menuItemRemoveSubItemAt(long item, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_INT);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_REMOVE_SUB_MENU_ITEM_AT, item,
                index, out));
            return out.get(JAVA_INT, 0) != 0;
        }
    }

    /** Remove and destroy every nested item. */
    static void menuItemRemoveAllSubItems(long item) {
        NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_REMOVE_ALL_SUB_MENU_ITEMS, item));
    }

    /** The number of nested items. */
    static int menuItemSubItemCount(long item) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_SUB_ITEM_COUNT, item, out));
            return (int) out.get(JAVA_LONG, 0);
        }
    }

    /** The nested item at an index, or 0 when the index is out of range. */
    static long menuItemGetSubItemAt(long item, int index) {
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment out = arena.allocate(JAVA_LONG);
            NativeCall.check(NativeLibrary.callInt(M_MENU_ITEM_GET_SUB_ITEM_AT, item,
                (long) index, out));
            return out.get(JAVA_LONG, 0);
        }
    }
}
