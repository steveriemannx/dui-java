// The platform-services half of the utility surface: paths, the clipboard, the system
// dialogs, the message box and the tray icon.
//
// None of these belongs to a control tree. Three of them are value-like or stateless
// (FilePath, Clipboard, SystemUtil are a plain class and bundles of statics), so they
// need no handle at all; the tray icon is the opposite: dui creates it as a unique_ptr
// and never destroys it, so the shim owns it in a box with kind
// DUI_JAVA_KIND_TRAY_ICON, and dui_java_tray_icon_destroy is the only release path
// (that is what the managed TrayIcon.Dispose calls).
//
// Ownership rules for the string outputs, all of them malloc'd by DupString and released
// by the caller through dui_java_free:
//   * one path                -> char** out      (null when cancelled)
//   * several paths           -> char** array    (released with dui_java_string_array_free)
//   * clipboard / translated -> char** out
// A cancelled dialog is NOT an error: status DUI_JAVA_OK with *out_ok = 0.
//
// Threading: FilePath operations touch only std::filesystem and dui's path wrapper, so
// they are safe from any thread and need no Startup. Everything that reaches the platform
// (clipboard, dialogs, message box, tray icon) is UI-thread-only, which each export
// enforces and the declarations in abi_media.h say.
//
// Tray message routing is the same integer-id scheme as the event bridge: the C++ lambda
// captures the callback id and nothing else, and a single function pointer installed by
// dui_java_set_tray_icon_handler dispatches into the managed table. No managed object is
// captured, and no C++ exception may unwind into dui's message loop.

#include "common.h"
#include "guard.h"

#include <dui/dui.h>
#include <dui/Utils/FileDialog.h>

#include <cstdlib>
#include <filesystem>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <utility>
#include <vector>

namespace dui_java
{

namespace
{

/** The live window a dialog/message box should be parented to, or nullptr for the "no
 * parent" spelling (handle 0). Anything else must be a live window of kind
 * DUI_JAVA_KIND_WINDOW. */
ui::Window* OptionalWindow(uint64_t handle)
{
    if (handle == 0)
    {
        return nullptr;
    }
    return RequireLive<ui::Window>(handle, DUI_JAVA_KIND_WINDOW);
}

/** Turn the two parallel filter arrays into dui's FileType list.
 *
 * The ABI takes parallel arrays rather than an array of structs because the Java side
 * hands over a char** it builds in an Arena; the pairing is by index and the lengths
 * must match. */
std::vector<ui::FileDialog::FileType> ToFileTypes(const char** names, const char** patterns,
                                                  int32_t count)
{
    std::vector<ui::FileDialog::FileType> result;
    if (count <= 0)
    {
        return result;
    }
    if (names == nullptr || patterns == nullptr)
    {
        Fail(DUI_JAVA_ERR_ARG, "file type count is positive but names/patterns is null");
    }
    result.reserve(static_cast<std::size_t>(count));
    for (int32_t index = 0; index < count; ++index)
    {
        ui::FileDialog::FileType file_type;
        file_type.szName = Utf8(names[index]);
        file_type.szExt = Utf8(patterns[index]);
        result.push_back(std::move(file_type));
    }
    return result;
}

/** Allocate a `char*[count]` of copies, every element and the array itself malloc'd.
 *
 * This is the layout dui_java_string_array_free expects: it walks count elements and
 * then frees the array. Partial failure frees what was already built. */
char** DupStringArray(const std::vector<std::string>& items)
{
    if (items.empty())
    {
        return nullptr;
    }
    auto** array = static_cast<char**>(std::malloc(sizeof(char*) * items.size()));
    if (array == nullptr)
    {
        Fail(DUI_JAVA_ERR_NATIVE, "dui: could not allocate the string array");
    }
    for (std::size_t index = 0; index < items.size(); ++index)
    {
        array[index] = DupString(items[index]);
        if (array[index] == nullptr)
        {
            for (std::size_t built = 0; built < index; ++built)
            {
                std::free(array[built]);
            }
            std::free(array);
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not allocate a string in the array");
        }
    }
    return array;
}

/** The path as dui's own lexical normalisation produces it.
 *
 * FilePath's one-argument constructor stores the string as given (that is what the sibling
 * bindings' to_string exposes), but the managed FilePath promises the normalised form, and
 * it is the more useful answer: separators and "." / ".." components are resolved
 * lexically, without touching the filesystem. */
ui::FilePath NormalizedPath(const char* path)
{
    return ui::FilePathUtil::NormalizeFilePath(ui::FilePath(Utf8(path)));
}

/** The strings of a FilePath vector, in order, for DupStringArray. */
std::vector<std::string> PathStrings(const std::vector<ui::FilePath>& paths)
{
    std::vector<std::string> result;
    result.reserve(paths.size());
    for (const ui::FilePath& path : paths)
    {
        result.push_back(path.ToString());
    }
    return result;
}

} // namespace

// ---------------------------------------------------------------------------
// Tray-icon boxes
//
// Same shape as media.cpp's bitmap boxes: the handle is the box address, the box holds
// the unique_ptr and a keep-alive flag guard.h watches, so object_alive() answers and a
// destroyed icon reports ERR_DEAD. The callback dispatcher is one process-wide pointer
// installed once by the Java bootstrap (NativeBootstrap).
// ---------------------------------------------------------------------------

namespace
{

/** The shim box behind a DUI_JAVA_KIND_TRAY_ICON handle. */
struct TrayIconBox
{
    std::shared_ptr<ui::WeakFlag> keep_alive;
    std::unique_ptr<ui::TrayIcon> icon;
    uint64_t callback_id = 0;
};

std::mutex g_tray_mutex;
std::unordered_map<const void*, std::shared_ptr<TrayIconBox>> g_tray_icons;

/** Resolve a tray handle to its live box, or fail with ERR_DEAD.
 *
 * Keeps a shared_ptr copy so the icon cannot be destroyed (from another handle's release)
 * while this call is in flight. UI-thread-only, like every dui tray call. */
std::shared_ptr<TrayIconBox> RequireTrayIconBox(uint64_t handle)
{
    RequireUIThread();
    if (handle == 0)
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped tray icon has been destroyed");
    }
    std::lock_guard<std::mutex> lock(g_tray_mutex);
    const auto found = g_tray_icons.find(Pointer(handle));
    if (found == g_tray_icons.end())
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped tray icon has been destroyed");
    }
    return found->second;
}

} // namespace

