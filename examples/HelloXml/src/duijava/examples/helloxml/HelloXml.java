package duijava.examples.helloxml;

import duijava.Button;
import duijava.Control;
import duijava.DuiRuntime;
import duijava.Label;
import duijava.WindowImplBase;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A window whose layout comes from XML -- dui's original mode.
 *
 * <p>From Java the whole of it is the two overrides on {@link MainForm}: dui asks the window
 * for a skin folder and a skin file, parses the XML and builds the control tree before
 * {@code OnInitWindow} runs. Handlers are attached to the controls the XML declared,
 * exactly as they would be to controls built in code.
 *
 * <p>Run with {@code --smoke} to check the whole path without a human: it opens the window,
 * proves the XML-declared controls exist, clicks the button through dui's dispatcher,
 * verifies the Java handler ran, closes the window from a timer and exits 0.
 */
public final class HelloXml {
    private HelloXml() {
    }

    public static void main(String[] args) {
        if (!containsSmoke(args)) {
            DuiRuntime.runWindow(MainForm::new, "Hello, DuiJava (XML)");
            return;
        }
        System.exit(XmlSmoke.run());
    }

    private static boolean containsSmoke(String[] args) {
        for (String argument : args) {
            if ("--smoke".equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /** The directory holding this example's skin file, overridable for the GUI harness. */
    public static Path resourceDirectory() {
        String explicit = System.getProperty("duijava.example.resources");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit);
        }
        String environment = System.getenv("DUIJAVA_EXAMPLE_RESOURCES");
        if (environment != null && !environment.isBlank()) {
            return Path.of(environment);
        }
        return Path.of("examples", "HelloXml", "resources");
    }

    static String layoutPath() {
        return resourceDirectory().resolve("hello.xml").toString();
    }

    /** The XML-mode window: two overrides and one handler. */
    static final class MainForm extends WindowImplBase {
        /** Whether the Java click handler attached to the XML button has run. */
        boolean clickObserved;

        // The only XML-specific part: which layout to load. getSkinFolder names a folder
        // under dui's theme directory for resolving relative resources; this example's XML
        // has no relative image paths, so it can be empty.
        @Override
        protected String getSkinFolder() {
            return "";
        }

        // dui accepts the XML *content* here as well as a file path; this example reads its
        // own staged file so the layout ships with the example instead of with the theme.
        @Override
        protected String getSkinFile() {
            try {
                return Files.readString(Path.of(layoutPath()), StandardCharsets.UTF_8);
            } catch (IOException error) {
                System.err.println("hello_xml: cannot read " + layoutPath() + ": " + error);
                return "";
            }
        }

        @Override
        protected void onInitWindow() {
            // Runs after dui has parsed the XML, so the controls are already in the tree.
            // Creating a root box here would replace what the XML built, so the handler is
            // attached to the existing button instead.
            Control button = find("hello_btn");
            if (button == null) {
                System.err.println("hello_xml: the XML layout did not declare hello_btn");
                return;
            }

            button.addClickHandler(args -> {
                Control labelControl = find("hello_label");
                if (labelControl instanceof Label label) {
                    label.setText("Hello from Java!");
                }
                clickObserved = true;
                return true;
            });
        }
    }

    /** Drives the XML-mode window from start to finish and returns the exit code. */
    static final class XmlSmoke {
        private XmlSmoke() {
        }

        static int run() {
            DuiRuntime.startup();
            try {
                MainForm form = new MainForm();
                if (!form.createWnd("Hello, DuiJava (XML)")) {
                    System.err.println("smoke: createWnd failed");
                    return 1;
                }
                // Closing the only window ends the message loop (dui's RunWindow does the same).
                form.postQuitMsgWhenClosed(true);
                form.showWindow();
                form.invalidateAll();
                form.updateWindow();
                System.out.println("smoke: XML window created");

                Control label = form.find("hello_label");
                Control buttonControl = form.find("hello_btn");
                if (!(label instanceof Label)) {
                    System.err.println("smoke: find(\"hello_label\") returned "
                            + (label == null ? "null" : label.type()) + ", expected Label");
                    return 2;
                }
                if (!(buttonControl instanceof Button button)) {
                    System.err.println("smoke: find(\"hello_btn\") returned "
                            + (buttonControl == null ? "null" : buttonControl.type())
                            + ", expected Button");
                    return 3;
                }
                System.out.println("smoke: XML declared label text = '"
                        + ((Label) label).getText() + "'");

                button.sendEvent("click");
                if (!form.clickObserved) {
                    System.err.println("smoke: the click handler attached to the XML button did not run");
                    return 4;
                }
                System.out.println("smoke: click reached Java; label text = '"
                        + ((Label) label).getText() + "'");

                DuiRuntime.setTimer(form::close, 400, false, form);
                DuiRuntime.run();
                System.out.println("smoke: message loop returned");
                return 0;
            } finally {
                DuiRuntime.shutdown();
            }
        }
    }
}
