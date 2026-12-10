// Image decoding: the shim-owned bitmap handle and its accessors.
//
// dui registers one ImageDecoder per format at Startup and picks the decoder by the file
// header, so the entry point is GlobalManager::ImageDecoders() and there is no format
// argument: the bytes decide. IBitmap itself is a reference-counted dui object, so the
// shim has to hold the shared_ptr for the Java side. It does so in a *box*:
//
//   * the box address is the handle (like every other handle in this ABI);
//   * the box owns the std::shared_ptr<ui::IBitmap> and a keep-alive ui::WeakFlag that
//     guard.h watches, so dui_java_object_alive() answers for bitmaps without a dui
//     weak flag existing for the box;
//   * dui_java_bitmap_release() drops the box, which drops the shared_ptr (the bitmap
//     dies) and the keep-alive flag (the guard entry expires), so a stale handle reports
//     DUI_JAVA_ERR_DEAD instead of being dereferenced.
//
// The registry is mutex-protected and accessors take a shared_ptr copy of the box, so a
// release racing with an accessor cannot free the bitmap under the accessor. That is what
// makes the accessors safe from any thread; only decoding needs Startup().
//
// Pixels: a decoded bitmap's LockPixelBits() is width*height*4 bytes in the platform's
// native channel order and premultiplied alpha (on macOS verified byte-for-byte as
// R-G-B-A; Skia's N32 layout is platform-dependent, so callers check rather than assume).
// The copy export locks, copies and unlocks inside the call, never handing the lock out.

#include "common.h"
#include "guard.h"

#include <dui/dui.h>

#include <cmath>
#include <cstdlib>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <vector>

namespace dui_java
{

namespace
{

/** The shim box behind a DUI_JAVA_KIND_BITMAP handle. */
struct BitmapBox
{
    std::shared_ptr<ui::WeakFlag> keep_alive;
    std::shared_ptr<ui::IBitmap> bitmap;
};

std::mutex g_bitmap_mutex;
std::unordered_map<const void*, std::shared_ptr<BitmapBox>> g_bitmaps;

/** Take ownership of a decoded bitmap and hand back its handle. */
uint64_t AdoptBitmap(std::shared_ptr<ui::IBitmap> bitmap)
{
    auto box = std::make_shared<BitmapBox>();
    box->keep_alive = std::make_shared<ui::WeakFlag>();
    box->bitmap = std::move(bitmap);
    const void* key = box.get();
    {
        std::lock_guard<std::mutex> lock(g_bitmap_mutex);
        g_bitmaps[key] = box;
    }
    GuardTable::Instance().Note(key, box->keep_alive, DUI_JAVA_KIND_BITMAP);
    return MakeHandle(key);
}

/** Resolve a handle to its live box, or fail with ERR_DEAD.
 *
 * Returns a shared_ptr copy: the box (and therefore the bitmap) cannot be released from
 * under the caller while the returned value is alive. Deliberately does not require the
 * UI thread -- the registry is the only shared state and it has its own lock.
 */
std::shared_ptr<BitmapBox> RequireBitmapBox(uint64_t handle)
{
    if (handle == 0)
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped bitmap has been released");
    }
    std::lock_guard<std::mutex> lock(g_bitmap_mutex);
    const auto found = g_bitmaps.find(Pointer(handle));
    if (found == g_bitmaps.end())
    {
        Fail(DUI_JAVA_ERR_DEAD, "the wrapped bitmap has been released");
    }
    return found->second;
}

/** Validate the requested decode scale. dui treats <= 0 as "corrupt", so refuse it here
 * with a clearer status instead of letting the decoder fail. */
void ValidateScale(float scale)
{
    if (!std::isfinite(static_cast<double>(scale)) || scale <= 0.0f)
    {
        Fail(DUI_JAVA_ERR_ARG, "the image size scale must be a positive number");
    }
}

/** Decode through dui's decoder factory, or fail with the sibling bindings' message. */
std::shared_ptr<ui::IBitmap> Decode(const ui::ImageDecodeParam& param)
{
    RequireInitialised();
    std::shared_ptr<ui::IBitmap> bitmap =
        ui::GlobalManager::Instance().ImageDecoders().DecodeImageData(param);
    if (!bitmap)
    {
        // Either no decoder claimed the format or the data was malformed; dui does not
        // distinguish, so neither can this.
        Fail(DUI_JAVA_ERR_NATIVE,
             "dui: could not decode the image (unsupported format or bad data)");
    }
    return bitmap;
}

} // namespace

} // namespace dui_java

using namespace dui_java;

