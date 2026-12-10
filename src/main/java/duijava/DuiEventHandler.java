package duijava;

/** Handles a dui event. Return {@code true} when the event is handled. */
@FunctionalInterface
public interface DuiEventHandler {
    boolean handleEvent(DuiEventArgs args);
}
