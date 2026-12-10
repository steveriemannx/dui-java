package duijavagen;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** The kinds of C++ type a generated binding can carry across the ABI. */
enum TypeKind {
    /** No value at all (a void return). */
    VOID,
    /** A C scalar: bool, int/uint of various widths, float, double. */
    NATIVE,
    /** std::string: UTF-8 across the ABI, never a pointer to the C++ object. */
    STRING,
    /** A dui enum: an int32 across the ABI, a managed enum in the signature. */
    ENUM,
    /** A dui value class (UiRect, UiSize, ...): a blittable ABI struct. */
    STRUCT,
    /** A ui::Control-derived class: a handle plus a kind. */
    CONTROL,
    /** A std::vector of a supported element type (returns only). */
    VECTOR,
    /** Something with no converter; the method is skipped and reported. */
    UNSUPPORTED,
}

/**
 * One classified C++ type, with everything the emitters need.
 *
 * @param kind what kind of value this is
 * @param base the bare C++ name after stripping const/&amp;/* (e.g. "UiRect")
 * @param cpp the fully qualified C++ spelling for a call site (e.g. "ui::UiRect")
 * @param suffix the pointer/reference decoration, verbatim ("*", "&amp;", "**")
 * @param isConst whether the declaration said const
 * @param csharp the managed type name (e.g. "UiRect", "HorAlignType"); kept under this
 *     name because it is the managed-side contract the Java emitter converts from
 * @param abiStruct the ABI struct name for a STRUCT (e.g. "DuiJavaUiRect"), else null
 * @param enumCpp the C++ spelling of an enum for static_cast (else null)
 * @param element the vector element for a VECTOR, else null
 * @param reason why the type is unsupported, else null
 */
record TypeInfo(TypeKind kind, String base, String cpp, String suffix, boolean isConst,
                String csharp, String abiStruct, String enumCpp, TypeInfo element, String reason) {
    TypeInfo(TypeKind kind, String base, String cpp, String suffix, boolean isConst, String csharp) {
        this(kind, base, cpp, suffix, isConst, csharp, null, null, null, null);
    }

    TypeInfo(TypeKind kind, String base, String cpp, String suffix, boolean isConst) {
        this(kind, base, cpp, suffix, isConst, null, null, null, null, null);
    }

    /** True for a native type a non-const reference can write back through. */
    boolean isOutputReference() {
        return suffix.indexOf('&') >= 0 && !isConst;
    }

    /**
     * The value the ABI carries for a struct parameter. UiFont is a projection (its name is
     * a string), so it travels by pointer even when dui takes it by value.
     */
    boolean isFont() {
        return "UiFont".equals(base);
    }
}

/**
 * Which C++ types a generated binding can accept, and what they become.
 *
 * <p>Binding every public method of every control means handling the ~130 distinct type
 * spellings dui uses in signatures. Most are trivial -- a bool, an int, a string. The rest
 * fall into three groups:
 *
 * <ul>
 *   <li>types the ABI carries directly (scalars, strings, enums, dui's value types);
 *   <li>types that travel as handles (controls) or ABI structs (value classes);
 *   <li>everything else, which is skipped and reported.
 * </ul>
 *
 * <p>This is a Java port of DuiSharpGen's Classification.cs (itself a port of
 * ruby_dui/tools/dui_types.rb), with the type table extended for the richer ABI this
 * project has (value types and UiFont cross the C boundary, where the Ruby binding let Rice
 * convert them).
 */
final class TypeVocabulary {
    private TypeVocabulary() {
    }

    /** Scalars: the C++ spelling is also the C spelling, modulo the ABI width. */
    record NativeType(String abi, String csharp) {
    }

    /** dui's value classes: (C++ name, managed name, ABI struct). */
    record StructType(String cpp, String csharp, String abi) {
    }

    /** An enum spelling and its flat managed/C++ names. */
    record EnumType(String csharp, String enumCpp) {
    }

    /** Pointer size of this JVM, the equivalent of the C# generator's IntPtr.Size. */
    private static final int POINTER_SIZE = (int) java.lang.foreign.ValueLayout.ADDRESS.byteSize();

    /** The result of {@link #stripType}. */
    record StrippedType(String base, boolean isConst, String suffix) {
    }

    static final Map<String, NativeType> NATIVE_TYPES;

