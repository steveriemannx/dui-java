package duijava;

/** Places children in a row and wraps onto the next row when full. */
public final class HFlowLayout extends Layout {

    /** Create a detached horizontal flow layout. */
    public HFlowLayout() {
        super(Layout.createDetached(LayoutType.HorizontalFlow));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    HFlowLayout(long handle) {
        super(handle);
    }
}
