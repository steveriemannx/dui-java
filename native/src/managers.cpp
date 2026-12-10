// The managers hanging off dui's GlobalManager: named colours, the language table, the
// open-window list, the font/icon tables and DPI awareness.
//
// GlobalManager is where dui keeps its process-wide state, and its accessors are the only
// entry points into it. They are populated by dui_java_startup(), which is why every
// export here (except the one-shot dpi_set that is meant to run *before* Startup) checks
// RequireInitialised() and fails with a clear status instead of reading half-built state.
//
// There is no manager object handle and no ownership to hand out: dui's managers are
// statics reached through a singleton, so each capability is one function, the same shape
// the sibling bindings chose. The two outputs that do cross as pointers are:
//   * a string          -> char** out, shim-allocated, caller frees with dui_java_free;
//   * the window list   -> uint64_t* out plus count, shim-allocated, caller frees with
//                          dui_java_free (the windows themselves stay owned by dui).
//
// What is left out, and why: GetRenderFactory is the renderer dui itself drives; the image
// cache is covered by image decoding; Icon/Cursor/MemoryResources have no call a Java
// caller would make (their names are used as attribute strings, and resources are set up
// at Startup).
//
// Threading: all of these read or write dui's global tables, so they are UI-thread-only
// (RequireUIThread), except dpi_set which is a process-level call meant to be made on the
// main thread before dui initialises its own DPI state.

#include "common.h"
#include "guard.h"

#include <dui/dui.h>
#include <dui/Core/ColorManager.h>
#include <dui/Core/DpiAwareness.h>
#include <dui/Core/DpiManager.h>
#include <dui/Core/FontManager.h>
#include <dui/Core/IconManager.h>
#include <dui/Core/LangManager.h>
#include <dui/Core/WindowManager.h>

#include <cstdlib>
#include <string>
#include <vector>

