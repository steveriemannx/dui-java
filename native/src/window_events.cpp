// Window-level events: one attach export per ui::WindowBase::AttachWindow* method.
//
// The control event binders are generated (one Attach* method per event, hundreds of
// them), but WindowBase's event set is fixed and small, and windows are hand-written in
// this binding -- so the 38 window attachers are exported by hand here, one C function
// each, deliberately mirroring dui's names with a snake_case spelling so the Java
// side can match them mechanically:
//
//     AttachWindowKeyDownMsg        -> dui_java_window_attach_key_down_msg
//     AttachWindowDisplayScaleChangedMsg
//                                   -> dui_java_window_attach_display_scale_changed_msg
//
// Every one has the same shape: (window handle, callback id) -> status. The callback id
// is the managed handler's key; the C++ side captures only that integer (MakeEventBridge)
// and never a managed object.
//
// Add vs remove: the events are *added* one at a time by these functions and *removed* as
// a group by dui_java_window_detach_event. There is no per-event-type detach export
// because dui's own detach call is by callback id, not by event type -- see the export at
// the bottom, which is WindowBase::DetachWindowEventCallbackByID.
//
// Threading: attaching is window state, so UI thread only (RequireLive checks it).

#include "common.h"
#include "events.h"
#include "guard.h"

#include <dui/dui.h>

namespace dui_java
{

namespace
{

/** A live window. WindowBase is the common base of the managed WindowImplBase and of
 * dui's own Menu; only WINDOW-kind handles reach the attachers, so a Menu handle is
 * rejected here (menus have their own event surface). */
ui::WindowBase* RequireWindowBaseHandle(uint64_t handle)
{
    return RequireLive<ui::WindowBase>(handle, DUI_JAVA_KIND_WINDOW);
}

} // namespace

} // namespace dui_java

using namespace dui_java;

/** Define one window-event attach export.
 *
 * `suffix` is the ABI name after `dui_java_window_attach_`, `method` is dui's method.
 * The callback id is passed both as the dispatcher key (MakeEventBridge captures it) and
 * as dui's EventCallbackID, so detaching by the same id later finds exactly this bridge.
 */
#define DUI_JAVA_DEFINE_WINDOW_ATTACH(suffix, method)                                   \
    extern "C" DUI_JAVA_API int32_t dui_java_window_attach_##suffix(uint64_t window,    \
                                                                      uint64_t callback_id) \
    {                                                                                    \
        return Guarded([&]() -> int32_t                                                  \
        {                                                                                \
            RequireWindowBaseHandle(window)->method(                                     \
                MakeEventBridge(callback_id),                                            \
                static_cast<ui::EventCallbackID>(callback_id));                          \
            return DUI_JAVA_OK;                                                         \
        });                                                                              \
    }

// --- lifetime ---------------------------------------------------------------
DUI_JAVA_DEFINE_WINDOW_ATTACH(create_msg, AttachWindowCreateMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(close_msg, AttachWindowCloseMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(first_shown, AttachWindowFirstShown)
DUI_JAVA_DEFINE_WINDOW_ATTACH(show_window_msg, AttachWindowShowWindowMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(paint_msg, AttachWindowPaintMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(enter_fullscreen_msg, AttachWindowEnterFullscreenMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(exit_fullscreen_msg, AttachWindowExitFullscreenMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(maximized_msg, AttachWindowMaximizedMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(minimized_msg, AttachWindowMinimizedMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(restored_msg, AttachWindowRestoredMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(pos_changed_msg, AttachWindowPosChangedMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(size_msg, AttachWindowSizeMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(move_msg, AttachWindowMoveMsg)

// --- focus, keyboard, cursor -------------------------------------------------
DUI_JAVA_DEFINE_WINDOW_ATTACH(set_focus_msg, AttachWindowSetFocusMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(kill_focus_msg, AttachWindowKillFocusMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(set_cursor_msg, AttachWindowSetCursorMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(key_down_msg, AttachWindowKeyDownMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(key_up_msg, AttachWindowKeyUpMsg)

// --- mouse -------------------------------------------------------------------
DUI_JAVA_DEFINE_WINDOW_ATTACH(mouse_wheel_msg, AttachWindowMouseWheelMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(mouse_move_msg, AttachWindowMouseMoveMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(mouse_hover_msg, AttachWindowMouseHoverMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(mouse_leave_msg, AttachWindowMouseLeaveMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(l_button_down_msg, AttachWindowLButtonDownMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(l_button_up_msg, AttachWindowLButtonUpMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(l_button_dbl_click_msg, AttachWindowLButtonDbClickMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(r_button_down_msg, AttachWindowRButtonDownMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(r_button_up_msg, AttachWindowRButtonUpMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(r_button_dbl_click_msg, AttachWindowRButtonDbClickMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(m_button_down_msg, AttachWindowMButtonDownMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(m_button_up_msg, AttachWindowMButtonUpMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(m_button_dbl_click_msg, AttachWindowMButtonDbClickMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(capture_changed_msg, AttachWindowCaptureChangedMsg)

// --- drag and drop -----------------------------------------------------------
DUI_JAVA_DEFINE_WINDOW_ATTACH(drop_enter_msg, AttachWindowDropEnterMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(drop_over_msg, AttachWindowDropOverMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(drop_msg, AttachWindowDropMsg)
DUI_JAVA_DEFINE_WINDOW_ATTACH(drop_leave_msg, AttachWindowDropLeaveMsg)

// --- display -----------------------------------------------------------------
//
// AttachWindowDisplayScaleChangedMsg and AttachWindowDisplayResolutionChangedMsg are
// declared in dui's WindowBase.h but are NOT part of libdui.a on macOS, so referencing
// them fails at link time (the sibling bindings detect and drop them the same way).
// They are therefore absent here; DPI/display information is reachable through
// DpiManager on the Java side instead. The remaining set is 36 events.

#undef DUI_JAVA_DEFINE_WINDOW_ATTACH

extern "C" DUI_JAVA_API int32_t dui_java_window_detach_event(uint64_t window,
                                                               uint64_t callback_id)
{
    return Guarded([&]() -> int32_t
    {
        // Removes every window-event bridge carrying this id (there is normally one, but
        // the call is by id, not by event type -- that is dui's own granularity).
        RequireWindowBaseHandle(window)->DetachWindowEventCallbackByID(
            static_cast<ui::EventCallbackID>(callback_id));
        return DUI_JAVA_OK;
    });
}
