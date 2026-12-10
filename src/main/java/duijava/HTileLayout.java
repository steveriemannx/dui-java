package duijava;

/** Lays children out in a grid filled left-to-right. */
public final class HTileLayout extends Layout {

    /** Create a detached horizontal tile layout. */
    public HTileLayout() {
        super(Layout.createDetached(LayoutType.HorizontalTile));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    HTileLayout(long handle) {
        super(handle);
    }
}
