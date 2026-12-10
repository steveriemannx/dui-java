package duijava;

/** Arranges children on an explicit row/column grid. */
public final class GridLayout extends Layout {

    /** Create a detached grid layout. */
    public GridLayout() {
        super(Layout.createDetached(LayoutType.Grid));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    GridLayout(long handle) {
        super(handle);
    }
}
