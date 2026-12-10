package duijava;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * XML mode: the window's layout comes from a skin XML file instead of code.
 *
 * <p>The scenario returns the file *content* from {@code getSkinFile} (dui treats content
 * that starts with {@code <} as inline XML), which keeps it independent of which theme
 * folder is staged. The content is read from the harness's own {@code resources/hello.xml}
 * when it can be found -- {@code DUIJAVA_GUI_RESOURCES} overrides the location -- and
 * otherwise the same text is used inline, so the scenario does not depend on the working
 * directory.
 */
final class ScenariosXml {
    private ScenariosXml() {
    }

    /**
     * The fallback layout: the same document as {@code tests/GuiHarness/resources/hello.xml}.
     * It names the two top-level controls the scenario looks up, plus a nested row, and uses
     * only global theme classes.
     */
    private static final String INLINE_XML = """
            <?xml version="1.0" encoding="UTF-8"?>
            <Window size="640,480" min_size="320,240" show_caption_title="true"
                    caption="0,0,0,32" use_system_caption="false" shadow_type="system_default">
                <VBox bkcolor="bk_wnd_darkcolor" padding="12,12,12,12">
                    <Label name="hello_label" text="Hello, dui (XML)!" height="32" text_align="vcenter"/>
                    <Button name="hello_btn" class="btn_global_blue_80x30" text="Click Me"
                            width="120" height="32" margin="0,10,0,0"/>
                    <HBox name="xml_row" height="40" margin="0,10,0,0">
                        <Label name="row_label" text="row label" width="120" height="32" text_align="vcenter"/>
                        <Button name="row_button" text="row button" width="120" height="32"/>
                    </HBox>
                </VBox>
            </Window>
            """;

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("xml.window_from_skin_file",
                ScenariosXml::windowFromSkinFile));
        scenarios.add(new Scenario("xml.find_and_click_xml_control",
                ScenariosXml::findAndClickXmlControl));
        scenarios.add(new Scenario("xml.close_and_destroy", ScenariosXml::closeAndDestroy));
    }

    private static String skinXml() {
        Path staged = Win.testResource("hello.xml");
        String content = Files.exists(staged) ? Harness.readTextOrNull(staged) : null;
        if (content == null || !content.contains("<Window")) {
            content = INLINE_XML;
        }
        Check.contains("<Window", content, "the layout file looks like a dui window XML");
        return content;
    }

    private static Win.TestForm createXmlWindow(String title,
                                                java.util.function.Consumer<Win.TestForm> afterBuild) {
        return Win.create(title, afterBuild, "", skinXml());
    }

    private static void windowFromSkinFile() {
        // getSkinFile returns the XML content, so dui parses it during createWnd, before
        // onInitWindow runs. find() therefore works on controls the Java code never created.
        Win.TestForm form = createXmlWindow("xml-layout", null);
        try {
            Control label = form.find("hello_label");
            Control button = form.find("hello_btn");
            Check.notNull(label, "the label declared by the XML is findable");
            Check.notNull(button, "the button declared by the XML is findable");
            Check.isTrue(label instanceof Label, "the XML label wraps as a Label, got "
                    + (label == null ? "null" : label.getClass().getSimpleName()));
            Check.isTrue(button instanceof Button, "the XML button wraps as a Button, got "
                    + (button == null ? "null" : button.getClass().getSimpleName()));
            Check.equal("Label", label.type(), "the XML label's dui type");
            Check.equal("Button", button.type(), "the XML button's dui type");
            Check.notNull(form.find("xml_row"), "a nested HBox from the XML is findable");
            Check.notNull(form.find("row_label"), "a label nested two levels deep is findable");
        } finally {
            Win.closeAndPump(form);
        }
        Check.dead(form, "the XML window is destroyed after the loop");
    }

    private static void findAndClickXmlControl() {
        int[] clicks = new int[1];
        Win.TestForm form = createXmlWindow("xml-events", null);
        try {
            Control button = form.find("hello_btn");
            Check.notNull(button, "the XML button");
            button.addClickHandler(args -> {
                clicks[0]++;
                return true;
            });
            button.sendEvent("click");
            Check.equal(1, clicks[0], "a handler attached to an XML-declared control runs");
            Check.notEqual(0L, button.attachEvent("click", args -> true),
                    "attachEvent on an XML control");
        } finally {
            Win.closeAndPump(form);
        }
    }

    private static void closeAndDestroy() {
        Win.TestForm form = createXmlWindow("xml-close", null);
        Label label;
        Control found = form.find("hello_label");
        Check.notNull(found, "the XML label before closing");
        label = (Label) found;
        Win.show(form);
        Win.closeAndPump(form);
        Check.dead(form, "the XML window after closing");
        Check.dead(label, "an XML-declared control after the window closed");
    }
}
