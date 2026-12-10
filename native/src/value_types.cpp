// The value-type half of the hand-written ABI: the size/layout probes and the
// round-trip self-check that let the managed test suite prove a UiRect/UiColor/UiFont
// survives Java -> native -> Java unchanged.
//
// The static_asserts in this file are the safety net for native/include/dui_java/
// abi_types.h: if dui ever reorders or resizes one of its value classes, this
// translation unit stops compiling instead of the Java side silently reading garbage.

#include "common.h"
#include "marshal.h"

#include <dui/dui.h>

#include <cstddef>
#include <cstdint>
#include <cstring>
#include <string>
#include <type_traits>

namespace
{

// ---------------------------------------------------------------------------
// The ABI structs mirror dui's classes. Assert it where it is true.
// ---------------------------------------------------------------------------

static_assert(std::is_standard_layout_v<ui::UiRect>);
static_assert(std::is_standard_layout_v<ui::UiMargin>);
static_assert(std::is_standard_layout_v<ui::UiPadding>);
static_assert(std::is_standard_layout_v<ui::UiFixedInt>);
static_assert(std::is_standard_layout_v<ui::UiColor>);

static_assert(sizeof(DuiJavaUiRect) == sizeof(ui::UiRect));
static_assert(offsetof(DuiJavaUiRect, left) == offsetof(ui::UiRect, left));
static_assert(offsetof(DuiJavaUiRect, top) == offsetof(ui::UiRect, top));
static_assert(offsetof(DuiJavaUiRect, right) == offsetof(ui::UiRect, right));
static_assert(offsetof(DuiJavaUiRect, bottom) == offsetof(ui::UiRect, bottom));

static_assert(sizeof(DuiJavaUiMargin) == sizeof(ui::UiMargin));
static_assert(offsetof(DuiJavaUiMargin, left) == offsetof(ui::UiMargin, left));
static_assert(offsetof(DuiJavaUiMargin, bottom) == offsetof(ui::UiMargin, bottom));

static_assert(sizeof(DuiJavaUiPadding) == sizeof(ui::UiPadding));
static_assert(offsetof(DuiJavaUiPadding, left) == offsetof(ui::UiPadding, left));
static_assert(offsetof(DuiJavaUiPadding, bottom) == offsetof(ui::UiPadding, bottom));

static_assert(sizeof(DuiJavaUiSize) == sizeof(ui::UiSize));
static_assert(offsetof(DuiJavaUiSize, cx) == offsetof(ui::UiSize, cx));
static_assert(offsetof(DuiJavaUiSize, cy) == offsetof(ui::UiSize, cy));

static_assert(sizeof(DuiJavaUiPoint) == sizeof(ui::UiPoint));
static_assert(offsetof(DuiJavaUiPoint, x) == offsetof(ui::UiPoint, x));
static_assert(offsetof(DuiJavaUiPoint, y) == offsetof(ui::UiPoint, y));

static_assert(sizeof(DuiJavaUiPointF) == sizeof(ui::UiPointF));
static_assert(offsetof(DuiJavaUiPointF, x) == offsetof(ui::UiPointF, x));
static_assert(offsetof(DuiJavaUiPointF, y) == offsetof(ui::UiPointF, y));

static_assert(sizeof(DuiJavaUiSize64) == sizeof(ui::UiSize64));
static_assert(offsetof(DuiJavaUiSize64, cx) == offsetof(ui::UiSize64, cx));
static_assert(offsetof(DuiJavaUiSize64, cy) == offsetof(ui::UiSize64, cy));

static_assert(sizeof(DuiJavaUiFixedInt) == sizeof(ui::UiFixedInt));
static_assert(offsetof(DuiJavaUiFixedInt, type) == offsetof(ui::UiFixedInt, type));
static_assert(offsetof(DuiJavaUiFixedInt, value) == offsetof(ui::UiFixedInt, value));

static_assert(sizeof(DuiJavaUiColor) == sizeof(ui::UiColor));

// Not mirrors, by design (see abi_types.h): UiEstInt is a 2+30 bit-field projection and
// UiFont carries a UTF-8 name instead of a UiString. Assert the ABI shape itself so the
// Java side's hand-written structs cannot drift either.
static_assert(sizeof(DuiJavaUiEstInt) == 2 * sizeof(int32_t));
static_assert(offsetof(DuiJavaUiEstInt, type) == 0);
static_assert(offsetof(DuiJavaUiEstInt, value) == sizeof(int32_t));
static_assert(sizeof(DuiJavaUiEstInt) != sizeof(ui::UiEstInt)); // the exception, documented

// pointer + 5 int32, rounded up to the struct's alignment: 32 bytes on 64-bit,
// 24 on 32-bit. Not ui::UiFont's size -- the name is a C string here, not a UiString.
static_assert(sizeof(DuiJavaUiFont) == (sizeof(void*) == 8 ? 32u : 24u));
static_assert(offsetof(DuiJavaUiFont, font_name) == 0);
static_assert(offsetof(DuiJavaUiFont, font_size) == sizeof(const char*));
static_assert(offsetof(DuiJavaUiFont, strike_out) ==
              sizeof(const char*) + 4 * sizeof(int32_t));

// The font round-trip compares the four flags field by field; spell out that the ABI
// uses int32 flags while dui uses bool, so the mapping is explicit rather than assumed.
static_assert(sizeof(((DuiJavaUiFont*)nullptr)->bold) == sizeof(int32_t));
static_assert(sizeof(((ui::UiFont*)nullptr)->m_bBold) == sizeof(bool));

/** Size of the ABI struct for a DuiJavaValueType code. */
int32_t AbiValueSize(int32_t type)
{
    switch (type)
    {
    case DUI_JAVA_VALUE_RECT:
        return static_cast<int32_t>(sizeof(DuiJavaUiRect));
    case DUI_JAVA_VALUE_SIZE:
        return static_cast<int32_t>(sizeof(DuiJavaUiSize));
    case DUI_JAVA_VALUE_POINT:
        return static_cast<int32_t>(sizeof(DuiJavaUiPoint));
    case DUI_JAVA_VALUE_POINT_F:
        return static_cast<int32_t>(sizeof(DuiJavaUiPointF));
    case DUI_JAVA_VALUE_SIZE_64:
        return static_cast<int32_t>(sizeof(DuiJavaUiSize64));
    case DUI_JAVA_VALUE_MARGIN:
        return static_cast<int32_t>(sizeof(DuiJavaUiMargin));
    case DUI_JAVA_VALUE_PADDING:
        return static_cast<int32_t>(sizeof(DuiJavaUiPadding));
    case DUI_JAVA_VALUE_FIXED_INT:
        return static_cast<int32_t>(sizeof(DuiJavaUiFixedInt));
    case DUI_JAVA_VALUE_EST_INT:
        return static_cast<int32_t>(sizeof(DuiJavaUiEstInt));
    case DUI_JAVA_VALUE_COLOR:
        return static_cast<int32_t>(sizeof(DuiJavaUiColor));
    case DUI_JAVA_VALUE_FONT:
        return static_cast<int32_t>(sizeof(DuiJavaUiFont));
    default:
        return -1;
    }
}

/** Font names compare by content, and a null input name is "empty", matching the
 * ToUiFont/FromUiFont mapping (null -> empty UiString -> ""). */
bool SameFontName(const char* a, const char* b)
{
    const std::string left = dui_java::Utf8(a);
    const std::string right = dui_java::Utf8(b);
    return left == right;
}

} // namespace

