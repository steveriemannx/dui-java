// DuiJava ABI: image decoding, utilities and managers.
//
// Kept out of abi.h because none of it is generated and none of it is a control
// operation: it is the hand-written "platform services" half of the surface. abi.h
// includes this header at the end, so a consumer sees one ABI.
//
// Conventions are exactly abi.h's: int32 status, UTF-8 strings (char** out freed with
// dui_java_free), handles plus kinds for dui objects, no C++ exception across the
// boundary. Ownership notes are on each declaration.
//
// Handles created here (bitmaps, tray icons) are *shim-owned boxes*: the box holds the
// dui object and a keep-alive flag that the liveness table in guard.h watches, so
// dui_java_object_alive() answers for them at any time, and after the release export
// the handle reports DUI_JAVA_ERR_DEAD instead of being dereferenced.
//
// Threading, in one place:
//   * image decoding and the pure bitmap accessors are safe from any thread (the shim's
//     box registry is mutex-protected); they still need Startup() for the decoders;
//   * everything that touches a dui window, the platform clipboard, the dialogs or the
//     tray icon is UI-thread-only and each declaration says so.

#ifndef DUI_JAVA_ABI_MEDIA_H_
#define DUI_JAVA_ABI_MEDIA_H_

#include "dui_java/abi_types.h"