    /**
     * dui's value classes, as (C++ name, managed name, ABI struct).
     *
     * <p>The managed names match the hand-written value structs; the ABI names match
     * native/include/dui_java/abi_types.h. Both are contracts.
     */
    static final Map<String, StructType> STRUCT_TYPES;

    /**
     * Enum spellings, as written in declarations, mapped to their C++ and managed names.
     *
     * <p>A nested enum is spelled two ways: outside the owning class dui qualifies it, and
     * inside it the enum is in scope and dui writes it bare. Both spellings map to the same
     * C++ name so a call site can always static_cast through the qualified name. The managed
     * names are the flat names the hand-written Java enums use (see docs/JAVA-API.md).
     */
    static final Map<String, EnumType> ENUM_TYPES;

    /**
     * Types that live on the hand-written side of the project (layouts, menus, images,
     * windows, files) or make no sense from managed code. Refused with a reason so the skip
     * report says something useful.
     */
    static final Map<String, String> REFUSED;

    static {
        Map<String, NativeType> nativeTypes = new LinkedHashMap<>();
        nativeTypes.put("bool", new NativeType("int32_t", "bool"));
        nativeTypes.put("int", new NativeType("int32_t", "int"));
        nativeTypes.put("int32_t", new NativeType("int32_t", "int"));
        nativeTypes.put("uint32_t", new NativeType("uint32_t", "uint"));
        nativeTypes.put("int8_t", new NativeType("int8_t", "sbyte"));
        nativeTypes.put("uint8_t", new NativeType("uint8_t", "byte"));
        nativeTypes.put("int16_t", new NativeType("int16_t", "short"));
        nativeTypes.put("uint16_t", new NativeType("uint16_t", "ushort"));
        nativeTypes.put("int64_t", new NativeType("int64_t", "long"));
        nativeTypes.put("uint64_t", new NativeType("uint64_t", "ulong"));
        nativeTypes.put("size_t", new NativeType("uint64_t", "ulong"));
        nativeTypes.put("float", new NativeType("float", "float"));
        nativeTypes.put("double", new NativeType("double", "double"));
        NATIVE_TYPES = Collections.unmodifiableMap(nativeTypes);

        Map<String, StructType> structTypes = new LinkedHashMap<>();
        structTypes.put("UiRect", new StructType("ui::UiRect", "UiRect", "DuiJavaUiRect"));
        structTypes.put("UiMargin", new StructType("ui::UiMargin", "UiMargin", "DuiJavaUiMargin"));
        structTypes.put("UiPadding", new StructType("ui::UiPadding", "UiPadding", "DuiJavaUiPadding"));
        structTypes.put("UiSize", new StructType("ui::UiSize", "UiSize", "DuiJavaUiSize"));
        structTypes.put("UiPoint", new StructType("ui::UiPoint", "UiPoint", "DuiJavaUiPoint"));
        structTypes.put("UiPointF", new StructType("ui::UiPointF", "UiPointF", "DuiJavaUiPointF"));
        structTypes.put("UiSize64", new StructType("ui::UiSize64", "UiSize64", "DuiJavaUiSize64"));
        structTypes.put("UiFixedInt", new StructType("ui::UiFixedInt", "UiFixedInt", "DuiJavaUiFixedInt"));
        structTypes.put("UiEstInt", new StructType("ui::UiEstInt", "UiEstInt", "DuiJavaUiEstInt"));
        structTypes.put("UiColor", new StructType("ui::UiColor", "UiColor", "DuiJavaUiColor"));
        structTypes.put("UiFont", new StructType("ui::UiFont", "UiFont", "DuiJavaUiFont"));
        STRUCT_TYPES = Collections.unmodifiableMap(structTypes);

        Map<String, EnumType> enumTypes = new LinkedHashMap<>();
        enumTypes.put("HorAlignType", new EnumType("HorAlignType", "ui::HorAlignType"));
        enumTypes.put("VerAlignType", new EnumType("VerAlignType", "ui::VerAlignType"));
        enumTypes.put("CursorType", new EnumType("CursorType", "ui::CursorType"));
        enumTypes.put("ControlStateType", new EnumType("ControlStateType", "ui::ControlStateType"));
        enumTypes.put("LayoutType", new EnumType("LayoutType", "ui::LayoutType"));
        enumTypes.put("EventType", new EnumType("EventType", "ui::EventType"));
        enumTypes.put("AnimationType", new EnumType("AnimationType", "ui::AnimationType"));
        enumTypes.put("EasingFunctionType", new EnumType("EasingFunctionType", "ui::EasingFunctionType"));
        enumTypes.put("ListCtrlType", new EnumType("ListCtrlType", "ui::ListCtrlType"));
        enumTypes.put("ListCtrlSubItemSortFlag", new EnumType("ListCtrlSubItemSortFlag", "ui::ListCtrlSubItemSortFlag"));
        enumTypes.put("RenderBackendType", new EnumType("RenderBackendType", "ui::RenderBackendType"));
        enumTypes.put("VirtualDirectoryType", new EnumType("VirtualDirectoryType", "ui::VirtualDirectoryType"));
        enumTypes.put("ModifierKey", new EnumType("ModifierKey", "ui::ModifierKey"));
        enumTypes.put("EstimateImageType", new EnumType("EstimateImageType", "ui::EstimateImageType"));
        enumTypes.put("StateImageType", new EnumType("StateImageType", "ui::StateImageType"));
        enumTypes.put("AnimationImagePos", new EnumType("AnimationImagePos", "ui::AnimationImagePos"));
        enumTypes.put("ColorAdjustMode", new EnumType("ColorAdjustMode", "ui::ColorAdjustMode"));
        enumTypes.put("DpiAwarenessMode", new EnumType("DpiAwarenessMode", "ui::DpiAwarenessMode"));
        enumTypes.put("PropertyGridPropertyType", new EnumType("PropertyGridPropertyType", "ui::PropertyGridPropertyType"));
        enumTypes.put("TrayIconMessageType", new EnumType("TrayIconMessageType", "ui::TrayIconMessageType"));
        enumTypes.put("MenuPopupPosType", new EnumType("MenuPopupPosType", "ui::MenuPopupPosType"));
        enumTypes.put("ShowWindowCommands", new EnumType("ShowWindowCommands", "ui::ShowWindowCommands"));
        enumTypes.put("ControlDropType", new EnumType("ControlDropType", "ui::ControlDropType"));

        // Nested enums, both spellings.
        enumTypes.put("Shadow::ShadowType", new EnumType("ShadowType", "ui::Shadow::ShadowType"));
        enumTypes.put("ShadowType", new EnumType("ShadowType", "ui::Shadow::ShadowType"));
        enumTypes.put("UiFixedInt::Type", new EnumType("UiFixedIntType", "ui::UiFixedInt::Type"));
        enumTypes.put("UiEstInt::Type", new EnumType("UiEstIntType", "ui::UiEstInt::Type"));
        enumTypes.put("DateTime::EditFormat", new EnumType("DateTimeEditFormat", "ui::DateTime::EditFormat"));
        enumTypes.put("EditFormat", new EnumType("DateTimeEditFormat", "ui::DateTime::EditFormat"));
        enumTypes.put("Combo::ComboType", new EnumType("ComboType", "ui::Combo::ComboType"));
        enumTypes.put("ComboType", new EnumType("ComboType", "ui::Combo::ComboType"));
        enumTypes.put("TabBox::FadeSwitchType", new EnumType("TabBoxFadeSwitchType", "ui::TabBox::FadeSwitchType"));
        enumTypes.put("FadeSwitchType", new EnumType("TabBoxFadeSwitchType", "ui::TabBox::FadeSwitchType"));
        enumTypes.put("ListCtrlHeaderItem::SortMode", new EnumType("ListCtrlHeaderItemSortMode", "ui::ListCtrlHeaderItem::SortMode"));
        enumTypes.put("SortMode", new EnumType("ListCtrlHeaderItemSortMode", "ui::ListCtrlHeaderItem::SortMode"));
        enumTypes.put("FileDialog::FileType", new EnumType("FileDialogFileType", "ui::FileDialog::FileType"));
        ENUM_TYPES = Collections.unmodifiableMap(enumTypes);

        Map<String, String> refused = new LinkedHashMap<>();
        refused.put("std::wstring", "wide strings: these bindings are UTF-8 throughout");
        refused.put("WPARAM", "platform message parameter, meaningless from Java");
        refused.put("LPARAM", "platform message parameter, meaningless from Java");
        refused.put("DWORD", "Windows-only type");
        refused.put("UINT", "Windows-only type");
        refused.put("IRender", "internal rendering interface");
        refused.put("EventCallback", "bound as events instead");
        refused.put("EventCallbackID", "bound as events instead");
        refused.put("StdClosure", "a C++ closure; use DuiRuntime.PostToUI instead");
        refused.put("EventArgs", "passed to handlers, not taken by setters");
        refused.put("Window", "windows are hand-written in the managed layer");
        refused.put("WindowBase", "windows are hand-written in the managed layer");
        refused.put("WindowImplBase", "windows are hand-written in the managed layer");
        refused.put("INativeWindow", "internal window interface");
        refused.put("Layout", "layouts are hand-written in the managed layer");
        refused.put("HLayout", "layouts are hand-written in the managed layer");
        refused.put("VLayout", "layouts are hand-written in the managed layer");
        refused.put("GridLayout", "layouts are hand-written in the managed layer");
        refused.put("HFlowLayout", "layouts are hand-written in the managed layer");
        refused.put("VFlowLayout", "layouts are hand-written in the managed layer");
        refused.put("HTileLayout", "layouts are hand-written in the managed layer");
        refused.put("VTileLayout", "layouts are hand-written in the managed layer");
        refused.put("FilePath", "files are hand-written in the managed layer");
        refused.put("Menu", "menus are hand-written in the managed layer");
        refused.put("MenuItem", "menus are hand-written in the managed layer");
        refused.put("IBitmap", "images are hand-written in the managed layer");
        REFUSED = Collections.unmodifiableMap(refused);
    }

