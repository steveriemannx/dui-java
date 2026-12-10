package duijava;

/** Handles a tray-icon message. The native side only ever sees the callback id. */
@FunctionalInterface
public interface TrayIconMessageHandler {
    void onMessage(TrayIconMessageType messageType, int x, int y);
}
