// Layout objects and the Box<->Layout ownership handover.
//
// A Layout is what a Box uses to arrange its children. In XML mode dui creates one from
// the container's attributes; in code mode the attributes still apply, but these exports
// let a container be given a different layout object outright -- the same thing the C++
// examples do with ResetLayout().
//
// Ownership is dui's and it is mixed (see layout_guard.h for the full list), so every
// export here is written to make the handover explicit rather than to hide it:
//
//   * a created layout is detached: the shim owns it until it is installed or freed;
//   * ResetLayout takes the new layout and returns the previous one, which the caller
//     now owns and must release with box_free_layout / layout_free;
//   * freeing a layout that is still installed in a live container is refused with
//     ERR_ARG instead of being silently ignored -- dui's own FreeLayout would assert in
//     a debug build and no-op in a release one, which is exactly the kind of mismatch a
//     binding should not paper over.
//
// Threading: everything here touches dui object state, so it must run on the UI thread;
// RequireLive/RequireLiveLayout enforce that.

#include "common.h"
#include "guard.h"
#include "layout_guard.h"

#include <dui/dui.h>

#include <memory>
#include <string>

namespace dui_java
{

namespace
{

/** The live Box that last installed this layout, or nullptr.
 *
 * GetOwner() is dui's "who installed me" pointer and is *not* cleared when the old
 * layout is handed back by ResetLayout or when the owner is destroyed, so it is only
 * trusted after checking that the owner is still alive. */
ui::Box* LiveOwner(ui::Layout* layout)
{
    ui::Box* owner = layout->GetOwner();
    if (owner == nullptr)
    {
        return nullptr;
    }
    if (!GuardTable::Instance().AliveAs(static_cast<const void*>(owner), DUI_JAVA_KIND_CONTROL))
    {
        return nullptr;
    }
    return owner;
}

/** Whether the layout is still the current layout of a live container.
 *
 * This is the one condition under which deleting it would dangle: the container would
 * keep pointing at freed storage and delete it again when it is destroyed. */
bool IsInstalledInLiveBox(ui::Layout* layout, ui::Box** out_owner)
{
    ui::Box* owner = LiveOwner(layout);
    if (out_owner != nullptr)
    {
        *out_owner = owner;
    }
    return owner != nullptr && owner->GetLayout() == layout;
}

ui::Box* RequireBox(uint64_t box)
{
    return RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL);
}

} // namespace

// ---------------------------------------------------------------------------
// Registry
// ---------------------------------------------------------------------------

LayoutRegistry& LayoutRegistry::Instance()
{
    static LayoutRegistry registry;
    return registry;
}

void LayoutRegistry::NoteDetached(ui::Layout* layout)
{
    if (layout == nullptr)
    {
        return;
    }
    std::shared_ptr<ui::WeakFlag> keep_alive = std::make_shared<ui::WeakFlag>();
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        m_keep_alive[static_cast<const void*>(layout)] = keep_alive;
    }
    GuardTable::Instance().Note(static_cast<const void*>(layout), keep_alive,
                                DUI_JAVA_KIND_LAYOUT);
}

void LayoutRegistry::NoteOwnedBy(ui::Layout* layout, ui::Box* owner)
{
    if (layout == nullptr)
    {
        return;
    }
    if (owner == nullptr)
    {
        NoteDetached(layout);
        return;
    }
    {
        // The keep-alive flag (if any) must go away, or the entry would stay alive past
        // the owner's death. The guard entry itself is replaced below.
        std::lock_guard<std::mutex> lock(m_mutex);
        m_keep_alive.erase(static_cast<const void*>(layout));
    }
    auto* tracked = static_cast<ui::SupportWeakCallback*>(owner);
    GuardTable::Instance().Note(static_cast<const void*>(layout), tracked->GetWeakFlag(),
                                DUI_JAVA_KIND_LAYOUT);
}

void LayoutRegistry::MarkFreed(ui::Layout* layout)
{
    if (layout == nullptr)
    {
        return;
    }
    std::shared_ptr<ui::WeakFlag> released;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        auto found = m_keep_alive.find(static_cast<const void*>(layout));
        if (found != m_keep_alive.end())
        {
            released = std::move(found->second);
            m_keep_alive.erase(found);
        }
    }
    // `released` dies here; the guard entry's weak_ptr is now expired, so any further
    // use of this handle reports ERR_DEAD instead of touching the freed layout.
}