    /**
     * Strip {@code const}, {@code class}/{@code struct}/{@code enum} tags and trailing
     * pointer/reference decoration from a declared type.
     *
     * <p>The suffix is kept verbatim because a reference and a pointer are not
     * interchangeable here: dui writes {@code const UiSize&} far more often than
     * {@code UiSize*}, and turning the first into the second does not compile.
     */
    static StrippedType stripType(String cxxType) {
        String text = cxxType.trim();
        boolean isConst = false;
        while (true) {
            if (text.startsWith("const ")) {
                isConst = true;
                text = text.substring(6).trim();
            } else if (text.startsWith("class ") || text.startsWith("struct ")) {
                text = text.split(" ", 2)[1].trim();
            } else if (text.startsWith("enum ")) {
                text = text.substring(5).trim();
            } else {
                break;
            }
        }

        String suffix = "";
        while (text.endsWith("*") || text.endsWith("&")) {
            suffix = text.charAt(text.length() - 1) + suffix;
            text = text.substring(0, text.length() - 1).trim();
        }

        // `unsigned int` and friends: normalise the two spellings dui uses.
        text = switch (text) {
            case "unsigned int" -> "uint32_t";
            case "unsigned long long" -> "uint64_t";
            case "long long" -> "int64_t";
            default -> text;
        };

        return new StrippedType(text, isConst, suffix);
    }

