package duijava;

import java.util.List;

/**
 * Window lifetime: creation, showing, closing, and what a stale wrapper does.
 */
final class ScenariosCore {
    private ScenariosCore() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("window.create_show_close", ScenariosCore::windowCreateShowClose));
        scenarios.add(new Scenario("window.run_returns_after_close",
                ScenariosCore::windowRunReturnsAfterClose));
        scenarios.add(new Scenario("window.find_missing_is_null",
                ScenariosCore::windowFindMissingIsNull));
        scenarios.add(new Scenario("window.find_after_close_throws",
                ScenariosCore::windowFindAfterCloseThrows));
        scenarios.add(new Scenario("window.dead_control_throws", ScenariosCore::deadControlThrows));
        scenarios.add(new Scenario("window.create_wnd_without_loop",
                ScenariosCore::windowCreateWithoutLoop));
    }

    private static void windowCreateShowClose() {
        Win.TestForm form = Win.create("create-show-close", f -> {
            f.setWindowSize(400, 300);
            VBox root = new VBox(f, "name", "root");
            root.addItem(new Label(f, "name", "label", "text", "hello"));
            f.attachBox(root);
        });

        Check.isTrue(form.isAlive(), "the window is alive after createWnd");
        Check.isTrue(form.showWindow(), "showWindow()");
        form.setWindowSize(420, 320);
        form.setText("renamed");
        form.invalidateAll();
        form.updateWindow();
        Check.isTrue(form.isAlive(), "the window is alive after show/invalidate/update");

        Win.closeAndPump(form);

        Check.isFalse(form.isAlive(), "the window is destroyed after the message loop returns");
        Check.throwsException(DeadObjectException.class, () -> form.setText("too late"),
                "setText on a destroyed window");
    }

    private static void windowRunReturnsAfterClose() {
        // The point of this scenario is the helper's contract: run() has returned by the
        // time closeAndPump() returns, and dui has already destroyed the window.
        Label[] label = new Label[1];
        Win.TestForm form = Win.create("loop-returns", f -> {
            VBox root = new VBox(f, "name", "root");
            label[0] = new Label(f, "name", "label", "text", "hello");
            root.addItem(label[0]);
            f.attachBox(root);
        });

        Check.alive(label[0], "the label before the loop");
        Win.closeAndPump(form);
        Check.dead(form, "the window after run() returned");
        Check.dead(label[0], "the label after the window closed");
    }

    private static void windowFindMissingIsNull() {
        Win.TestForm form = Win.create("find-missing", f -> {
            VBox root = new VBox(f, "name", "root");
            root.addItem(new Label(f, "name", "label"));
            f.attachBox(root);
        });

        Check.isNull(form.find("no_such_control"), "find of an unknown name");
        Check.notNull(form.find("label"), "find of a known name");
        Win.closeAndPump(form);
    }

    private static void windowFindAfterCloseThrows() {
        Win.TestForm form = Win.create("find-after-close", f -> {
            VBox root = new VBox(f, "name", "root");
            f.attachBox(root);
        });
        Win.closeAndPump(form);
        Check.throwsException(DeadObjectException.class, () -> form.find("root"),
                "find on a destroyed window");
    }

    private static void deadControlThrows() {
        Label[] label = new Label[1];
        Win.TestForm form = Win.create("dead-control", f -> {
            VBox root = new VBox(f, "name", "root");
            label[0] = new Label(f, "name", "label", "text", "before");
            root.addItem(label[0]);
            f.attachBox(root);
        });

        Check.alive(label[0], "the label while the window is open");
        label[0].setAttribute("text", "while alive");
        Check.equal("label", label[0].name(), "the control's name while alive");

        Win.closeAndPump(form);

        Check.dead(label[0], "the label after the window closed");
        Check.throwsException(DeadObjectException.class,
                () -> label[0].setAttribute("text", "after"),
                "setAttribute on a destroyed control");
        Check.throwsException(DeadObjectException.class, () -> label[0].name(),
                "reading name() of a destroyed control");
        Check.throwsException(DeadObjectException.class, () -> label[0].type(),
                "reading type() of a destroyed control");
    }

    private static void windowCreateWithoutLoop() {
        // A window can be created, laid out and destroyed without ever entering run():
        // createWnd runs onInitWindow synchronously, and close() on a window that was never
        // shown still gets it destroyed when the loop is pumped once.
        Win.TestForm form = Win.create("no-loop", f -> {
            VBox root = new VBox(f, "name", "root");
            root.addItem(new Label(f, "name", "label", "text", "hello"));
            f.attachBox(root);
        });
        Check.isTrue(form.isAlive(), "the window exists before the loop ever runs");
        Check.notNull(form.find("label"), "the control tree exists before the loop ever runs");
        Win.closeAndPump(form);
        Check.dead(form, "the never-shown window is destroyed");
    }
}
