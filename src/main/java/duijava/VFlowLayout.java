package duijava;

/** Places children in a column and wraps onto the next column when full. */
public final class VFlowLayout extends Layout {

    /** Create a detached vertical flow layout. */
    public VFlowLayout() {
        super(Layout.createDetached(LayoutType.VerticalFlow));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    VFlowLayout(long handle) {
        super(handle);
    }
}
