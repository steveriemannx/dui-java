// DuiJava native ABI.
//
// This header is the *only* contract between the Java library and the C++ shim, and it
// is deliberately a flat C surface: FFM cannot bind C++ classes directly, so the shim
// exposes one function per operation and represents every dui object as an opaque
// uint64_t handle (the object's address, which is also the key into the liveness
// table in guard.h).
//
// Conventions, all of them relied upon by the generated Java bindings:
//
//   * Every function returns int32_t (DuiJavaStatus). Anything that produces a value
//     writes it through an out-parameter. A handle that names a destroyed object
//     reports DUI_JAVA_ERR_DEAD; it is never dereferenced.
//   * Strings are UTF-8. Input strings are `const char*` (the Java side allocates them
//     as UTF-8 in an Arena for the duration of the call). Output strings are `char*`
//     allocated with malloc by the shim and released by the caller through
//     dui_java_free().
//   * Handles carry a kind (DuiJavaKind) so a control handle can never be cast to a
//     window pointer or the reverse.
//   * Callbacks (events, timers, posted tasks) carry an integer id that the Java side
//     owns; the C++ side never captures a managed object. A single function pointer
//     per callback shape is installed once, and the id says which handler to run.
//   * The calling convention is the platform default (C on every platform): FFM links
//     every downcall and upcall stub with it, so no Cdecl attribute is written down.

#ifndef DUI_JAVA_ABI_H_
#define DUI_JAVA_ABI_H_

#include <stdint.h>

// The by-value structs (UiRect, UiColor, ...) live in their own header so the Java side
// and the generator can include the value contract without the whole function surface.
// Every translation unit that includes abi.h gets them, which is what makes
// `DuiJavaUiRect` usable in the prototypes further down.
#include "dui_java/abi_types.h"

