package duijava.examples.hello;

import duijava.Button;
import duijava.Box;
import duijava.Control;
import duijava.DuiRuntime;
import duijava.HBox;
import duijava.Label;
import duijava.VBox;
import duijava.WindowImplBase;

/**
 * The canonical DuiJava "hello" window, matching the layout of the sibling hello examples:
 * a self-drawn caption bar with a close button, a centered label and a styled button, on
 * dui's dark window background.
 *
 * <p>Two dui details are easy to miss and both make the window look wrong when skipped:
 *
 * <ul>
 *   <li>A pure-code window has no XML layout, so nothing creates the caption controls for
 *       it. {@code WindowImplBase::OnInitWindow} in C++ binds the buttons it finds by name
 *       ({@code closebtn}/{@code minbtn}/{@code maxbtn}/{@code restorebtn}) -- which is why
 *       the tree below has to be built before that base implementation runs. The native
 *       trampoline does that for us.</li>
 *   <li>On macOS the framework draws the caption bar itself (traffic lights on the left)
 *       and centers the window text on it, but only when ShowCaptionTitle is on; other
 *       backends take the title from a control named {@code window_caption_title}.</li>
 * </ul>
 *
 * <p>Run with {@code --smoke} to exercise the whole stack without a human clicking: it
 * creates the window, fires the button's click event through dui's dispatcher, verifies the
 * handler ran, closes the window from a timer and returns an exit code.
 */
public final class Hello {
    private Hello() {
    }

    public static void main(String[] args) {
        if (!containsSmoke(args)) {
            DuiRuntime.runWindow(MainForm::new, "Hello");
            return;
        }
        System.exit(runSmokeTest());
    }

    private static boolean containsSmoke(String[] args) {
        for (String argument : args) {
            if ("--smoke".equals(argument)) {
                return true;
            }
        }
        return false;
    }

    private static int runSmokeTest() {
        DuiRuntime.startup();
        try {
            MainForm form = new MainForm();
            if (!form.createWnd("Hello")) {
                System.err.println("smoke: createWnd failed");
                return 1;
            }

            form.postQuitMsgWhenClosed(true);
            form.showWindow();
            form.invalidateAll();
            form.updateWindow();
            System.out.println("smoke: window created");

            Control found = form.find("hello_btn");
            if (!(found instanceof Button button)) {
                System.err.println("smoke: find(\"hello_btn\") did not return a Button");
                return 2;
            }

            button.sendEvent("click");
            if (!MainForm.clickObserved) {
                System.err.println("smoke: click handler did not run");
                return 3;
            }
            System.out.println("smoke: click handler ran");

            Control labelControl = form.find("hello_label");
            if (!(labelControl instanceof Label label) || !"Hello from Java!".equals(label.getText())) {
                System.err.println("smoke: the label text was not updated by the handler");
                return 4;
            }
            System.out.println("smoke: label text updated");

            DuiRuntime.setTimer(form::close, 400, false, form);
            DuiRuntime.run();
            System.out.println("smoke: message loop returned");
            return 0;
        } finally {
            DuiRuntime.shutdown();
        }
    }

    private static final class MainForm extends WindowImplBase {
        private Label label;
        private static boolean clickObserved;

        @Override
        protected void onInitWindow() {
            clickObserved = false;
            setWindowSize(800, 600);

            // On macOS WindowImplBase draws the caption bar itself -- traffic lights at the
            // left -- and centers the window text on it. This is what turns the title on;
            // without it the framework adds no title at all.
            setShowCaptionTitle(true);

            VBox root = new VBox(this, "bkcolor", "bk_wnd_darkcolor", "visible", "true");

            // The caption bar. WindowImplBase finds closebtn/minbtn/maxbtn/restorebtn by
            // name and wires their behaviour automatically -- but only if the controls
            // already exist when it runs, which is why this body has to run before the C++
            // base does.
            HBox caption = new HBox(this, "name", "window_caption_bar", "width", "stretch",
                    "height", "36", "bkcolor", "bk_wnd_lightcolor");
            if (!isMacOs()) {
                // The other backends take the title from a control named
                // "window_caption_title", so one has to exist for them to fill in. The 40px
                // gutter on the left mirrors the close button on the right, which is what
                // centers the stretched title's text on the bar rather than nudging it 20px
                // left. macOS gets the same centering from the framework's own title.
                caption.addItem(new Control(this, "width", "40", "mouse_enabled", "false"));
                caption.addItem(new Label(this, "name", "window_caption_title", "text", "Hello",
                        "width", "stretch", "height", "stretch", "text_align", "hcenter,vcenter",
                        "mouse_enabled", "false"));
            }
            caption.addItem(new Button(this, "name", "closebtn", "class", "btn_wnd_close_11",
                    "width", "40", "height", "stretch", "margin", "0,0,0,2", "tooltip_text",
                    "Close"));
            root.addItem(caption);

            // The content area.
            Box content = new Box(this, "name", "content");
            VBox center = new VBox(this, "valign", "center", "halign", "center", "height", "100");

            label = new Label(this, "name", "hello_label", "text", "Hello, dui!", "height", "40",
                    "width", "100%", "text_align", "hcenter,vcenter", "margin", "0,0,0,16");
            center.addItem(label);

            Button button = new Button(this, "name", "hello_btn", "class", "btn_global_blue_80x30",
                    "text", "Click Me", "halign", "center", "width", "90", "height", "32");
            button.addClickHandler(args -> {
                label.setText("Hello from Java!");
                clickObserved = true;
                return true;
            });
            center.addItem(button);

            content.addItem(center);
            root.addItem(content);

            attachBox(root);
        }
    }

    private static boolean isMacOs() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }
}
