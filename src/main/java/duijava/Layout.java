package duijava;

/**
 * The strategy a {@link Box} uses to arrange its children.
 *
 * <p>dui owns layouts with mixed rules, and the wrapper has to follow them exactly:
 *
 * <ul>
 *   <li>A {@code Box} takes over the layout it is given (at construction or through
 *       {@code Box#resetLayout}), so the layout dies with the box.</li>
 *   <li>{@code Box#getLayout} only lends the layout back; the box still owns it.</li>
 *   <li>{@code Box#resetLayout} hands the <em>previous</em> layout back, and the caller
 *       now owns it -- release it with {@code Box#freeLayout} or let it leak.</li>
 * </ul>
 *
 * <p>A layout therefore has an owner while it is installed and none while it is detached.
 * {@link #isAlive()} stays accurate across both states because the shim tracks layouts
 * explicitly (they are not in dui's weak-callback hierarchy), and using a freed layout
 * raises a dead-object error instead of touching freed memory.
 *
 * <p>Every method is UI-thread-only.
 */
public class Layout extends DuiObject {

    // The ui::LayoutType values the ABI accepts, kept in one place so the two directions
    // (create from a Java enum, recognize a handle) cannot drift apart.
    private static final int NATIVE_FLOAT = 0;
    private static final int NATIVE_HORIZONTAL = 1;
    private static final int NATIVE_VERTICAL = 2;
    private static final int NATIVE_HORIZONTAL_TILE = 3;
    private static final int NATIVE_VERTICAL_TILE = 4;
    private static final int NATIVE_HORIZONTAL_FLOW = 5;
    private static final int NATIVE_VERTICAL_FLOW = 6;
    private static final int NATIVE_GRID = 11;

    Layout(long handle) {
        super(handle);
    }

    @Override
    public int kind() {
        return NativeAbi.KIND_LAYOUT;
    }

    // A layout is not a parent; it cannot create controls. The value is never used, but
    // the base class needs an answer.
    @Override
    public int parentKind() {
        return NativeAbi.KIND_CONTROL;
    }

    /**
     * Create a detached layout. Install it with {@code Box#resetLayout}; until then it is
     * the caller's to release with {@link #free()}.
     *
     * @param type which arrangement to create; the virtualised and report types are
     *     internal to dui and cannot be created from code.
     */
    public static Layout create(LayoutType type) {
        return fromHandle(createDetached(type));
    }

    /**
     * Wrap a layout handle as its concrete Java class.
     *
     * @return the matching subclass, or {@code null} for handle 0.
     */
    public static Layout fromHandle(long handle) {
        if (handle == 0) {
            return null;
        }
        return switch (NativeLayouts.type(handle)) {
            case NATIVE_VERTICAL -> new VLayout(handle);
            case NATIVE_HORIZONTAL -> new HLayout(handle);
            case NATIVE_VERTICAL_FLOW -> new VFlowLayout(handle);
            case NATIVE_HORIZONTAL_FLOW -> new HFlowLayout(handle);
            case NATIVE_VERTICAL_TILE -> new VTileLayout(handle);
            case NATIVE_HORIZONTAL_TILE -> new HTileLayout(handle);
            case NATIVE_GRID -> new GridLayout(handle);
            case NATIVE_FLOAT -> new FloatLayout(handle);
            default -> new Layout(handle);
        };
    }

    /**
     * Create a detached layout of the given type. Shared by the concrete subclasses: the
     * Java-type-to-native-value mapping lives in exactly one place.
     */
    static long createDetached(LayoutType type) {
        if (type == null) {
            throw new NullPointerException("type");
        }
        int nativeType = switch (type) {
            case Float -> NATIVE_FLOAT;
            case Horizontal -> NATIVE_HORIZONTAL;
            case Vertical -> NATIVE_VERTICAL;
            case HorizontalTile -> NATIVE_HORIZONTAL_TILE;
            case VerticalTile -> NATIVE_VERTICAL_TILE;
            case HorizontalFlow -> NATIVE_HORIZONTAL_FLOW;
            case VerticalFlow -> NATIVE_VERTICAL_FLOW;
            case Grid -> NATIVE_GRID;
            default -> throw new IllegalArgumentException(
                "dui: that layout type is internal to dui and cannot be created from code: "
                    + type);
        };
        return NativeLayouts.create(nativeType);
    }