#ifdef __cplusplus
extern "C" {
#endif

#if defined(_WIN32)
#  if defined(DUI_JAVA_BUILDING)
#    define DUI_JAVA_API __declspec(dllexport)
#  else
#    define DUI_JAVA_API __declspec(dllimport)
#  endif
#else
#  define DUI_JAVA_API __attribute__((visibility("default")))
#endif

/** Status codes. Every function that can fail returns one of these. */
enum DuiJavaStatus
{
    DUI_JAVA_OK = 0,          /* success */
    DUI_JAVA_ERR_DEAD = 1,    /* the wrapped dui object has been destroyed */
    DUI_JAVA_ERR_ARG = 2,     /* a bad argument (null handle, unknown name, ...) */
    DUI_JAVA_ERR_STATE = 3,   /* called at the wrong point in the lifecycle */
    DUI_JAVA_ERR_NATIVE = 4   /* a C++ exception was caught and reported */
};

/** The kind of dui object a handle names, used to refuse cross-type casts.
 *
 * New kinds are appended, never renumbered: the values are mirrored in the managed
 * side's constants and in generated code. */
enum DuiJavaKind
{
    DUI_JAVA_KIND_WINDOW = 0,
    DUI_JAVA_KIND_CONTROL = 1,
    DUI_JAVA_KIND_LAYOUT = 2,   /* ui::Layout: owned by whoever installed it last */
    DUI_JAVA_KIND_MENU = 3,     /* ui::Menu: a WindowImplBase, not a factory control */
    DUI_JAVA_KIND_VALUE = 4,    /* value-like wrappers (unused in Phase 0) */
    DUI_JAVA_KIND_BITMAP = 5,   /* ui::IBitmap held in a shim-owned shared_ptr box */
    DUI_JAVA_KIND_TRAY_ICON = 6 /* ui::TrayIcon held in a shim-owned unique_ptr box */
};

/** The payload of an event, marshalled by value.
 *
 * A field-for-field projection of ui::EventArgs, except that the sender is a handle
 * rather than a pointer and the liveness question is answered here (sender_expired)
 * instead of letting the Java side dereference something that may already be gone.
 */
typedef struct DuiJavaEventArgs
{
    int32_t event_type;       /* ui::EventType */
    int32_t event_data;       /* ui::EventArgs::eventData */
    int32_t list_ctrl_type;   /* ui::EventArgs::listCtrlType */
    int32_t vk_code;          /* ui::EventArgs::vkCode */
    int32_t pt_x;             /* ui::EventArgs::ptMouse.x */
    int32_t pt_y;             /* ui::EventArgs::ptMouse.y */
    uint32_t modifier_key;    /* ui::EventArgs::modifierKey */
    uint64_t w_param;         /* ui::EventArgs::wParam */
    uint64_t l_param;         /* ui::EventArgs::lParam */
    uint64_t event_data_ptr;  /* ui::EventArgs::pEventData, as a raw address */
    uint64_t extra_data_ptr;  /* ui::EventArgs::pExtraData, as a raw address */
    uint64_t sender;          /* control handle, 0 when the sender is expired/absent */
    int32_t sender_expired;   /* 1 when ui::EventArgs::IsSenderExpired() is true */
    int32_t reserved;         /* padding, always 0 */
} DuiJavaEventArgs;

/** Event dispatch entry point installed by the Java side once, at load time.
 *
 * Returns non-zero when the handler says it handled the event (dui's own convention),
 * zero otherwise. Java exceptions are caught on the Java side and never unwind here.
 */
typedef int32_t (*DuiJavaEventHandler)(uint64_t callback_id, const DuiJavaEventArgs* args);

/** Posted-task entry point installed by the Java side once, at load time. */
typedef int32_t (*DuiJavaTaskHandler)(uint64_t task_id);

/** Tray-icon message entry point installed by the Java side once, at load time.
 *
 * A third callback shape because a tray message is not a ui::EventArgs: there is no
 * sender control and the payload is (message type, screen x, screen y). Carries the
 * same integer id, so no managed object is captured on this side.
 */
typedef void (*DuiJavaTrayIconHandler)(uint64_t callback_id, int32_t message_type, int32_t x,
                                        int32_t y);

/** Window virtuals dispatched into the managed window subclass.
 *
 * The struct is copied by the shim, so the caller may pass a stack temporary. Every
 * member may be null, in which case the shim falls back to the C++ base implementation.
 * `get_skin_*` return a shim-allocated string (see dui_java_string_dup) or null;
 * `create_control` returns a control handle, or 0 to fall back to dui's factory.
 */
typedef struct DuiJavaWindowCallbacks
{
    void* user_data;                                 /* managed identity (a long token) */
    void (*on_init_window)(void* user_data);
    void (*on_init_layout)(void* user_data);
    void (*on_pre_close_window)(void* user_data);
    void (*on_close_window)(void* user_data);
    void (*on_final_message)(void* user_data);
    char* (*get_skin_folder)(void* user_data);
    char* (*get_skin_file)(void* user_data);
    uint64_t (*create_control)(void* user_data, const char* class_name);
} DuiJavaWindowCallbacks;

/* ------------------------------------------------------------------------- */
/* Diagnostics and memory                                                    */
/* ------------------------------------------------------------------------- */

/** Install the event dispatcher. Called once, before any window exists. */
DUI_JAVA_API void dui_java_set_event_handler(DuiJavaEventHandler handler);

/** Install the posted-task dispatcher. */
DUI_JAVA_API void dui_java_set_task_handler(DuiJavaTaskHandler handler);

/** The calling thread's last error message, or an empty string. Caller frees. */
DUI_JAVA_API char* dui_java_last_error(void);

/** Release a string allocated by this library. */
DUI_JAVA_API void dui_java_free(void* memory);

/** Copy a UTF-8 string into shim-owned memory (used by callbacks that return strings). */
DUI_JAVA_API char* dui_java_string_dup(const char* text);

/** Whether the object named by the handle is still alive. 1 = alive, 0 = dead. */
DUI_JAVA_API int32_t dui_java_object_alive(uint64_t handle, int32_t kind);

/** The kind recorded for a handle, or -1 if the handle is unknown. */
DUI_JAVA_API int32_t dui_java_object_kind(uint64_t handle);

/** The display name for a ui::EventType value (e.g. "kEventClick"). Caller frees.
 *
 * dui keeps two spellings per event: the display name it returns here, and the XML
 * spelling ("click") accepted by StringToEventType and therefore by the attach calls. */
DUI_JAVA_API char* dui_java_event_type_name(int32_t event_type);

/* ------------------------------------------------------------------------- */
/* Application lifetime                                                      */
/* ------------------------------------------------------------------------- */

/** Initialise dui's global state from a resource directory. Main thread only. */
DUI_JAVA_API int32_t dui_java_startup(const char* resource_dir);

/** Pump the message loop until the last window closes or quit is called. */
DUI_JAVA_API int32_t dui_java_run(void);

/** Ask the message loop to stop. */
DUI_JAVA_API int32_t dui_java_quit(void);

/** Tear down dui's global state. Terminal: nothing works afterwards. */
DUI_JAVA_API int32_t dui_java_shutdown(void);

/** Whether the calling thread is the UI thread. */
DUI_JAVA_API int32_t dui_java_is_ui_thread(int32_t* out_is_ui_thread);

/** The backend this shim was built for: the DUI_JAVA_PLATFORM value
 * ("macos", "windows", "linux-x11", "linux-wayland", "freebsd-x11",
 * "freebsd-wayland"). A static string the caller must not free.
 *
 * The backends are not feature-equal -- Wayland has no clipboard write and no
 * client-side window resize -- so the Java code needs the name of the backend it
 * got rather than a guess from the OS. */
DUI_JAVA_API const char* dui_java_platform_string(void);

/** Start a timer; the callback id is dispatched through the task handler. */
DUI_JAVA_API int32_t dui_java_set_timer(uint64_t callback_id, uint32_t interval_ms,
                                          int32_t repeat, uint64_t owner, int32_t owner_kind,
                                          uint64_t* out_timer_id);

/** Stop a timer started by dui_java_set_timer. */
DUI_JAVA_API int32_t dui_java_kill_timer(uint64_t timer_id);

/** Queue a callback id to run on the UI thread. */
DUI_JAVA_API int32_t dui_java_post_to_ui(uint64_t callback_id, uint64_t* out_task_id);

/* ------------------------------------------------------------------------- */
/* Windows                                                                   */
/* ------------------------------------------------------------------------- */

/** Create a window whose virtuals dispatch into the managed callbacks. */
DUI_JAVA_API int32_t dui_java_managed_window_create(const DuiJavaWindowCallbacks* callbacks,
                                                      uint64_t* out_window);

/** Create the native window. Runs OnInitWindow before returning.
 *
 * width/height are the initial client size; a non-positive pair keeps dui's default
 * (800x600). They are a creation parameter rather than a SetWindowSize call because a
 * Wayland client cannot resize a toplevel window after the fact: the compositor fixes
 * its size, while the size in the creation request is what the backend builds the
 * first buffer with. */
DUI_JAVA_API int32_t dui_java_window_create_wnd(uint64_t window, const char* title,
                                                  int32_t center, int32_t width, int32_t height,
                                                  int32_t* out_created);

/** Show the window (SW_SHOW_NORMAL). */
DUI_JAVA_API int32_t dui_java_window_show(uint64_t window, int32_t* out_shown);

/** Show the window with an explicit ui::ShowWindowCommands value. */
DUI_JAVA_API int32_t dui_java_window_show_command(uint64_t window, int32_t command,
                                                    int32_t* out_shown);

/* Window appearance: the WindowBase/Window methods a pure-code window calls while it
 * builds itself. They are hand-written (the generator only covers controls) because a
 * Java window reaches them through its own virtuals, and together they are what makes a
 * managed window look like the C++ examples: caption title, OS/self-drawn shadow,
 * resize borders, caption hit area and icon. */

/** Show the framework's caption title text (WindowBase::SetShowCaptionTitle). */
DUI_JAVA_API int32_t dui_java_window_set_show_caption_title(uint64_t window, int32_t show);

/** Make the window layered, which self-drawn shadows require on some backends. */
DUI_JAVA_API int32_t dui_java_window_set_layered_window(uint64_t window, int32_t layered,
                                                         int32_t redraw, int32_t* out_ok);

/** Set the alpha of a layered window (0-255). */
DUI_JAVA_API int32_t dui_java_window_set_layered_window_alpha(uint64_t window, int32_t alpha);

/** Set the resize-border hit widths (WindowBase::SetSizeBox). */
DUI_JAVA_API int32_t dui_java_window_set_size_box(uint64_t window, DuiJavaUiRect size_box,
                                                    int32_t need_dpi_scale);

/** Set the caption/drag area (WindowBase::SetCaptionRect). */
DUI_JAVA_API int32_t dui_java_window_set_caption_rect(uint64_t window, DuiJavaUiRect caption_rect,
                                                        int32_t need_dpi_scale);

/** Load the window icon from a file path. */
DUI_JAVA_API int32_t dui_java_window_set_window_icon(uint64_t window, const char* icon_path,
                                                       int32_t* out_ok);

/** Whether the window draws an attached shadow (Window::SetShadowAttached). */
DUI_JAVA_API int32_t dui_java_window_set_shadow_attached(uint64_t window, int32_t attached);

/** Which shadow to draw: ui::Shadow::ShadowType as an int32 (Window::SetShadowType). */
DUI_JAVA_API int32_t dui_java_window_set_shadow_type(uint64_t window, int32_t shadow_type);

/** Whether a maximized window snaps to the screen edges with its shadow
 *  (Window::SetEnableShadowSnap). */
DUI_JAVA_API int32_t dui_java_window_set_enable_shadow_snap(uint64_t window, int32_t enable);

/** Set the self-drawn shadow border thickness (Window::SetShadowBorderSize). */
DUI_JAVA_API int32_t dui_java_window_set_shadow_border_size(uint64_t window, int32_t size);

/** Centre the window on the screen (WindowBase::CenterWindow). */
DUI_JAVA_API int32_t dui_java_window_center(uint64_t window);

/** Convert a client point to screen coordinates (WindowBase::ClientToScreen). */
DUI_JAVA_API int32_t dui_java_window_client_to_screen(uint64_t window, DuiJavaUiPoint point,
                                                       DuiJavaUiPoint* out_point);

/** Convert a screen point to client coordinates (WindowBase::ScreenToClient). */
DUI_JAVA_API int32_t dui_java_window_screen_to_client(uint64_t window, DuiJavaUiPoint point,
                                                       DuiJavaUiPoint* out_point);

/** Whether closing this window ends the message loop. */
DUI_JAVA_API int32_t dui_java_window_post_quit_msg_when_closed(uint64_t window, int32_t enabled);

/** Invalidate and repaint the whole window. */
DUI_JAVA_API int32_t dui_java_window_invalidate_all(uint64_t window);

/** Flush pending paints. */
DUI_JAVA_API int32_t dui_java_window_update(uint64_t window);

/** Resize the window (client size). */
DUI_JAVA_API int32_t dui_java_window_set_size(uint64_t window, int32_t width, int32_t height);

/** Set the window title. */
DUI_JAVA_API int32_t dui_java_window_set_text(uint64_t window, const char* text);

/** Ask the window to close. It is destroyed later, on the message loop. */
DUI_JAVA_API int32_t dui_java_window_close(uint64_t window, int32_t return_value);

/** Find a control by its name attribute. Writes 0 when there is no match. */
DUI_JAVA_API int32_t dui_java_window_find_control(uint64_t window, const char* name,
                                                    uint64_t* out_control);

/** Make a Box the window's root. The window takes ownership of it. */
DUI_JAVA_API int32_t dui_java_window_attach_box(uint64_t window, uint64_t box, int32_t* out_attached);

/** The managed identity (a long token) registered for a window, or 0. */
DUI_JAVA_API int32_t dui_java_window_managed_token(uint64_t window, uint64_t* out_token);

/** Bind the managed identity (a long token) to a window.
 *
 * The Java window object cannot pass itself to the C++ constructor, so the window is
 * created first and its token is attached immediately afterwards, before anything can
 * call CreateWnd (which is the first moment a virtual is dispatched).
 */
DUI_JAVA_API int32_t dui_java_window_set_managed_token(uint64_t window, uint64_t token);

/* ------------------------------------------------------------------------- */
/* Controls                                                                  */
/* ------------------------------------------------------------------------- */

/** Create a control by its dui class name against a window or a control parent. */
DUI_JAVA_API int32_t dui_java_control_create_by_name(uint64_t parent, int32_t parent_kind,
                                                       const char* class_name, uint64_t* out_control);

/** The control's dui type name (Control::GetType). Caller frees. */
DUI_JAVA_API int32_t dui_java_control_type(uint64_t control, char** out_type);

/** The control's name attribute. Caller frees. */
DUI_JAVA_API int32_t dui_java_control_name(uint64_t control, char** out_name);

/** Set the control's name attribute. */
DUI_JAVA_API int32_t dui_java_control_set_name(uint64_t control, const char* name);

/** Apply an XML-vocabulary attribute, exactly as the layout file would. */
DUI_JAVA_API int32_t dui_java_control_set_attribute(uint64_t control, const char* name,
                                                      const char* value);

/** Box::AddItem. */
DUI_JAVA_API int32_t dui_java_box_add_item(uint64_t box, uint64_t item, int32_t* out_added);

/** Box::RemoveItem. */
DUI_JAVA_API int32_t dui_java_box_remove_item(uint64_t box, uint64_t item, int32_t* out_removed);

/** Box::RemoveAllItems. */
DUI_JAVA_API int32_t dui_java_box_remove_all_items(uint64_t box);

/** Box::GetItemCount. */
DUI_JAVA_API int32_t dui_java_box_item_count(uint64_t box, uint64_t* out_count);

/* ------------------------------------------------------------------------- */
/* Events                                                                    */
/* ------------------------------------------------------------------------- */

/** Attach a handler to a control's click event. */
DUI_JAVA_API int32_t dui_java_control_attach_click(uint64_t control, uint64_t callback_id);

/** Attach a handler to a control event by its dui XML name ("click", ...). */
DUI_JAVA_API int32_t dui_java_control_attach_event(uint64_t control, const char* event_name,
                                                     uint64_t callback_id);

/** Fire a control event by name, exactly as dui does when a real input event
 * arrives. Intended for tests and automation; mouse enter/leave are routed around the
 * callback list by dui itself and are therefore not delivered. */
DUI_JAVA_API int32_t dui_java_control_send_event(uint64_t control, const char* event_name);

/** Detach every handler the given callback id installed on this control. */
DUI_JAVA_API int32_t dui_java_control_detach_event(uint64_t control, uint64_t callback_id);

/* ------------------------------------------------------------------------- */
/* Layouts                                                                   */
/*                                                                           */
/* A Layout is what a Box uses to arrange its children. Layouts are NOT      */
/* SupportWeakCallback objects, so their handles are guarded by a separate   */
/* registry (native/src/layout_guard.h): a detached layout is live until it  */
/* is freed, an installed layout expires with the container that owns it.    */
/*                                                                           */
/* Ownership is dui's and mixed, so the handover calls say it plainly:       */
/*   box_get_layout    borrows; the container keeps ownership                */
/*   box_reset_layout  installs `layout` (0 = a fresh default one) and hands */
/*                     back the PREVIOUS layout, whose ownership is now the  */
/*                     caller's -- release it with box_free_layout /         */
/*                     layout_free                                           */
/*   box_free_layout   deletes a layout that is not installed anywhere live  */
/*   layout_free       same, without needing the container handle            */
/* Freeing an installed layout is refused with ERR_ARG rather than ignored.  */
/* ------------------------------------------------------------------------- */

/** Create a detached layout. `layout_type` is a ui::LayoutType value: 0 Float (base
 * Layout), 1 HLayout, 2 VLayout, 3 HTileLayout, 4 VTileLayout, 5 HFlowLayout,
 * 6 VFlowLayout, 11 GridLayout. Any other value is ERR_ARG. */
DUI_JAVA_API int32_t dui_java_layout_create(int32_t layout_type, uint64_t* out_layout);

/** Delete a detached layout and invalidate its handle. Refused (ERR_ARG) while the
 * layout is the current layout of a live container. */
DUI_JAVA_API int32_t dui_java_layout_free(uint64_t layout);

/** The layout's ui::LayoutType. */
DUI_JAVA_API int32_t dui_java_layout_type(uint64_t layout, int32_t* out_type);

/** Layout::IsVLayout / IsHLayout / IsTileLayout. */
DUI_JAVA_API int32_t dui_java_layout_is_v(uint64_t layout, int32_t* out_value);
DUI_JAVA_API int32_t dui_java_layout_is_h(uint64_t layout, int32_t* out_value);
DUI_JAVA_API int32_t dui_java_layout_is_tile(uint64_t layout, int32_t* out_value);

/** The Box this layout is currently installed in, or 0. */
DUI_JAVA_API int32_t dui_java_layout_get_owner(uint64_t layout, uint64_t* out_box);

/** Apply an XML-vocabulary layout attribute (child_margin, child_halign, ...).
 *
 * Needs the layout to be installed first: the values are DPI-scaled and the DPI comes
 * from the owning window. Reports ERR_ARG when there is no owner. */
DUI_JAVA_API int32_t dui_java_layout_set_attribute(uint64_t layout, const char* name,
                                                     const char* value, int32_t* out_set);

/** Extra spacing between child controls (already DPI-scaled, as dui defines it). */
DUI_JAVA_API int32_t dui_java_layout_set_child_margin(uint64_t layout, int32_t margin);
DUI_JAVA_API int32_t dui_java_layout_set_child_margin_x(uint64_t layout, int32_t margin);
DUI_JAVA_API int32_t dui_java_layout_set_child_margin_y(uint64_t layout, int32_t margin);
DUI_JAVA_API int32_t dui_java_layout_get_child_margin_x(uint64_t layout,
                                                          int32_t* out_margin);
DUI_JAVA_API int32_t dui_java_layout_get_child_margin_y(uint64_t layout,
                                                          int32_t* out_margin);

/** Child alignment: a ui::HorAlignType / ui::VerAlignType value (0 left/top,
 * 1 center, 2 right/bottom). */
DUI_JAVA_API int32_t dui_java_layout_set_child_halign(uint64_t layout, int32_t align);
DUI_JAVA_API int32_t dui_java_layout_set_child_valign(uint64_t layout, int32_t align);

/** The container's current layout. Borrowed: the Box owns it. */
DUI_JAVA_API int32_t dui_java_box_get_layout(uint64_t box, uint64_t* out_layout);

/** Install `layout` (0 = a fresh default ui::Layout) and hand back the previous layout,
 * whose ownership passes to the caller (0 when there was none). */
DUI_JAVA_API int32_t dui_java_box_reset_layout(uint64_t box, uint64_t layout,
                                                 uint64_t* out_previous);

/** Box::FreeLayout: delete a layout that no live container currently installs. */
DUI_JAVA_API int32_t dui_java_box_free_layout(uint64_t box, uint64_t layout);

/* ------------------------------------------------------------------------- */
/* Menus                                                                     */
/*                                                                           */
/* Menu and MenuItem are not in dui's control factory -- Menu is a popup      */
/* WindowImplBase and MenuItem is built against a window -- so they are bound */
/* by hand. A Menu is created against a parent window and deleted by dui when */
/* it closes; Java never frees it and the handle expires on its own.          */
/* Menu owns the items added to it, and a MenuItem owns its sub-items.        */
/* ------------------------------------------------------------------------- */

/** Create a popup menu owned by dui. `related_control` (0 = none) is the control whose
 * pushed state is shown while the menu is open. */
DUI_JAVA_API int32_t dui_java_menu_create(uint64_t parent_window, uint64_t related_control,
                                            uint64_t* out_menu);

/** Show the menu laid out from `xml` beneath the resource root, at screen x/y.
 * `popup_pos_type` is a ui::MenuPopupPosType value; `no_focus` avoids grabbing focus. */
DUI_JAVA_API int32_t dui_java_menu_show(uint64_t menu, const char* xml, int32_t x,
                                          int32_t y, int32_t popup_pos_type, int32_t no_focus);

/** Where the menu's resources are looked up (defaults to "menu"). */
DUI_JAVA_API int32_t dui_java_menu_set_skin_folder(uint64_t menu, const char* folder);

/** XML template and node name used for multi-level submenus. */
DUI_JAVA_API int32_t dui_java_menu_set_sub_menu_xml(uint64_t menu, const char* xml,
                                                      const char* node);

/** Append a top-level item (the menu takes ownership), or insert it at `index`. */
DUI_JAVA_API int32_t dui_java_menu_add_menu_item(uint64_t menu, uint64_t item,
                                                   int32_t* out_added);
DUI_JAVA_API int32_t dui_java_menu_add_menu_item_at(uint64_t menu, uint64_t item,
                                                      int32_t index, int32_t* out_added);

/** Remove an item (by handle or position); ownership returns to the caller. */
DUI_JAVA_API int32_t dui_java_menu_remove_menu_item(uint64_t menu, uint64_t item,
                                                      int32_t* out_removed);
DUI_JAVA_API int32_t dui_java_menu_remove_menu_item_at(uint64_t menu, int32_t index,
                                                         int32_t* out_removed);

/** Add a plain control to the menu (a separator, most often). The menu owns it. */
DUI_JAVA_API int32_t dui_java_menu_add_menu_control(uint64_t menu, uint64_t control,
                                                      int32_t* out_added);

/** Number of top-level items, and one item by position (borrowed handle). */
DUI_JAVA_API int32_t dui_java_menu_item_count(uint64_t menu, uint64_t* out_count);
DUI_JAVA_API int32_t dui_java_menu_get_item_at(uint64_t menu, uint64_t index,
                                                 uint64_t* out_item);

/** Close the menu (and its submenus). dui destroys the popup window afterwards. */
DUI_JAVA_API int32_t dui_java_menu_close(uint64_t menu);

/** Create a menu item. `window` is the owning window, or a Menu handle (Menu derives
 * from Window); the item is not in a menu until add_menu_item is called. */
DUI_JAVA_API int32_t dui_java_menu_item_create(uint64_t window, uint64_t* out_item);

/** Nest a sub-item under this item (the parent item takes ownership). */
DUI_JAVA_API int32_t dui_java_menu_item_add_sub_menu_item(uint64_t item, uint64_t sub_item,
                                                            int32_t* out_added);
DUI_JAVA_API int32_t dui_java_menu_item_add_sub_menu_item_at(uint64_t item,
                                                               uint64_t sub_item,
                                                               int32_t index,
                                                               int32_t* out_added);

/** Remove a sub-item by handle or position; ownership returns to the caller. */
DUI_JAVA_API int32_t dui_java_menu_item_remove_sub_menu_item(uint64_t item,
                                                               uint64_t sub_item,
                                                               int32_t* out_removed);
DUI_JAVA_API int32_t dui_java_menu_item_remove_sub_menu_item_at(uint64_t item,
                                                                  int32_t index,
                                                                  int32_t* out_removed);

/** Remove every sub-item. */
DUI_JAVA_API int32_t dui_java_menu_item_remove_all_sub_menu_items(uint64_t item);

/** Number of sub-items, and one sub-item by position (borrowed handle). */
DUI_JAVA_API int32_t dui_java_menu_item_sub_item_count(uint64_t item, uint64_t* out_count);
DUI_JAVA_API int32_t dui_java_menu_item_get_sub_item_at(uint64_t item, uint64_t index,
                                                          uint64_t* out_item);

/* ------------------------------------------------------------------------- */
/* Window events                                                             */
/*                                                                           */
/* One attach export per ui::WindowBase::AttachWindow* method (36 of them),  */
/* named after the dui method: AttachWindowKeyDownMsg is                     */
/* dui_java_window_attach_key_down_msg. Every one has the same shape and    */
/* takes the managed callback id, which is also dui's EventCallbackID, so    */
/* dui_java_window_detach_event can remove the bridges again.               */
/*                                                                           */
/* Two AttachWindow* methods are deliberately absent: DisplayScaleChanged and */
/* DisplayResolutionChanged are declared in dui's headers but not defined in */
/* libdui.a on macOS (the sibling bindings drop them the same way), so a shim */
/* calling them would fail to link. Their data is still reachable through    */
/* DpiManager at the managed layer.                                          */
/*                                                                           */
/* Window events belong to the window, not to a control, and the set is      */
/* fixed, which is why they are hand-written rather than generated.          */
/* ------------------------------------------------------------------------- */

#define DUI_JAVA_DECLARE_WINDOW_ATTACH(suffix)                                  \
    DUI_JAVA_API int32_t dui_java_window_attach_##suffix(uint64_t window,      \
                                                           uint64_t callback_id)