namespace dui_java
{

namespace
{

/** GlobalManager. Called only after RequireInitialised(), so this cannot observe a
 * half-constructed singleton. */
ui::GlobalManager& Manager()
{
    return ui::GlobalManager::Instance();
}

/** Pack a dui colour into the 0xAARRGGBB word the ABI carries. */
uint32_t ToArgb(const ui::UiColor& color)
{
    return static_cast<uint32_t>(color.GetARGB());
}

/** The inverse of ToArgb: the ABI passes the same packed word. */
ui::UiColor FromArgb(uint32_t argb)
{
    return ui::UiColor(static_cast<ui::UiColor::ARGB>(argb));
}

} // namespace

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// Colours
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_color_get(const char* name, uint32_t* out_argb)
{
    return Guarded([&]() -> int32_t
    {
        if (out_argb == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_argb is null");
        }
        RequireInitialised();
        RequireUIThread();
        // An unknown name yields dui's empty (transparent black) colour, exactly like the
        // colour attribute path -- this is a lookup, not a validation.
        *out_argb = ToArgb(Manager().Color().GetColor(Utf8(name)));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_color_add(const char* name, uint32_t argb)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        Manager().Color().AddColor(Utf8(name), FromArgb(argb));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_parse_color(const char* text,
                                                       uint32_t* out_argb)
{
    return Guarded([&]() -> int32_t
    {
        if (out_argb == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_argb is null");
        }
        RequireInitialised();
        RequireUIThread();
        *out_argb = ToArgb(ui::ColorManager::ConvertToUiColor(Utf8(text)));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Language
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_language_load(const char* file_name,
                                                         int32_t* out_loaded)
{
    return Guarded([&]() -> int32_t
    {
        if (out_loaded == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_loaded is null");
        }
        RequireInitialised();
        RequireUIThread();
        // An empty language directory means "reuse the one Startup established", which is
        // the only spelling that works in both the local-files and embedded-resources
        // modes (in the latter there is no directory to join).
        *out_loaded = Manager().ReloadLanguage(ui::FilePath(), Utf8(file_name)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_language_translate(const char* id,
                                                              char** out_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text is null");
        }
        RequireInitialised();
        RequireUIThread();
        // No fallback to the id: dui returns an empty string for an unknown id, and the
        // Java side documents that the caller must check.
        *out_text = DupString(Manager().Lang().GetStringViaID(Utf8(id)));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Windows
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_windows(uint64_t** out_windows,
                                                   int32_t* out_count)
{
    return Guarded([&]() -> int32_t
    {
        if (out_windows == nullptr || out_count == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_windows/out_count is null");
        }
        *out_windows = nullptr;
        *out_count = 0;
        RequireInitialised();
        RequireUIThread();

        // get() rather than the ControlPtrT itself: the ABI carries the raw address, and
        // the framework keeps ownership. Noting each one here is what makes a window
        // created before the Java side saw it wrappable (and refreshes the liveness
        // entry for the ones that were already known).
        const std::vector<ui::WindowPtr> windows = Manager().Windows().GetAllWindowList();
        if (windows.empty())
        {
            return DUI_JAVA_OK;
        }

        auto* handles = static_cast<uint64_t*>(std::malloc(sizeof(uint64_t) * windows.size()));
        if (handles == nullptr)
        {
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not allocate the window list");
        }
        int32_t count = 0;
        for (const ui::WindowPtr& window : windows)
        {
            ui::Window* raw = window.get();
            if (raw == nullptr)
            {
                continue;
            }
            NoteIfTracked(raw, DUI_JAVA_KIND_WINDOW);
            handles[count++] = MakeHandle(raw);
        }
        if (count == 0)
        {
            std::free(handles);
            return DUI_JAVA_OK;
        }
        *out_windows = handles;
        *out_count = count;
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Fonts and icons
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_font_has(const char* font_id, int32_t* out_has)
{
    return Guarded([&]() -> int32_t
    {
        if (out_has == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_has is null");
        }
        RequireInitialised();
        RequireUIThread();
        *out_has = Manager().Font().HasFontId(Utf8(font_id)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_icon_add(const char* image_string,
                                                    int32_t* out_icon_id)
{
    return Guarded([&]() -> int32_t
    {
        if (out_icon_id == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_icon_id is null");
        }
        RequireInitialised();
        RequireUIThread();
        // AddIcon returns dui's icon id, or 0 when the image string could not be loaded.
        *out_icon_id = static_cast<int32_t>(Manager().Icon().AddIcon(Utf8(image_string)));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// DPI
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_dpi_is_aware(int32_t* out_aware)
{
    return Guarded([&]() -> int32_t
    {
        if (out_aware == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_aware is null");
        }
        RequireInitialised();
        RequireUIThread();
        *out_aware = Manager().Dpi().IsDpiAware() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_dpi_awareness(int32_t* out_mode)
{
    return Guarded([&]() -> int32_t
    {
        if (out_mode == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_mode is null");
        }
        RequireInitialised();
        RequireUIThread();
        *out_mode = static_cast<int32_t>(Manager().Dpi().GetDpiAwareness());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_dpi_set(int32_t mode, int32_t* out_actual)
{
    return Guarded([&]() -> int32_t
    {
        if (out_actual == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_actual is null");
        }
        if (!IsOnMainThread())
        {
            Fail(DUI_JAVA_ERR_STATE, "the DPI awareness mode must be set on the main thread");
        }
        // Process-level and effectively one-shot: dui's Startup initialises its own
        // DpiManager, so this only takes effect when it runs before Startup. The platform
        // degrades the request step by step, and GetDpiAwareness reports what was
        // actually obtained.
        ui::DpiAwareness awareness;
        awareness.InitDpiAwareness(static_cast<ui::DpiAwarenessMode>(mode));
        *out_actual = static_cast<int32_t>(awareness.GetDpiAwareness());
        return DUI_JAVA_OK;
    });
}