void LayoutRegistry::Clear()
{
    std::unordered_map<const void*, std::shared_ptr<ui::WeakFlag>> released;
    {
        std::lock_guard<std::mutex> lock(m_mutex);
        released.swap(m_keep_alive);
    }
}

ui::Layout* RequireLiveLayout(uint64_t handle)
{
    RequireUIThread();
    if (handle == 0)
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui layout has been destroyed");
    }
    void* object = Pointer(handle);
    if (!GuardTable::Instance().AliveAs(object, DUI_JAVA_KIND_LAYOUT))
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped dui layout has been destroyed");
    }
    return static_cast<ui::Layout*>(object);
}

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// Creation and queries
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_layout_create(int32_t layout_type,
                                                         uint64_t* out_layout)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        if (out_layout == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_layout is null");
        }
        // The eight classes the binding exposes, by ui::LayoutType value. The virtual
        // layouts are deliberately absent: they are internal machinery of the virtual
        // list boxes, not something a caller installs by hand.
        ui::Layout* layout = nullptr;
        switch (static_cast<ui::LayoutType>(layout_type))
        {
        case ui::LayoutType::FloatLayout:
            layout = new ui::Layout();
            break;
        case ui::LayoutType::HLayout:
            layout = new ui::HLayout();
            break;
        case ui::LayoutType::VLayout:
            layout = new ui::VLayout();
            break;
        case ui::LayoutType::HTileLayout:
            layout = new ui::HTileLayout();
            break;
        case ui::LayoutType::VTileLayout:
            layout = new ui::VTileLayout();
            break;
        case ui::LayoutType::HFlowLayout:
            layout = new ui::HFlowLayout();
            break;
        case ui::LayoutType::VFlowLayout:
            layout = new ui::VFlowLayout();
            break;
        case ui::LayoutType::GridLayout:
            layout = new ui::GridLayout();
            break;
        default:
            Fail(DUI_JAVA_ERR_ARG, "unsupported layout type: " + std::to_string(layout_type));
        }
        LayoutRegistry::Instance().NoteDetached(layout);
        *out_layout = MakeHandle(layout);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_free(uint64_t layout)
{
    return Guarded([&]() -> int32_t
    {
        ui::Layout* target = RequireLiveLayout(layout);
        ui::Box* owner = nullptr;
        if (IsInstalledInLiveBox(target, &owner))
        {
            Fail(DUI_JAVA_ERR_ARG,
                 "dui: the layout is installed in a container; reset the container's "
                 "layout first, then free the previous one");
        }
        // Not installed anywhere live, so nothing else points at it: delete and expire
        // the handle.
        delete target;
        LayoutRegistry::Instance().MarkFreed(target);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_type(uint64_t layout, int32_t* out_type)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_type == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_type is null");
        }
        *out_type = static_cast<int32_t>(target->GetLayoutType());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_is_v(uint64_t layout, int32_t* out_value)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_value == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_value is null");
        }
        *out_value = target->IsVLayout() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_is_h(uint64_t layout, int32_t* out_value)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_value == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_value is null");
        }
        *out_value = target->IsHLayout() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_is_tile(uint64_t layout, int32_t* out_value)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_value == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_value is null");
        }
        *out_value = target->IsTileLayout() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_get_owner(uint64_t layout,
                                                            uint64_t* out_box)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_box == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_box is null");
        }
        ui::Box* owner = nullptr;
        // Only report an owner that still owns it: after ResetLayout the old layout's
        // GetOwner() still names the container, but it is the caller's now.
        *out_box = IsInstalledInLiveBox(target, &owner) ? MakeHandle(owner) : 0;
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Attributes
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_attribute(uint64_t layout,
                                                                const char* name,
                                                                const char* value,
                                                                int32_t* out_set)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_set == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_set is null");
        }
        // Layout::SetAttribute scales values against a DpiManager, which comes from the
        // owning window. A detached layout has no window and therefore no DPI, so the
        // call fails with a message that says what to do first.
        ui::Box* owner = LiveOwner(target);
        ui::Window* window = owner != nullptr ? owner->GetWindow() : nullptr;
        if (window == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG,
                 "dui: set_attribute needs the layout to be installed in a container "
                 "first -- the DPI it scales against comes from the window");
        }
        *out_set = target->SetAttribute(Utf8(name), Utf8(value), window->Dpi()) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_child_margin(uint64_t layout,
                                                                   int32_t margin)
{
    return Guarded([&]() -> int32_t
    {
        RequireLiveLayout(layout)->SetChildMargin(margin);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_child_margin_x(uint64_t layout,
                                                                     int32_t margin)
{
    return Guarded([&]() -> int32_t
    {
        RequireLiveLayout(layout)->SetChildMarginX(margin);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_child_margin_y(uint64_t layout,
                                                                     int32_t margin)
{
    return Guarded([&]() -> int32_t
    {
        RequireLiveLayout(layout)->SetChildMarginY(margin);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_get_child_margin_x(uint64_t layout,
                                                                     int32_t* out_margin)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_margin == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_margin is null");
        }
        *out_margin = target->GetChildMarginX();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_get_child_margin_y(uint64_t layout,
                                                                     int32_t* out_margin)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (out_margin == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_margin is null");
        }
        *out_margin = target->GetChildMarginY();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_child_halign(uint64_t layout,
                                                                   int32_t align)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        // ui::HorAlignType is an enum class over int8_t with exactly three values; a
        // value outside that range would be a Java-side bug, not a dui state.
        if (align < static_cast<int32_t>(ui::HorAlignType::kAlignLeft) ||
            align > static_cast<int32_t>(ui::HorAlignType::kAlignRight))
        {
            Fail(DUI_JAVA_ERR_ARG, "invalid HorAlignType value: " + std::to_string(align));
        }
        target->SetChildHAlignType(static_cast<ui::HorAlignType>(align));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_layout_set_child_valign(uint64_t layout,
                                                                   int32_t align)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLiveLayout(layout);
        if (align < static_cast<int32_t>(ui::VerAlignType::kAlignTop) ||
            align > static_cast<int32_t>(ui::VerAlignType::kAlignBottom))
        {
            Fail(DUI_JAVA_ERR_ARG, "invalid VerAlignType value: " + std::to_string(align));
        }
        target->SetChildVAlignType(static_cast<ui::VerAlignType>(align));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Box <-> Layout handover
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_box_get_layout(uint64_t box,
                                                          uint64_t* out_layout)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireBox(box);
        if (out_layout == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_layout is null");
        }
        ui::Layout* layout = container->GetLayout();
        if (layout == nullptr)
        {
            *out_layout = 0;
            return DUI_JAVA_OK;
        }
        // The Box owns it, so the handle must expire with the Box; NoteOwnedBy does that
        // by borrowing the Box's weak flag.
        LayoutRegistry::Instance().NoteOwnedBy(layout, container);
        *out_layout = MakeHandle(layout);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_box_reset_layout(uint64_t box, uint64_t layout,
                                                            uint64_t* out_previous)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireBox(box);
        if (out_previous == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_previous is null");
        }
        // layout == 0 is "reset to a fresh default layout": dui's ResetLayout does not
        // accept a null pointer, and Java callers reasonably expect ResetLayout() with
        // no argument to restore the default.
        ui::Layout* next = nullptr;
        if (layout == 0)
        {
            next = new ui::Layout();
        }
        else
        {
            next = RequireLiveLayout(layout);
            ui::Box* owner = nullptr;
            if (IsInstalledInLiveBox(next, &owner))
            {
                // Installing one layout object in two containers would make both delete
                // it; the second install is a Java-side bug worth reporting.
                Fail(DUI_JAVA_ERR_ARG,
                     "dui: the layout is already installed in a container");
            }
        }
        ui::Layout* previous = container->ResetLayout(next);
        LayoutRegistry::Instance().NoteOwnedBy(next, container);
        if (previous != nullptr)
        {
            // Ownership of the previous layout is the caller's from here on, so it must
            // stay live independently of the container.
            LayoutRegistry::Instance().NoteDetached(previous);
            *out_previous = MakeHandle(previous);
        }
        else
        {
            *out_previous = 0;
        }
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_box_free_layout(uint64_t box, uint64_t layout)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireBox(box);
        auto* target = RequireLiveLayout(layout);
        ui::Box* owner = nullptr;
        if (IsInstalledInLiveBox(target, &owner))
        {
            Fail(DUI_JAVA_ERR_ARG,
                 "dui: the layout is installed in a container; reset the container's "
                 "layout first, then free the previous one");
        }
        // Mirrors Box::FreeLayout (which refuses to delete an installed layout); the
        // check above is what makes "installed" include containers other than `box`.
        container->FreeLayout(target);
        LayoutRegistry::Instance().MarkFreed(target);
        return DUI_JAVA_OK;
    });
}