using namespace dui_java;

extern "C" DUI_JAVA_API int32_t dui_java_value_size(int32_t type, int32_t* out_size)
{
    return Guarded([&]() -> int32_t
    {
        if (out_size == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_size is null");
        }
        const int32_t size = AbiValueSize(type);
        if (size < 0)
        {
            Fail(DUI_JAVA_ERR_ARG, "unknown value type: " + std::to_string(type));
        }
        *out_size = size;
        return DUI_JAVA_OK;
    });
}

extern "C" DUI_JAVA_API int32_t dui_java_value_roundtrip(int32_t type, const void* in,
                                                           int32_t in_size, void* out,
                                                           int32_t out_size, int32_t* out_ok)
{
    // Deliberately free of lifecycle requirements: this is a pure data-path self-check,
    // so the test suite can call it without Startup(). A null `out` is allowed when the
    // caller only wants the status/size, in which case nothing is written.
    return Guarded([&]() -> int32_t
    {
        if (out_ok == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "out_ok is null");
        }
        *out_ok = 0;
        if (in == nullptr)
        {
            Fail(DUI_JAVA_ERR_ARG, "in is null");
        }
        const int32_t expected = AbiValueSize(type);
        if (expected < 0)
        {
            Fail(DUI_JAVA_ERR_ARG, "unknown value type: " + std::to_string(type));
        }
        // Sizes are part of the contract: a caller passing the wrong ABI struct is
        // reported as "not ok" (not as a crash from writing past the caller's buffer).
        if (in_size != expected || (out != nullptr && out_size != expected))
        {
            return DUI_JAVA_OK;
        }
        if (out == nullptr)
        {
            *out_ok = 1;
            return DUI_JAVA_OK;
        }

        switch (type)
        {
        case DUI_JAVA_VALUE_RECT:
        {
            const auto& src = *static_cast<const DuiJavaUiRect*>(in);
            const DuiJavaUiRect result = marshal::FromUiRect(marshal::ToUiRect(src));
            *static_cast<DuiJavaUiRect*>(out) = result;
            *out_ok = (result.left == src.left && result.top == src.top &&
                       result.right == src.right && result.bottom == src.bottom)
                          ? 1
                          : 0;
            break;
        }
        case DUI_JAVA_VALUE_MARGIN:
        {
            const auto& src = *static_cast<const DuiJavaUiMargin*>(in);
            const DuiJavaUiMargin result = marshal::FromUiMargin(marshal::ToUiMargin(src));
            *static_cast<DuiJavaUiMargin*>(out) = result;
            *out_ok = (result.left == src.left && result.top == src.top &&
                       result.right == src.right && result.bottom == src.bottom)
                          ? 1
                          : 0;
            break;
        }
        case DUI_JAVA_VALUE_PADDING:
        {
            const auto& src = *static_cast<const DuiJavaUiPadding*>(in);
            const DuiJavaUiPadding result =
                marshal::FromUiPadding(marshal::ToUiPadding(src));
            *static_cast<DuiJavaUiPadding*>(out) = result;
            *out_ok = (result.left == src.left && result.top == src.top &&
                       result.right == src.right && result.bottom == src.bottom)
                          ? 1
                          : 0;
            break;
        }
        case DUI_JAVA_VALUE_SIZE:
        {
            const auto& src = *static_cast<const DuiJavaUiSize*>(in);
            const DuiJavaUiSize result = marshal::FromUiSize(marshal::ToUiSize(src));
            *static_cast<DuiJavaUiSize*>(out) = result;
            *out_ok = (result.cx == src.cx && result.cy == src.cy) ? 1 : 0;
            break;
        }
        case DUI_JAVA_VALUE_POINT:
        {
            const auto& src = *static_cast<const DuiJavaUiPoint*>(in);
            const DuiJavaUiPoint result = marshal::FromUiPoint(marshal::ToUiPoint(src));
            *static_cast<DuiJavaUiPoint*>(out) = result;
            *out_ok = (result.x == src.x && result.y == src.y) ? 1 : 0;
            break;
        }
        case DUI_JAVA_VALUE_POINT_F:
        {
            const auto& src = *static_cast<const DuiJavaUiPointF*>(in);
            const DuiJavaUiPointF result =
                marshal::FromUiPointF(marshal::ToUiPointF(src));
            *static_cast<DuiJavaUiPointF*>(out) = result;
            *out_ok = (result.x == src.x && result.y == src.y) ? 1 : 0;
            break;
        }
        case DUI_JAVA_VALUE_SIZE_64:
        {
            const auto& src = *static_cast<const DuiJavaUiSize64*>(in);
            const DuiJavaUiSize64 result = marshal::FromUiSize64(marshal::ToUiSize64(src));
            *static_cast<DuiJavaUiSize64*>(out) = result;
            *out_ok = (result.cx == src.cx && result.cy == src.cy) ? 1 : 0;
            break;
        }
        case DUI_JAVA_VALUE_FIXED_INT:
        {
            const auto& src = *static_cast<const DuiJavaUiFixedInt*>(in);
            const DuiJavaUiFixedInt result =
                marshal::FromUiFixedInt(marshal::ToUiFixedInt(src));
            *static_cast<DuiJavaUiFixedInt*>(out) = result;
            // dui normalises the value (e.g. a 150% stretch becomes 100%), so compare
            // the *marshalled* value rather than assuming it round-trips verbatim.
            const DuiJavaUiFixedInt normalised = marshal::FromUiFixedInt(
                marshal::ToUiFixedInt(result));
            *out_ok = (normalised.type == result.type && normalised.value == result.value)
                          ? 1
                          : 0;
            break;
        }
        case DUI_JAVA_VALUE_EST_INT:
        {
            const auto& src = *static_cast<const DuiJavaUiEstInt*>(in);
            const DuiJavaUiEstInt result = marshal::FromUiEstInt(marshal::ToUiEstInt(src));
            *static_cast<DuiJavaUiEstInt*>(out) = result;
            const DuiJavaUiEstInt normalised =
                marshal::FromUiEstInt(marshal::ToUiEstInt(result));
            *out_ok = (normalised.type == result.type && normalised.value == result.value)
                          ? 1
                          : 0;
            break;
        }
        case DUI_JAVA_VALUE_COLOR:
        {
            const auto& src = *static_cast<const DuiJavaUiColor*>(in);
            const DuiJavaUiColor result = marshal::FromUiColor(marshal::ToUiColor(src));
            *static_cast<DuiJavaUiColor*>(out) = result;
            *out_ok = result.argb == src.argb ? 1 : 0;
            break;
        }
        case DUI_JAVA_VALUE_FONT:
        {
            const auto& src = *static_cast<const DuiJavaUiFont*>(in);
            const DuiJavaUiFont result = marshal::FromUiFont(marshal::ToUiFont(src));
            // result.font_name is freshly allocated; its ownership passes to the caller
            // with the struct, so it must not be freed here.
            *static_cast<DuiJavaUiFont*>(out) = result;
            *out_ok = (SameFontName(result.font_name, src.font_name) &&
                       result.font_size == src.font_size && result.bold == (src.bold != 0) &&
                       result.underline == (src.underline != 0) &&
                       result.italic == (src.italic != 0) &&
                       result.strike_out == (src.strike_out != 0))
                          ? 1
                          : 0;
            break;
        }
        default:
            Fail(DUI_JAVA_ERR_ARG, "unknown value type: " + std::to_string(type));
        }
        return DUI_JAVA_OK;
    });
}
