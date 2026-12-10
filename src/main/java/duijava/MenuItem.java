package duijava;

import java.util.Objects;

/**
 * One row of a {@link Menu}.
 *
 * <p>A menu item is a {@code ListBoxItem} (and therefore a {@link Control}): it has a
 * text, a name and a click event, and may contain nested items that form a submenu. The
 * menu or submenu that owns an item destroys it.
 *
 * <p>An item created with {@link #create(Window)} is detached and owned by the caller
 * until it is added to a menu, which takes ownership; an item that is never added is
 * leaked, because dui has no way to destroy one from code.
 */
public class MenuItem extends Control {

    MenuItem(long handle) {
        super(handle);
    }

    /**
     * Wrap a live item handle, for {@link Menu#itemAt(int)} and the sub-item accessors.
     *
     * @return the wrapper, or {@code null} for handle 0.
     */
    static MenuItem fromHandle(long handle) {
        return handle == 0 ? null : new MenuItem(handle);
    }

    /**
     * Create a detached item bound to a window. Add it to a {@link Menu} with
     * {@link Menu#addMenuItem(MenuItem)}, which takes ownership.
     *
     * @param owner the window the item belongs to; a {@link Menu} is accepted because it
     *     is a window.
     */
    public static MenuItem create(Window owner) {
        Objects.requireNonNull(owner, "owner");
        return new MenuItem(NativeMenus.menuItemCreate(owner.handle()));
    }

    /**
     * Create a detached item with XML-style attributes applied -- the usual way to give it
     * its theme class and text:
     * {@code MenuItem.create(menu, "class", "menu_element", "text", "Open")}.
     *
     * @param attributes alternating attribute name / attribute value pairs.
     */
    public static MenuItem create(Window owner, String... attributes) {
        MenuItem item = create(owner);
        applyAttributes(item, attributes);
        return item;
    }

    /** The item's text. */
    public void setText(String text) {
        setAttribute("text", text);
    }

    /** Nest another item under this one. The menu takes ownership of it. */
    public boolean addSubMenuItem(MenuItem item) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuItemAddSubItem(handle(), item.handle());
    }

    /** Insert a nested item at an index. The menu takes ownership of it. */
    public boolean addSubMenuItemAt(MenuItem item, int index) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuItemAddSubItemAt(handle(), item.handle(), index);
    }

    /** Remove a nested item. dui keeps ownership of it. */
    public boolean removeSubMenuItem(MenuItem item) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuItemRemoveSubItem(handle(), item.handle());
    }

    /** Remove the nested item at an index. dui keeps ownership of it. */
    public boolean removeSubMenuItemAt(int index) {
        return NativeMenus.menuItemRemoveSubItemAt(handle(), index);
    }

    /** Remove and destroy every nested item. */
    public void removeAllSubMenuItems() {
        NativeMenus.menuItemRemoveAllSubItems(handle());
    }

    /** The number of nested items. */
    public int subItemCount() {
        return NativeMenus.menuItemSubItemCount(handle());
    }

    /** The nested item at an index, or {@code null} when the index is out of range. */
    public MenuItem subItemAt(int index) {
        if (index < 0) {
            throw new IndexOutOfBoundsException("index: " + index);
        }
        return fromHandle(NativeMenus.menuItemGetSubItemAt(handle(), index));
    }

    private static void applyAttributes(MenuItem item, String[] attributes) {
        if (attributes == null) {
            return;
        }
        for (int index = 0; index + 1 < attributes.length; index += 2) {
            item.setAttribute(attributes[index], attributes[index + 1]);
        }
    }
}
