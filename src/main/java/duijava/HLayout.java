package duijava;

/** Places children side by side, one per column. */
public final class HLayout extends Layout {

    /** Create a detached horizontal layout. */
    public HLayout() {
        super(Layout.createDetached(LayoutType.Horizontal));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    HLayout(long handle) {
        super(handle);
    }
}
