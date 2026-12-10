package duijava;

/**
 * Raised when a wrapper is used after dui destroyed the object it names.
 *
 * <p>Deliberately distinct from {@link IllegalStateException}: nothing here was disposed
 * by the caller -- dui owns every window and control and tears them down itself, so
 * using a wrapper past that point is a lifetime problem, not a misuse of a disposal API.
 */
public final class DeadObjectException extends DuiException {
    public DeadObjectException() {
        super("the wrapped dui object has been destroyed");
    }

    public DeadObjectException(String message) {
        super(message);
    }
}
