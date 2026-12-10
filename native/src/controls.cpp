// The control side of the ABI: creation, attributes, the container operations, the
// event binders, and the generic object queries.
//
// Creation is by dui class name rather than by one exported constructor per class. Both
// sibling bindings generate a per-class constructor because their binding libraries need
// a compile-time type; here a `new` in a lookup table does exactly the same work, so the
// generator only has to emit the table, and the Java side has one call to make. The
// table below is the hand-written core; generated_controls.inc (when present) appends
// the rest of dui's control factory.

#include "common.h"
#include "events.h"
#include "guard.h"

#include <dui/dui.h>

#include <string>

namespace dui_java
{

// The generated table of dui's control factory (one `if (name == "...")` per class).
// Absent in the hand-written phase, where the core classes below are all there is.
#if defined(__has_include)
#  if __has_include("generated_controls.inc")
#    include "generated_controls.inc"
#  endif
#endif

#if !defined(DUI_JAVA_HAVE_GENERATED_CONTROLS)
ui::Control* CreateGeneratedControl(ui::Window*, const std::string&)
{
    return nullptr;
}
#endif

namespace
{

/** Create a control by its dui class name.
 *
 * The name is the same string XML uses for the `class` attribute and the same one
 * Control::GetType() reports, so the Java wrapper class name, the XML name and this
 * table all agree. A name outside the table is reported as ERR_ARG rather than silently
 * producing a bare Control.
 */
ui::Control* CreateControlByName(ui::Window* window, const std::string& name)
{
    // --- hand-written core (the classes the generator's bases need) ----------
    if (name == "Control")
    {
        return new ui::Control(window);
    }
    if (name == "Box")
    {
        return new ui::Box(window);
    }
    if (name == "HBox")
    {
        return new ui::HBox(window);
    }
    if (name == "VBox")
    {
        return new ui::VBox(window);
    }
    if (name == "Label")
    {
        return new ui::Label(window);
    }
    if (name == "Button")
    {
        return new ui::Button(window);
    }
    // --- generated leaves ----------------------------------------------------
    if (ui::Control* generated = CreateGeneratedControl(window, name))
    {
        return generated;
    }
    return nullptr;
}

ui::Window* ResolveWindow(uint64_t parent, int32_t parent_kind)
{
    if (parent_kind == DUI_JAVA_KIND_WINDOW)
    {
        auto* window = RequireLive<ui::Window>(parent, DUI_JAVA_KIND_WINDOW);
        return window;
    }
    // A Box is also a valid parent: every control needs its Window at construction, and
    // a Box can supply its own.
    auto* control = RequireLive<ui::Control>(parent, DUI_JAVA_KIND_CONTROL);
    ui::Window* window = control->GetWindow();
    if (window == nullptr)
    {
        Fail(DUI_JAVA_ERR_ARG, "the parent control is not attached to a window");
    }
    return window;
}

} // namespace

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// Generic object queries
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_object_alive(uint64_t handle, int32_t kind)
{
    // Deliberately no UI-thread requirement: a diagnostic query from another thread
    // must not fail because of the thread it is made on.
    if (handle == 0)
    {
        return 0;
    }
    return GuardTable::Instance().AliveAs(Pointer(handle), kind) ? 1 : 0;
}

extern "C" DUI_JAVA_API int32_t dui_java_object_kind(uint64_t handle)
{
    if (handle == 0)
    {
        return -1;
    }
    return GuardTable::Instance().KindOf(Pointer(handle));
}

extern "C" DUI_JAVA_API char* dui_java_event_type_name(int32_t event_type)
{
    return DupString(EventTypeName(static_cast<ui::EventType>(event_type)));
}

// ---------------------------------------------------------------------------
// Creation
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_control_create_by_name(uint64_t parent,
                                                                  int32_t parent_kind,
                                                                  const char* class_name,
                                                                  uint64_t* out_control)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        if (out_control == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_control is null");
        }
        const std::string name = Utf8(class_name);
        ui::Window* window = ResolveWindow(parent, parent_kind);
        ui::Control* control = CreateControlByName(window, name);
        if (control == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "unknown dui control class: " + name);
        }
        // Recorded while it is certainly alive, so a wrapper held past the control's
        // destruction can be told apart from a live one.
        NoteIfTracked(control, DUI_JAVA_KIND_CONTROL);
        *out_control = MakeHandle(control);
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Attributes and identity
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_control_type(uint64_t control, char** out_type)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        if (out_type == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_type is null");
        }
        *out_type = DupString(target->GetType());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_name(uint64_t control, char** out_name)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        if (out_name == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_name is null");
        }
        *out_name = DupString(target->GetName());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_set_name(uint64_t control, const char* name)
{
    return Guarded([&]() -> int32_t
    {
        RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL)->SetName(Utf8(name));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_set_attribute(uint64_t control,
                                                                 const char* name,
                                                                 const char* value)
{
    return Guarded([&]() -> int32_t
    {
        RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL)->SetAttribute(Utf8(name),
                                                                                Utf8(value));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Container operations
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_box_add_item(uint64_t box, uint64_t item,
                                                        int32_t* out_added)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL);
        auto* child = RequireLive<ui::Control>(item, DUI_JAVA_KIND_CONTROL);
        if (out_added == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_added is null");
        }
        *out_added = container->AddItem(child) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_box_remove_item(uint64_t box, uint64_t item,
                                                           int32_t* out_removed)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL);
        auto* child = RequireLive<ui::Control>(item, DUI_JAVA_KIND_CONTROL);
        if (out_removed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_removed is null");
        }
        *out_removed = container->RemoveItem(child) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_box_remove_all_items(uint64_t box)
{
    return Guarded([&]() -> int32_t
    {
        RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL)->RemoveAllItems();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_box_item_count(uint64_t box, uint64_t* out_count)
{
    return Guarded([&]() -> int32_t
    {
        auto* container = RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL);
        if (out_count == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_count is null");
        }
        *out_count = static_cast<uint64_t>(container->GetItemCount());
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Events
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_control_attach_click(uint64_t control,
                                                                uint64_t callback_id)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        target->AttachClick(MakeEventBridge(callback_id),
                            static_cast<ui::EventCallbackID>(callback_id));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_attach_event(uint64_t control,
                                                                const char* event_name,
                                                                uint64_t callback_id)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        const ui::EventType type = EventTypeFromName(Utf8(event_name));
        target->AttachEvent(type, MakeEventBridge(callback_id),
                            static_cast<ui::EventCallbackID>(callback_id));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_send_event(uint64_t control,
                                                             const char* event_name)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        target->SendEvent(EventTypeFromName(Utf8(event_name)), 0, 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_control_detach_event(uint64_t control,
                                                                uint64_t callback_id)
{
    return Guarded([&]() -> int32_t
    {
        auto* target = RequireLive<ui::Control>(control, DUI_JAVA_KIND_CONTROL);
        target->DetachEventByID(static_cast<ui::EventCallbackID>(callback_id));
        return DUI_JAVA_OK;
    });
}
