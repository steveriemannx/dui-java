// The managed window: a C++ subclass of ui::WindowImplBase whose virtuals dispatch into
// the Java window object, plus the flat ABI operations on a window handle.
//
// This is the trampoline both sibling bindings need for the same reason: a Java window
// is a plain Java object standing in for a C++ one, and the C++ virtual calls have to
// come back across the boundary. Two overrides are deliberately unlike the rest, and
// they are the two things a future change is most likely to get wrong:
//
//   OnInitWindow   Java code runs first and the C++ base runs *unconditionally
//                  after*. WindowImplBase::OnInitWindow binds the caption buttons, which
//                  only exist once the control tree has been built -- and for a
//                  pure-code window the Java body is what builds that tree. Running
//                  the base first would leave the window with no working caption
//                  buttons. This mirrors examples/hello_code/MainForm.cpp, which does
//                  its own work and calls BaseClass::OnInitWindow() last.
//
//   OnFinalMessage Not dispatched as an override of the user's own: the Java side is
//                  told once, so it can release its token, and then the C++ base runs
//                  dui's own teardown (which deletes the window). By the time
//                  this runs ClearWindow() has already destroyed the whole control
//                  tree, so nothing there may touch a control.

#include "common.h"
#include "events.h"
#include "guard.h"
#include "marshal.h"


#include <dui/dui.h>

#include <cstdlib>
#include <cstring>
#include <memory>
#include <string>

namespace dui_java
{

namespace
{

class ManagedWindowImplBase final : public ui::WindowImplBase
{
public:
    explicit ManagedWindowImplBase(const DuiJavaWindowCallbacks& callbacks)
        : m_callbacks(callbacks)
    {
    }

    ~ManagedWindowImplBase() override = default;

    /** The managed identity token (a long) the Java side registered for this window. */
    uint64_t ManagedToken() const
    {
        return static_cast<uint64_t>(reinterpret_cast<uintptr_t>(m_callbacks.user_data));
    }

    /** Attach the managed identity. Done right after construction, because the Java
     * window cannot pass `this` through the C++ constructor: the token is bound with
     * dui_java_window_set_managed_token as soon as the native window exists. */
    void SetManagedToken(uint64_t token)
    {
        m_callbacks.user_data = reinterpret_cast<void*>(static_cast<uintptr_t>(token));
    }

    // --- skin: managed value first, C++ base as the fallback -----------------
    std::string GetSkinFolder() override
    {
        return ManagedString(m_callbacks.get_skin_folder, false);
    }

    std::string GetSkinFile() override
    {
        return ManagedString(m_callbacks.get_skin_file, true);
    }

    // --- overridable, with the C++ base always chained afterwards ------------
    void OnInitWindow() override
    {
        Invoke(m_callbacks.on_init_window);
        ui::WindowImplBase::OnInitWindow();
    }

    void OnInitLayout() override
    {
        Invoke(m_callbacks.on_init_layout);
        ui::WindowImplBase::OnInitLayout();
    }

    void OnPreCloseWindow() override
    {
        Invoke(m_callbacks.on_pre_close_window);
        ui::WindowImplBase::OnPreCloseWindow();
    }

    void OnCloseWindow() override
    {
        Invoke(m_callbacks.on_close_window);
        ui::WindowImplBase::OnCloseWindow();
    }

    ui::Control* CreateControl(const std::string& strClass) override
    {
        if (m_callbacks.create_control != nullptr)
        {
            const uint64_t handle = m_callbacks.create_control(m_callbacks.user_data, strClass.c_str());
            if (handle != 0)
            {
                return static_cast<ui::Control*>(Pointer(handle));
            }
        }
        return ui::WindowImplBase::CreateControl(strClass);
    }

    // --- teardown -----------------------------------------------------------
    void OnFinalMessage() override
    {
        Invoke(m_callbacks.on_final_message);
        ui::WindowImplBase::OnFinalMessage();
    }

private:
    void Invoke(void (*callback)(void*)) const
    {
        if (callback != nullptr)
        {
            callback(m_callbacks.user_data);
        }
    }

    std::string ManagedString(char* (*callback)(void*), bool is_file)
    {
        if (callback != nullptr)
        {
            char* value = callback(m_callbacks.user_data);
            if (value != nullptr)
            {
                std::string result(value);
                FreeString(value);
                return result;
            }
        }
        return is_file ? ui::WindowImplBase::GetSkinFile() : ui::WindowImplBase::GetSkinFolder();
    }

    DuiJavaWindowCallbacks m_callbacks;
};

ui::WindowImplBase* RequireManagedWindow(uint64_t handle)
{
    return RequireLive<ui::WindowImplBase>(handle, DUI_JAVA_KIND_WINDOW);
}

} // namespace

} // namespace dui_java

using namespace dui_java;

