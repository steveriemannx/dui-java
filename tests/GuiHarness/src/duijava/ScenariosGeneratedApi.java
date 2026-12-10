package duijava;

import java.util.ArrayList;
import java.util.List;

/**
 * Scenarios that use the *generated* control API rather than the hand-written core: real
 * property round trips through generated getters/setters, class-specific events, and the
 * generated Box helpers. These are the checks that would catch a generator emitting a
 * method with the wrong name, the wrong parameter order, or the wrong event binding.
 */
final class ScenariosGeneratedApi {
    private ScenariosGeneratedApi() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("generated.label_text_round_trip",
                ScenariosGeneratedApi::labelTextRoundTrip));
        scenarios.add(new Scenario("generated.checkbox_selection",
                ScenariosGeneratedApi::checkBoxSelection));
        scenarios.add(new Scenario("generated.slider_value_round_trip",
                ScenariosGeneratedApi::sliderValueRoundTrip));
        scenarios.add(new Scenario("generated.combo_items", ScenariosGeneratedApi::comboItems));
        scenarios.add(new Scenario("generated.list_box_items",
                ScenariosGeneratedApi::listBoxItems));
        scenarios.add(new Scenario("generated.hyperlink_text",
                ScenariosGeneratedApi::hyperLinkText));
        scenarios.add(new Scenario("generated.box_item_helpers",
                ScenariosGeneratedApi::boxItemHelpers));
        scenarios.add(new Scenario("generated.class_specific_events",
                ScenariosGeneratedApi::classSpecificEvents));
    }

    private static void labelTextRoundTrip() {
        Label[] label = new Label[1];
        Win.TestForm form = Win.create("generated-label", f -> {
            VBox root = new VBox(f, "name", "root");
            label[0] = new Label(f, "name", "label", "text", "initial text");
            root.addItem(label[0]);
            f.attachBox(root);
        });

        // Label.getText is a generated method (dui's Label::GetText); the hand-written core
        // only had the setter.
        Check.equal("initial text", label[0].getText(), "Label.getText() of the constructor text");
        label[0].setText("changed text");
        Check.equal("changed text", label[0].getText(), "Label.getText() after setText");
        // setTextId stores the id and translation happens when the label is drawn, so the
        // observable round trip is getTextId, not getText.
        label[0].setTextId("STRING_OK");
        Check.equal("STRING_OK", label[0].getTextId(), "Label.getTextId() after setTextId");
        Check.equal("changed text", label[0].getText(), "setTextId leaves the literal text alone");

        Control found = form.find("label");
        Check.isTrue(found instanceof Label, "find wraps the label as a Label, got "
                + (found == null ? "null" : found.getClass().getSimpleName()));
        Check.equal(label[0].getText(), ((Label) found).getText(),
                "the found wrapper sees the same text");
        Win.closeAndPump(form);
    }

    private static void checkBoxSelection() {
        CheckBox[] check = new CheckBox[1];
        int[] selects = new int[1];
        Win.TestForm form = Win.create("generated-checkbox", f -> {
            VBox root = new VBox(f, "name", "root");
            check[0] = new CheckBox(f, "name", "check", "text", "pick me");
            root.addItem(check[0]);
            f.attachBox(root);
        });

        Check.isFalse(check[0].isSelected(), "a fresh checkbox is unselected");
        check[0].setSelected(true);
        Check.isTrue(check[0].isSelected(), "isSelected() after setSelected(true)");
        check[0].setSelected(false);
        Check.isFalse(check[0].isSelected(), "isSelected() after setSelected(false)");

        check[0].addSelectHandler(args -> {
            selects[0]++;
            return true;
        });
        check[0].sendEvent("select");
        Check.equal(1, selects[0], "the generated select event was delivered");

        check[0].setText("new label text");
        Check.equal("new label text", check[0].getText(), "CheckBox.getText()");
        Win.closeAndPump(form);
    }

    private static void sliderValueRoundTrip() {
        Slider[] slider = new Slider[1];
        int[] changes = new int[1];
        double[] lastValue = {-1};
        Win.TestForm form = Win.create("generated-slider", f -> {
            VBox root = new VBox(f, "name", "root");
            slider[0] = new Slider(f, "name", "slider", "width", "200", "height", "32");
            root.addItem(slider[0]);
            f.attachBox(root);
        });

        slider[0].setMinValue(0);
        slider[0].setMaxValue(200);
        Check.equal(0, slider[0].getMinValue(), "Slider.getMinValue()");
        Check.equal(200, slider[0].getMaxValue(), "Slider.getMaxValue()");
        slider[0].setValue(120);
        Check.equal(120.0, slider[0].getValue(), "Slider.getValue() after setValue");

        slider[0].addValueChangedHandler(args -> {
            changes[0]++;
            lastValue[0] = slider[0].getValue();
            return true;
        });
        slider[0].setValue(150);
        Check.between(1, 10, changes[0], "setValue raised the generated value-changed event");
        Check.equal(150.0, lastValue[0], "the event observed the new value");

        // setValueNoEvent is the silent variant: it must not raise again.
        int before = changes[0];
        slider[0].setValueNoEvent(10);
        Check.equal(before, changes[0], "setValueNoEvent does not raise value-changed");
        Check.equal(10.0, slider[0].getValue(), "setValueNoEvent still changes the value");
        Win.closeAndPump(form);
    }

    private static void comboItems() {
        Combo[] combo = new Combo[1];
        Win.TestForm form = Win.create("generated-combo", f -> {
            VBox root = new VBox(f, "name", "root");
            combo[0] = new Combo(f, "name", "combo", "width", "200", "height", "30");
            root.addItem(combo[0]);
            f.attachBox(root);
        });

        Check.equal(0L, combo[0].getCount(), "a fresh combo is empty");
        // addTextItem returns the new item's index, which is 0 for the first item.
        Check.equal(0L, combo[0].addTextItem("alpha"), "addTextItem returns the first index");
        Check.equal(1L, combo[0].addTextItem("beta"), "addTextItem returns the next index");
        combo[0].addTextItem("gamma");
        Check.equal(3L, combo[0].getCount(), "Combo.getCount() after three items");
        Check.equal("beta", combo[0].getItemText(1), "Combo.getItemText(1)");

        combo[0].setCurSel(2);
        Check.equal(2L, combo[0].getCurSel(), "Combo.getCurSel() after setCurSel");
        // A drop-list Combo has no edit control, so getText is empty by design; the selection
        // is observed through getItemText.
        Check.equal("gamma", combo[0].getItemText(combo[0].getCurSel()),
                "the selected item's text");

        combo[0].setItemText(0, "alpha-updated");
        Check.equal("alpha-updated", combo[0].getItemText(0), "Combo.setItemText");
        combo[0].deleteItem(1);
        Check.equal(2L, combo[0].getCount(), "Combo.deleteItem removes one item");
        combo[0].deleteAllItems();
        Check.equal(0L, combo[0].getCount(), "Combo.deleteAllItems empties the combo");
        Win.closeAndPump(form);
    }

    private static void listBoxItems() {
        VListBox[] list = new VListBox[1];
        ListBoxItem[] first = new ListBoxItem[1];
        Win.TestForm form = Win.create("generated-list", f -> {
            VBox root = new VBox(f, "name", "root");
            list[0] = new VListBox(f, "name", "list", "class", "list",
                    "width", "240", "height", "160");
            root.addItem(list[0]);
            first[0] = new ListBoxItem(f, "class", "listitem", "height", "22", "text", "first");
            list[0].addItem(first[0]);
            for (int index = 1; index < 5; index++) {
                list[0].addItem(new ListBoxItem(f, "class", "listitem", "height", "22",
                        "text", "item " + index));
            }
            f.attachBox(root);
        });

        Check.equal(5L, list[0].getItemCount(), "VListBox.getItemCount()");
        Control item = list[0].getItemAt(0);
        Check.notNull(item, "VListBox.getItemAt(0)");
        Check.isTrue(item instanceof ListBoxItem,
                "the item wraps as a ListBoxItem, got "
                        + (item == null ? "null" : item.getClass().getSimpleName()));
        Check.equal(0L, ((ListBoxItem) item).getListBoxIndex(), "ListBoxItem.getListBoxIndex()");
        Check.equal("first", first[0].getText(), "ListBoxItem.getText()");
        Win.closeAndPump(form);
    }

    private static void hyperLinkText() {
        HyperLink[] link = new HyperLink[1];
        Win.TestForm form = Win.create("generated-hyperlink", f -> {
            VBox root = new VBox(f, "name", "root");
            link[0] = new HyperLink(f, "name", "link", "text", "https://example.com");
            root.addItem(link[0]);
            f.attachBox(root);
        });

        Check.equal("https://example.com", link[0].getText(),
                "HyperLink.getText() from the attribute");
        link[0].setText("https://example.org");
        Check.equal("https://example.org", link[0].getText(), "HyperLink.getText() after setText");
        Win.closeAndPump(form);
    }

    private static void boxItemHelpers() {
        VBox[] box = new VBox[1];
        Win.TestForm form = Win.create("generated-box-helpers", f -> {
            VBox root = new VBox(f, "name", "root");
            box[0] = new VBox(root, "name", "box");
            root.addItem(box[0]);
            f.attachBox(root);
        });

        List<Label> labels = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            Label label = new Label(box[0], "name", "generated_child_" + index,
                    "text", "child " + index);
            labels.add(label);
            box[0].addItem(label);
        }

        Check.equal(3L, box[0].getItemCount(), "generated Box.getItemCount()");
        Control second = box[0].getItemAt(1);
        Check.notNull(second, "generated Box.getItemAt()");
        Check.equal(1L, box[0].getItemIndex(labels.get(1)), "generated Box.getItemIndex()");

        // addItemAt inserts at a position; removeItemAt removes and destroys the child.
        Label inserted = new Label(box[0], "name", "inserted", "text", "inserted");
        Check.isTrue(box[0].addItemAt(inserted, 0), "generated Box.addItemAt");
        Check.equal(4L, box[0].getItemCount(), "the count after addItemAt");
        Check.isTrue(box[0].removeItemAt(0), "generated Box.removeItemAt");
        Check.equal(3L, box[0].getItemCount(), "the count after removeItemAt");
        Check.dead(inserted, "the control removed by removeItemAt is destroyed");
        Win.closeAndPump(form);
    }

    private static void classSpecificEvents() {
        CheckBox[] check = new CheckBox[1];
        Button[] button = new Button[1];
        int[] checkEvents = new int[1];
        int[] buttonClicks = new int[1];

        Win.TestForm form = Win.create("generated-events", f -> {
            VBox root = new VBox(f, "name", "root");
            check[0] = new CheckBox(f, "name", "check");
            button[0] = new Button(f, "name", "button");
            root.addItem(check[0]);
            root.addItem(button[0]);
            f.attachBox(root);
        });

        // Class-specific binders: CheckBox declares select/unselect/check/uncheck on top of
        // Control's events, and each is a generated bind call of its own.
        check[0].addSelectHandler(args -> {
            checkEvents[0]++;
            return true;
        });
        check[0].addCheckHandler(args -> {
            checkEvents[0]++;
            return true;
        });
        button[0].addClickHandler(args -> {
            buttonClicks[0]++;
            return true;
        });

        check[0].sendEvent("select");
        check[0].sendEvent("check");
        button[0].sendEvent("click");
        Check.equal(2, checkEvents[0], "the generated CheckBox events were delivered");
        Check.equal(1, buttonClicks[0],
                "the base Control click event was delivered on a generated class");

        // The generic path still works on generated classes.
        int[] generic = new int[1];
        long id = check[0].attachEvent("unselect", args -> {
            generic[0]++;
            return true;
        });
        check[0].sendEvent("unselect");
        Check.equal(1, generic[0], "attachEvent works on a generated class too");
        check[0].detachEvent(id);
        check[0].sendEvent("unselect");
        Check.equal(1, generic[0], "detachEvent works on a generated class too");
        Win.closeAndPump(form);
    }
}
