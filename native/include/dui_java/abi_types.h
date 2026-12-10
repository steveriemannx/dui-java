// DuiJava ABI: the value types that cross the C boundary by value.
//
// dui's small value classes (UiRect, UiSize, UiColor, ...) are C++ classes: they have
// constructors, methods and, for UiFont, a member that manages memory. FFM cannot
// marshal a C++ class, so each one gets a plain C struct here that the Java side copies
// as a blob (NativeAbi's MemoryLayout.structLayout) and native/src/marshal.h converts
// to and from the dui class on the way in or out of an export.
//
// The layout of every struct below is deliberately pinned to dui's class: the field
// order is the class's member order, field types are the members' exact types, and the
// source file that includes this header asserts sizeof for each type it can. That is
// what lets Java build a UiRect with the same four int32s in the same positions dui
// expects, with no per-call packing decisions.
//
// Two structs are projections rather than byte-for-byte images, and are the only
// exceptions (each is explained at its definition):
//
//   DuiJavaUiEstInt  dui packs type and value into 2+30 bit-fields; a bit-field has
//                     no addressable layout, so the ABI carries the two values as
//                     normal int32s and marshal.h rebuilds the packed word.
//   DuiJavaUiFont    dui stores the font name in a UiString (a pointer plus manual
//                     new[]/delete[]); the ABI carries a borrowed UTF-8 C string.
//
// Conventions for every struct here:
//   * No pointers to objects, no owned memory, except UiFont::font_name whose
//     ownership is stated on the struct (output: shim-allocated, free with
//     dui_java_free; input: borrowed for the duration of the call).
//   * Plain old data only: Java copies them with memcpy semantics, so they must stay
//     trivially copyable and must never grow a constructor on the C++ side.

#ifndef DUI_JAVA_ABI_TYPES_H_
#define DUI_JAVA_ABI_TYPES_H_

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

/** ui::UiRect: a rectangle in int32 coordinates. Mirrors the class's member order
 * (left, top, right, bottom), most significant to least significant only in name. */
typedef struct DuiJavaUiRect
{
    int32_t left;
    int32_t top;
    int32_t right;
    int32_t bottom;
} DuiJavaUiRect;

/** ui::UiMargin: outer margin, four sides. Same shape as UiRect but a different
 * concept (it has no width/height); kept as its own type so a margin cannot be passed
 * where a rectangle is expected. */
typedef struct DuiJavaUiMargin
{
    int32_t left;
    int32_t top;
    int32_t right;
    int32_t bottom;
} DuiJavaUiMargin;

/** ui::UiPadding: inner padding, four sides. */
typedef struct DuiJavaUiPadding
{
    int32_t left;
    int32_t top;
    int32_t right;
    int32_t bottom;
} DuiJavaUiPadding;

/** ui::UiSize: width/height in int32 pixels. */
typedef struct DuiJavaUiSize
{
    int32_t cx;
    int32_t cy;
} DuiJavaUiSize;

/** ui::UiPoint: a position in int32 client coordinates. */
typedef struct DuiJavaUiPoint
{
    int32_t x;
    int32_t y;
} DuiJavaUiPoint;

/** ui::UiPointF: a position in float coordinates (animation, transform and shadow
 * parameters use it). */
typedef struct DuiJavaUiPointF
{
    float x;
    float y;
} DuiJavaUiPointF;

/** ui::UiSize64: width/height in int64, used by layout results where a container may
 * legitimately be larger than 2^31 logical units (virtual lists). */
typedef struct DuiJavaUiSize64
{
    int64_t cx;
    int64_t cy;
} DuiJavaUiSize64;

/** ui::UiFixedInt: a length that is a fixed int32, a stretch share, or "auto".
 *
 * `type` is ui::UiFixedInt::Type as an int32 (0 = Int32, 1 = Stretch, 2 = Auto) and
 * `value` is the length, or the stretch percentage in (0, 100]. The class itself is a
 * plain enum+int32 pair, so this is a byte-for-byte mirror (asserted in the sources
 * that include this header). */
typedef struct DuiJavaUiFixedInt
{
    int32_t type;
    int32_t value;
} DuiJavaUiFixedInt;

/** ui::UiEstInt: an estimated length (fixed int32 or a stretch share).
 *
 * PROJECTION, not a byte image: dui declares it as
 *     Type type : 2; int32_t value : 30;
 * in one 32-bit word. C has no portable way to describe that layout, and a bit-field
 * cannot be addressed, so the ABI carries the two logical values as two int32s and
 * native/src/marshal.h packs/unpacks through dui's own accessors
 * (SetInt32/SetStretch/GetInt32/GetStretchPercentValue). sizeof is therefore 8, not 4;
 * do not memcpy this struct over a ui::UiEstInt.
 *
 * `type`: 0 = Int32, 1 = Stretch (matches ui::UiEstInt::Type).
 * `value`: the length when Int32, the percentage (1..100) when Stretch. */
typedef struct DuiJavaUiEstInt
{
    int32_t type;
    int32_t value;
} DuiJavaUiEstInt;

/** ui::UiColor: a packed 0xAARRGGBB word. dui's Argb member is private, so the shim
 * mirrors the only thing it exposes -- the 32-bit value -- and converts through
 * UiColor(uint32_t). Keep it unsigned: the Java side compares it as an unsigned
 * 32-bit word. */
typedef struct DuiJavaUiColor
{
    uint32_t argb;
} DuiJavaUiColor;

/** ui::UiFont: name + size + style flags.
 *
 * PROJECTION, not a byte image: dui's font name is a ui::UiString, which owns a
 * new[]-allocated buffer behind a single pointer. Handing that pointer across the ABI
 * would hand Java a buffer whose owner it cannot see, so the field is instead a UTF-8 C
 * string:
 *
 *   * input   (Java -> shim): borrowed; it must be valid for the duration of the call and
 *             may be NULL to mean "no font name";
 *   * output  (shim -> Java): shim-allocated with malloc; the caller must release it with
 *             dui_java_free.
 *
 * The four style flags are int32 rather than bool because C++ bool is one byte, while
 * the flags cross as full words: int32 in the MemoryLayout and int32_t in the struct
 * keep the two layouts identical. Non-zero = true.
 *
 * sizeof is 32 on 64-bit and 24 on 32-bit (pointer + 5 x int32, alignment rounded);
 * it is NOT ui::UiFont's size, which is not part of the ABI contract. */
typedef struct DuiJavaUiFont
{
    const char* font_name;
    int32_t font_size;
    int32_t bold;
    int32_t underline;
    int32_t italic;
    int32_t strike_out;
} DuiJavaUiFont;

/** Which value type a `void*` blob names, for dui_java_value_size /
 * dui_java_value_roundtrip. The numbering is part of the ABI: the Java side mirrors
 * these. */
enum DuiJavaValueType
{
    DUI_JAVA_VALUE_RECT = 0,
    DUI_JAVA_VALUE_SIZE = 1,
    DUI_JAVA_VALUE_POINT = 2,
    DUI_JAVA_VALUE_POINT_F = 3,
    DUI_JAVA_VALUE_SIZE_64 = 4,
    DUI_JAVA_VALUE_MARGIN = 5,
    DUI_JAVA_VALUE_PADDING = 6,
    DUI_JAVA_VALUE_FIXED_INT = 7,
    DUI_JAVA_VALUE_EST_INT = 8,
    DUI_JAVA_VALUE_COLOR = 9,
    DUI_JAVA_VALUE_FONT = 10
};

#ifdef __cplusplus
} /* extern "C" */
#endif

#endif /* DUI_JAVA_ABI_TYPES_H_ */