extern "C" DUI_JAVA_API int32_t dui_java_managed_window_create(
    const DuiJavaWindowCallbacks* callbacks, uint64_t* out_window)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        if (callbacks == nullptr || out_window == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "managed window create needs callbacks and an out handle");
        }
        auto* window = new ManagedWindowImplBase(*callbacks);
        NoteIfTracked(window, DUI_JAVA_KIND_WINDOW);
        *out_window = MakeHandle(window);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_create_wnd(uint64_t window, const char* title,
                                                             int32_t center, int32_t width,
                                                             int32_t height, int32_t* out_created)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_created == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_created is null");
        }
        ui::WindowCreateParam createParam(Utf8(title), center != 0);
        // A non-positive pair means "dui's default", which is what a caller that does not
        // care about the initial size passes.
        if ((width > 0) && (height > 0))
        {
            createParam.m_nWidth = width;
            createParam.m_nHeight = height;
        }
        const bool created = form->CreateWnd(nullptr, createParam);
        *out_created = created ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_show(uint64_t window, int32_t* out_shown)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_shown == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_shown is null");
        }
        *out_shown = form->ShowWindow(ui::kSW_SHOW_NORMAL) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_show_command(uint64_t window, int32_t command,
                                                               int32_t* out_shown)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_shown == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_shown is null");
        }
        *out_shown = form->ShowWindow(static_cast<ui::ShowWindowCommands>(command)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_show_caption_title(uint64_t window,
                                                                         int32_t show)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetShowCaptionTitle(show != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_layered_window(uint64_t window, int32_t layered,
                                                                    int32_t redraw, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_ok is null");
        }
        *out_ok = form->SetLayeredWindow(layered != 0, redraw != 0) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_layered_window_alpha(uint64_t window,
                                                                           int32_t alpha)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetLayeredWindowAlpha(alpha);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_size_box(uint64_t window,
                                                               DuiJavaUiRect size_box,
                                                               int32_t need_dpi_scale)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetSizeBox(
            marshal::ToUiRect(size_box), need_dpi_scale != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_caption_rect(uint64_t window,
                                                                   DuiJavaUiRect caption_rect,
                                                                   int32_t need_dpi_scale)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetCaptionRect(
            marshal::ToUiRect(caption_rect), need_dpi_scale != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_window_icon(uint64_t window,
                                                                  const char* icon_path,
                                                                  int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_ok is null");
        }
        *out_ok = form->SetWindowIcon(Utf8(icon_path)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_shadow_attached(uint64_t window,
                                                                     int32_t attached)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetShadowAttached(attached != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_shadow_type(uint64_t window,
                                                                  int32_t shadow_type)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetShadowType(
            static_cast<ui::Shadow::ShadowType>(shadow_type));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_enable_shadow_snap(uint64_t window,
                                                                          int32_t enable)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetEnableShadowSnap(enable != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_center(uint64_t window)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->CenterWindow();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_client_to_screen(uint64_t window,
                                                                  DuiJavaUiPoint point,
                                                                  DuiJavaUiPoint* out_point)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_point == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_point is null");
        }
        ui::UiPoint converted = marshal::ToUiPoint(point);
        form->ClientToScreen(converted);
        *out_point = marshal::FromUiPoint(converted);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_screen_to_client(uint64_t window,
                                                                  DuiJavaUiPoint point,
                                                                  DuiJavaUiPoint* out_point)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_point == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_point is null");
        }
        ui::UiPoint converted = marshal::ToUiPoint(point);
        form->ScreenToClient(converted);
        *out_point = marshal::FromUiPoint(converted);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_shadow_border_size(uint64_t window,
                                                                          int32_t size)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetShadowBorderSize(size);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_post_quit_msg_when_closed(uint64_t window,
                                                                            int32_t enabled)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->PostQuitMsgWhenClosed(enabled != 0);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_invalidate_all(uint64_t window)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->InvalidateAll();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_update(uint64_t window)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->UpdateWindow();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_size(uint64_t window, int32_t width,
                                                           int32_t height)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetWindowSize(width, height);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_text(uint64_t window, const char* text)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->SetText(Utf8(text));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_close(uint64_t window, int32_t return_value)
{
    return Guarded([&]() -> int32_t
    {
        RequireManagedWindow(window)->CloseWnd(return_value);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_find_control(uint64_t window, const char* name,
                                                               uint64_t* out_control)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_control == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_control is null");
        }
        ui::Control* control = form->FindControl(Utf8(name));
        if (control != nullptr)
        {
            // Recorded here because this is the first moment the Java side can learn of
            // it: a pointer it never received from a dui call would read as dead.
            NoteIfTracked(control, DUI_JAVA_KIND_CONTROL);
            *out_control = MakeHandle(control);
        }
        else
        {
            *out_control = 0;
        }
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_attach_box(uint64_t window, uint64_t box,
                                                             int32_t* out_attached)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        auto* root = RequireLive<ui::Box>(box, DUI_JAVA_KIND_CONTROL);
        if (out_attached == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_attached is null");
        }
        // The window takes over the root box from here and destroys it on teardown.
        *out_attached = form->AttachBox(root) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_managed_token(uint64_t window, uint64_t* out_token)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        if (out_token == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_token is null");
        }
        auto* managed = dynamic_cast<ManagedWindowImplBase*>(form);
        *out_token = managed != nullptr ? managed->ManagedToken() : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_window_set_managed_token(uint64_t window,
                                                                    uint64_t token)
{
    return Guarded([&]() -> int32_t
    {
        auto* form = RequireManagedWindow(window);
        auto* managed = dynamic_cast<ManagedWindowImplBase*>(form);
        if (managed == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "the window is not a managed window");
        }
        managed->SetManagedToken(token);
        return DUI_JAVA_OK;
    });
}
