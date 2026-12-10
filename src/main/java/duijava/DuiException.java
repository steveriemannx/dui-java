package duijava;

/**
 * Base type for every error reported by the dui bindings.
 *
 * <p>dui reports failures as a status code; the FFM bridge turns a non-zero status into
 * one of these. Nothing here is checked: a wrong call is always a programming error, and
 * dui has no recoverable "transient" failures.
 */
public class DuiException extends RuntimeException {
    public DuiException(String message) {
        super(message);
    }

    public DuiException(String message, Throwable cause) {
        super(message, cause);
    }
}
