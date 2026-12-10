package duijava;

import java.util.Objects;

/**
 * A popup menu.
 *
 * <p>A menu is a window in dui (it derives from {@code WindowImplBase}), so it is a
 * {@link Window} here too: it owns its items and dui destroys it when it closes. Items
 * added to a menu become its children, so a menu must not outlive the window it was
 * created against.
 *
 * <p>The inherited window lifecycle methods ({@code createWnd()}, {@code showWindow()},
 * ...) do not apply to a menu: dui creates and shows it through {@link #show}. A menu
 * handle also carries dui's MENU kind, so such a call is refused rather than
 * misinterpreting the object.
 *
 * <p>A menu is never freed from Java: {@link #closeMenu()} asks dui to close it and dui
 * deletes it, after which the wrapper is dead and any use raises a dead-object error.
 */
public final class Menu extends Window {

    /** Wrap a live menu handle; {@link #fromHandle(long)} is the named entry point. */
    Menu(long handle) {
        super(handle);
    }

    /**
     * Create a popup menu. Nothing is shown until {@link #show} is called.
     *
     * @param parent the window the menu belongs to. Required: without it the application
     *     window stops receiving events while the menu is up.
     * @param relatedControl the control the menu drops down from, whose state is drawn as
     *     pushed while the menu is open; {@code null} for a menu with no anchor.
     */
    public static Menu create(Window parent, Control relatedControl) {
        Objects.requireNonNull(parent, "parent");
        return new Menu(NativeMenus.menuCreate(parent.handle(),
            relatedControl == null ? 0L : relatedControl.handle()));
    }

    /**
     * Wrap a live menu handle (the window registry's entry point -- a menu handle must not
     * come back as a plain {@link Window}, or its kind-specific API would be lost).
     *
     * @return the wrapper, or {@code null} for handle 0.
     */
    static Menu fromHandle(long handle) {
        return handle == 0 ? null : new Menu(handle);
    }

    // A menu is recorded by the shim as kind MENU, not WINDOW: the kind guard must use
    // the same value or every call would look like a dead object.
    @Override
    public int kind() {
        return NativeAbi.KIND_MENU;
    }

    /** Where the menu's resources are looked up; dui defaults to {@code "menu"}. */
    public void setSkinFolder(String folder) {
        NativeMenus.menuSetSkinFolder(handle(), folder);
    }

    /**
     * The XML template and node name used for multi-level submenus; dui defaults to
     * {@code submenu.xml} / {@code submenu}.
     */
    public void setSubMenuXml(String submenuXml, String submenuNodeName) {
        NativeMenus.menuSetSubMenuXml(handle(), submenuXml, submenuNodeName);
    }

    /**
     * Lay the menu out from an XML template (a path under the resource root, concatenated
     * with the skin folder) and show it at a screen position.
     *
     * @param xml the menu XML file name.
     * @param x screen X coordinate of the popup point.
     * @param y screen Y coordinate of the popup point.
     * @param popupPosType where the menu is placed relative to the point, and whether it
     *     may flip near screen edges.
     * @param noFocus keep the menu from activating its window, to avoid stealing keyboard
     *     focus from the application.
     */
    public void show(String xml, int x, int y, MenuPopupPosType popupPosType, boolean noFocus) {
        Objects.requireNonNull(popupPosType, "popupPosType");
        NativeMenus.menuShow(handle(), xml, x, y, popupPosType.value, noFocus);
    }

    /** Show the menu at a point, anchored above-left and allowed to flip; focus is kept. */
    public void show(String xml, int x, int y) {
        show(xml, x, y, MenuPopupPosType.LeftTop, false);
    }

    /** Close this menu window. dui destroys it afterwards. */
    public void closeMenu() {
        NativeMenus.menuClose(handle());
    }

    /** Append a top-level item. The menu takes ownership of it. */
    public boolean addMenuItem(MenuItem item) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuAddItem(handle(), item.handle());
    }

    /** Insert a top-level item at an index. The menu takes ownership of it. */
    public boolean addMenuItemAt(MenuItem item, int index) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuAddItemAt(handle(), item.handle(), index);
    }

    /** Remove a top-level item. dui keeps ownership of the removed item. */
    public boolean removeMenuItem(MenuItem item) {
        Objects.requireNonNull(item, "item");
        return NativeMenus.menuRemoveItem(handle(), item.handle());
    }

    /** Remove the top-level item at an index. dui keeps ownership of it. */
    public boolean removeMenuItemAt(int index) {
        return NativeMenus.menuRemoveItemAt(handle(), index);
    }

    /**
     * Add a non-item control to the menu (a separator, most often). The menu takes
     * ownership of it.
     */
    public boolean addMenuControl(Control control) {
        Objects.requireNonNull(control, "control");
        return NativeMenus.menuAddControl(handle(), control.handle());
    }

    /** The number of top-level items. */
    public int itemCount() {
        return NativeMenus.menuItemCount(handle());
    }

    /** The top-level item at an index, or {@code null} when the index is out of range. */
    public MenuItem itemAt(int index) {
        if (index < 0) {
            throw new IndexOutOfBoundsException("index: " + index);
        }
        return MenuItem.fromHandle(NativeMenus.menuGetItemAt(handle(), index));
    }

    @Override
    public String toString() {
        return isAlive()
            ? "Menu(0x" + Long.toHexString(handle()) + ", " + itemCount() + " items)"
            : "Menu(destroyed)";
    }
}
