package duijava.examples.controls;

import duijava.*;
import duijava.DuiEventHandler;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * dui's controls showcase, ported from pydui's {@code examples/controls.py} -- which is
 * itself a faithful port of dui's C++ {@code examples/controls_code}. The layout, the
 * controls, the theme classes and the attribute values are the same, so the Java and
 * Python windows can be put side by side and compared.
 *
 * <p>Where the C++ writes {@code ui::Create<T>(window, {{"attr", "value"}})}, Java passes
 * the attribute pairs to the constructor as flattened name/value strings --
 * {@code new Button(this, "class", "btn_global_blue_80x30")} -- which is the same XML
 * vocabulary code mode uses.
 *
 * <p>Run with {@code --smoke} to drive the window without a human: it creates it, checks
 * the sections exist, drives values and events programmatically, closes it from a timer
 * and returns an exit code.
 */
public final class Controls {
    // The showcase needs room: the list, tree, combo row and the rich-edit section are
    // laid out side by side. The window is created at this size so the layout below is
    // built for its final size (a Wayland toplevel cannot be resized after it is mapped).
    static final int WINDOW_WIDTH = 1280;
    static final int WINDOW_HEIGHT = 900;

    private Controls() {
    }

    public static void main(String[] args) {
        if (containsArgument(args, "--smoke")) {
            System.exit(ControlsSmoke.run());
        }

        // The interactive window: one call that starts dui, creates, shows and pumps the
        // window, then shuts dui down. The form sets its size before it is mapped, so the
        // result is the same as creating it at that size.
        DuiRuntime.runWindow(ControlsForm::new, "Controls");
    }

