package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * Values and plain structs shared by both sides of the ABI.
 *
 * <p>They mirror {@code native/include/dui_java/abi_types.h} field for field: the field
 * order is dui's class member order and the field types are the members' exact types, so a
 * struct written here is byte-for-byte what the shim expects. Changing one side means
 * changing the other; {@code tests/UnitTests} pins the sizes against the shim's own
 * {@code dui_java_value_size} answers.
 *
 * <p>Two structs are projections rather than byte images and are handled explicitly:
 * {@link UiEstInt} (dui packs it into a bit-field, so the ABI carries two int32s) and
 * {@link UiFont} (dui's font name is an owning {@code UiString}; the ABI carries a borrowed
 * or shim-allocated UTF-8 C string, documented at {@link #readUiFont}).
 */
public final class NativeAbi {
    private NativeAbi() {
    }

    // ---------------------------------------------------------------------
    // Status codes (DuiJavaStatus)
    // ---------------------------------------------------------------------
    public static final int OK = 0;
    public static final int ERR_DEAD = 1;
    public static final int ERR_ARG = 2;
    public static final int ERR_STATE = 3;
    public static final int ERR_NATIVE = 4;

    // ---------------------------------------------------------------------
    // Object kinds (DuiJavaKind)
    // ---------------------------------------------------------------------
    public static final int KIND_WINDOW = 0;
    public static final int KIND_CONTROL = 1;
    public static final int KIND_LAYOUT = 2;
    public static final int KIND_MENU = 3;
    public static final int KIND_VALUE = 4;
    public static final int KIND_BITMAP = 5;
    public static final int KIND_TRAY_ICON = 6;

    // ---------------------------------------------------------------------
    // Value type ids (DuiJavaValueType)
    // ---------------------------------------------------------------------
    public static final int VALUE_RECT = 0;
    public static final int VALUE_SIZE = 1;
    public static final int VALUE_POINT = 2;
    public static final int VALUE_POINT_F = 3;
    public static final int VALUE_SIZE_64 = 4;
    public static final int VALUE_MARGIN = 5;
    public static final int VALUE_PADDING = 6;
    public static final int VALUE_FIXED_INT = 7;
    public static final int VALUE_EST_INT = 8;
    public static final int VALUE_COLOR = 9;
    public static final int VALUE_FONT = 10;

    // ---------------------------------------------------------------------
    // Struct layouts (DuiJavaUi* in abi_types.h)
    // ---------------------------------------------------------------------

    /** {@code DuiJavaUiRect}: left, top, right, bottom as int32. */
    public static final MemoryLayout RECT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("left"),
            ValueLayout.JAVA_INT.withName("top"),
            ValueLayout.JAVA_INT.withName("right"),
            ValueLayout.JAVA_INT.withName("bottom"));

    /** {@code DuiJavaUiMargin}: left, top, right, bottom as int32. */
    public static final MemoryLayout MARGIN = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("left"),
            ValueLayout.JAVA_INT.withName("top"),
            ValueLayout.JAVA_INT.withName("right"),
            ValueLayout.JAVA_INT.withName("bottom"));

    /** {@code DuiJavaUiPadding}: left, top, right, bottom as int32. */
    public static final MemoryLayout PADDING = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("left"),
            ValueLayout.JAVA_INT.withName("top"),
            ValueLayout.JAVA_INT.withName("right"),
            ValueLayout.JAVA_INT.withName("bottom"));

    /** {@code DuiJavaUiSize}: cx, cy as int32. */
    public static final MemoryLayout SIZE = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("cx"),
            ValueLayout.JAVA_INT.withName("cy"));

    /** {@code DuiJavaUiPoint}: x, y as int32. */
    public static final MemoryLayout POINT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("x"),
            ValueLayout.JAVA_INT.withName("y"));

    /** {@code DuiJavaUiPointF}: x, y as float. */
    public static final MemoryLayout POINT_F = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("x"),
            ValueLayout.JAVA_FLOAT.withName("y"));

    /** {@code DuiJavaUiSize64}: cx, cy as int64. */
    public static final MemoryLayout SIZE_64 = MemoryLayout.structLayout(
            ValueLayout.JAVA_LONG.withName("cx"),
            ValueLayout.JAVA_LONG.withName("cy"));

    /** {@code DuiJavaUiFixedInt}: type, value as int32. */
    public static final MemoryLayout FIXED_INT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("type"),
            ValueLayout.JAVA_INT.withName("value"));

    /** {@code DuiJavaUiEstInt}: type, value as int32. */
    public static final MemoryLayout EST_INT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("type"),
            ValueLayout.JAVA_INT.withName("value"));

    /** {@code DuiJavaUiColor}: one uint32 packed 0xAARRGGBB. */
    public static final MemoryLayout COLOR = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("argb"));

    /**
     * {@code DuiJavaUiFont}: a UTF-8 name pointer plus size and four style flags.
     *
     * <p>dui's font name is an owning {@code UiString}; the ABI carries a borrowed C
     * string on input and a shim-allocated one on output. sizeof is 32 on 64-bit
     * (pointer + five int32 + padding), 24 on 32-bit; helper code uses
     * {@code FONT.byteSize()} so no caller hard-codes it.
     */
    public static final MemoryLayout FONT = MemoryLayout.structLayout(
            ValueLayout.ADDRESS.withName("font_name"),
            ValueLayout.JAVA_INT.withName("font_size"),
            ValueLayout.JAVA_INT.withName("bold"),
            ValueLayout.JAVA_INT.withName("underline"),
            ValueLayout.JAVA_INT.withName("italic"),
            ValueLayout.JAVA_INT.withName("strike_out"),
            MemoryLayout.paddingLayout(4));

    /** The ABI size of each value struct, indexed by the {@code VALUE_*} constants. */
    public static final long[] SIZES = {
            RECT.byteSize(),
            SIZE.byteSize(),
            POINT.byteSize(),
            POINT_F.byteSize(),
            SIZE_64.byteSize(),
            MARGIN.byteSize(),
            PADDING.byteSize(),
            FIXED_INT.byteSize(),
            EST_INT.byteSize(),
            COLOR.byteSize(),
            FONT.byteSize(),
    };

    /** The layout for a {@code DuiJavaValueType} id. */
    public static MemoryLayout layoutOf(int valueType) {
        return switch (valueType) {
            case VALUE_RECT -> RECT;
            case VALUE_SIZE -> SIZE;
            case VALUE_POINT -> POINT;
            case VALUE_POINT_F -> POINT_F;
            case VALUE_SIZE_64 -> SIZE_64;
            case VALUE_MARGIN -> MARGIN;
            case VALUE_PADDING -> PADDING;
            case VALUE_FIXED_INT -> FIXED_INT;
            case VALUE_EST_INT -> EST_INT;
            case VALUE_COLOR -> COLOR;
            case VALUE_FONT -> FONT;
            default -> throw new IllegalArgumentException("unknown value type " + valueType);
        };
    }

    // ---------------------------------------------------------------------
    // Value <-> MemorySegment conversions
    // ---------------------------------------------------------------------

    /** Write a {@link UiRect} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiRect(Arena arena, UiRect value) {
        MemorySegment segment = arena.allocate(RECT);
        segment.set(ValueLayout.JAVA_INT, 0, value.left);
        segment.set(ValueLayout.JAVA_INT, 4, value.top);
        segment.set(ValueLayout.JAVA_INT, 8, value.right);
        segment.set(ValueLayout.JAVA_INT, 12, value.bottom);
        return segment;
    }

    /** Read a {@link UiRect} from a struct segment. */
    public static UiRect readUiRect(MemorySegment segment) {
        return new UiRect(
                segment.get(ValueLayout.JAVA_INT, 0),
                segment.get(ValueLayout.JAVA_INT, 4),
                segment.get(ValueLayout.JAVA_INT, 8),
                segment.get(ValueLayout.JAVA_INT, 12));
    }

    /** Write a {@link UiMargin} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiMargin(Arena arena, UiMargin value) {
        MemorySegment segment = arena.allocate(MARGIN);
        segment.set(ValueLayout.JAVA_INT, 0, value.left);
        segment.set(ValueLayout.JAVA_INT, 4, value.top);
        segment.set(ValueLayout.JAVA_INT, 8, value.right);
        segment.set(ValueLayout.JAVA_INT, 12, value.bottom);
        return segment;
    }

    /** Read a {@link UiMargin} from a struct segment. */
    public static UiMargin readUiMargin(MemorySegment segment) {
        return new UiMargin(
                segment.get(ValueLayout.JAVA_INT, 0),
                segment.get(ValueLayout.JAVA_INT, 4),
                segment.get(ValueLayout.JAVA_INT, 8),
                segment.get(ValueLayout.JAVA_INT, 12));
    }

    /** Write a {@link UiPadding} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiPadding(Arena arena, UiPadding value) {
        MemorySegment segment = arena.allocate(PADDING);
        segment.set(ValueLayout.JAVA_INT, 0, value.left);
        segment.set(ValueLayout.JAVA_INT, 4, value.top);
        segment.set(ValueLayout.JAVA_INT, 8, value.right);
        segment.set(ValueLayout.JAVA_INT, 12, value.bottom);
        return segment;
    }

    /** Read a {@link UiPadding} from a struct segment. */
    public static UiPadding readUiPadding(MemorySegment segment) {
        return new UiPadding(
                segment.get(ValueLayout.JAVA_INT, 0),
                segment.get(ValueLayout.JAVA_INT, 4),
                segment.get(ValueLayout.JAVA_INT, 8),
                segment.get(ValueLayout.JAVA_INT, 12));
    }

    /** Write a {@link UiSize} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiSize(Arena arena, UiSize value) {
        MemorySegment segment = arena.allocate(SIZE);
        segment.set(ValueLayout.JAVA_INT, 0, value.cx);
        segment.set(ValueLayout.JAVA_INT, 4, value.cy);
        return segment;
    }

    /** Read a {@link UiSize} from a struct segment. */
    public static UiSize readUiSize(MemorySegment segment) {
        return new UiSize(
                segment.get(ValueLayout.JAVA_INT, 0),
                segment.get(ValueLayout.JAVA_INT, 4));
    }

    /** Write a {@link UiPoint} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiPoint(Arena arena, UiPoint value) {
        MemorySegment segment = arena.allocate(POINT);
        segment.set(ValueLayout.JAVA_INT, 0, value.x);
        segment.set(ValueLayout.JAVA_INT, 4, value.y);
        return segment;
    }

    /** Read a {@link UiPoint} from a struct segment. */
    public static UiPoint readUiPoint(MemorySegment segment) {
        return new UiPoint(
                segment.get(ValueLayout.JAVA_INT, 0),
                segment.get(ValueLayout.JAVA_INT, 4));
    }

    /** Write a {@link UiPointF} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiPointF(Arena arena, UiPointF value) {
        MemorySegment segment = arena.allocate(POINT_F);
        segment.set(ValueLayout.JAVA_FLOAT, 0, value.x);
        segment.set(ValueLayout.JAVA_FLOAT, 4, value.y);
        return segment;
    }

    /** Read a {@link UiPointF} from a struct segment. */
    public static UiPointF readUiPointF(MemorySegment segment) {
        return new UiPointF(
                segment.get(ValueLayout.JAVA_FLOAT, 0),
                segment.get(ValueLayout.JAVA_FLOAT, 4));
    }

    /** Write a {@link UiSize64} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiSize64(Arena arena, UiSize64 value) {
        MemorySegment segment = arena.allocate(SIZE_64);
        segment.set(ValueLayout.JAVA_LONG, 0, value.cx);
        segment.set(ValueLayout.JAVA_LONG, 8, value.cy);
        return segment;
    }

    /** Read a {@link UiSize64} from a struct segment. */
    public static UiSize64 readUiSize64(MemorySegment segment) {
        return new UiSize64(
                segment.get(ValueLayout.JAVA_LONG, 0),
                segment.get(ValueLayout.JAVA_LONG, 8));
    }

    /** Write a {@link UiFixedInt} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiFixedInt(Arena arena, UiFixedInt value) {
        MemorySegment segment = arena.allocate(FIXED_INT);
        segment.set(ValueLayout.JAVA_INT, 0, value.type.value);
        segment.set(ValueLayout.JAVA_INT, 4, value.value);
        return segment;
    }

    /** Read a {@link UiFixedInt} from a struct segment. */
    public static UiFixedInt readUiFixedInt(MemorySegment segment) {
        return new UiFixedInt(
                UiFixedIntType.fromValue(segment.get(ValueLayout.JAVA_INT, 0)),
                segment.get(ValueLayout.JAVA_INT, 4));
    }

    /** Write a {@link UiEstInt} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiEstInt(Arena arena, UiEstInt value) {
        MemorySegment segment = arena.allocate(EST_INT);
        segment.set(ValueLayout.JAVA_INT, 0, value.type.value);
        segment.set(ValueLayout.JAVA_INT, 4, value.value);
        return segment;
    }

    /** Read a {@link UiEstInt} from a struct segment. */
    public static UiEstInt readUiEstInt(MemorySegment segment) {
        return new UiEstInt(
                UiEstIntType.fromValue(segment.get(ValueLayout.JAVA_INT, 0)),
                segment.get(ValueLayout.JAVA_INT, 4));
    }

    /** Write a {@link UiColor} into a fresh segment owned by the arena. */
    public static MemorySegment writeUiColor(Arena arena, UiColor value) {
        MemorySegment segment = arena.allocate(COLOR);
        segment.set(ValueLayout.JAVA_INT, 0, value.argb);
        return segment;
    }

    /** Read a {@link UiColor} from a struct segment. */
    public static UiColor readUiColor(MemorySegment segment) {
        return new UiColor(segment.get(ValueLayout.JAVA_INT, 0));
    }

    /**
     * Write a {@link UiFont} into a fresh segment owned by the arena.
     *
     * <p>The name is copied into the arena, so the pointer is borrowed for the duration of
     * the native call -- exactly what the ABI says an input font name is.
     */
    public static MemorySegment writeUiFont(Arena arena, UiFont value) {
        MemorySegment segment = arena.allocate(FONT);
        segment.set(ValueLayout.ADDRESS, 0, value.name == null || value.name.isEmpty()
                ? MemorySegment.NULL : arena.allocateFrom(value.name));
        segment.set(ValueLayout.JAVA_INT, 8, value.size);
        segment.set(ValueLayout.JAVA_INT, 12, value.bold ? 1 : 0);
        segment.set(ValueLayout.JAVA_INT, 16, value.underline ? 1 : 0);
        segment.set(ValueLayout.JAVA_INT, 20, value.italic ? 1 : 0);
        segment.set(ValueLayout.JAVA_INT, 24, value.strikeOut ? 1 : 0);
        return segment;
    }

    /**
     * Read a {@link UiFont} the shim wrote, taking ownership of its name.
     *
     * <p>On output the name pointer is a shim allocation released through
     * {@code dui_java_free}; {@link NativeCall#takeString} owns that rule so no caller has
     * to remember it.
     */
    public static UiFont readUiFont(MemorySegment segment) {
        MemorySegment namePointer = segment.get(ValueLayout.ADDRESS, 0);
        String name = NativeCall.takeString(namePointer);
        return new UiFont(
                name == null ? "" : name,
                segment.get(ValueLayout.JAVA_INT, 8),
                segment.get(ValueLayout.JAVA_INT, 12) != 0,
                segment.get(ValueLayout.JAVA_INT, 16) != 0,
                segment.get(ValueLayout.JAVA_INT, 20) != 0,
                segment.get(ValueLayout.JAVA_INT, 24) != 0);
    }
}
