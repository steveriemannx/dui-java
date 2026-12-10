package duijava;

import java.util.Objects;

/**
 * The control-tree operations of a window. These live on dui's {@code Window}, which is
 * what {@link WindowImplBase} derives from.
 */
public class Window extends WindowBase
{
    Window(long handle)
    {
        super(handle);
    }

    /**
     * Whether closing this window ends the message loop. Set this on the last window, or
     * {@code DuiRuntime.run()} never returns.
     */
    public void postQuitMsgWhenClosed(boolean enabled)
    {
        NativeMethods.windowPostQuitMsgWhenClosed(handle(), enabled);
    }

    /** Invalidate and repaint the whole window. */
    public void invalidateAll()
    {
        NativeMethods.windowInvalidateAll(handle());
    }

    /** Make a Box the window's root. The window takes ownership of it. */
    public boolean attachBox(Box root)
    {
        Objects.requireNonNull(root, "root");
        return NativeMethods.windowAttachBox(handle(), root.handle());
    }

    /** Find a control anywhere in the window by its name attribute. */
    public Control find(String name)
    {
        long control = NativeMethods.windowFindControl(handle(), name);
        return control == 0 ? null : ControlRegistry.wrap(control);
    }
}