    /** Classify one declared type, or return an UNSUPPORTED marker with a reason. */
    static TypeInfo classify(String cxxType, Set<String> controlNames) {
        String trimmed = cxxType.trim();
        if (trimmed.isEmpty()) {
            return unsupported(trimmed, "empty type");
        }

        StrippedType stripped = stripType(trimmed);
        String baseName = stripped.base();
        boolean isConst = stripped.isConst();
        String suffix = stripped.suffix();

        if (baseName.equals("void") && suffix.isEmpty()) {
            return new TypeInfo(TypeKind.VOID, "void", "void", "", false, "void");
        }

        // std::vector<T> is parsed through the raw spelling because the angle brackets
        // survive the decoration strip.
        int vectorOpen = trimmed.indexOf("std::vector<");
        if (vectorOpen >= 0 && trimmed.endsWith(">")) {
            String inner = trimmed.substring(vectorOpen + "std::vector<".length(), trimmed.length() - 1);
            TypeInfo element = classify(inner, controlNames);
            if (element.kind() == TypeKind.UNSUPPORTED) {
                return unsupported(trimmed, "vector of unsupported element: " + element.reason());
            }

            return new TypeInfo(TypeKind.VECTOR, trimmed, trimmed, suffix, isConst, "vector",
                    null, null, element, null);
        }

        if (baseName.equals("std::string::value_type")) {
            // A single UTF-8 code unit. There is no managed counterpart that would round trip
            // without a separate encoding convention, so it is skipped.
            return unsupported(trimmed, "single character code unit");
        }

        if (baseName.equals("std::string")) {
            // A pointer/array of characters has no safe managed counterpart.
            return suffix.contains("*")
                    ? unsupported(trimmed, "raw character pointer")
                    : new TypeInfo(TypeKind.STRING, baseName, "std::string", suffix, isConst, "string");
        }

        NativeType nativeType = NATIVE_TYPES.get(baseName);
        if (nativeType != null) {
            // Scalars travel by value; dui's `const uint8_t* pData` has no managed counterpart
            // that would be safe to hand it.
            return suffix.contains("*")
                    ? unsupported(trimmed, "pointer to scalar")
                    : new TypeInfo(TypeKind.NATIVE, baseName, baseName, suffix, isConst, nativeType.csharp());
        }

        EnumType enumType = ENUM_TYPES.get(baseName);
        if (enumType != null) {
            return new TypeInfo(TypeKind.ENUM, baseName, enumType.enumCpp(), suffix, isConst,
                    enumType.csharp(), null, enumType.enumCpp(), null, null);
        }

        StructType structType = STRUCT_TYPES.get(baseName);
        if (structType != null) {
            return new TypeInfo(TypeKind.STRUCT, baseName, structType.cpp(), suffix, isConst,
                    structType.csharp(), structType.abi(), null, null, null);
        }

        String refusal = REFUSED.get(baseName);
        if (refusal != null) {
            return unsupported(trimmed, refusal);
        }

        if (controlNames.contains(baseName)) {
            // A control travels as a handle plus its kind, never as a pointer: the managed
            // side only ever has a wrapper, and handing it a raw address would defeat the
            // liveness guard.
            return suffix.contains("*")
                    ? new TypeInfo(TypeKind.CONTROL, baseName, "ui::" + baseName, suffix, isConst, "Control")
                    : unsupported(trimmed, "control passed by value or reference");
        }

        if (baseName.equals("std::vector")) {
            return unsupported(trimmed, "vector without a modelled element type");
        }

        if (trimmed.contains("<")) {
            return unsupported(trimmed, "template or container type");
        }

        if (baseName.contains("::")) {
            return unsupported(trimmed, "nested or qualified type");
        }

        return unsupported(trimmed, "no converter");
    }

