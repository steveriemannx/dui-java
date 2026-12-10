// Conversions between the flat ABI value structs (dui_java/abi_types.h) and dui's C++
// value classes.
//
// This is the hand-written half of the value-type contract: the manager generator emits
// `DuiJavaUiX` parameters/returns and calls `dui_java::marshal::ToUiX` / `FromUiX` by
// these exact names, so they are an ABI even though they are C++ inline functions. Rename
// one and generated code stops compiling.
//
// Why a conversion layer at all instead of reinterpret_cast: three of dui's value types
// are not trivially copyable or not byte-shaped the way Java can describe.
//   * ui::UiFixedInt / UiColor are plain enough to memcpy, but they have private members
//     and constructors, so the conversions go through their public API and stay legal.
//   * ui::UiEstInt is 2+30 bit-fields (no addressable layout) -- marshal.h packs/unpacks
//     through dui's accessors.
//   * ui::UiFont holds a ui::UiString, which owns a new[] buffer behind one pointer; the
//     ABI carries a UTF-8 C string instead. See the ownership note on FromUiFont.
//
// Everything here is inline and header-only: generated .cpp files include this header and
// compile against the hand-written shim without an extra translation unit to link.

#ifndef DUI_JAVA_MARSHAL_H_
#define DUI_JAVA_MARSHAL_H_

#include "common.h"

#include <dui/dui.h>

#include <cstdint>
#include <string>

