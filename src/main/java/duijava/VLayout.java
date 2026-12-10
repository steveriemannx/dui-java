package duijava;

/** Stacks children vertically, one per line. */
public final class VLayout extends Layout {

    /** Create a detached vertical layout. */
    public VLayout() {
        super(Layout.createDetached(LayoutType.Vertical));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    VLayout(long handle) {
        super(handle);
    }
}
