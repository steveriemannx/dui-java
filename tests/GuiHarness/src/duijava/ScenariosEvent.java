package duijava;

import java.util.ArrayList;
import java.util.List;

/**
 * Events: the generated-style {@code click} event, the generic
 * {@code attachEvent}/{@code detachEvent} pair, duplicate attachment, event arguments, and
 * what happens when a handler throws.
 */
final class ScenariosEvent {
    private ScenariosEvent() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("events.click_delivery_and_args",
                ScenariosEvent::clickDeliveryAndArgs));
        scenarios.add(new Scenario("events.detach_stops_delivery",
                ScenariosEvent::detachStopsDelivery));
        scenarios.add(new Scenario("events.duplicate_attach_runs_once",
                ScenariosEvent::duplicateAttachRunsOnce));
        scenarios.add(new Scenario("events.attach_by_name_and_detach",
                ScenariosEvent::attachByNameAndDetach));
        scenarios.add(new Scenario("events.handler_exception_is_contained",
                ScenariosEvent::handlerExceptionIsContained));
        scenarios.add(new Scenario("events.multiple_handlers_all_run",
                ScenariosEvent::multipleHandlersAllRun));
        scenarios.add(new Scenario("events.send_unknown_event_is_rejected",
                ScenariosEvent::sendUnknownEventIsRejected));
    }

    private static void clickDeliveryAndArgs() {
        Button[] button = new Button[1];
        int[] calls = new int[1];
        DuiEventArgs[] received = new DuiEventArgs[1];

        Win.TestForm form = Win.create("click", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button", "text", "Click Me");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        button[0].addClickHandler(args -> {
            calls[0]++;
            received[0] = args;
            return true;
        });

        button[0].sendEvent("click");

        Check.equal(1, calls[0], "the click handler ran exactly once");
        Check.notNull(received[0], "the handler received event args");
        // dui's own name table reports the *display* name here ("kEventClick"), not the XML
        // spelling used to attach ("click"); the sibling bindings expose the same.
        Check.equal("kEventClick", received[0].eventName(), "args.eventName()");
        Check.equal(EventType.Click.value, received[0].eventTypeCode(), "args.eventTypeCode()");
        Check.isTrue(button[0].equals(received[0].sender()),
                "args.sender() names the button that fired the event");
        Check.isFalse(received[0].isSenderExpired(), "args.isSenderExpired()");
        // sendEvent fills the mouse position from the window's last mouse position, which is
        // (-1, -1) before any real mouse message, so the coordinates are not asserted.
        Check.equal(0, received[0].eventData(), "args.eventData() for a synthesised click");
        Check.equal(0, received[0].modifierKey(), "args.modifierKey() for a synthesised click");
        Check.equal(0L, received[0].wParam(), "args.wParam() for a synthesised click");

        Win.closeAndPump(form);
    }

    private static void detachStopsDelivery() {
        Button[] button = new Button[1];
        int[] calls = new int[1];
        Win.TestForm form = Win.create("detach", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        DuiEventHandler handler = args -> {
            calls[0]++;
            return true;
        };
        button[0].addClickHandler(handler);
        button[0].sendEvent("click");
        Check.equal(1, calls[0], "the handler ran while attached");

        button[0].removeClickHandler(handler);
        button[0].sendEvent("click");
        Check.equal(1, calls[0], "the detached handler no longer runs");

        // Removing a handler that is not attached is a no-op, not an error.
        button[0].removeClickHandler(handler);
        button[0].sendEvent("click");
        Check.equal(1, calls[0], "removing an unattached handler is harmless");

        Win.closeAndPump(form);
    }

    private static void duplicateAttachRunsOnce() {
        Button[] button = new Button[1];
        int[] calls = new int[1];
        Win.TestForm form = Win.create("duplicate", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        DuiEventHandler handler = args -> {
            calls[0]++;
            return true;
        };
        // The event's add accessor keys handlers by delegate, so the same handler twice is
        // one registration -- and removing it once removes it.
        button[0].addClickHandler(handler);
        button[0].addClickHandler(handler);
        button[0].sendEvent("click");
        Check.equal(1, calls[0], "the same handler attached twice still runs once");

        button[0].removeClickHandler(handler);
        button[0].sendEvent("click");
        Check.equal(1, calls[0], "removing the handler once detaches it completely");

        Win.closeAndPump(form);
    }

    private static void attachByNameAndDetach() {
        Button[] button = new Button[1];
        int[] clicks = new int[1];
        int[] selects = new int[1];
        Win.TestForm form = Win.create("attach-by-name", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        long clickId = button[0].attachEvent("click", args -> {
            clicks[0]++;
            return true;
        });
        long selectId = button[0].attachEvent("select", args -> {
            selects[0]++;
            return true;
        });
        Check.notEqual(0L, clickId, "attachEvent returns a callback id");

        button[0].sendEvent("click");
        button[0].sendEvent("select");
        Check.equal(1, clicks[0], "the click handler attached by name ran");
        Check.equal(1, selects[0], "the select handler attached by name ran");

        button[0].detachEvent(clickId);
        button[0].sendEvent("click");
        Check.equal(1, clicks[0], "the detached-by-id click handler no longer runs");
        button[0].sendEvent("select");
        Check.equal(2, selects[0], "the other handler is untouched by detachEvent");

        // Detaching an id that was never attached must not bring the process down.
        button[0].detachEvent(selectId);
        button[0].detachEvent(-1L);
        Win.closeAndPump(form);
    }

    private static void handlerExceptionIsContained() {
        Button[] button = new Button[1];
        int[] after = new int[1];
        Throwable[] reported = new Throwable[1];
        int[] calls = new int[1];

        Win.TestForm form = Win.create("handler-exception", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        DuiEventHandler throwing = args -> {
            calls[0]++;
            throw new IllegalStateException("handler boom");
        };
        DuiEventHandler healthy = args -> {
            after[0]++;
            return true;
        };

        DuiRuntime.setCallbackExceptionHandler(error -> reported[0] = error);
        try {
            // The thrower is attached first, so dui reaches it first.
            button[0].addClickHandler(throwing);
            button[0].addClickHandler(healthy);

            // The exception must not unwind through dui: sendEvent returns normally and the
            // failure is reported through the callback exception handler. dui stops
            // dispatching an event as soon as a callback returns false, and a handler that
            // threw never said "handled" (the Java bridge returns 0), so the handler attached
            // after it does not run for that event. The dispatcher itself must stay alive.
            button[0].sendEvent("click");
            Check.equal(1, calls[0], "the throwing handler ran");
            Check.equal(0, after[0], "dui stops dispatching after a callback returned false");
            Check.notNull(reported[0], "the callback exception handler reported the failure");
            Check.equal("handler boom", reported[0].getMessage(),
                    "the reported exception message");

            // dui's dispatcher is still alive: another event reaches the throwing handler.
            button[0].sendEvent("click");
            Check.equal(2, calls[0], "the throwing handler still runs on the next event");

            // With the failing handler detached, the healthy one runs again.
            button[0].removeClickHandler(throwing);
            button[0].sendEvent("click");
            Check.equal(2, calls[0], "the detached throwing handler no longer runs");
            Check.equal(1, after[0], "the healthy handler runs once the thrower is gone");
        } finally {
            DuiRuntime.setCallbackExceptionHandler(null);
        }

        Win.closeAndPump(form);
    }

    private static void multipleHandlersAllRun() {
        Button[] button = new Button[1];
        List<String> order = new ArrayList<>();
        Win.TestForm form = Win.create("multiple-handlers", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        button[0].addClickHandler(args -> {
            order.add("first");
            return true;
        });
        button[0].addClickHandler(args -> {
            order.add("second");
            return true;
        });
        button[0].addClickHandler(args -> {
            order.add("third");
            return true;
        });
        button[0].sendEvent("click");
        Check.equal("first,second,third", String.join(",", order),
                "handlers run in attach order");
        Win.closeAndPump(form);
    }

    private static void sendUnknownEventIsRejected() {
        Button[] button = new Button[1];
        Win.TestForm form = Win.create("unknown-event", f -> {
            VBox root = new VBox(f, "name", "root");
            button[0] = new Button(f, "name", "button");
            root.addItem(button[0]);
            f.attachBox(root);
        });

        // dui's name table has no such event: the shim reports an argument error instead of
        // silently doing nothing.
        Check.throwsException(IllegalArgumentException.class,
                () -> button[0].sendEvent("not_an_event"),
                "sendEvent with an unknown event name");
        Check.throwsException(IllegalArgumentException.class,
                () -> button[0].attachEvent("not_an_event", args -> true),
                "attachEvent with an unknown event name");
        Win.closeAndPump(form);
    }
}