    private static boolean containsArgument(String[] arguments, String expected) {
        for (String argument : arguments) {
            if (expected.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    /**
     * The directory holding dui's theme resources.
     *
     * <p>dui's own {@code startup()} resolves the staged {@code artifacts/resources}
     * directory; this only needs the theme's {@code global.xml}, so it repeats the same
     * lookup: the {@code DUIJAVA_RESOURCES} override, then {@code artifacts/resources} in
     * the working directory or any parent, then a {@code resources} directory.
     */
    static Path resourceDirectory() {
        String explicit = System.getenv("DUIJAVA_RESOURCES");
        if (explicit != null && !explicit.isBlank() && Files.isDirectory(Path.of(explicit))) {
            return Path.of(explicit);
        }
        Path start = Path.of(System.getProperty("user.dir", ".")).toAbsolutePath();
        for (Path directory = start; directory != null; directory = directory.getParent()) {
            Path candidate = directory.resolve("artifacts").resolve("resources");
            if (Files.isDirectory(candidate)) {
                return candidate;
            }
        }
        return start.resolve("resources");
    }

    /** The demo window: the same sections as dui's C++ ControlsForm. */
    static final class ControlsForm extends WindowImplBase {
        private String status = "no event yet";
        private Label statusLabel;
        private Progress progress;
        private CircleProgress circle;
        private Slider slider;
        private Button settings;
        private VBox root;
        private VBox body;
        private int value;

        @Override
        protected void onInitWindow() {
            // DuiRuntime.runWindow creates the window with dui's default size; the showcase
            // needs its own. resizing here happens before the window is mapped, which is
            // the same thing as passing the size to CreateWnd (and is the only time a
            // Wayland client may choose it).
            setWindowSize(WINDOW_WIDTH, WINDOW_HEIGHT);
            // The window now has its final size, so the layout below is built for it.
            // centerWindow is a hint the backends apply where they can place a window
            // themselves.
            centerWindow();

            root = new VBox(this, "bkcolor", "bk_wnd_darkcolor");
            root.addItem(captionBar());

            body = new VBox(this, "padding", "10,10,10,10");
            body.addItem(statusLine());
            body.addItem(topRow());
            body.addItem(new Control(this, "class", "splitline_hor_level1"));
            body.addItem(middleRow());
            body.addItem(new Control(this, "class", "splitline_hor_level1",
                    "margin", "0,8,0,4"));
            body.addItem(editors());

            root.addItem(body);
            attachBox(root);
        }

        /** Advance the two progress controls once a second, as dui's C++ timer does. */
        void startProgressAnimation() {
            value = 0;
            // The window is the timer's owner, so dui cancels it when the window dies.
            DuiRuntime.setTimer(this::advanceProgress, 1000, true, this);
        }

        private void advanceProgress() {
            value = (value + 1) % 101;
            progress.setValue(value);
            circle.setValue(value);
            // The percentage in the middle of the ring is the control's text.
            circle.setText(value + "%");
        }

        // ---- window chrome -------------------------------------------------

        private HBox captionBar() {
            HBox bar = new HBox(this, "name", "window_caption_bar", "width", "stretch",
                    "height", "36", "bkcolor", "bk_wnd_lightcolor");

            bar.addItem(new Control(this, "width", "18", "height", "18", "valign", "center",
                    "margin", "8", "bkimage", "public/caption/logo.svg"));
            bar.addItem(new Label(this, "name", "window_caption_title", "text", "Controls",
                    "valign", "center", "margin", "8", "mouse_enabled", "false"));
            bar.addItem(new Control(this, "width", "stretch", "mouse_enabled", "false"));

            // These names are what WindowImplBase looks for; it wires the behaviour up
            // itself, once the control tree exists.
            settings = new Button(this, "class", "btn_wnd_settings_11", "height", "32",
                    "width", "40", "name", "settings", "margin", "0,2,0,2",
                    "tooltip_text", "Settings");
            settings.addClickHandler(this::onSettings);
            bar.addItem(settings);

            bar.addItem(new Button(this, "class", "btn_wnd_min_11", "height", "32",
                    "width", "40", "name", "minbtn", "margin", "0,2,0,2",
                    "tooltip_text", "Minimize"));

            bar.addItem(new Button(this, "class", "btn_wnd_close_11", "height", "stretch",
                    "width", "40", "name", "closebtn", "margin", "0,0,8,2",
                    "tooltip_text", "Close"));
            return bar;
        }

        private Label statusLine() {
            // Not in the C++ version: it names whichever event just fired, which is the
            // quickest way to see that a binding is actually reaching Java.
            statusLabel = new Label(this, "name", "status", "text", status,
                    "height", "24", "text_align", "vcenter");
            return statusLabel;
        }

        // ---- rows ----------------------------------------------------------

        private HBox topRow() {
            HBox row = new HBox(this, "height", "170", "padding", "0,0,0,10");

            // Column 1: the three global button styles, then two dialog launchers.
            VBox column = new VBox(this, "width", "120");
            String[][] globalButtons = {
                    {"blue", "btn_global_blue_80x30"},
                    {"white", "btn_global_white_80x30"},
                    {"red", "btn_global_red_80x30"},
            };
            for (String[] entry : globalButtons) {
                String text = entry[0];
                String style = entry[1];
                Button button = new Button(this, "class", style, "text", text,
                        "tooltip_text", "ui::Button");
                button.addClickHandler(report("button '" + text + "'"));
                column.addItem(button);
            }

            String[][] launchers = {
                    {"test_btn", "Control Test", "0"},
                    {"animation_btn", "Animation Test", "2"},
            };
            for (String[] entry : launchers) {
                column.addItem(new Button(this, "class", "btn_global_color_gray",
                        "text", entry[1], "name", entry[0], "width", "80", "height", "30",
                        "border_round", "3,3", "margin", "0," + entry[2] + ",0,0"));
            }
            row.addItem(column);

            // Column 2: check boxes, then the dialog buttons.
            column = new VBox(this, "width", "120");
            column.addItem(new CheckBox(this, "class", "checkbox_1", "font", "system_14",
                    "text", "CheckBox 1", "margin", "0,3,0,3", "selected", "true",
                    "tooltip_text", "ui::Checkbox"));
            column.addItem(new CheckBox(this, "class", "checkbox_1", "text", "CheckBox 2",
                    "margin", "0,3,0,3"));
            column.addItem(new CheckBox(this, "class", "checkbox_2", "text", "CheckBox 3",
                    "margin", "0,3,0,3"));
            column.addItem(new Button(this, "class", "btn_global_color_gray",
                    "name", "domodal2", "text", "Modal Dialog", "width", "110", "height", "30",
                    "border_round", "3,3", "margin", "0,12,0,0"));
            column.addItem(new Button(this, "class", "btn_global_color_gray",
                    "name", "show_color_picker", "text", "Color Picker (Modal Dialog)",
                    "width", "110", "height", "30", "border_round", "3,3",
                    "margin", "0,3,0,0"));
            row.addItem(column);

            // Column 3: the radio group, then the two toggle styles.
            column = new VBox(this, "width", "160", "margin", "20,0,0,0");
            for (int index = 1; index <= 3; index++) {
                Option option = new Option(this, "class", "option_1", "group", "option_group",
                        "text", "Radio " + index, "margin", "0,3,0,3",
                        "selected", index == 1 ? "true" : "false", "tooltip_text", "ui::Option");
                int number = index;
                option.addClickHandler(report("radio " + number));
                column.addItem(option);
            }
            column.addItem(buildToggle("Tray Icon", "checkbox_tray_icon", "checkbox_toggle_1"));
            column.addItem(buildToggle("Switch Example", null, "checkbox_toggle_2"));
            row.addItem(column);

            // Columns 4 and 5: the list and the tree, side by side.
            row.addItem(buildListBox());
            row.addItem(buildTreeView());
            return row;
        }

        private HBox buildToggle(String text, String name, String style) {
            HBox line = new HBox(this, "height", "36");
            line.addItem(new Label(this, "text", text, "height", "36", "valign", "center"));
            List<String> attributes = new ArrayList<>();
            attributes.add("class");
            attributes.add(style);
            attributes.add("selected");
            attributes.add("false");
            attributes.add("margin");
            attributes.add("4,3,0,3");
            if (name != null) {
                attributes.add("name");
                attributes.add(name);
            }
            CheckBox toggle = new CheckBox(this, attributes.toArray(new String[0]));
            toggle.addClickHandler(report(text.toLowerCase(Locale.ROOT) + " toggled"));
            line.addItem(toggle);
            return line;
        }

        private VListBox buildListBox() {
            // No explicit size: it is a column of the top-row HBox and takes the row's
            // height, exactly as in the C++ version.
            VListBox box = new VListBox(this, "class", "list", "name", "list",
                    "padding", "5,3,5,3", "tooltip_text", "ui::VListBox");
            // 30 items, so the list is genuinely longer than its box and the scrollbar has
            // something to do -- the C++ version fills it the same way, dynamically.
            for (int index = 0; index < 30; index++) {
                ListBoxItem item = new ListBoxItem(this, "class", "listitem");
                item.setText("ui::VListBox::ListBoxItem " + index);
                item.setFixedHeight(UiFixedInt.makeInt(20), true, true);
                box.addItem(item);
            }
            // Adding items leaves the list scrolled to the last one; the C++ version opens
            // at the top, so put it back.
            box.setScrollPosY(0);
            box.attachEvent("select", report("list selection changed"));
            return box;
        }

        private TreeView buildTreeView() {
            TreeView tree = new TreeView(this, "class", "list", "name", "tree",
                    "padding", "5,3,5,3", "margin", "8,0,0,0", "indent", "20",
                    "tooltip_text", "ui::TreeView");

            // Attached depth-first: dui refuses to add a child to a node that is not already
            // in a tree, so each parent goes in before its children do.
            //
            // GetRootNode returns dui's TreeNode*, but the generated signature is Control
            // (the generator does not resolve the TreeNode typedef for return types), so the
            // dynamic wrapper is recovered with a cast -- it is the same object either way.
            Control rootControl = tree.getRootNode();
            if (!(rootControl instanceof TreeNode rootNode)) {
                System.err.println("controls: TreeView.getRootNode did not wrap as a TreeNode");
                return tree;
            }
            rootNode.addChildNode(node("ui::TreeView Parent Node 0"));

            TreeNode parent1 = node("ui::TreeView Parent Node 1");
            rootNode.addChildNode(parent1);
            parent1.addChildNode(node("ui::TreeView::TreeNode 1-1"));
            parent1.addChildNode(node("ui::TreeView::TreeNode 1-2"));

            // The C++ version nests two levels under 1-3; the depth is the point of it.
            TreeNode node13 = node("ui::TreeView::TreeNode 1-3");
            parent1.addChildNode(node13);
            node13.addChildNode(node("ui::TreeView::TreeNode 1-3-1"));
            TreeNode node132 = node("ui::TreeView::TreeNode 1-3-2");
            node13.addChildNode(node132);
            node132.addChildNode(node("ui::TreeView::TreeNode 1-3-2-1"));

            TreeNode parent2 = node("ui::TreeView Parent Node 2");
            rootNode.addChildNode(parent2);
            for (int child = 1; child <= 3; child++) {
                parent2.addChildNode(node("ui::TreeView::TreeNode 2-" + child));
            }

            parent1.setExpand(true, true);
            parent2.setExpand(true, true);

            // Then insert three more into one of them after the fact -- the C++ version does
            // this in OnInitWindow. AddChildNodeAt takes an index, the only way to get a node
            // in at the top.
            Control targetControl = rootNode.findChildNodeByText("ui::TreeView Parent Node 2", true);
            if (targetControl instanceof TreeNode target) {
                TreeNode atTop = node("tree_node");
                atTop.setText("Dynamic Node 0(top)");
                target.addChildNodeAt(atTop, 0);

                TreeNode atEnd = node("tree_node");
                atEnd.setText("Dynamic Node 1(end)");
                target.addChildNode(atEnd);

                TreeNode inMiddle = node("tree_node");
                inMiddle.setText("Dynamic Node 2(at index 2)");
                target.addChildNodeAt(inMiddle, 2);
                target.setExpand(true, true);
            }

            tree.attachEvent("select", report("tree selection changed"));
            return tree;
        }

        /** One tree node of the showcase's {@code listitem} class. */
        private TreeNode node(String text) {
            return new TreeNode(this, "class", "listitem", "height", "20", "text", text);
        }

        private HBox middleRow() {
            HBox row = new HBox(this, "height", "220");

            // Column 1: combo, filter combo, single-line edit, check combo.
            VBox column = new VBox(this, "width", "300", "margin", "0,0,10,0");
            Combo combo = new Combo(this, "class", "combo", "name", "combo",
                    "combo_type", "drop_list", "dropbox_size", "0,150", "height", "30",
                    "margin", "0,12,0,0", "tooltip_text", "ui::Combo",
                    "shadow_type", "system_small_round");
            for (int index = 1; index <= 3; index++) {
                combo.addTextItem("Combo item " + index);
            }
            combo.attachEvent("select", report("combo selection changed"));
            column.addItem(combo);

            FilterCombo filterCombo = new FilterCombo(this, "class", "filter_combo",
                    "name", "filter_combo", "dropbox_size", "0,150", "height", "30",
                    "margin", "0,12,0,0", "tooltip_text", "ui::FilterCombo",
                    "shadow_type", "system_small_round");
            for (int index = 1; index <= 2; index++) {
                filterCombo.addTextItem("Filter item " + index);
            }
            column.addItem(filterCombo);

            column.addItem(new RichEdit(this, "class", "simple prompt simple_border_bottom",
                    "height", "30", "margin", "0,3", "font", "system_14",
                    "text_align", "vcenter", "text_padding", "8,4,8,4",
                    "default_context_menu", "true",
                    "prompt_text", "ui::RichEdit: single line text"));

            CheckCombo checkCombo = new CheckCombo(this, "class", "check_combo",
                    "name", "check_combo", "height", "30", "margin", "0,3",
                    "tooltip_text", "ui::CheckCombo", "shadow_type", "system_small_round");
            for (int index = 1; index <= 2; index++) {
                checkCombo.addTextItem("Check item " + index);
            }
            column.addItem(checkCombo);

            column.addItem(new Button(this, "class", "btn_global_color_gray",
                    "text", "Fullscreen RichEdit", "name", "rich_edit_fullscreen_btn",
                    "width", "160", "height", "30", "border_round", "3,3",
                    "margin", "0,2,0,0"));
            row.addItem(column);

            // Column 2: an animated loading icon beside a progress bar, then the same beside
            // a slider.
            column = new VBox(this, "width", "200");
            HBox loading = new HBox(this, "margin", "0,10", "height", "32");
            loading.addItem(new Control(this, "width", "20", "height", "20",
                    "valign", "center", "bkimage", "file='public/animation/loading3.json'"));
            progress = new Progress(this, "class", "progress_horizontal_blue",
                    "name", "progress", "value", "0", "margin", "10",
                    "tooltip_text", "ui::Progress");
            loading.addItem(progress);
            column.addItem(loading);

            HBox volume = new HBox(this, "margin", "0,0,0,10", "height", "32");
            volume.addItem(new Control(this, "width", "24", "height", "24",
                    "valign", "center",
                    "bkimage",
                    "file='set_speaker.svg' width='20' height='20' valign='center' halign='center'"));
            slider = new Slider(this, "class", "slider_horizontal_green",
                    "value", "70", "margin", "10", "tooltip_text", "ui::Slider");
            volume.addItem(slider);
            column.addItem(volume);
            row.addItem(column);

            // Column 3: the circular progress, with the indicator arrow and a gradient.
            VBox circleColumn = new VBox(this, "width", "90", "margin", "10,0");
            circle = new CircleProgress(this, "name", "circleprogress", "circular", "true",
                    "height", "80", "width", "80", "circle_width", "12", "bgcolor", "gray",
                    "fgcolor", "green", "gradient_color", "red", "clockwise", "true",
                    "min", "0", "max", "100", "value", "75", "margin", "10",
                    "text_padding", "10,32,10,10", "normal_text_color", "darkcolor",
                    "indicator", "file='public/progress/indicator.svg' width='12' height='12'",
                    "tooltip_text", "ui::CircleProgress");
            circleColumn.addItem(circle);
            row.addItem(circleColumn);

            // Column 4: date and time fields, IP address, spin edit.
            column = new VBox(this, "margin", "4,8,0,0");
            column.addItem(labelled("Date", new DateTime(this, "width", "100%", "height", "24",
                    "edit_format", "date_calendar", "text", "2022-02-01")));
            column.addItem(labelled("", new DateTime(this, "width", "120", "height", "24",
                    "edit_format", "date_up_down")));

            DateTime timeWithDate = new DateTime(this, "width", "100%", "height", "24",
                    "edit_format", "date_time_up_down");
            timeWithDate.initLocalTime();
            column.addItem(labelled("Time", timeWithDate));

            DateTime minuteOnly = new DateTime(this, "width", "72", "height", "24",
                    "edit_format", "minute_up_down");
            minuteOnly.initLocalTime();
            column.addItem(labelled("", minuteOnly));
            column.addItem(labelled("IP Address", new IPAddress(this, "class", "ip_address",
                    "ip", "192.168.0.1", "height", "28")));
            column.addItem(labelled("", new DateTime(this, "width", "120", "height", "24",
                    "edit_format", "time_up_down", "text", "12:30:00")));
            column.addItem(labelled("RichEdit Spin", new RichEdit(this,
                    "class", "simple simple_border rich_edit_spin", "min_number", "-64",
                    "max_number", "64", "limit_text", "3", "text", "0", "height", "28")));
            row.addItem(column);

            // Column 5: hot keys, rich text, hyperlinks, lines.
            column = new VBox(this, "margin", "10,0,0,0");
            String[][] hotKeys = {
                    {"set_hot_key", "Set Window HotKey"},
                    {"set_system_hot_key", "Set System HotKey"},
            };
            for (String[] entry : hotKeys) {
                String name = entry[0];
                String text = entry[1];
                HBox line = new HBox(this, "child_margin", "10", "height", "32");
                line.addItem(new HotKey(this, "class", "hot_key", "name", name,
                        "default_text", "None", "width", "120"));
                line.addItem(new Button(this, "class", "btn_global_color_gray",
                        "name", "btn_" + name, "text", text, "width", "120", "height", "28",
                        "border_round", "3,3", "text_align", "vcenter"));
                column.addItem(line);
            }

            RichText rich = new RichText(this, "class", "rich_text", "name", "rich_text_demo",
                    "width", "300", "height", "60", "row_spacing_mul", "1.2");
            // dui's RichText markup, not HTML: <font color=...> rather than <color=...>.
            rich.setText("<b>RichText</b>: <i>italic</i>, <u>underline</u>, <s>strike</s>, "
                    + "<font color='#FF0000'>red</font>, <a href='www.example.com'>a link</a>", true);
            column.addItem(rich);

            HBox links = new HBox(this, "child_margin", "10", "height", "26");
            String[][] hyperLinks = {
                    {"hyper_link1", "Baidu Homepage", "https://www.baidu.com"},
                    {"hyper_link2", "Text Button", "https://www.example.com"},
            };
            for (String[] entry : hyperLinks) {
                String name = entry[0];
                String text = entry[1];
                String url = entry[2];
                HyperLink link = new HyperLink(this, "class", "hyper_link", "name", name,
                        "text", text, "url", url, "tooltip_text", "This is a HyperLink control");
                link.addLinkClickHandler(openLink(url));
                links.addItem(link);
            }
            column.addItem(links);

            column.addItem(buildLines());
            row.addItem(column);
            return row;
        }

        private HBox labelled(String text, Control control) {
            HBox line = new HBox(this, "child_margin", "4", "height", "30");
            line.addItem(new Label(this, "text", text, "height", "24", "width", "70",
                    "text_align", "vcenter"));
            line.addItem(control);
            return line;
        }

        /** dui's five dash styles, horizontal and then vertical. */
        private VBox buildLines() {
            VBox block = new VBox(this, "margin", "0,8,0,0");

            HBox row = new HBox(this, "child_margin", "10", "height", "26");
            row.addItem(new Label(this, "text", "Line:", "valign", "center"));
            String[][] styles = {
                    {"blue", "solid"},
                    {"red", "dash"},
                    {"green", "dot"},
                    {"black", "dash_dot"},
                    {"orange", "dash_dot_dot"},
            };
            for (String[] style : styles) {
                row.addItem(new Line(this, "vertical", "false", "line_color", style[0],
                        "dash_style", style[1], "line_width", "2", "width", "60",
                        "height", "26"));
            }
            block.addItem(row);

            HBox vertical = new HBox(this, "margin", "0,4,0,4", "height", "40",
                    "child_margin", "10");
            for (String[] style : styles) {
                vertical.addItem(new Line(this, "vertical", "true", "line_color", style[0],
                        "dash_style", style[1], "line_width", "1", "width", "2",
                        "height", "40"));
            }
            block.addItem(vertical);
            return block;
        }

        private HBox editors() {
            // Stretch, not the fixed 240 of dui's C++ form: the window is created taller than
            // that form's, and a fixed row would leave the extra height blank under it. The
            // two editors already stretch, so this row is where the space belongs.
            HBox row = new HBox(this, "height", "stretch");

            RichEdit edit = new RichEdit(this, "class", "prompt", "name", "edit",
                    "bkcolor", "white", "width", "stretch", "height", "stretch",
                    "hide_selection", "false", "multiline", "true", "auto_vscroll", "true",
                    "vscrollbar", "true", "want_return_msg", "true", "rich", "false",
                    "enable_drag_drop", "true", "hscrollbar", "true",
                    "enable_drop_file", "true", "drop_file_types", ".txt;.md");
            edit.setText(layoutText());
            row.addItem(edit);

            RichEdit edit2 = new RichEdit(this, "class", "prompt", "name", "edit2",
                    "bkcolor", "white", "width", "stretch", "height", "stretch",
                    "hide_selection", "false", "multiline", "true", "auto_vscroll", "true",
                    "vscrollbar", "true", "want_return_msg", "true", "rich", "false",
                    "enable_drag_drop", "true", "hscrollbar", "true",
                    "scrollbar_float", "true", "vscrollbar_class", "vscrollbar2",
                    "hscrollbar_class", "hscrollbar2", "enable_drop_file", "false");
            edit2.setText(layoutText());
            row.addItem(edit2);

            return row;
        }

        /**
         * What the two editors display: the theme's global.xml. The C++ example loads the
         * window's layout XML there; a code-mode window has no layout XML, and global.xml is
         * real markup that is always present and defines every class name this window uses.
         */
        private static String layoutText() {
            Path themes = resourceDirectory().resolve("themes");
            if (Files.isDirectory(themes)) {
                try (Stream<Path> files = Files.walk(themes)) {
                    List<Path> candidates = files
                            .filter(path -> path.getFileName().toString().equals("global.xml"))
                            .sorted(Comparator.comparing(Path::toString))
                            .toList();
                    if (!candidates.isEmpty()) {
                        return Files.readString(candidates.get(0), StandardCharsets.UTF_8);
                    }
                } catch (IOException error) {
                    // The editors are a demo, not a file browser: fall through to the message.
                }
            }
            return "theme global.xml not found";
        }

        private DuiEventHandler openLink(String url) {
            return args -> {
                statusLabel.setText("opening " + url);
                SystemUtil.openUrl(url);
                return true;
            };
        }

        /**
         * Drop down a menu, built in code rather than from an XML template -- dui's
         * pure-code menu path.
         */
        private boolean onSettings(DuiEventArgs args) {
            // getPos() is window-relative; a popup window is placed in screen coordinates.
            // Without the conversion the menu opens somewhere unrelated, or off-screen.
            UiRect rect = settings.getPos();
            UiPoint point = clientToScreen(new UiPoint(rect.left, rect.bottom));

            Menu menu = Menu.create(this, settings);
            // Shown before the items are added, as the C++ example does: adding an item
            // re-lays the menu out and gives it its size, so items added beforehand are
            // never measured and the menu comes up as a 1x1 window.
            menu.show("", point.x, point.y);

            String[] texts = {"Normal item", "Disabled item", null, "Item with submenu"};
            for (String text : texts) {
                if (text == null) {
                    // A separator is an ordinary control, not an item.
                    menu.addMenuControl(new Control(this, "class", "menu_split_line",
                            "width", "160", "height", "1"));
                    continue;
                }

                MenuItem item = MenuItem.create(menu, "class", "menu_element", "text", text);
                item.setFixedWidth(UiFixedInt.makeInt(180), true, true);
                item.addClickHandler(report("menu: " + text));
                menu.addMenuItem(item);

                if (text.equals("Item with submenu")) {
                    // Everything added after the submenu opens belongs to it.
                    for (String sub : new String[] {"Dynamically created", "Second sub item"}) {
                        MenuItem subItem = MenuItem.create(menu, "class", "menu_element",
                                "text", sub);
                        subItem.setFixedWidth(UiFixedInt.makeInt(200), true, true);
                        subItem.addClickHandler(report("submenu: " + sub));
                        item.addSubMenuItem(subItem);
                    }
                }
            }
            return true;
        }

        // ---- event reporting -------------------------------------------------

        private DuiEventHandler report(String what) {
            return args -> {
                status = what;
                statusLabel.setText(what);
                return true;
            };
        }
    }

    /**
     * The {@code --smoke} path: everything the interactive window does, minus the human. It
     * checks that each section of the showcase was built, reads and writes values through
     * the generated API, drives events through dui's own dispatcher, then closes the window
     * from a timer so the run is bounded.
     */
    static final class ControlsSmoke {
        private ControlsSmoke() {
        }

        /** Report a failed smoke step and return its exit code. */
        private static int fail(int code, String message) {
            System.err.println("smoke: " + message);
            return code;
        }

        static int run() {
            DuiRuntime.startup();
            try {
                ControlsForm form = new ControlsForm();
                if (!form.createWnd("Controls", WINDOW_WIDTH, WINDOW_HEIGHT)) {
                    return fail(1, "createWnd failed");
                }

                form.postQuitMsgWhenClosed(true);
                form.showWindow();
                form.invalidateAll();
                form.updateWindow();
                System.out.println("smoke: window created");

                // The sections of dui's C++ ControlsForm, all built by the ported tree.
                Object[][] expected = {
                        {"window_caption_bar", HBox.class},
                        {"window_caption_title", Label.class},
                        {"status", Label.class},
                        {"settings", Button.class},
                        {"minbtn", Button.class},
                        {"closebtn", Button.class},
                        {"test_btn", Button.class},
                        {"animation_btn", Button.class},
                        {"domodal2", Button.class},
                        {"show_color_picker", Button.class},
                        {"list", VListBox.class},
                        {"tree", TreeView.class},
                        {"combo", Combo.class},
                        {"filter_combo", FilterCombo.class},
                        {"check_combo", CheckCombo.class},
                        {"rich_edit_fullscreen_btn", Button.class},
                        {"progress", Progress.class},
                        {"circleprogress", CircleProgress.class},
                        {"hyper_link1", HyperLink.class},
                        {"hyper_link2", HyperLink.class},
                        {"rich_text_demo", RichText.class},
                        {"set_hot_key", HotKey.class},
                        {"set_system_hot_key", HotKey.class},
                        {"edit", RichEdit.class},
                        {"edit2", RichEdit.class},
                };
                for (Object[] entry : expected) {
                    String name = (String) entry[0];
                    Class<?> type = (Class<?>) entry[1];
                    Control found = form.find(name);
                    if (found == null || found.getClass() != type) {
                        return fail(2, "find(\"" + name + "\") returned "
                                + (found == null ? "null" : found.type())
                                + ", expected " + type.getSimpleName());
                    }
                }
                System.out.println("smoke: " + expected.length + " named controls are present");

                // The list has 30 items and the combo 3, like the C++ version.
                if (!(form.find("list") instanceof VListBox listControl)
                        || listControl.getItemCount() != 30) {
                    return fail(3, "the list was not built with its thirty items");
                }
                if (!(form.find("combo") instanceof Combo combo) || combo.getCount() != 3) {
                    return fail(4, "the combo was not built with its three items");
                }

                // The tree: top-level nodes plus the three nodes inserted after the fact.
                if (form.find("tree") instanceof TreeView tree) {
                    Control rootControl = tree.getRootNode();
                    Control target = rootControl instanceof TreeNode rootNode
                            ? rootNode.findChildNodeByText("ui::TreeView Parent Node 2", true)
                            : null;
                    if (target == null) {
                        return fail(5, "the tree was not built as expected");
                    }
                } else {
                    return fail(5, "the tree was not built at all");
                }
                System.out.println("smoke: list, combo and tree are populated");

                // Exercise the generated value API: a read/write round trip on the slider and
                // a selection change on the combo.
                if (!(form.find("combo") instanceof Combo comboControl)) {
                    return fail(7, "the combo vanished from the tree");
                }
                comboControl.setCurSel(1);
                if (comboControl.getCurSel() != 1L) {
                    return fail(7, "combo.setCurSel(1) did not stick");
                }
                if (!"Combo item 2".equals(comboControl.getItemText(1))) {
                    return fail(7, "combo.getItemText(1) = '" + comboControl.getItemText(1) + "'");
                }
                form.slider.setValue(30);
                if (form.slider.getValue() != 30.0) {
                    return fail(8, "slider.setValue(30) did not stick (got "
                            + form.slider.getValue() + ")");
                }
                System.out.println("smoke: slider and combo values round-trip");

                // Create and remove a child through the hand-written Box API: RemoveItem
                // destroys the child (dui's default auto-destroy-child).
                int children = form.body.itemCount();
                Label probe = new Label(form, "name", "smoke_probe", "text", "probe");
                if (!form.body.addItem(probe) || form.body.itemCount() != children + 1) {
                    return fail(9, "adding a child to the body did not change the item count");
                }
                if (!form.body.removeItem(probe) || probe.isAlive()) {
                    return fail(9, "removing a child did not destroy it");
                }
                System.out.println("smoke: box children can be created and removed");

                // The layout objects: the root is a VBox, so it lends a vertical layout.
                Layout layout = form.root.getLayout();
                if (layout == null || layout.type() != LayoutType.Vertical
                        || !form.root.equals(layout.owner())) {
                    return fail(10, "the root box did not lend a vertical layout");
                }
                layout.setChildMargin(6);
                if (layout.childMarginX() != 6 || layout.childMarginY() != 6) {
                    return fail(10, "layout.setChildMargin(6) did not stick");
                }
                System.out.println("smoke: layout = " + layout.type() + ", child margin = "
                        + layout.childMarginX());

                // Advance the two progress controls once directly (the same method the
                // animation timer calls), so the value/text path is proven even though the
                // loop below only lives for a second.
                form.advanceProgress();
                if (form.progress.getValue() != 1.0 || !"1%".equals(form.circle.getText())) {
                    return fail(11, "the progress animation did not update its controls");
                }
                System.out.println("smoke: progress controls advanced");

                // Fire an event through dui's dispatcher and check the handler ran: this is
                // the event bridge the whole binding rests on.
                Label status = (Label) form.find("status");
                listControl.sendEvent("select");
                if (status == null || !"list selection changed".equals(status.getText())) {
                    return fail(6, "the list select handler did not run (status='"
                            + (status == null ? "null" : status.getText()) + "')");
                }
                System.out.println("smoke: events reach Java");

                // The progress animation advances the two progress controls; the window owns
                // the timer, so it dies with the window.
                form.startProgressAnimation();

                // Exercise the settings menu too: it is the one path that creates a popup
                // window at runtime. It runs from inside the loop, like a real click does.
                DuiRuntime.setTimer(() -> {
                    Control settings = form.find("settings");
                    if (settings != null) {
                        settings.sendEvent("click");
                    }
                }, 250, false, form);
                DuiRuntime.setTimer(form::close, 900, false, form);
                DuiRuntime.run();
                System.out.println("smoke: message loop returned");
                return 0;
            } finally {
                DuiRuntime.shutdown();
            }
        }
    }
}