    /** Which arrangement this is. */
    public LayoutType type() {
        return LayoutType.fromValue(NativeLayouts.type(handle()));
    }

    /** Whether this is a vertical arrangement (V, VFlow, VTile, ...). */
    public boolean isVLayout() {
        return NativeLayouts.isV(handle());
    }

    /** Whether this is a horizontal arrangement (H, HFlow, HTile, ...). */
    public boolean isHLayout() {
        return NativeLayouts.isH(handle());
    }

    /** Whether this is a tiling arrangement (either direction). */
    public boolean isTileLayout() {
        return NativeLayouts.isTile(handle());
    }

    /**
     * The container this layout is installed in, or {@code null} when it is detached.
     *
     * <p>The container still owns the layout; this wrapper does not.
     */
    public Box owner() {
        long box = NativeLayouts.getOwner(handle());
        // An owner the registry does not know about still wraps as a Box, so a non-null
        // owner is never mistaken for "detached".
        return box == 0 ? null : new Box(box);
    }

    /**
     * Apply one layout attribute from dui's XML vocabulary ({@code child_margin},
     * {@code child_halign}, {@code padding}, ...).
     *
     * <p>Only valid while the layout is installed in a container: attributes are scaled
     * against the window's DPI, and a detached layout has no window to ask.
     *
     * @return whether the attribute exists (dui reports unknown names by returning false).
     */
    public boolean setAttribute(String name, String value) {
        return NativeLayouts.setAttribute(handle(), name, value);
    }

    /** Extra space between children along the X axis, already DPI-scaled. */
    public int childMarginX() {
        return NativeLayouts.childMarginX(handle());
    }

    /** Extra space between children along the X axis, already DPI-scaled. */
    public void setChildMarginX(int margin) {
        NativeLayouts.setChildMarginX(handle(), margin);
    }

    /** Extra space between children along the Y axis, already DPI-scaled. */
    public int childMarginY() {
        return NativeLayouts.childMarginY(handle());
    }

    /** Extra space between children along the Y axis, already DPI-scaled. */
    public void setChildMarginY(int margin) {
        NativeLayouts.setChildMarginY(handle(), margin);
    }

    /**
     * Set the extra space between children in both directions.
     *
     * @param margin a non-negative value in DIPs; dui scales it by the window DPI.
     */
    public void setChildMargin(int margin) {
        NativeLayouts.setChildMargin(handle(), margin);
    }

    /** How children are aligned horizontally inside their slot. */
    public void setChildHAlign(HorAlignType align) {
        if (align == null) {
            throw new NullPointerException("align");
        }
        NativeLayouts.setChildHAlign(handle(), align.value);
    }

    /** How children are aligned vertically inside their slot. */
    public void setChildVAlign(VerAlignType align) {
        if (align == null) {
            throw new NullPointerException("align");
        }
        NativeLayouts.setChildVAlign(handle(), align.value);
    }

    /**
     * Release a detached layout through {@code Layout::Free}.
     *
     * <p>Only valid when {@link #owner()} is {@code null}. A layout that is still
     * installed is owned by its container -- reset the container first, which hands it
     * back.
     *
     * @throws IllegalStateException the layout is still installed in a container.
     */
    public void free() {
        if (owner() != null) {
            throw new IllegalStateException(
                "dui: this layout is still owned by its container; call Box.resetLayout first");
        }
        NativeLayouts.free(handle());
    }

    @Override
    public String toString() {
        String name = getClass().getSimpleName();
        return isAlive() ? name + "(" + type() + ")" : name + "(destroyed)";
    }
}
