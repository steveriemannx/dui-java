package duijava;

/** A free (floating) layout: children stay where they are placed. */
public final class FloatLayout extends Layout {

    /** Create a detached floating layout. */
    public FloatLayout() {
        super(Layout.createDetached(LayoutType.Float));
    }

    /** Wrap a live handle; used by {@link Layout#fromHandle(long)}. */
    FloatLayout(long handle) {
        super(handle);
    }
}
