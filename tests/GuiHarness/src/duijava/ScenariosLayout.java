package duijava;

import java.util.List;

/**
 * The layout objects: the box-side ownership handover
 * ({@code getLayout}/{@code resetLayout}/{@code freeLayout}) and the eight concrete layout
 * classes.
 */
final class ScenariosLayout {
    private ScenariosLayout() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("layout.box_default_layout", ScenariosLayout::boxDefaultLayout));
        scenarios.add(new Scenario("layout.reset_and_free_layout",
                ScenariosLayout::resetAndFreeLayout));
        scenarios.add(new Scenario("layout.concrete_layout_types",
                ScenariosLayout::concreteLayoutTypes));
        scenarios.add(new Scenario("layout.attributes", ScenariosLayout::layoutAttributes));
    }

    private static void boxDefaultLayout() {
        VBox[] root = new VBox[1];
        Win.TestForm form = Win.create("layout-default", f -> {
            root[0] = new VBox(f, "name", "root");
            f.attachBox(root[0]);
        });

        Layout layout = root[0].getLayout();
        Check.notNull(layout, "the VBox's layout");
        Check.equal(LayoutType.Vertical, layout.type(), "a VBox uses the vertical layout");
        Check.isTrue(layout.isVLayout(), "isVLayout() for a VBox layout");
        Check.isFalse(layout.isHLayout(), "isHLayout() for a VBox layout");
        Check.isTrue(root[0].equals(layout.owner()), "the layout's owner is the box that lent it");
        Win.closeAndPump(form);
    }

    private static void resetAndFreeLayout() {
        VBox[] root = new VBox[1];
        Win.TestForm form = Win.create("layout-reset", f -> {
            root[0] = new VBox(f, "name", "root");
            root[0].addItem(new Label(f, "name", "child", "text", "hello"));
            f.attachBox(root[0]);
        });

        HLayout horizontal = new HLayout();
        Check.isNull(horizontal.owner(), "a detached layout has no owner");
        Check.equal(LayoutType.Horizontal, horizontal.type(), "HLayout.type()");

        Layout previous = root[0].resetLayout(horizontal);
        Check.notNull(previous, "resetLayout returns the previous layout");
        Check.isTrue(root[0].equals(root[0].getLayout().owner()),
                "the box owns the new layout now");
        Check.equal(LayoutType.Horizontal, root[0].getLayout().type(), "the installed layout");

        // The replaced layout is the caller's again; releasing it is freeLayout's job, and
        // the wrapper must report it dead afterwards rather than reaching into freed memory.
        root[0].freeLayout(previous);
        Check.dead(previous, "the freed layout");
        Check.throwsException(DeadObjectException.class, () -> previous.type(),
                "reading a freed layout's type");

        Win.closeAndPump(form);
    }

    private static void concreteLayoutTypes() {
        Win.TestForm form = Win.create("layout-types", f -> {
            VBox root = new VBox(f, "name", "root");
            f.attachBox(root);
        });

        // Every concrete class exists, constructs detached, and reports the dui layout type
        // its name promises.
        Layout[] layouts = {
                new FloatLayout(), new VLayout(), new HLayout(), new VFlowLayout(),
                new HFlowLayout(), new VTileLayout(), new HTileLayout(), new GridLayout(),
        };
        LayoutType[] expected = {
                LayoutType.Float, LayoutType.Vertical, LayoutType.Horizontal,
                LayoutType.VerticalFlow, LayoutType.HorizontalFlow, LayoutType.VerticalTile,
                LayoutType.HorizontalTile, LayoutType.Grid,
        };
        for (int index = 0; index < layouts.length; index++) {
            Layout layout = layouts[index];
            String name = layout.getClass().getSimpleName();
            Check.equal(expected[index], layout.type(), name + ".type()");
            Check.isNull(layout.owner(), name + " starts detached");
            Check.alive(layout, name + " is alive");
        }

        // The factory spelling, and the free-standing create for callers that switch on a
        // LayoutType value instead of a class.
        Layout grid = Layout.create(LayoutType.Grid);
        Check.equal(LayoutType.Grid, grid.type(), "Layout.create(Grid)");

        // Detached layouts are the caller's to release; dui does not own them.
        for (Layout layout : layouts) {
            layout.free();
        }
        grid.free();
        Win.closeAndPump(form);
    }

    private static void layoutAttributes() {
        VBox[] root = new VBox[1];
        Win.TestForm form = Win.create("layout-attributes", f -> {
            root[0] = new VBox(f, "name", "root");
            f.attachBox(root[0]);
        });

        Layout layout = root[0].getLayout();
        Check.notNull(layout, "the root layout");
        layout.setChildMargin(6);
        Check.equal(6, layout.childMarginX(), "childMarginX() after setChildMargin(6)");
        Check.equal(6, layout.childMarginY(), "childMarginY() after setChildMargin(6)");
        // childHAlign/childVAlign are write-only in this API (dui has no getter that the
        // generated ABI binds); setting them must be accepted and not disturb the margins.
        layout.setChildHAlign(HorAlignType.Center);
        layout.setChildVAlign(VerAlignType.Bottom);
        Check.equal(6, layout.childMarginX(), "childMarginX() is unchanged by the alignment setters");
        Check.isTrue(layout.setAttribute("child_margin", "4"), "setAttribute on a layout");
        Win.closeAndPump(form);
    }
}