// ---------------------------------------------------------------------------
// Decoding
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_decode_image_path(const char* path, float scale,
                                                             uint64_t* out_bitmap)
{
    return Guarded([&]() -> int32_t
    {
        if (out_bitmap == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_bitmap is null");
        }
        ValidateScale(scale);
        ui::ImageDecodeParam param;
        param.m_fImageSizeScale = scale;
        param.m_imageFilePath = ui::FilePath(Utf8(path));
        *out_bitmap = AdoptBitmap(Decode(param));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_decode_image_data(const void* data, int32_t length,
                                                             float scale, uint64_t* out_bitmap)
{
    return Guarded([&]() -> int32_t
    {
        if (out_bitmap == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_bitmap is null");
        }
        if (data == nullptr || length <= 0)
        {
            Fail(DUI_JAVA_ERR_ARG, "the image data is empty");
        }
        ValidateScale(scale);

        ui::ImageDecodeParam param;
        param.m_fImageSizeScale = scale;
        // dui keeps the buffer rather than copying it, so the param has to own one: the
        // Java-side buffer may go away as soon as this call returns.
        auto bytes = std::make_shared<std::vector<uint8_t>>(
            static_cast<const uint8_t*>(data), static_cast<const uint8_t*>(data) + length);
        param.m_pFileData = std::move(bytes);
        *out_bitmap = AdoptBitmap(Decode(param));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_decode_image_file(const char* path,
                                                             uint64_t* out_bitmap)
{
    return dui_java_decode_image_path(path, 1.0f, out_bitmap);
}

extern "C" DUI_JAVA_API int32_t dui_java_decode_image_memory(const void* data, int32_t size,
                                                               uint64_t* out_bitmap)
{
    return dui_java_decode_image_data(data, size, 1.0f, out_bitmap);
}

// ---------------------------------------------------------------------------
// Accessors
// ---------------------------------------------------------------------------

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_width(uint64_t bitmap, uint32_t* out_width)
{
    return Guarded([&]() -> int32_t
    {
        if (out_width == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_width is null");
        }
        *out_width = RequireBitmapBox(bitmap)->bitmap->GetWidth();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_height(uint64_t bitmap,
                                                         uint32_t* out_height)
{
    return Guarded([&]() -> int32_t
    {
        if (out_height == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_height is null");
        }
        *out_height = RequireBitmapBox(bitmap)->bitmap->GetHeight();
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_size(uint64_t bitmap,
                                                       DuiJavaUiSize* out_size)
{
    return Guarded([&]() -> int32_t
    {
        if (out_size == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_size is null");
        }
        const ui::UiSize size = RequireBitmapBox(bitmap)->bitmap->GetSize();
        out_size->cx = static_cast<int32_t>(size.cx);
        out_size->cy = static_cast<int32_t>(size.cy);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_pixels(uint64_t bitmap, void** out_pixels,
                                                         uint64_t* out_length)
{
    return Guarded([&]() -> int32_t
    {
        if (out_pixels == nullptr || out_length == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_pixels/out_length is null");
        }
        *out_pixels = nullptr;
        *out_length = 0;

        // Copy the shared_ptr out of the box, then drop the registry lock: the box (and
        // its bitmap) stays alive for this call, but a concurrent release is not blocked
        // on the pixel copy.
        const std::shared_ptr<ui::IBitmap> bitmap_ptr = RequireBitmapBox(bitmap)->bitmap;

        void* bits = bitmap_ptr->LockPixelBits();
        if (bits == nullptr)
        {
            // No unlock on this path: dui did not hand out a lock that could be released.
            Fail(DUI_JAVA_ERR_STATE, "dui: the bitmap has no pixel data");
        }

        const std::size_t length = static_cast<std::size_t>(bitmap_ptr->GetWidth())
                                 * static_cast<std::size_t>(bitmap_ptr->GetHeight()) * 4;
        auto* copy = static_cast<uint8_t*>(std::malloc(length));
        if (copy == nullptr && length != 0)
        {
            bitmap_ptr->UnLockPixelBits();
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not allocate the pixel copy");
        }
        if (length != 0)
        {
            std::memcpy(copy, bits, length);
        }
        bitmap_ptr->UnLockPixelBits();

        *out_pixels = copy;
        *out_length = static_cast<uint64_t>(length);
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_clone(uint64_t bitmap,
                                                        uint64_t* out_clone)
{
    return Guarded([&]() -> int32_t
    {
        if (out_clone == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_clone is null");
        }
        ui::IBitmap* raw = RequireBitmapBox(bitmap)->bitmap->Clone();
        if (raw == nullptr)
        {
            Fail(DUI_JAVA_ERR_NATIVE, "dui: could not clone the bitmap");
        }
        // IBitmap has a virtual destructor through SupportWeakCallback, so the shared_ptr
        // deletes it correctly. Clone says the caller releases the result, and the box
        // does exactly that on release.
        *out_clone = AdoptBitmap(std::shared_ptr<ui::IBitmap>(raw));
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_release(uint64_t bitmap)
{
    return Guarded([&]() -> int32_t
    {
        if (bitmap == 0)
        {
            Fail(DUI_JAVA_ERR_DEAD, "the wrapped bitmap has been released");
        }
        std::shared_ptr<BitmapBox> box;
        {
            std::lock_guard<std::mutex> lock(g_bitmap_mutex);
            const auto found = g_bitmaps.find(Pointer(bitmap));
            if (found == g_bitmaps.end())
            {
                Fail(DUI_JAVA_ERR_DEAD, "the wrapped bitmap has been released");
            }
            box = std::move(found->second);
            g_bitmaps.erase(found);
        }
        // `box` dies here (assuming no accessor is in flight): the shared_ptr releases the
        // bitmap and the keep-alive flag expires, which is what makes the guard table
        // report the handle dead from now on.
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_bitmap_free(uint64_t bitmap)
{
    return dui_java_bitmap_release(bitmap);
}