/** The tray message dispatcher installed by the Java side. Written once at load time
 * and read from dui's message loop; a plain pointer is enough for that one-write pattern
 * and avoids any allocation or locking on the dispatch path. */
DuiJavaTrayIconHandler g_tray_handler = nullptr;

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// FilePath: value-like operations, no handle and no Startup
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_filepath_flags(const char* path,
                                                          int32_t* out_flags)
{
    return Guarded([&]() -> int32_t
    {
        if (out_flags == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_flags is null");
        }
        const ui::FilePath file_path(Utf8(path));
        int32_t flags = 0;
        if (file_path.IsEmpty())
        {
            flags |= DUI_JAVA_FILEPATH_EMPTY;
        }
        if (file_path.IsRelativePath())
        {
            flags |= DUI_JAVA_FILEPATH_RELATIVE;
        }
        if (file_path.IsAbsolutePath())
        {
            flags |= DUI_JAVA_FILEPATH_ABSOLUTE;
        }
        if (file_path.IsExistsPath())
        {
            flags |= DUI_JAVA_FILEPATH_EXISTS_PATH;
        }
        if (file_path.IsExistsFile())
        {
            flags |= DUI_JAVA_FILEPATH_EXISTS_FILE;
        }
        if (file_path.IsExistsDirectory())
        {
            flags |= DUI_JAVA_FILEPATH_EXISTS_DIRECTORY;
        }
        *out_flags = flags;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_to_string(const char* path,
                                                              char** out_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text is null");
        }
        *out_text = DupString(NormalizedPath(path).ToString());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_file_name(const char* path,
                                                              char** out_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text is null");
        }
        *out_text = DupString(NormalizedPath(path).GetFileName());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_file_extension(const char* path,
                                                                   char** out_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text is null");
        }
        *out_text = DupString(NormalizedPath(path).GetFileExtension());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_parent_path(const char* path,
                                                                char** out_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text is null");
        }
        *out_text = DupString(NormalizedPath(path).GetParentPath().ToString());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_join(const char* left,
                                                         const char* right,
                                                         char** out_path)
{
    return Guarded([&]() -> int32_t
    {
        if (out_path == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_path is null");
        }
        const ui::FilePath joined =
            ui::FilePathUtil::JoinFilePath(ui::FilePath(Utf8(left)),
                                           ui::FilePath(Utf8(right)));
        *out_path = DupString(joined.ToString());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_absolute(const char* path,
                                                             char** out_path)
{
    return Guarded([&]() -> int32_t
    {
        if (out_path == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_path is null");
        }
        // dui::FilePath wraps std::filesystem::path, so "absolute" is exactly what
        // std::filesystem::absolute computes: the path resolved against the process's
        // current working directory (no filesystem access, lexical only).
        //
        // The round trip goes through the wide form on purpose: FilePath::ToString() is
        // UTF-8 on every platform, while std::filesystem::path's narrow constructor is
        // the platform's native encoding (ANSI/MBCS on Windows), which would mangle a
        // non-ASCII path there. FilePath's wide constructor/factory handles the UTF-8
        // conversion back, so the result stays UTF-8 on both sides.
        const ui::FilePath file_path(Utf8(path));
        std::error_code error;
        const std::filesystem::path absolute =
            std::filesystem::absolute(std::filesystem::path(file_path.ToStringW()), error);
        if (error)
        {
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not make the path absolute: "
                                           + error.message());
        }
        *out_path = DupString(ui::FilePath(absolute.wstring(), /*bLexicallyNormal=*/true)
                                  .ToString());
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_filepath_create_directories(const char* path,
                                                                       int32_t* out_created)
{
    return Guarded([&]() -> int32_t
    {
        if (out_created == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_created is null");
        }
        *out_created = ui::FilePathUtil::CreateDirectories(Utf8(path)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// Clipboard and system utilities
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_clipboard_get_text(char** out_text,
                                                              int32_t* out_has_text)
{
    return Guarded([&]() -> int32_t
    {
        if (out_text == nullptr || out_has_text == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_text/out_has_text is null");
        }
        *out_text = nullptr;
        RequireUIThread();
        std::string text;
        if (!ui::Clipboard::GetClipboardText(text))
        {
            // Empty clipboard or a non-text format; dui does not distinguish.
            *out_has_text = 0;
            return DUI_JAVA_OK;
        }
        *out_has_text = 1;
        *out_text = DupString(text);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_clipboard_set_text(const char* text,
                                                              int32_t* out_set)
{
    return Guarded([&]() -> int32_t
    {
        if (out_set == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_set is null");
        }
        RequireUIThread();
        *out_set = ui::Clipboard::SetClipboardText(Utf8(text)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_open_url(const char* url, int32_t* out_opened)
{
    return Guarded([&]() -> int32_t
    {
        if (out_opened == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_opened is null");
        }
        RequireUIThread();
        *out_opened = ui::SystemUtil::OpenUrl(Utf8(url)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_show_message_box(uint64_t parent_window,
                                                            const char* content,
                                                            const char* title)
{
    return Guarded([&]() -> int32_t
    {
        RequireInitialised();
        RequireUIThread();
        // Modal and it runs a nested message loop: UI thread is not optional, and the
        // call does not return until the box is dismissed.
        ui::SystemUtil::ShowMessageBox(OptionalWindow(parent_window), Utf8(content),
                                       Utf8(title));
        return DUI_JAVA_OK;
    });
}

// ---------------------------------------------------------------------------
// File dialogs
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_file_dialog_open_file(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* file_name, const char* start_directory,
    char** out_path, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_path == nullptr || out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_path/out_ok is null");
        }
        *out_path = nullptr;
        *out_ok = 0;
        RequireInitialised();
        RequireUIThread();
        ui::FileDialog dialog;
        ui::FilePath path;
        const bool picked = dialog.BrowseForFile(
            OptionalWindow(parent_window), path, /*bOpenFileDialog=*/true,
            ToFileTypes(names, patterns, count), /*nFileTypeIndex=*/-1,
            Utf8(default_extension), Utf8(file_name), ui::FilePath(Utf8(start_directory)));
        if (!picked)
        {
            return DUI_JAVA_OK; // cancelled: not an error
        }
        *out_path = DupString(path.ToString());
        *out_ok = 1;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_file_dialog_save_file(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* file_name, const char* start_directory,
    char** out_path, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_path == nullptr || out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_path/out_ok is null");
        }
        *out_path = nullptr;
        *out_ok = 0;
        RequireInitialised();
        RequireUIThread();
        ui::FileDialog dialog;
        ui::FilePath path;
        const bool picked = dialog.BrowseForFile(
            OptionalWindow(parent_window), path, /*bOpenFileDialog=*/false,
            ToFileTypes(names, patterns, count), /*nFileTypeIndex=*/-1,
            Utf8(default_extension), Utf8(file_name), ui::FilePath(Utf8(start_directory)));
        if (!picked)
        {
            return DUI_JAVA_OK;
        }
        *out_path = DupString(path.ToString());
        *out_ok = 1;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_file_dialog_open_files(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* start_directory, char*** out_paths,
    int32_t* out_path_count, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_paths == nullptr || out_path_count == nullptr || out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_paths/out_path_count/out_ok is null");
        }
        *out_paths = nullptr;
        *out_path_count = 0;
        *out_ok = 0;
        RequireInitialised();
        RequireUIThread();
        ui::FileDialog dialog;
        std::vector<ui::FilePath> paths;
        const bool picked = dialog.BrowseForFiles(
            OptionalWindow(parent_window), paths, ToFileTypes(names, patterns, count),
            /*nFileTypeIndex=*/-1, Utf8(default_extension),
            ui::FilePath(Utf8(start_directory)));
        if (!picked)
        {
            return DUI_JAVA_OK;
        }
        const std::vector<std::string> texts = PathStrings(paths);
        *out_paths = DupStringArray(texts);
        *out_path_count = static_cast<int32_t>(texts.size());
        *out_ok = 1;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_file_dialog_browse_folder(
    uint64_t parent_window, const char* start_directory, char** out_path, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_path == nullptr || out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_path/out_ok is null");
        }
        *out_path = nullptr;
        *out_ok = 0;
        RequireInitialised();
        RequireUIThread();
        ui::FileDialog dialog;
        ui::FilePath path;
        const bool picked = dialog.BrowseForFolder(
            OptionalWindow(parent_window), path, ui::FilePath(Utf8(start_directory)));
        if (!picked)
        {
            return DUI_JAVA_OK;
        }
        *out_path = DupString(path.ToString());
        *out_ok = 1;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_file_dialog_browse_folders(
    uint64_t parent_window, const char* start_directory, char*** out_paths,
    int32_t* out_path_count, int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_paths == nullptr || out_path_count == nullptr || out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_paths/out_path_count/out_ok is null");
        }
        *out_paths = nullptr;
        *out_path_count = 0;
        *out_ok = 0;
        RequireInitialised();
        RequireUIThread();
        ui::FileDialog dialog;
        std::vector<ui::FilePath> paths;
        const bool picked = dialog.BrowseForFolders(OptionalWindow(parent_window), paths,
                                                    ui::FilePath(Utf8(start_directory)));
        if (!picked)
        {
            return DUI_JAVA_OK;
        }
        const std::vector<std::string> texts = PathStrings(paths);
        *out_paths = DupStringArray(texts);
        *out_path_count = static_cast<int32_t>(texts.size());
        *out_ok = 1;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_string_array_free(char** items, int32_t count)
{
    // No Guarded: this only calls free(), which cannot throw. Null-tolerant, and a count
    // <= 0 still releases the array itself (the element count is then zero by contract).
    if (items == nullptr)
    {
        return DUI_JAVA_OK;
    }
    for (int32_t index = 0; index < count; ++index)
    {
        std::free(items[index]);
    }
    std::free(items);
    return DUI_JAVA_OK;
}

// ---------------------------------------------------------------------------
// Tray icon
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API void dui_java_set_tray_icon_handler(DuiJavaTrayIconHandler handler)
{
    g_tray_handler = handler;
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_create(uint64_t window,
                                                            const char* icon_path,
                                                            const char* tooltip,
                                                            uint64_t* out_icon)
{
    return Guarded([&]() -> int32_t
    {
        if (out_icon == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_icon is null");
        }
        *out_icon = 0;
        RequireInitialised();
        RequireUIThread();
        // dui takes the owning window; without one the tray icon has nothing to route its
        // messages through.
        ui::Window* owner = OptionalWindow(window);
        if (owner == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "a tray icon needs a live owner window");
        }
        std::unique_ptr<ui::TrayIcon> icon =
            ui::TrayIcon::Create(owner, Utf8(icon_path), Utf8(tooltip));
        if (!icon)
        {
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not create the tray icon");
        }

        auto box = std::make_shared<TrayIconBox>();
        box->keep_alive = std::make_shared<ui::WeakFlag>();
        box->icon = std::move(icon);
        const void* key = box.get();
        {
            std::lock_guard<std::mutex> lock(g_tray_mutex);
            g_tray_icons[key] = box;
        }
        GuardTable::Instance().Note(key, box->keep_alive, DUI_JAVA_KIND_TRAY_ICON);
        *out_icon = MakeHandle(key);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_set_icon(uint64_t icon,
                                                              uint64_t window,
                                                              const char* icon_path,
                                                              int32_t* out_ok)
{
    return Guarded([&]() -> int32_t
    {
        if (out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_ok is null");
        }
        const std::shared_ptr<TrayIconBox> box = RequireTrayIconBox(icon);
        *out_ok = box->icon->SetIcon(OptionalWindow(window), Utf8(icon_path)) ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_set_tooltip(uint64_t icon,
                                                                 const char* tooltip)
{
    return Guarded([&]() -> int32_t
    {
        RequireTrayIconBox(icon)->icon->SetTooltip(Utf8(tooltip));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_show_balloon(uint64_t icon,
                                                                  const char* title,
                                                                  const char* content,
                                                                  int32_t timeout_ms)
{
    return Guarded([&]() -> int32_t
    {
        const std::shared_ptr<TrayIconBox> box = RequireTrayIconBox(icon);
        // dui's default is 3000ms; a non-positive timeout means "use the default".
        const uint32_t timeout =
            timeout_ms > 0 ? static_cast<uint32_t>(timeout_ms) : 3000u;
        box->icon->ShowBalloon(Utf8(title), Utf8(content), timeout);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_show(uint64_t icon)
{
    return Guarded([&]() -> int32_t
    {
        RequireTrayIconBox(icon)->icon->Show();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_hide(uint64_t icon)
{
    return Guarded([&]() -> int32_t
    {
        RequireTrayIconBox(icon)->icon->Hide();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_is_visible(uint64_t icon,
                                                                int32_t* out_visible)
{
    return Guarded([&]() -> int32_t
    {
        if (out_visible == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_visible is null");
        }
        *out_visible = RequireTrayIconBox(icon)->icon->IsTrayVisible() ? 1 : 0;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_remove(uint64_t icon)
{
    return Guarded([&]() -> int32_t
    {
        RequireTrayIconBox(icon)->icon->Remove();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_destroy(uint64_t icon)
{
    return Guarded([&]() -> int32_t
    {
        if (icon == 0)
        {
            Fail(DUI_JAVA_ERR_DEAD, "the wrapped tray icon has been destroyed");
        }
        RequireUIThread();
        std::shared_ptr<TrayIconBox> box;
        {
            std::lock_guard<std::mutex> lock(g_tray_mutex);
            const auto found = g_tray_icons.find(Pointer(icon));
            if (found == g_tray_icons.end())
            {
                Fail(DUI_JAVA_ERR_DEAD, "the wrapped tray icon has been destroyed");
            }
            box = std::move(found->second);
            g_tray_icons.erase(found);
        }
        // The box dying is the release: the unique_ptr deletes the dui icon and the
        // keep-alive flag expires, so object_alive() reports 0 from now on.
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_tray_icon_set_message_callback(
    uint64_t icon, uint64_t callback_id)
{
    return Guarded([&]() -> int32_t
    {
        const std::shared_ptr<TrayIconBox> box = RequireTrayIconBox(icon);
        box->callback_id = callback_id;
        // Capture the id only: the managed handler lives in Java's own table, and dui may
        // invoke this from its message loop. Nothing here may throw across the boundary.
        box->icon->SetMessageCallback(
            [callback_id](ui::TrayIconMessageType type, int32_t x, int32_t y)
            {
                DuiJavaTrayIconHandler handler = g_tray_handler;
                if (handler == nullptr)
                {
                    return;
                }
                try
                {
                    handler(callback_id, static_cast<int32_t>(type), x, y);
                }
                catch (...)
                {
                    // A C++ exception must never unwind into dui; the managed handler
                    // already reports its own exceptions, so swallow anything else.
                }
            });
        return DUI_JAVA_OK;
    });
}