    private static TypeInfo unsupported(String cpp, String reason) {
        return new TypeInfo(TypeKind.UNSUPPORTED, cpp, cpp, "", false, null, null, null, null, reason);
    }

    /** The ABI spelling of a scalar parameter for the C++ shim. */
    static String abiScalar(TypeInfo info) {
        return NATIVE_TYPES.get(info.base()).abi();
    }

    /** The managed spelling of a scalar parameter. */
    static String csharpScalar(TypeInfo info) {
        return NATIVE_TYPES.get(info.base()).csharp();
    }

    /** Size of a vector element in bytes, for the managed copy loop; null when unknown. */
    static Integer elementSize(TypeInfo element) {
        return switch (element.kind()) {
            case NATIVE -> switch (element.base()) {
                case "bool", "int32_t", "int", "uint32_t", "float" -> 4;
                case "int8_t", "uint8_t" -> 1;
                case "int16_t", "uint16_t" -> 2;
                case "int64_t", "uint64_t", "size_t", "double" -> 8;
                default -> null;
            };
            case ENUM -> 4;
            case CONTROL -> 8;
            case STRUCT -> switch (element.base()) {
                case "UiSize", "UiPoint", "UiFixedInt", "UiEstInt", "UiColor" -> 8;
                case "UiRect", "UiMargin", "UiPadding" -> 16;
                case "UiPointF" -> 8;
                case "UiSize64" -> 16;
                // The pointer-sized UiFont layout (32 bytes with 8-byte pointers, 24 with
                // 4-byte ones), the same number DuiSharpGen derived from IntPtr.Size.
                case "UiFont" -> POINTER_SIZE == 8 ? 32 : 24;
                default -> null;
            };
            default -> null;
        };
    }
}
