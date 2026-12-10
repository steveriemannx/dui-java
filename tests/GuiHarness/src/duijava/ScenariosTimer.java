package duijava;

import java.util.ArrayList;
import java.util.List;

/**
 * Timers and posted tasks: they run on the UI thread, in order, the requested number of
 * times, and stop being dispatched once killed or once their owner is destroyed.
 */
final class ScenariosTimer {
    private ScenariosTimer() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("timers.one_shot_and_repeat_counts",
                ScenariosTimer::oneShotAndRepeatCounts));
        scenarios.add(new Scenario("timers.kill_timer_stops_delivery",
                ScenariosTimer::killTimerStopsDelivery));
        scenarios.add(new Scenario("timers.owner_destruction_cancels_timer",
                ScenariosTimer::ownerDestructionCancelsTimer));
        scenarios.add(new Scenario("timers.posted_tasks_run_on_the_ui_thread",
                ScenariosTimer::postedTasksRunOnTheUiThread));
        scenarios.add(new Scenario("timers.post_to_ui_order_is_fifo",
                ScenariosTimer::postToUiOrderIsFifo));
        scenarios.add(new Scenario("timers.post_to_ui_before_loop_is_rejected",
                ScenariosTimer::postToUiBeforeTheLoopIsRejected));
        scenarios.add(new Scenario("timers.post_to_ui_from_background_thread",
                ScenariosTimer::postToUiFromBackgroundThread));
    }

    private static Win.TestForm emptyWindow(String title) {
        return Win.create(title, f -> {
            VBox root = new VBox(f, "name", "root");
            f.attachBox(root);
        });
    }

    private static void oneShotAndRepeatCounts() {
        Win.TestForm form = emptyWindow("timers-counts");
        int[] oneShot = new int[1];
        int[] repeated = new int[1];

        DuiRuntime.setTimer(() -> oneShot[0]++, 40);
        // Owned by the window, so dui cancels it when the window closes at 220 ms: the count
        // then measures the interval over the window's lifetime, as the bound below says.
        // Ownerless, it would keep firing until the 450 ms safety-net quit -- the loop only
        // returns there -- and a fast loop reports ~22, past the bound.
        DuiRuntime.setTimer(() -> repeated[0]++, 20, true, form);

        form.postQuitMsgWhenClosed(false);
        DuiRuntime.setTimer(form::close, 220);
        DuiRuntime.setTimer(DuiRuntime::quit, 450);
        DuiRuntime.run();

        Check.equal(1, oneShot[0], "a one-shot timer fires exactly once");
        // 20 ms interval over ~220 ms: the exact number depends on scheduling, so the
        // assertion is a range rather than a magic value.
        Check.between(3, 20, repeated[0], "a repeating timer fires several times");
        Check.dead(form, "the window is destroyed when run() returns");
    }

    private static void killTimerStopsDelivery() {
        Win.TestForm form = emptyWindow("timers-kill");
        int[] count = new int[1];
        long[] timerId = new long[1];
        boolean[] killed = new boolean[1];

        timerId[0] = DuiRuntime.setTimer(() -> count[0]++, 20, true, null);
        // Kill it from the UI thread, i.e. from another timer callback.
        DuiRuntime.setTimer(() -> {
            if (!killed[0] && timerId[0] != 0) {
                DuiRuntime.killTimer(timerId[0]);
                killed[0] = true;
            }
        }, 120);

        DuiRuntime.setTimer(form::close, 260);
        DuiRuntime.setTimer(DuiRuntime::quit, 480);
        DuiRuntime.run();

        Check.isTrue(killed[0], "the kill timer ran");
        Check.between(2, 9, count[0], "the timer fired before it was killed");
        int afterKill = count[0];

        // Pump once more to prove the killed timer is gone, not merely between ticks.
        DuiRuntime.setTimer(DuiRuntime::quit, 120);
        DuiRuntime.run();
        Check.equal(afterKill, count[0], "a killed timer does not fire again");

        // Killing an unknown timer id is a no-op in dui (its RemoveTimer returns void), not
        // an error; it must not throw and must not disturb the other timers.
        DuiRuntime.killTimer(-1L);
    }

    private static void ownerDestructionCancelsTimer() {
        Win.TestForm form = emptyWindow("timers-owner");
        boolean[] fired = new boolean[1];

        // The timer is owned by the window, so it is cancelled when the window dies. The
        // interval (300 ms) is longer than the window's lifetime (~120 ms), so a correct
        // implementation never fires it.
        DuiRuntime.setTimer(() -> fired[0] = true, 300, false, form);
        DuiRuntime.setTimer(form::close, 120);
        DuiRuntime.setTimer(DuiRuntime::quit, 340);
        DuiRuntime.run();

        Check.isFalse(fired[0], "a timer owned by a destroyed window does not fire");
        Check.dead(form, "the owner window is destroyed");
    }

    private static void postedTasksRunOnTheUiThread() {
        Win.TestForm form = emptyWindow("post-to-ui");
        int[] oneshot = new int[1];
        boolean[] onUiThread = new boolean[1];
        int[] duringPump = new int[1];

        form.postQuitMsgWhenClosed(false);
        DuiRuntime.setTimer(() -> {
            // A task posted from inside the loop (here: from a timer callback) is queued on
            // the UI thread and dispatched on it.
            DuiRuntime.postToUI(() -> {
                oneshot[0]++;
                onUiThread[0] = DuiRuntime.isUIThread();
            });
        }, 40);
        DuiRuntime.setTimer(() -> DuiRuntime.postToUI(() -> duringPump[0]++), 80);
        DuiRuntime.setTimer(form::close, 160);
        DuiRuntime.setTimer(DuiRuntime::quit, 380);
        DuiRuntime.run();

        Check.equal(1, oneshot[0], "the posted task ran exactly once");
        Check.isTrue(onUiThread[0], "the posted task ran on the UI thread");
        Check.equal(1, duringPump[0],
                "a second task posted from the loop ran before the loop quit");
        Check.dead(form, "the window is destroyed");
    }

    private static void postToUiOrderIsFifo() {
        Win.TestForm form = emptyWindow("post-to-ui-order");
        List<Integer> order = new ArrayList<>();

        form.postQuitMsgWhenClosed(false);
        DuiRuntime.setTimer(() -> {
            for (int index = 0; index < 5; index++) {
                int captured = index;
                DuiRuntime.postToUI(() -> order.add(captured));
            }
        }, 40);
        DuiRuntime.setTimer(form::close, 160);
        DuiRuntime.setTimer(DuiRuntime::quit, 380);
        DuiRuntime.run();

        List<Integer> expected = List.of(0, 1, 2, 3, 4);
        Check.equal(expected, order, "posted tasks run in posting order");
    }

    private static void postToUiBeforeTheLoopIsRejected() {
        // dui's UI-thread task queue only accepts work once the message loop exists; the
        // binding reports that as an invalid operation instead of silently dropping it.
        Win.TestForm form = emptyWindow("post-to-ui-early");
        try {
            Check.throwsException(IllegalStateException.class,
                    () -> DuiRuntime.postToUI(() -> {
                    }),
                    "postToUI before run()");
        } finally {
            Win.closeAndPump(form);
        }
    }

    private static void postToUiFromBackgroundThread() {
        Win.TestForm form = emptyWindow("post-to-ui-thread");
        int[] posted = new int[1];
        boolean[] onUiThread = new boolean[1];
        boolean[] threadRan = new boolean[1];

        Thread thread = new Thread(() -> {
            try {
                Thread.sleep(80);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            DuiRuntime.postToUI(() -> {
                posted[0]++;
                onUiThread[0] = DuiRuntime.isUIThread();
                threadRan[0] = true;
            });
        }, "dui-test-background");
        thread.setDaemon(true);
        thread.start();

        form.postQuitMsgWhenClosed(false);
        DuiRuntime.setTimer(form::close, 200);
        DuiRuntime.setTimer(DuiRuntime::quit, 420);
        DuiRuntime.run();
        try {
            thread.join(5000);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }

        Check.isTrue(threadRan[0], "the background thread's task ran");
        Check.equal(1, posted[0], "the background thread's task ran exactly once");
        Check.isTrue(onUiThread[0], "it ran on the UI thread, not the posting thread");
    }
}
