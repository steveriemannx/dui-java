// Popup menus: ui::Menu and ui::MenuItem.
//
// Neither is in dui's control factory, so the generator never sees them: Menu is a
// WindowImplBase (a popup window, not a control) and MenuItem is constructed against a
// window rather than created from a class name in the XML tree. The C++ examples build
// their settings menus out of exactly these two, so they are bound by hand here, the
// same way ruby_dui/ext/bind_menu.cpp does it.
//
// Ownership, which is why the item functions take handles rather than returning them:
//
//   * Menu owns the MenuItems added with AddMenuItem/AddSubMenuItem and destroys them
//     with itself (dui deletes the menu window after it closes);
//   * a MenuItem owns its sub-items;
//   * a Menu is created against a parent Window and is destroyed by dui when it closes,
//     so Java never frees it and the handle expires on its own.
//
// Every item handle is recorded as KIND_CONTROL (MenuItem derives ListBoxItem/Control),
// while the menu itself is KIND_MENU, so an item can never be passed where a menu is
// expected or the reverse. Threading: menus touch window state, so UI thread only.

#include "common.h"
#include "events.h"
#include "guard.h"

#include <dui/dui.h>

#include <string>

namespace dui_java
{

namespace
{

/** A live ui::Menu for a handle. */
ui::Menu* RequireMenu(uint64_t handle)
{
    return RequireLive<ui::Menu>(handle, DUI_JAVA_KIND_MENU);
}

/** A live ui::MenuItem for a handle. */
ui::MenuItem* RequireMenuItem(uint64_t handle)
{
    return RequireLive<ui::MenuItem>(handle, DUI_JAVA_KIND_CONTROL);
}

/** A live window for a handle.
 *
 * The public ABI names this parameter "window" because that is what a MenuItem needs in
 * its constructor, but the handle may also be a Menu: Menu derives from Window, and
 * building a menu item against the menu it is about to be added to is the natural call.
 */
ui::Window* RequireWindowOrMenu(uint64_t handle)
{
    RequireUIThread();
    if (handle == 0)
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui window has been destroyed");
    }
    void* object = Pointer(handle);
    if (GuardTable::Instance().AliveAs(object, DUI_JAVA_KIND_WINDOW))
    {
        return static_cast<ui::Window*>(object);
    }
    if (GuardTable::Instance().AliveAs(object, DUI_JAVA_KIND_MENU))
    {
        return static_cast<ui::Window*>(static_cast<ui::Menu*>(object));
    }
    Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui window has been destroyed");
}

/** Resolve a control handle that must actually be a MenuItem. */
ui::MenuItem* RequireMenuItemArg(uint64_t handle)
{
    auto* item = RequireLive<ui::Control>(handle, DUI_JAVA_KIND_CONTROL);
    auto* menu_item = dynamic_cast<ui::MenuItem*>(item);
    if (menu_item == nullptr)
    {
        Fail(DUI_JAVA_ERR_ARG, "the control is not a ui::MenuItem");
    }
    return menu_item;
}

/** Record a menu item before handing its handle out.
 *
 * Needed on every path that produces a MenuItem handle Java has not seen: GetMenuItemAt
 * GetSubMenuItemAt return pointers dui owns, and a wrapper created from one would read as
 * dead if the guard table had never heard of it.
 */
uint64_t NoteItem(ui::MenuItem* item)
{
    if (item == nullptr)
    {
        return 0;
    }
    NoteIfTracked(item, DUI_JAVA_KIND_CONTROL);
    return MakeHandle(item);
}

} // namespace

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// Menu
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_menu_create(uint64_t parent_window,
                                                       uint64_t related_control,
                                                       uint64_t* out_menu)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        if (out_menu == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_menu is null");
        }
        // The parent window is required: without it the application's own window stops
        // receiving events while the menu is up.
        auto* window = RequireLive<ui::Window>(parent_window, DUI_JAVA_KIND_WINDOW);
        ui::Control* related = nullptr;
        if (related_control != 0)
        {
            related = RequireLive<ui::Control>(related_control, DUI_JAVA_KIND_CONTROL);
        }
        auto* menu = new ui::Menu(window, related);
        // Recorded while it is certainly alive; dui deletes the menu itself when it
        // closes, and the guard entry expires with it.
        NoteIfTracked(menu, DUI_JAVA_KIND_MENU);
        *out_menu = MakeHandle(menu);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_show(uint64_t menu, const char* xml,
                                                     int32_t x, int32_t y,
                                                     int32_t popup_pos_type, int32_t no_focus)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        target->ShowMenu(Utf8(xml), ui::UiPoint(x, y),
                         static_cast<ui::MenuPopupPosType>(popup_pos_type), no_focus != 0,
                         nullptr);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_set_skin_folder(uint64_t menu,
                                                                const char* folder)
{
    return Guarded([&]() -> int32_t
    {
        RequireMenu(menu)->SetSkinFolder(Utf8(folder));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_set_sub_menu_xml(uint64_t menu,
                                                                 const char* xml,
                                                                 const char* node)
{
    return Guarded([&]() -> int32_t
    {
        RequireMenu(menu)->SetSubMenuXml(Utf8(xml), Utf8(node));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_add_menu_item(uint64_t menu, uint64_t item,
                                                              int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        auto* menu_item = RequireMenuItemArg(item);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        // The menu takes over the item's ownership from here; when the menu closes, the
        // item is deleted and its handle expires.
        *out_added = target->AddMenuItem(menu_item) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_add_menu_item_at(uint64_t menu, uint64_t item,
                                                                 int32_t index,
                                                                 int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        auto* menu_item = RequireMenuItemArg(item);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        *out_added = target->AddMenuItemAt(menu_item, static_cast<std::size_t>(index)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_remove_menu_item(uint64_t menu, uint64_t item,
                                                                 int32_t* out_removed)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        auto* menu_item = RequireMenuItemArg(item);
        if (out_removed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_removed is null");
        }
        *out_removed = target->RemoveMenuItem(menu_item) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_remove_menu_item_at(uint64_t menu,
                                                                    int32_t index,
                                                                    int32_t* out_removed)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        if (out_removed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_removed is null");
        }
        *out_removed = target->RemoveMenuItemAt(static_cast<std::size_t>(index)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_add_menu_control(uint64_t menu,
                                                                 uint64_t control,
                                                                 int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        auto* child = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        // For things that are not items -- a separator, most often.
        *out_added = target->AddMenuControl(child) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_count(uint64_t menu, uint64_t* out_count)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        if (out_count == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_count is null");
        }
        *out_count = static_cast<uint64_t>(target->GetMenuItemCount());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_get_item_at(uint64_t menu, uint64_t index,
                                                            uint64_t* out_item)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenu(menu);
        if (out_item == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_item is null");
        }
        *out_item = NoteItem(target->GetMenuItemAt(static_cast<std::size_t>(index)));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_close(uint64_t menu)
{
    return Guarded([&]() -> int32_t
    {
        // Closes (and, for an owned popup menu, destroys) this menu; submenus close with
        // it. The handle is dead after dui's teardown runs on the message loop.
        RequireMenu(menu)->CloseMenu();
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// MenuItem
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_create(uint64_t window,
                                                            uint64_t* out_item)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        auto* owner = RequireWindowOrMenu(window);
        if (out_item == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_item is null");
        }
        auto* item = new ui::MenuItem(owner);
        NoteIfTracked(item, DUI_JAVA_KIND_CONTROL);
        *out_item = MakeHandle(item);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_add_sub_menu_item(uint64_t item,
                                                                       uint64_t sub_item,
                                                                       int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        auto* sub = RequireMenuItemArg(sub_item);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        // The parent item takes over the sub-item's ownership.
        *out_added = target->AddSubMenuItem(sub) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_add_sub_menu_item_at(uint64_t item,
                                                                          uint64_t sub_item,
                                                                          int32_t index,
                                                                          int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        auto* sub = RequireMenuItemArg(sub_item);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        *out_added =
            target->AddSubMenuItemAt(sub, static_cast<std::size_t>(index)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_remove_sub_menu_item(
    uint64_t item, uint64_t sub_item, int32_t* out_removed)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        auto* sub = RequireMenuItemArg(sub_item);
        if (out_removed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_removed is null");
        }
        *out_removed = target->RemoveSubMenuItem(sub) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_remove_sub_menu_item_at(
    uint64_t item, int32_t index, int32_t* out_removed)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        if (out_removed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_removed is null");
        }
        *out_removed = target->RemoveSubMenuItemAt(static_cast<std::size_t>(index)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_remove_all_sub_menu_items(uint64_t item)
{
    return Guarded([&]() -> int32_t
    {
        RequireMenuItem(item)->RemoveAllSubMenuItem();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_sub_item_count(uint64_t item,
                                                                    uint64_t* out_count)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        if (out_count == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_count is null");
        }
        *out_count = static_cast<uint64_t>(target->GetSubMenuItemCount());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_menu_item_get_sub_item_at(uint64_t item,
                                                                     uint64_t index,
                                                                     uint64_t* out_item)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireMenuItem(item);
        if (out_item == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_item is null");
        }
        *out_item = NoteItem(target->GetSubMenuItemAt(static_cast<std::size_t>(index)));
        return DUI_JAVA_OK;
    });
}
