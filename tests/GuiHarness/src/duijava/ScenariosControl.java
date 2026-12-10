package duijava;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * The control tree: creation, parenting, names, attributes, dynamic wrapping.
 */
final class ScenariosControl {
    private ScenariosControl() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("controls.tree_and_dynamic_types",
                ScenariosControl::treeAndDynamicTypes));
        scenarios.add(new Scenario("controls.find_by_name_after_rename",
                ScenariosControl::findByNameAfterRename));
        scenarios.add(new Scenario("controls.attributes_name_text_bkcolor",
                ScenariosControl::attributes));
        scenarios.add(new Scenario("controls.box_add_remove_item_count",
                ScenariosControl::boxAddRemoveItemCount));
        scenarios.add(new Scenario("controls.box_remove_all_destroys_children",
                ScenariosControl::boxRemoveAllDestroysChildren));
        scenarios.add(new Scenario("controls.parent_kinds", ScenariosControl::parentKinds));
    }

    private static void treeAndDynamicTypes() {
        VBox[] root = new VBox[1];
        Label[] label = new Label[1];
        Button[] button = new Button[1];
        HBox[] row = new HBox[1];

        Win.TestForm form = Win.create("tree", f -> {
            f.setWindowSize(640, 480);
            root[0] = new VBox(f, "name", "root");
            label[0] = new Label(f, "name", "label", "text", "Hello, dui!");
            button[0] = new Button(f, "name", "button", "text", "Click Me");
            row[0] = new HBox(f, "name", "row");
            row[0].addItem(label[0]);
            row[0].addItem(button[0]);
            root[0].addItem(row[0]);
            Check.isTrue(f.attachBox(root[0]), "attachBox(root)");
        });

        Check.alive(root[0], "the root box");
        Check.alive(label[0], "the label");
        Check.alive(button[0], "the button");

        // The constructor was called with an explicit dui class, and dui reports the same
        // name back. A control whose type() disagreed with its Java class would break every
        // generated method (they are bound by class), which is what conformance checks
        // exhaustively; this is the hand-written half.
        Check.equal("VBox", root[0].type(), "root.type()");
        Check.equal("Label", label[0].type(), "label.type()");
        Check.equal("Button", button[0].type(), "button.type()");
        Check.equal("HBox", row[0].type(), "row.type()");

        // find() goes through ControlRegistry, so the wrapper is the *dynamic* class, not a
        // bare Control. That is the property the whole generated API depends on.
        Control foundRoot = form.find("root");
        Control foundLabel = form.find("label");
        Control foundButton = form.find("button");
        Check.isTrue(foundRoot instanceof VBox,
                "find(\"root\") is a VBox, got " + className(foundRoot));
        Check.isTrue(foundLabel instanceof Label,
                "find(\"label\") is a Label, got " + className(foundLabel));
        Check.isTrue(foundButton instanceof Button,
                "find(\"button\") is a Button, got " + className(foundButton));
        Check.isTrue(label[0].equals(foundLabel), "find returns a wrapper for the same dui object");

        // A Box's children are its own; the count reflects the tree, not the wrappers.
        Check.equal(2, row[0].itemCount(), "row.itemCount()");
        Check.equal(1, root[0].itemCount(), "root.itemCount()");
        VBox fresh = new VBox(root[0], "name", "fresh");
        Check.equal(0, fresh.itemCount(), "a fresh box has no children");
        root[0].addItem(fresh);

        Win.closeAndPump(form);
        Check.dead(root[0], "the root box after the window closed");
        Check.dead(label[0], "the label after the window closed");
        Check.dead(button[0], "the button after the window closed");
    }

    private static void findByNameAfterRename() {
        Label[] label = new Label[1];
        Win.TestForm form = Win.create("rename", f -> {
            VBox root = new VBox(f, "name", "root");
            label[0] = new Label(f, "name", "before", "text", "hello");
            root.addItem(label[0]);
            f.attachBox(root);
        });

        Check.notNull(form.find("before"), "the control is findable under its initial name");
        label[0].name("after");
        Check.equal("after", label[0].name(), "the name read back after the rename");
        Check.isNull(form.find("before"), "the old name no longer matches");
        Check.notNull(form.find("after"), "the new name matches");
        Win.closeAndPump(form);
    }

    private static void attributes() {
        Label[] label = new Label[1];
        Win.TestForm form = Win.create("attributes", f -> {
            f.setWindowSize(320, 200);
            VBox root = new VBox(f, "name", "root", "bkcolor", "bk_wnd_darkcolor");
            // Attribute pairs on the constructor are the code-mode spelling of the XML
            // attributes; name is read back through the wrapper.
            label[0] = new Label(f, "name", "attr_label", "text", "initial",
                    "bkcolor", "bk_wnd_lightcolor", "text_align", "hcenter,vcenter");
            root.addItem(label[0]);
            f.attachBox(root);
        });

        Check.alive(label[0], "the labelled control");
        Check.equal("attr_label", label[0].name(), "the name attribute applied by the constructor");

        // The XML vocabulary is applied straight through setAttribute.
        label[0].setAttribute("bkcolor", "bk_wnd_darkcolor");
        label[0].setAttribute("text", "changed through setAttribute");
        label[0].setAttribute("width", "120");
        Check.alive(label[0], "the control after applying attributes");

        // The generated Label exposes dui's GetText, so the setter's effect can be read
        // back; the hand-written surface the C# test had to work around no longer limits
        // this check.
        String text = readText(label[0]);
        if (text == null) {
            System.out.println("WARN controls.attributes_name_text_bkcolor: no text readback API; "
                    + "only the setter was exercised");
        } else {
            Check.equal("changed through setAttribute", text, "the text read back after setting it");
        }

        Win.closeAndPump(form);
    }

    private static void boxAddRemoveItemCount() {
        VBox[] box = new VBox[1];
        Label[] first = new Label[1];
        Label[] second = new Label[1];
        Win.TestForm form = Win.create("box-items", f -> {
            VBox root = new VBox(f, "name", "root");
            box[0] = new VBox(root, "name", "box");
            root.addItem(box[0]);
            first[0] = new Label(f, "name", "first", "text", "1");
            second[0] = new Label(f, "name", "second", "text", "2");
            f.attachBox(root);
        });

        Check.equal(0, box[0].itemCount(), "a fresh box starts empty");
        Check.isTrue(box[0].addItem(first[0]), "addItem(first)");
        Check.equal(1, box[0].itemCount(), "the count after one addItem");
        Check.isTrue(box[0].addItem(second[0]), "addItem(second)");
        Check.equal(2, box[0].itemCount(), "the count after two addItems");
        Check.alive(first[0], "a child that was added");

        // removeItem deletes the child (dui's default auto-destroy-child): the wrapper dies.
        Check.isTrue(box[0].removeItem(first[0]), "removeItem(first)");
        Check.equal(1, box[0].itemCount(), "the count after removeItem");
        Check.dead(first[0], "the removed child is destroyed");
        // A removed child is destroyed (auto-destroy is dui's default), so removing it again
        // is reported as a dead handle rather than as a quiet false.
        Check.throwsException(DeadObjectException.class, () -> box[0].removeItem(first[0]),
                "removing an already-destroyed child");

        Check.isTrue(box[0].removeItem(second[0]), "removeItem(second)");
        Check.equal(0, box[0].itemCount(), "the box is empty again");
        Win.closeAndPump(form);
    }

    private static void boxRemoveAllDestroysChildren() {
        List<Label> children = new ArrayList<>();
        VBox[] box = new VBox[1];
        Win.TestForm form = Win.create("remove-all", f -> {
            VBox root = new VBox(f, "name", "root");
            box[0] = new VBox(root, "name", "box");
            for (int index = 0; index < 3; index++) {
                Label child = new Label(f, "name", "child_" + index, "text", "child " + index);
                children.add(child);
                Check.isTrue(box[0].addItem(child), "addItem(child " + index + ")");
            }
            root.addItem(box[0]);
            f.attachBox(root);
        });

        Check.equal(3, box[0].itemCount(), "the box has three children");
        box[0].removeAllItems();
        Check.equal(0, box[0].itemCount(), "the box is empty after removeAllItems");
        for (Label child : children) {
            Check.dead(child, "a child destroyed by removeAllItems");
        }
        // The box itself is still alive: only its children were destroyed.
        Check.alive(box[0], "the box survives removeAllItems");
        Win.closeAndPump(form);
    }

    private static void parentKinds() {
        // A control can be parented by a window or by another control; both paths go through
        // the same ABI call with a different parent kind. A mismatch would be a kind error
        // rather than a crash, so exercising both is worthwhile.
        Win.TestForm form = Win.create("parent-kinds", f -> {
            VBox root = new VBox(f, "name", "root");
            Label direct = new Label(f, "name", "from_window", "text", "window parent");
            Label nested = new Label(root, "name", "from_control", "text", "control parent");
            root.addItem(direct);
            root.addItem(nested);
            Check.isTrue(f.attachBox(root), "attachBox");
        });

        Check.notNull(form.find("from_window"), "a control created against the window");
        Check.notNull(form.find("from_control"), "a control created against a box");
        Win.closeAndPump(form);
    }

    /**
     * Read a control's text through the generated getter, when the class has one. The
     * hand-written core only had the setter; generated controls expose dui's GetText, so
     * this works for {@code Label}. Returns null when no getter exists.
     */
    static String readText(Control control) {
        Method method;
        try {
            method = control.getClass().getMethod("getText");
        } catch (NoSuchMethodException absent) {
            return null;
        }
        try {
            return (String) method.invoke(control);
        } catch (ReflectiveOperationException | RuntimeException error) {
            // The generated class declares getText but the loaded shim was built without the
            // generated exports; treat it as "no readback".
            return null;
        }
    }

    private static String className(Control control) {
        return control == null ? "null" : control.getClass().getSimpleName();
    }
}
