package duijava;

/** Lays children out in a grid filled top-to-bottom. */
public final class VTileLayout extends Layout {

    /** Create a detached vertical tile layout. */
    public VTileLayout() {
        super(Layout.createDetached(LayoutType.VerticalTile));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    VTileLayout(long handle) {
        super(handle);
    }
}