/** Window creation (wParam: 1 for a modal dialog, 0 for a normal window). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(create_msg);
/** Window close (wParam: exit code). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(close_msg);
/** First display, after layout finished. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(first_shown);
/** Show state changed (wParam: 1 shown, 0 hidden). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(show_window_msg);
/** Paint. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(paint_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(enter_fullscreen_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(exit_fullscreen_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(maximized_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(minimized_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(restored_msg);
/** Position and/or size changed. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(pos_changed_msg);
/** Size changed (wParam: ui::WindowSizeType). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(size_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(move_msg);
/** Focus gained/lost (wParam: WindowBase* as a raw address). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(set_focus_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(kill_focus_msg);
/** Cursor is about to be set. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(set_cursor_msg);
/** Key down/up (vkCode, modifierKey in the event payload). */
DUI_JAVA_DECLARE_WINDOW_ATTACH(key_down_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(key_up_msg);
/** Mouse wheel (eventData is the delta), move, hover, leave. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(mouse_wheel_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(mouse_move_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(mouse_hover_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(mouse_leave_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(l_button_down_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(l_button_up_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(l_button_dbl_click_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(r_button_down_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(r_button_up_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(r_button_dbl_click_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(m_button_down_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(m_button_up_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(m_button_dbl_click_msg);
/** Mouse capture lost. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(capture_changed_msg);
/** Drag and drop into the window. */
DUI_JAVA_DECLARE_WINDOW_ATTACH(drop_enter_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(drop_over_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(drop_msg);
DUI_JAVA_DECLARE_WINDOW_ATTACH(drop_leave_msg);

#undef DUI_JAVA_DECLARE_WINDOW_ATTACH

/** Remove every window-event bridge carrying this callback id.
 *
 * dui's WindowBase detaches by callback id (DetachWindowEventCallbackByID), not by event
 * type, so this removes all events the id was attached to -- normally exactly one, since
 * each managed handler gets its own id. */
DUI_JAVA_API int32_t dui_java_window_detach_event(uint64_t window, uint64_t callback_id);

/* ------------------------------------------------------------------------- */
/* Value types                                                               */
/*                                                                           */
/* dui's small value classes cross the boundary as the plain structs in      */
/* dui_java/abi_types.h; the two functions below are the self-check the      */
/* managed test suite uses to prove the Java and C++ sides still agree on    */
/* field order, field size and the marshalling rules.                       */
/* ------------------------------------------------------------------------- */

/** Install the tray-icon message dispatcher. */
DUI_JAVA_API void dui_java_set_tray_icon_handler(DuiJavaTrayIconHandler handler);

/** The ABI size of one value struct (sizeof DuiJavaUiX). */
DUI_JAVA_API int32_t dui_java_value_size(int32_t type, int32_t* out_size);

/** Marshal a value blob to its dui class and back, writing the result to `out`.
 *
 * `type` is a DuiJavaValueType; `in`/`out` point at the matching DuiJavaUiX struct.
 * Sizes must equal dui_java_value_size's answer or nothing is written and out_ok is 0.
 * out_ok is 1 only when the values came back equal (for UiFont the name is compared by
 * content and the returned `font_name` is a fresh allocation the caller must release
 * with dui_java_free). A null `out` is allowed and writes nothing. Needs no Startup.
 */
DUI_JAVA_API int32_t dui_java_value_roundtrip(int32_t type, const void* in, int32_t in_size,
                                                void* out, int32_t out_size, int32_t* out_ok);

/* ------------------------------------------------------------------------- */
/* Media, utilities and managers                                             */
/*                                                                           */
/* These are not control methods and are not generated, so their declarations  */
/* live in their own header: it keeps the (large) generated control surface and */
/* the hand-written media surface from colliding in review. Included here so a  */
/* consumer of abi.h sees the whole ABI.                                       */
/* ------------------------------------------------------------------------- */
#include "dui_java/abi_media.h"

#ifdef __cplusplus
} /* extern "C" */
#endif

#endif /* DUI_JAVA_ABI_H_ */