namespace dui_java
{
namespace marshal
{

// ---------------------------------------------------------------------------
// Rectangles, margins, paddings: same four int32s, different meanings
// ---------------------------------------------------------------------------

inline ui::UiRect ToUiRect(const DuiJavaUiRect& value)
{
    return ui::UiRect(value.left, value.top, value.right, value.bottom);
}

inline DuiJavaUiRect FromUiRect(const ui::UiRect& value)
{
    DuiJavaUiRect result;
    result.left = value.left;
    result.top = value.top;
    result.right = value.right;
    result.bottom = value.bottom;
    return result;
}

inline ui::UiMargin ToUiMargin(const DuiJavaUiMargin& value)
{
    return ui::UiMargin(value.left, value.top, value.right, value.bottom);
}

inline DuiJavaUiMargin FromUiMargin(const ui::UiMargin& value)
{
    DuiJavaUiMargin result;
    result.left = value.left;
    result.top = value.top;
    result.right = value.right;
    result.bottom = value.bottom;
    return result;
}

inline ui::UiPadding ToUiPadding(const DuiJavaUiPadding& value)
{
    return ui::UiPadding(value.left, value.top, value.right, value.bottom);
}

inline DuiJavaUiPadding FromUiPadding(const ui::UiPadding& value)
{
    DuiJavaUiPadding result;
    result.left = value.left;
    result.top = value.top;
    result.right = value.right;
    result.bottom = value.bottom;
    return result;
}

// ---------------------------------------------------------------------------
// Sizes and points
// ---------------------------------------------------------------------------

inline ui::UiSize ToUiSize(const DuiJavaUiSize& value)
{
    return ui::UiSize(value.cx, value.cy);
}

inline DuiJavaUiSize FromUiSize(const ui::UiSize& value)
{
    DuiJavaUiSize result;
    result.cx = value.cx;
    result.cy = value.cy;
    return result;
}

inline ui::UiPoint ToUiPoint(const DuiJavaUiPoint& value)
{
    return ui::UiPoint(value.x, value.y);
}

inline DuiJavaUiPoint FromUiPoint(const ui::UiPoint& value)
{
    DuiJavaUiPoint result;
    result.x = value.x;
    result.y = value.y;
    return result;
}

inline ui::UiPointF ToUiPointF(const DuiJavaUiPointF& value)
{
    return ui::UiPointF(value.x, value.y);
}

inline DuiJavaUiPointF FromUiPointF(const ui::UiPointF& value)
{
    DuiJavaUiPointF result;
    result.x = value.x;
    result.y = value.y;
    return result;
}

inline ui::UiSize64 ToUiSize64(const DuiJavaUiSize64& value)
{
    return ui::UiSize64(value.cx, value.cy);
}

inline DuiJavaUiSize64 FromUiSize64(const ui::UiSize64& value)
{
    DuiJavaUiSize64 result;
    result.cx = value.cx;
    result.cy = value.cy;
    return result;
}

// ---------------------------------------------------------------------------
// UiFixedInt / UiEstInt: "length or stretch share" values
//
// Both dui classes have three (two for UiEstInt) mutually exclusive states. The ABI
// carries the state as an int32 code plus an int32 value so the Java side can build
// one without touching bit-fields, and the conversions go through the setters, which is
// what validates/normalises the value (a stretch percentage outside 1..100 becomes
// 100, a negative fixed length becomes 0 -- dui's own rules, not this layer's).
// ---------------------------------------------------------------------------

inline ui::UiFixedInt ToUiFixedInt(const DuiJavaUiFixedInt& value)
{
    ui::UiFixedInt result;
    switch (value.type)
    {
    case static_cast<int32_t>(ui::UiFixedInt::Type::Int32):
        result.SetInt32(value.value);
        break;
    case static_cast<int32_t>(ui::UiFixedInt::Type::Stretch):
        result.SetStretch(value.value);
        break;
    case static_cast<int32_t>(ui::UiFixedInt::Type::Auto):
        result.SetAuto();
        break;
    default:
        Fail(DUI_JAVA_ERR_ARG, "unknown UiFixedInt type code: "
                                    + std::to_string(value.type));
    }
    return result;
}

inline DuiJavaUiFixedInt FromUiFixedInt(const ui::UiFixedInt& value)
{
    DuiJavaUiFixedInt result;
    result.type = static_cast<int32_t>(value.type);
    result.value = value.value;
    return result;
}

inline ui::UiEstInt ToUiEstInt(const DuiJavaUiEstInt& value)
{
    // ui::UiEstInt::Type has no Auto state: 0 = fixed length, 1 = stretch share.
    ui::UiEstInt result;
    switch (value.type)
    {
    case static_cast<int32_t>(ui::UiEstInt::Type::Int32):
        result.SetInt32(value.value);
        break;
    case static_cast<int32_t>(ui::UiEstInt::Type::Stretch):
        result.SetStretch(value.value);
        break;
    default:
        Fail(DUI_JAVA_ERR_ARG, "unknown UiEstInt type code: " + std::to_string(value.type));
    }
    return result;
}

inline DuiJavaUiEstInt FromUiEstInt(const ui::UiEstInt& value)
{
    DuiJavaUiEstInt result;
    if (value.IsStretch())
    {
        result.type = static_cast<int32_t>(ui::UiEstInt::Type::Stretch);
        result.value = value.GetStretchPercentValue();
    }
    else
    {
        result.type = static_cast<int32_t>(ui::UiEstInt::Type::Int32);
        result.value = value.GetInt32();
    }
    return result;
}

// ---------------------------------------------------------------------------
// UiColor
// ---------------------------------------------------------------------------

inline ui::UiColor ToUiColor(const DuiJavaUiColor& value)
{
    return ui::UiColor(static_cast<ui::UiColor::ARGB>(value.argb));
}

inline DuiJavaUiColor FromUiColor(const ui::UiColor& value)
{
    DuiJavaUiColor result;
    result.argb = static_cast<uint32_t>(value.GetARGB());
    return result;
}

// ---------------------------------------------------------------------------
// UiFont
// ---------------------------------------------------------------------------

/** Borrow the ABI font name. A null pointer means "no font name", which dui spells as
 * an empty UiString, not as nullptr. */
inline ui::UiFont ToUiFont(const DuiJavaUiFont& value)
{
    ui::UiFont result;
    result.m_fontName = value.font_name != nullptr ? value.font_name : "";
    result.m_fontSize = value.font_size;
    result.m_bBold = value.bold != 0;
    result.m_bUnderline = value.underline != 0;
    result.m_bItalic = value.italic != 0;
    result.m_bStrikeOut = value.strike_out != 0;
    return result;
}

/** Copy a dui font out, allocating the name.
 *
 * Ownership: `result.font_name` is malloc'd with the same allocator
 * dui_java_string_dup uses, so the Java caller must release it with dui_java_free.
 * Returning a pointer into `value.m_fontName` would dangle as soon as the UiFont is
 * destroyed or reassigned.
 */
inline DuiJavaUiFont FromUiFont(const ui::UiFont& value)
{
    DuiJavaUiFont result;
    result.font_name = DupString(value.m_fontName.c_str());
    result.font_size = value.m_fontSize;
    result.bold = value.m_bBold ? 1 : 0;
    result.underline = value.m_bUnderline ? 1 : 0;
    result.italic = value.m_bItalic ? 1 : 0;
    result.strike_out = value.m_bStrikeOut ? 1 : 0;
    return result;
}

} // namespace marshal
} // namespace dui_java

#endif // DUI_JAVA_MARSHAL_H_
