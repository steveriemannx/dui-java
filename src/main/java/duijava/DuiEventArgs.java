package duijava;

import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * The payload of a dui event, as a Java object.
 *
 * <p>dui only guarantees the reference for the duration of the dispatch, so the native
 * shim copies the fields into a plain struct and the dispatcher builds this object from
 * that copy. A handler may keep the object, and {@link #sender()} still answers whether
 * the control has since been destroyed.
 */
public final class DuiEventArgs {
    private final int eventType;
    private final int eventData;
    private final int listCtrlType;
    private final int vkCode;
    private final int ptX;
    private final int ptY;
    private final int modifierKey;
    private final long wParam;
    private final long lParam;
    private final long eventDataPointer;
    private final long extraDataPointer;
    private final long sender;
    private final boolean senderExpired;

    /**
     * Read the native {@code DuiJavaEventArgs} struct (80 bytes: five int32, one int32
     * modifier, five 64-bit fields, the sender, and the expired flag).
     */
    DuiEventArgs(MemorySegment args) {
        // The upcall stub hands us a zero-length segment that only carries the address;
        // give it bounds before reading the 80-byte payload the shim built.
        args = args.reinterpret(80);
        this.eventType = args.get(ValueLayout.JAVA_INT, 0);
        this.eventData = args.get(ValueLayout.JAVA_INT, 4);
        this.listCtrlType = args.get(ValueLayout.JAVA_INT, 8);
        this.vkCode = args.get(ValueLayout.JAVA_INT, 12);
        this.ptX = args.get(ValueLayout.JAVA_INT, 16);
        this.ptY = args.get(ValueLayout.JAVA_INT, 20);
        this.modifierKey = args.get(ValueLayout.JAVA_INT, 24);
        this.wParam = args.get(ValueLayout.JAVA_LONG, 32);
        this.lParam = args.get(ValueLayout.JAVA_LONG, 40);
        this.eventDataPointer = args.get(ValueLayout.JAVA_LONG, 48);
        this.extraDataPointer = args.get(ValueLayout.JAVA_LONG, 56);
        this.sender = args.get(ValueLayout.JAVA_LONG, 64);
        this.senderExpired = args.get(ValueLayout.JAVA_INT, 72) != 0;
    }

    /** The raw {@code ui::EventType} value, for comparisons without a name conversion. */
    public int eventTypeCode() {
        return eventType;
    }

    /**
     * The event's dui display name, e.g. {@code kEventClick}.
     *
     * <p>dui has two spellings per event: this display name
     * ({@code ui::EventUtils::EventTypeToString}) and the XML spelling used to attach a
     * handler ("click", "mouse_enter"). Both map onto the same event type.
     */
    public String eventName() {
        return NativeMethods.eventTypeName(eventType);
    }

    /** The control that raised the event, or null when it is already gone. */
    public Control sender() {
        return sender == 0 || senderExpired ? null : ControlRegistry.wrap(sender);
    }

    /** Whether the control that raised the event has been destroyed. */
    public boolean isSenderExpired() {
        return senderExpired;
    }

    /** The integer data dui attached to the event. */
    public int eventData() {
        return eventData;
    }

    /** The list-control view type the event came from, when relevant. */
    public int listCtrlType() {
        return listCtrlType;
    }

    /** The virtual key code, for key events. */
    public int virtualKeyCode() {
        return vkCode;
    }

    /** The mouse X coordinate, for mouse events. */
    public int mouseX() {
        return ptX;
    }

    /** The mouse Y coordinate, for mouse events. */
    public int mouseY() {
        return ptY;
    }

    /** The modifier-key flags, for mouse and key events. */
    public int modifierKey() {
        return modifierKey;
    }

    /** The event's first native parameter. */
    public long wParam() {
        return wParam;
    }

    /** The event's second native parameter. */
    public long lParam() {
        return lParam;
    }

    /** The extra data pointer dui attached, as a raw address. */
    public long eventDataPointer() {
        return eventDataPointer;
    }

    /** The additional data pointer dui attached, as a raw address. */
    public long extraDataPointer() {
        return extraDataPointer;
    }

    @Override
    public String toString() {
        return "dui event '" + eventName() + "'";
    }
}
