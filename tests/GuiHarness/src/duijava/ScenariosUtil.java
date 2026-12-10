package duijava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The utility and manager surface that is not a control: clipboard, colour table, language
 * table, fonts, DPI, icons, and the window-level events.
 */
final class ScenariosUtil {
    private ScenariosUtil() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("utils.clipboard_round_trip",
                ScenariosUtil::clipboardRoundTrip));
        scenarios.add(new Scenario("utils.colors_parse_get_add",
                ScenariosUtil::colorsParseGetAdd));
        scenarios.add(new Scenario("utils.language_and_fonts",
                ScenariosUtil::languageAndFonts));
        scenarios.add(new Scenario("utils.dpi_and_icons", ScenariosUtil::dpiAndIcons));
        scenarios.add(new Scenario("utils.file_path", ScenariosUtil::filePathChecks));
        scenarios.add(new Scenario("utils.window_events", ScenariosUtil::windowEvents));
    }

    private static void clipboardRoundTrip() {
        // macOS has a real clipboard; only the Wayland backend is a stub, and that is what
        // this condition names (the C# harness skips on exactly the same platforms).
        Skip.unless(!Skip.isWayland(),
                "dui has no clipboard on " + DuiRuntime.platform()
                        + " (Clipboard_Wayland.cpp is a stub whose setClipboardText returns false)");
        String expected = "dui java clipboard " + UUID.randomUUID().toString().replace("-", "");
        Check.isTrue(Clipboard.setText(expected), "Clipboard.setText");
        Check.equal(expected, Clipboard.getText(), "Clipboard.getText round trip");
        // Leave no trace behind for the next run of a human's clipboard.
        Clipboard.setText("");
    }

    private static void colorsParseGetAdd() {
        // Parsing is the attribute spelling: "#AARRGGBB".
        Check.equal(0xFFFF6B35, Colors.parse("#FFFF6B35").argb, "Colors.parse(\"#FFFF6B35\")");
        // The short spelling is expanded to opaque, exactly as dui does for an attribute.
        Check.equal(0xFFFF6B35, Colors.parse("#FF6B35").argb, "Colors.parse(\"#FF6B35\")");

        // A theme colour resolves through the colour manager.
        UiColor dark = Colors.get("bk_wnd_darkcolor");
        Check.isFalse(dark.isEmpty(), "the theme colour bk_wnd_darkcolor exists");
        Check.equal(0xFF, dark.a(), "the theme colour is opaque");

        // An unknown name is an empty colour, not an error: that is dui's contract.
        Check.isTrue(Colors.get("dui_java_no_such_colour_xyz").isEmpty(),
                "an unknown colour name is empty");

        Colors.add("dui_java_test_colour", new UiColor(0x01020304));
        Check.equal(0x01020304, Colors.get("dui_java_test_colour").argb,
                "a colour added by value");
        Colors.add("dui_java_test_colour_2", "#11223344");
        Check.equal(0x11223344, Colors.get("dui_java_test_colour_2").argb,
                "a colour added by string");
    }

    private static void languageAndFonts() {
        Check.isTrue(Language.load("en_US.txt"), "Language.load(\"en_US.txt\")");
        Check.equal("OK", Language.translate("STRING_OK"), "Language.translate(\"STRING_OK\")");
        Check.equal("", Language.translate("dui_java_no_such_id"),
                "an unknown string id translates to an empty string");

        Check.isTrue(Fonts.has("system_12"), "the theme defines the font id system_12");
        Check.isFalse(Fonts.has("dui_java_no_such_font"), "an unknown font id is not present");
    }

    private static void dpiAndIcons() {
        // No window required; these are process-wide manager queries. The values depend on
        // the platform, so the assertions are about the range and about not throwing.
        // The value itself depends on the desktop, so only "it answers" is asserted; the
        // mode is range-checked because it crosses the ABI as an int.
        System.out.println("INFO utils.dpi_and_icons: dpi aware = " + Dpi.isAware());
        int mode = Dpi.awareness().value;
        Check.between(-1, 3, mode, "Dpi.awareness() is one of the documented modes");

        int folderIcon = Icons.add("public/filesystem/folder.svg");
        Check.notEqual(0, folderIcon, "Icons.add returns an id");
    }

    private static void filePathChecks() {
        // FilePath is a value wrapper: it needs no dui startup and no window, but the shim
        // is loaded either way (the harness started dui at the top of the run).
        FilePath path = new FilePath("/tmp/dui-java-harness/example.txt");
        Check.equal("/tmp/dui-java-harness/example.txt", path.raw(), "FilePath.raw()");
        Check.equal("example.txt", path.fileName(), "FilePath.fileName()");
        Check.equal(".txt", path.fileExtension(), "FilePath.fileExtension()");
        Check.isTrue(path.isAbsolutePath(), "an absolute path reports so");
        Check.isFalse(path.isRelativePath(), "an absolute path is not relative");
        Check.isFalse(path.exists(), "a path that does not exist reports so");
        Check.equal(path, new FilePath("/tmp/dui-java-harness/example.txt"), "FilePath equality");
        Check.notEqual(path, new FilePath("/tmp/other.txt"), "FilePath inequality");

        FilePath empty = new FilePath();
        Check.isTrue(empty.isEmpty(), "a default FilePath is empty");

        // The path of an existing file is reported as a file.
        FilePath existing = new FilePath(sampleExistingFile());
        Check.isTrue(existing.exists(), "an existing path reports exists()");
        Check.isTrue(existing.isFile(), "a real file reports isFile()");
        Check.isFalse(existing.isDirectory(), "a real file is not a directory");
    }

    private static String sampleExistingFile() {
        Path globalXml = Win.resourcesDir().resolve("global.xml");
        if (Files.exists(globalXml)) {
            return globalXml.toAbsolutePath().toString();
        }
        Path resources = Win.resourcesDir();
        try (Stream<Path> files = Files.walk(resources)) {
            Optional<Path> candidate = files.filter(Files::isRegularFile).findFirst();
            Skip.unless(candidate.isPresent(),
                    "no existing file to inspect for the FilePath scenario");
            return candidate.get().toAbsolutePath().toString();
        } catch (IOException error) {
            throw new ScenarioSkippedException(
                    "cannot walk the resource directory for the FilePath scenario: "
                            + error.getMessage());
        }
    }

    private static void windowEvents() {
        int[] firstShown = new int[1];
        int[] closed = new int[1];
        int[] sizeChanged = new int[1];

        Win.TestForm form = Win.create("window-events", f -> {
            f.setWindowSize(320, 240);
            VBox root = new VBox(f, "name", "root");
            f.attachBox(root);
        });
        form.addFirstShownHandler(args -> {
            firstShown[0]++;
            return true;
        });
        form.addSizeMsgHandler(args -> {
            sizeChanged[0]++;
            return true;
        });
        form.addCloseMsgHandler(args -> {
            closed[0]++;
            return true;
        });

        form.postQuitMsgWhenClosed(false);
        Check.isTrue(form.showWindow(), "showWindow");
        form.invalidateAll();
        form.updateWindow();
        DuiRuntime.setTimer(() -> form.setWindowSize(360, 260), 80);
        DuiRuntime.setTimer(form::close, 220);
        DuiRuntime.setTimer(DuiRuntime::quit, 450);
        DuiRuntime.run();

        Check.between(1, 1000, firstShown[0], "the first-shown event fired");
        if (!Skip.isWayland()) {
            // A Wayland client cannot resize its window: dui's Wayland native window has no
            // SetWindowSize, so the compositor keeps the size it gave the window and there is
            // no size message to deliver. The rest of the scenario still runs.
            Check.between(1, 1000, sizeChanged[0], "the size-changed event fired");
        }
        Check.between(1, 1000, closed[0], "the close event fired");
        Check.dead(form, "the window is destroyed after its close event");
    }
}
