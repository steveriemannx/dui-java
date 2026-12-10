package duijava;

/**
 * The base of every wrapper around a dui object.
 *
 * <p>The wrapper is a pure handle: dui owns the C++ object and destroys it itself, so a
 * wrapper can outlive what it points at. {@link #isAlive()} asks the native liveness table,
 * which is built on dui's own weak flag -- a check that remains valid even after the
 * object's storage is gone. Every method that reaches into the object checks first and
 * raises {@link DeadObjectException} rather than dereferencing a stale pointer.
 */
public abstract class DuiObject {
    private final long handle;

    protected DuiObject(long handle) {
        this.handle = handle;
    }

    /** The object's address, as the native side knows it. */
    public long handle() {
        return handle;
    }

    /** The dui object kind, used to refuse cross-type casts. */
    public abstract int kind();

    /** How this object can act as a parent for a new control. */
    public abstract int parentKind();

    /** Whether the underlying dui object still exists. */
    public boolean isAlive() {
        return handle != 0 && NativeMethods.objectAlive(handle, kind());
    }

    /** Raise {@link DeadObjectException} when the object is gone. */
    public void requireAlive() {
        if (!isAlive()) {
            throw new DeadObjectException();
        }
    }

    /** Two wrappers are equal when they name the same dui object. */
    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof DuiObject wrapper)) {
            return false;
        }
        return wrapper.handle == handle;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(handle);
    }

    @Override
    public String toString() {
        String name = getClass().getSimpleName();
        return isAlive() ? name + "(0x" + Long.toHexString(handle) + ")"
                : name + "(destroyed)";
    }
}