#ifdef __cplusplus
extern "C" {
#endif

/* ------------------------------------------------------------------------- */
/* Images                                                                    */
/*                                                                           */
/* dui registers one ImageDecoder per format at Startup and picks the decoder */
/* by the file header, so the format follows from the content and there is no */
/* format argument. A decoded bitmap is handed out as a shim-owned box with   */
/* kind DUI_JAVA_KIND_BITMAP (see abi.h).                                    */
/* ------------------------------------------------------------------------- */

/** Decode an image file into a bitmap.
 *
 * `scale` is the requested image size scale (1.0 = natural size); it is the same
 * parameter dui's ImageDecodeParam::m_fImageSizeScale takes. A relative path is
 * resolved against dui's resource root, like an image attribute would be.
 *
 * Threading: any thread, after Startup(). Output: `*out_bitmap` is a new
 * DUI_JAVA_KIND_BITMAP handle that the caller releases with dui_java_bitmap_release.
 * Fails with DUI_JAVA_ERR_NATIVE when no decoder claims the data (unsupported format or
 * malformed bytes -- dui does not distinguish the two). */
DUI_JAVA_API int32_t dui_java_decode_image_path(const char* path, float scale,
                                                  uint64_t* out_bitmap);

/** Decode an image from bytes in memory.
 *
 * `data` is borrowed for the duration of the call only: the shim copies it into the
 * decode parameter, because dui keeps the buffer rather than copying it. `length` is the
 * byte count; 0/null is DUI_JAVA_ERR_ARG.
 *
 * Threading/output/ownership: as dui_java_decode_image_path. */
DUI_JAVA_API int32_t dui_java_decode_image_data(const void* data, int32_t length,
                                                  float scale, uint64_t* out_bitmap);

/** dui_java_decode_image_path with the image's natural size (scale 1.0). */
DUI_JAVA_API int32_t dui_java_decode_image_file(const char* path, uint64_t* out_bitmap);

/** dui_java_decode_image_data with the image's natural size (scale 1.0). */
DUI_JAVA_API int32_t dui_java_decode_image_memory(const void* data, int32_t size,
                                                    uint64_t* out_bitmap);

/** The bitmap's width in pixels. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_width(uint64_t bitmap, uint32_t* out_width);

/** The bitmap's height in pixels. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_height(uint64_t bitmap, uint32_t* out_height);

/** The bitmap's size in pixels. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_size(uint64_t bitmap, DuiJavaUiSize* out_size);

/** A COPY of the pixel data: width * height * 4 bytes, in the platform's native channel
 * order (on macOS verified byte-for-byte as R-G-B-A; Skia's N32 layout differs per
 * platform) and with premultiplied alpha. The bitmap is locked, copied and unlocked
 * inside this call, so the renderer is never left waiting on the lock.
 *
 * Ownership: `*out_pixels` is malloc'd by the shim and must be released by the caller
 * with dui_java_free; `*out_length` is its byte count. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_pixels(uint64_t bitmap, void** out_pixels,
                                              uint64_t* out_length);

/** An independent copy of the bitmap.
 *
 * Output: `*out_clone` is a new DUI_JAVA_KIND_BITMAP handle owned by the caller, to be
 * released with dui_java_bitmap_release. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_clone(uint64_t bitmap, uint64_t* out_clone);

/** Release a bitmap handle and the shim box that owns the decoded bitmap.
 *
 * The handle is dead afterwards (DUI_JAVA_ERR_DEAD on any later use). Releasing an
 * unknown/already-released handle also reports DUI_JAVA_ERR_DEAD. Any thread. */
DUI_JAVA_API int32_t dui_java_bitmap_release(uint64_t bitmap);

/** Alias of dui_java_bitmap_release (the name the media task refers to). */
DUI_JAVA_API int32_t dui_java_bitmap_free(uint64_t bitmap);

/* ------------------------------------------------------------------------- */
/* FilePath                                                                  */
/*                                                                           */
/* dui::FilePath is a value-like wrapper over std::filesystem::path. There is  */
/* no FilePath object handle: each export takes a UTF-8 path string and does   */
/* the operation on a stack value, which is what the sibling bindings expose.  */
/* None of these need Startup() and none touch dui state, so they may be       */
/* called from any thread.                                                    */
/* ------------------------------------------------------------------------- */

/** Flag bits reported by dui_java_filepath_flags; mirrored in the managed FilePath. */
enum DuiJavaFilePathFlags
{
    DUI_JAVA_FILEPATH_EMPTY = 1 << 0,            /* IsEmpty() */
    DUI_JAVA_FILEPATH_RELATIVE = 1 << 1,         /* IsRelativePath() */
    DUI_JAVA_FILEPATH_ABSOLUTE = 1 << 2,         /* IsAbsolutePath() */
    DUI_JAVA_FILEPATH_EXISTS_PATH = 1 << 3,      /* IsExistsPath(): file or directory */
    DUI_JAVA_FILEPATH_EXISTS_FILE = 1 << 4,      /* IsExistsFile() */
    DUI_JAVA_FILEPATH_EXISTS_DIRECTORY = 1 << 5  /* IsExistsDirectory() */
};

/** All path predicates at once, as a DuiJavaFilePathFlags bit mask. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_flags(const char* path, int32_t* out_flags);

/** The path in dui's lexically normalised form (separators and "." / ".." components
 * resolved, no filesystem access). Output: shim-allocated, caller frees with
 * dui_java_free. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_to_string(const char* path, char** out_text);

/** The file name component (including its extension), from the lexically normalised
 * path. Output: shim-allocated, caller frees. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_file_name(const char* path, char** out_text);

/** The file extension (including the leading dot), from the lexically normalised path.
 * Output: shim-allocated, caller frees. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_file_extension(const char* path, char** out_text);

/** The parent directory of the lexically normalised path; an empty string when there is
 * no parent. Output: shim-allocated, caller frees. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_parent_path(const char* path, char** out_text);

/** Join two paths with dui's own joiner (FilePathUtil::JoinFilePath). Either side may be
 * empty. Output: shim-allocated, caller frees. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_join(const char* left, const char* right,
                                              char** out_path);

/** Make a path absolute against the process's current working directory (lexically, via
 * the std::filesystem::path dui's FilePath wraps). Output: shim-allocated, caller
 * frees. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_absolute(const char* path, char** out_path);

/** Create a directory and every missing parent (FilePathUtil::CreateDirectories).
 * Output: `*out_created` is 1 when the directories exist afterwards. Any thread. */
DUI_JAVA_API int32_t dui_java_filepath_create_directories(const char* path,
                                                            int32_t* out_created);

/* ------------------------------------------------------------------------- */
/* Clipboard and system utilities                                            */
/* ------------------------------------------------------------------------- */

/** Read the clipboard's text.
 *
 * Output: `*out_has_text` is 0 when the clipboard is empty or holds a non-text format
 * (dui does not distinguish those), in which case `*out_text` is null. When it is 1,
 * `*out_text` is shim-allocated and the caller frees it with dui_java_free.
 *
 * Threading: UI thread (the platform pasteboard is not free-threaded). */
DUI_JAVA_API int32_t dui_java_clipboard_get_text(char** out_text, int32_t* out_has_text);

/** Put UTF-8 text on the clipboard. Output: `*out_set` is 1 when the platform accepted
 * it. Threading: UI thread. */
DUI_JAVA_API int32_t dui_java_clipboard_set_text(const char* text, int32_t* out_set);

/** Open a URL with the system's default handler.
 *
 * Output: `*out_opened` is 1 when the platform accepted the request. Threading: UI
 * thread. */
DUI_JAVA_API int32_t dui_java_open_url(const char* url, int32_t* out_opened);

/** Show a native modal message box and block until it is dismissed.
 *
 * `parent_window` is a DUI_JAVA_KIND_WINDOW handle or 0 for an application-modal box.
 * Threading: UI thread, after Startup() (the box is a dui window). */
DUI_JAVA_API int32_t dui_java_show_message_box(uint64_t parent_window, const char* content,
                                                 const char* title);

/* ------------------------------------------------------------------------- */
/* File dialogs                                                              */
/*                                                                           */
/* Each Browse* call blocks until the user answers. Filters are passed as two */
/* parallel arrays (`names[i]` is the label shown, `patterns[i]` the wildcard  */
/* such as "*.png;*.jpg"); count 0 means no filter. A cancelled dialog is     */
/* reported as status OK with `*out_ok` = 0 and a null path, not as an error.  */
/* Every returned path is shim-allocated and freed with dui_java_free; the    */
/* multi-path variants return a malloc'd array of malloc'd strings that is     */
/* freed in one call with dui_java_string_array_free.                        */
/*                                                                           */
/* Threading: all UI thread, after Startup().                                 */
/* ------------------------------------------------------------------------- */

/** Ask for one file to open (bOpenFileDialog = true). */
DUI_JAVA_API int32_t dui_java_file_dialog_open_file(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* file_name, const char* start_directory,
    char** out_path, int32_t* out_ok);

/** Ask for the file to save to (bOpenFileDialog = false). */
DUI_JAVA_API int32_t dui_java_file_dialog_save_file(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* file_name, const char* start_directory,
    char** out_path, int32_t* out_ok);

/** Ask for several files to open.
 * Output: `*out_paths` is a shim-allocated `char*[count]` (each string too), freed with
 * dui_java_string_array_free(*out_paths, *out_path_count) when `*out_ok` is 1. When
 * `*out_ok` is 0 both outputs are null/0. */
DUI_JAVA_API int32_t dui_java_file_dialog_open_files(
    uint64_t parent_window, const char** names, const char** patterns, int32_t count,
    const char* default_extension, const char* start_directory, char*** out_paths,
    int32_t* out_path_count, int32_t* out_ok);

/** Ask for one folder. */
DUI_JAVA_API int32_t dui_java_file_dialog_browse_folder(uint64_t parent_window,
                                                          const char* start_directory,
                                                          char** out_path,
                                                          int32_t* out_ok);

/** Ask for several folders.
 * Output: as dui_java_file_dialog_open_files. */
DUI_JAVA_API int32_t dui_java_file_dialog_browse_folders(uint64_t parent_window,
                                                           const char* start_directory,
                                                           char*** out_paths,
                                                           int32_t* out_path_count,
                                                           int32_t* out_ok);

/** Free a string array produced by a shim out-parameter (file dialogs, generated
 * bindings that return std::vector<std::string>).
 *
 * Each element was allocated by the shim with malloc (DupString); the array itself too.
 * Null-tolerant: a null array or count <= 0 is a no-op. The Java side calls this
 * through dui_java_string_array_free, and the pointer is never used again after it
 * returns. Any thread. */
DUI_JAVA_API int32_t dui_java_string_array_free(char** items, int32_t count);

/* ------------------------------------------------------------------------- */
/* Tray icon                                                                 */
/*                                                                           */
/* dui creates tray icons as unique_ptr and never destroys them itself, so    */
/* the shim owns each one in a box with kind DUI_JAVA_KIND_TRAY_ICON and the */
/* caller releases it with dui_java_tray_icon_destroy. Messages are routed   */
/* through the integer callback scheme: the shim captures the id and a single */
/* function pointer (installed once, dui_java_set_tray_icon_handler) fans    */
/* out on the Java side. No managed object is captured.                       */
/* ------------------------------------------------------------------------- */

/** Install the tray-icon message dispatcher. Called once, before any tray icon. */
DUI_JAVA_API void dui_java_set_tray_icon_handler(DuiJavaTrayIconHandler handler);

/** Create and show a tray icon owned by `window` (a DUI_JAVA_KIND_WINDOW handle).
 *
 * Output: `*out_icon` is a new DUI_JAVA_KIND_TRAY_ICON handle owned by the caller, to be
 * released with dui_java_tray_icon_destroy. Threading: UI thread, after Startup(). */
DUI_JAVA_API int32_t dui_java_tray_icon_create(uint64_t window, const char* icon_path,
                                                 const char* tooltip, uint64_t* out_icon);

/** Replace the icon image. `window` is the window whose resources the path is resolved
 * against. Output: `*out_ok` is 1 when the platform accepted the new image. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_set_icon(uint64_t icon, uint64_t window,
                                                   const char* icon_path, int32_t* out_ok);

/** Change the tooltip text. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_set_tooltip(uint64_t icon, const char* tooltip);

/** Show a balloon notification next to the icon, for `timeout_ms` (0 = platform default
 * of 3000ms). UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_show_balloon(uint64_t icon, const char* title,
                                                       const char* content,
                                                       int32_t timeout_ms);

/** Show a hidden icon. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_show(uint64_t icon);

/** Hide the icon without destroying it. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_hide(uint64_t icon);

/** Whether the icon is currently visible. Output: `*out_visible`. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_is_visible(uint64_t icon, int32_t* out_visible);

/** Remove the icon from the system tray (it stays callable until destroyed). UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_remove(uint64_t icon);

/** Destroy a tray icon: remove it from the tray and delete the shim box. Terminal -- the
 * handle is dead afterwards. Called by managed Dispose; the icon is Java-owned here,
 * unlike dui's other objects. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_destroy(uint64_t icon);

/** Route this tray icon's messages to the managed callback id.
 *
 * The shim installs a C++ lambda that captures only the id and calls the handler
 * installed by dui_java_set_tray_icon_handler; the managed handler lives in Java's own
 * table. UI thread. */
DUI_JAVA_API int32_t dui_java_tray_icon_set_message_callback(uint64_t icon,
                                                               uint64_t callback_id);

/* ------------------------------------------------------------------------- */
/* Managers                                                                  */
/*                                                                           */
/* dui's process-wide managers, reached through GlobalManager. They all need */
/* Startup() (that is what populates them) and are UI-thread-only, like the  */
/* dui calls they wrap.                                                      */
/* ------------------------------------------------------------------------- */

/** Look up a named colour (e.g. "bk_wnd_darkcolor"). An unknown name yields an empty
 * (transparent black) colour, exactly as dui does. Output: `*out_argb` is 0xAARRGGBB. */
DUI_JAVA_API int32_t dui_java_color_get(const char* name, uint32_t* out_argb);

/** Register a named colour, so attributes can refer to it afterwards.
 * `argb` is a packed 0xAARRGGBB word (parse one with dui_java_parse_color). */
DUI_JAVA_API int32_t dui_java_color_add(const char* name, uint32_t argb);

/** Parse a colour the way an attribute does: "#AARRGGBB" or a built-in name such as
 * "blue". Output: `*out_argb` is 0xAARRGGBB. */
DUI_JAVA_API int32_t dui_java_parse_color(const char* text, uint32_t* out_argb);

/** Switch to another language table, e.g. "en_US.txt"; Startup already loaded
 * "zh_CN.txt". The language directory is left as Startup established it. Output:
 * `*out_loaded` is 1 on success -- a failed load leaves the table empty, so check it. */
DUI_JAVA_API int32_t dui_java_language_load(const char* file_name, int32_t* out_loaded);

/** The string registered under this id, or an empty string when there is none (dui does
 * not fall back to the id itself). Output: shim-allocated, caller frees. */
DUI_JAVA_API int32_t dui_java_language_translate(const char* id, char** out_text);

/** Every open window, as DUI_JAVA_KIND_WINDOW handles. The framework owns the windows;
 * a handle is only valid while the matching window is open.
 *
 * Output: `*out_windows` is a shim-allocated array of `count` uint64 handles, released by
 * the caller with dui_java_free; `*out_count` may be 0 (then `*out_windows` is null). */
DUI_JAVA_API int32_t dui_java_windows(uint64_t** out_windows, int32_t* out_count);

/** Whether a font id exists (e.g. "system_12"). Output: `*out_has`. */
DUI_JAVA_API int32_t dui_java_font_has(const char* font_id, int32_t* out_has);

/** Register a themed image string (e.g. "public/filesystem/folder.svg") as an icon.
 * Output: `*out_icon_id` is the id attributes take, or 0 when registration failed. */
DUI_JAVA_API int32_t dui_java_icon_add(const char* image_string, int32_t* out_icon_id);

/** Whether the process is DPI aware (took over DPI handling). Output: `*out_aware`. */
DUI_JAVA_API int32_t dui_java_dpi_is_aware(int32_t* out_aware);

/** Which DPI awareness mode is in effect: a ui::DpiAwarenessMode value
 * (-1 = from manifest, 0 = unaware, 1 = system, 2 = per-monitor, 3 = per-monitor V2).
 * Output: `*out_mode`. */
DUI_JAVA_API int32_t dui_java_dpi_awareness(int32_t* out_mode);

/** Ask for a DPI awareness mode for the process (ui::DpiAwarenessMode value).
 *
 * Process-level and effectively one-shot: call it before dui_java_startup() for it to
 * take effect, because Startup initialises the awareness mode too. The platform degrades
 * the request step by step (per-monitor V2 -> per-monitor -> system) and reports what it
 * actually got in `*out_actual`. Threading: main thread. */
DUI_JAVA_API int32_t dui_java_dpi_set(int32_t mode, int32_t* out_actual);

#ifdef __cplusplus
} /* extern "C" */
#endif

#endif /* DUI_JAVA_ABI_MEDIA_H_ */
