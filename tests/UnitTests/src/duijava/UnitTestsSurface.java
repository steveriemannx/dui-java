package duijava;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * The API surface of the port, checked by reflection, plus the argument/lifecycle guards
 * and the remaining enum and value-type behaviour.
 *
 * <p>This is the Java counterpart of DuiSharp's {@code ApiSurfaceTests},
 * {@code ArgumentValidationTests}, {@code EnumTests} and {@code ValueTypesTests}, restricted
 * to what {@link UnitTests} does not already cover. It is the cheap guard that a generated
 * or hand-written member did not disappear, change its signature, or move to another type.
 * It runs in-process without {@code startup()}: no native call is made, only the class
 * metadata is inspected (the argument guards are the exception -- they prove a bad call is
 * refused before any native work).
 *
 * <p>Deliberately dependency-free: the same hand-rolled PASS/FAIL runner as
 * {@link UnitTests}, so the project needs no test framework and no network.
 */
public final class UnitTestsSurface {
    private UnitTestsSurface() {
    }

    private static int s_passed;
    private static int s_failed;

    /**
     * The control classes the generator does not emit. C# excludes only the five core
     * classes; Java must also exclude {@code MenuItem}, which is hand-written here (it
     * extends {@code Control}, unlike in C#) and is only created through
     * {@code MenuItem.create(...)}.
     */
    private static final Set<String> HAND_WRITTEN_CORE =
            Set.of("Box", "HBox", "VBox", "Label", "Button", "MenuItem");

    public static void main(String[] args) {
        System.out.println("dui-java API surface tests: platform = " + NativeLibrary.libraryName());

        publicApiSurface();
        generatedControlSurface();
        argumentValidation();
        enumValues();
        valueTypeBehaviour();

        System.out.println();
        System.out.println(s_passed + " passed, " + s_failed + " failed");
        if (s_failed > 0) {
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------------
    // Public API surface
    // ---------------------------------------------------------------------

    /** Runtime, control/box, window, value-type, layout and services surface, in C# order. */
    private static void publicApiSurface() {
        test("DuiRuntime lifetime and callback API is present", () -> {
            requireMethod(DuiRuntime.class, "startup");
            requireMethod(DuiRuntime.class, "startup", String.class);
            requireMethod(DuiRuntime.class, "run");
            requireMethod(DuiRuntime.class, "quit");
            requireMethod(DuiRuntime.class, "shutdown");
            requireMethod(DuiRuntime.class, "isStarted");
            requireMethod(DuiRuntime.class, "isUIThread");
            requireMethod(DuiRuntime.class, "platform");
            requireMethod(DuiRuntime.class, "setCallbackExceptionHandler", Consumer.class);

            Method setTimer = requireMethod(DuiRuntime.class, "setTimer", Runnable.class,
                    int.class, boolean.class, DuiObject.class);
            checkEquals(long.class, setTimer.getReturnType());
            Method shortSetTimer = requireMethod(DuiRuntime.class, "setTimer", Runnable.class,
                    int.class);
            checkEquals(long.class, shortSetTimer.getReturnType());
            requireMethod(DuiRuntime.class, "killTimer", long.class);
            requireMethod(DuiRuntime.class, "postToUI", Runnable.class);
            checkEquals(Control.class,
                    requireMethod(DuiRuntime.class, "wrapControl", long.class).getReturnType());
            checkEquals(List.class,
                    requireMethod(DuiRuntime.class, "getOpenWindows").getReturnType());

            // runWindow has both the subclass form and the builder-callback form.
            requireMethod(DuiRuntime.class, "runWindow", Supplier.class, String.class);
            requireMethod(DuiRuntime.class, "runWindow", WindowImplBase.class, String.class);
            requireMethod(DuiRuntime.class, "runWindow", String.class, Consumer.class);
            requireMethod(DuiRuntime.class, "runWindow", Supplier.class, String.class,
                    String.class);
        });

        test("Control and Box API is present", () -> {
            requireMethod(DuiObject.class, "isAlive");
            requireMethod(DuiObject.class, "handle");
            requireMethod(DuiObject.class, "equals", Object.class);

            checkEquals(String.class, requireMethod(Control.class, "type").getReturnType());
            checkEquals(String.class, requireMethod(Control.class, "name").getReturnType());
            requireMethod(Control.class, "name", String.class);
            requireMethod(Control.class, "setAttribute", String.class, String.class);
            Method attach = requireMethod(Control.class, "attachEvent", String.class,
                    DuiEventHandler.class);
            checkEquals(long.class, attach.getReturnType());
            requireMethod(Control.class, "detachEvent", long.class);
            requireMethod(Control.class, "sendEvent", String.class);
            requireMethod(Control.class, "addClickHandler", DuiEventHandler.class);
            requireMethod(Control.class, "removeClickHandler", DuiEventHandler.class);

            requireMethod(Box.class, "addItem", Control.class);
            requireMethod(Box.class, "removeItem", Control.class);
            requireMethod(Box.class, "removeAllItems");
            checkEquals(int.class, requireMethod(Box.class, "itemCount").getReturnType());
            checkEquals(Layout.class, requireMethod(Box.class, "getLayout").getReturnType());
            requireMethod(Box.class, "resetLayout", Layout.class);
            requireMethod(Box.class, "freeLayout", Layout.class);

            // The generated Box helpers, which the generator adds on top of the template.
            checkEquals(long.class, requireMethod(Box.class, "getItemCount").getReturnType());
            checkEquals(Control.class,
                    requireMethod(Box.class, "getItemAt", long.class).getReturnType());
            checkEquals(long.class,
                    requireMethod(Box.class, "getItemIndex", Control.class).getReturnType());
            requireMethod(Box.class, "addItemAt", Control.class, long.class);
            requireMethod(Box.class, "removeItemAt", long.class);

            check(isSubclass(Box.class, Control.class));
            check(isSubclass(HBox.class, Box.class));
            check(isSubclass(VBox.class, Box.class));
            check(isSubclass(Label.class, Control.class));
            check(isSubclass(Button.class, Control.class));
            requireMethod(Label.class, "setText", String.class);
            requireMethod(Label.class, "getText");
            requireMethod(Button.class, "setText", String.class);
        });

        test("Window API is present", () -> {
            requireMethod(WindowBase.class, "createWnd", String.class);
            requireMethod(WindowBase.class, "createWnd", String.class, int.class, int.class);
            requireMethod(WindowBase.class, "showWindow");
            requireMethod(WindowBase.class, "setWindowSize", int.class, int.class);
            requireMethod(WindowBase.class, "setText", String.class);
            requireMethod(WindowBase.class, "updateWindow");
            requireMethod(WindowBase.class, "close");

            requireMethod(Window.class, "postQuitMsgWhenClosed", boolean.class);
            requireMethod(Window.class, "invalidateAll");
            requireMethod(Window.class, "attachBox", Box.class);
            checkEquals(Control.class,
                    requireMethod(Window.class, "find", String.class).getReturnType());

            check(isSubclass(Window.class, WindowBase.class));
            check(isSubclass(WindowImplBase.class, Window.class));
            for (String virtualName : new String[] {
                    "onInitWindow", "onInitLayout", "onPreCloseWindow", "onCloseWindow",
                    "getSkinFolder", "getSkinFile",
            }) {
                Method method = declaredMethod(WindowImplBase.class, virtualName);
                check(Modifier.isProtected(method.getModifiers()));
                check(!Modifier.isFinal(method.getModifiers()));
                check(!Modifier.isStatic(method.getModifiers()));
            }
            // setSkin is a protected convenience pair over the two getSkin* overrides.
            Method setSkin = declaredMethod(WindowImplBase.class, "setSkin", String.class,
                    String.class);
            check(Modifier.isProtected(setSkin.getModifiers()));
            check(!Modifier.isFinal(setSkin.getModifiers()));
            declaredMethod(WindowImplBase.class, "setSkin", String.class);

            Method createControl = declaredMethod(WindowImplBase.class, "createControl",
                    String.class);
            check(Modifier.isProtected(createControl.getModifiers()));
            checkEquals(Control.class, createControl.getReturnType());

            // Window events are add/remove pairs on the Java side.
            requireMethod(WindowBase.class, "addFirstShownHandler", DuiEventHandler.class);
            requireMethod(WindowBase.class, "addCloseMsgHandler", DuiEventHandler.class);
            requireMethod(WindowBase.class, "addSizeMsgHandler", DuiEventHandler.class);
            requireMethod(WindowBase.class, "removeFirstShownHandler", DuiEventHandler.class);
            requireMethod(WindowBase.class, "removeCloseMsgHandler", DuiEventHandler.class);
            requireMethod(WindowBase.class, "removeSizeMsgHandler", DuiEventHandler.class);
        });

        test("value types and their helpers are present", () -> {
            for (Class<?> type : valueTypeClasses()) {
                checkEquals("duijava", type.getPackageName());
                check(Modifier.isPublic(type.getModifiers()));
                check(Modifier.isFinal(type.getModifiers()));
                for (Field field : type.getDeclaredFields()) {
                    if (Modifier.isStatic(field.getModifiers())) {
                        continue;
                    }
                    check(Modifier.isPublic(field.getModifiers()));
                }
            }
            checkEquals(UiPoint.class, requireMethod(UiRect.class, "center").getReturnType());
            requireMethod(UiRect.class, "validate");
            requireMethod(UiRect.class, "offset", int.class, int.class);
            requireMethod(UiRect.class, "offset", UiPoint.class);
            Method makeStretch = requireMethod(UiFixedInt.class, "makeStretch", int.class);
            checkEquals(UiFixedInt.class, makeStretch.getReturnType());
            requireMethod(UiFixedInt.class, "makeAuto");
            checkEquals(UiColor.class,
                    requireMethod(UiColor.class, "fromRgb", int.class, int.class, int.class)
                            .getReturnType());
            requireMethod(UiColor.class, "empty");
            requireMethod(UiFont.class, "fromName", String.class);
            requireMethod(UiMargin.class, "of", int.class);
            requireMethod(UiPadding.class, "of", int.class);
            requireMethod(UiSize64.class, "zero");
        });

        test("Layout API is present", () -> {
            Method create = requireMethod(Layout.class, "create", LayoutType.class);
            check(Modifier.isStatic(create.getModifiers()));
            checkEquals(Layout.class, create.getReturnType());
            checkEquals(LayoutType.class, requireMethod(Layout.class, "type").getReturnType());
            checkEquals(boolean.class, requireMethod(Layout.class, "isVLayout").getReturnType());
            checkEquals(boolean.class, requireMethod(Layout.class, "isHLayout").getReturnType());
            checkEquals(Box.class, requireMethod(Layout.class, "owner").getReturnType());
            checkEquals(int.class, requireMethod(Layout.class, "childMarginX").getReturnType());
            checkEquals(int.class, requireMethod(Layout.class, "childMarginY").getReturnType());
            requireMethod(Layout.class, "setChildMargin", int.class);
            requireMethod(Layout.class, "setAttribute", String.class, String.class);
            requireMethod(Layout.class, "free");

            for (Class<?> type : new Class<?>[] {
                    FloatLayout.class, VLayout.class, HLayout.class, VFlowLayout.class,
                    HFlowLayout.class, VTileLayout.class, HTileLayout.class, GridLayout.class,
            }) {
                check(isSubclass(type, Layout.class));
            }
        });

        test("services API is present", () -> {
            requireMethod(IBitmap.class, "decode", String.class, float.class);
            requireMethod(IBitmap.class, "decode", String.class);
            requireMethod(IBitmap.class, "decode", byte[].class);
            checkEquals(int.class, requireMethod(IBitmap.class, "width").getReturnType());
            checkEquals(int.class, requireMethod(IBitmap.class, "height").getReturnType());
            checkEquals(UiSize.class, requireMethod(IBitmap.class, "size").getReturnType());
            checkEquals(byte[].class, requireMethod(IBitmap.class, "pixels").getReturnType());
            requireMethod(IBitmap.class, "clone");
            requireMethod(IBitmap.class, "close");
            check(AutoCloseable.class.isAssignableFrom(IBitmap.class));

            requireMethod(Clipboard.class, "getText");
            requireMethod(Clipboard.class, "setText", String.class);
            requireMethod(Colors.class, "get", String.class);
            requireMethod(Colors.class, "parse", String.class);
            requireMethod(Colors.class, "add", String.class, UiColor.class);
            requireMethod(Language.class, "load", String.class);
            requireMethod(Language.class, "translate", String.class);
            requireMethod(Fonts.class, "has", String.class);
            requireMethod(Icons.class, "add", String.class);
            checkEquals(boolean.class, requireMethod(Dpi.class, "isAware").getReturnType());
            checkEquals(DpiAwarenessMode.class,
                    requireMethod(Dpi.class, "awareness").getReturnType());

            checkEquals(String.class, requireMethod(FilePath.class, "raw").getReturnType());
            checkEquals(String.class, requireMethod(FilePath.class, "fileName").getReturnType());
            checkEquals(String.class,
                    requireMethod(FilePath.class, "fileExtension").getReturnType());
            requireMethod(FilePath.class, "isAbsolutePath");
            requireMethod(FilePath.class, "exists");

            // The menu wrappers are not controls, so they get their own existence check.
            check(isSubclass(Menu.class, DuiObject.class));
            check(isSubclass(MenuItem.class, DuiObject.class));
            requireMethod(Menu.class, "addMenuItem", MenuItem.class);
            requireMethod(Menu.class, "addMenuControl", Control.class);
            requireMethod(MenuItem.class, "addSubMenuItem", MenuItem.class);
        });
    }

    // ---------------------------------------------------------------------
    // Generated controls and enums
    // ---------------------------------------------------------------------

    private static void generatedControlSurface() {
        test("generated control types are wide and uniform", () -> {
            List<Class<?>> controlTypes = controlClasses();
            List<Class<?>> generated = new ArrayList<>();
            for (Class<?> type : controlTypes) {
                if (!HAND_WRITTEN_CORE.contains(type.getSimpleName())) {
                    generated.add(type);
                }
            }
            check(generated.size() >= 100);
            System.out.println("INFO generated control classes: " + generated.size());

            List<Class<?>> missingConstructor = new ArrayList<>();
            for (Class<?> type : generated) {
                if (standardConstructor(type) == null) {
                    missingConstructor.add(type);
                }
            }
            check(missingConstructor.isEmpty());

            // Every generated control class is a real class in the duijava package and has the
            // Control API (inherited), which is what makes code-mode use uniform.
            for (Class<?> type : generated) {
                checkEquals("duijava", type.getPackageName());
                check(Modifier.isPublic(type.getModifiers()));
                check(!Modifier.isAbstract(type.getModifiers()));
                check(requireMethod(type, "type") != null);
                check(requireMethod(type, "setAttribute", String.class, String.class) != null);
            }
        });

        test("generated classes have the expected bases, methods and events", () -> {
            check(isSubclass(CheckBox.class, Control.class));
            check(isSubclass(Combo.class, Box.class));
            check(isSubclass(VListBox.class, Box.class));
            check(isSubclass(TreeView.class, Box.class));
            check(isSubclass(TreeNode.class, Box.class));
            check(isSubclass(Progress.class, Control.class));
            check(isSubclass(Slider.class, Control.class));
            check(isSubclass(CircleProgress.class, Control.class));
            check(isSubclass(DateTime.class, Box.class));
            check(isSubclass(HyperLink.class, Control.class));
            check(isSubclass(RichText.class, Control.class));

            // A sample of generated methods, chosen so a wrong parameter order or a missing
            // binding shows up as a failure rather than as a late runtime surprise.
            checkEquals(boolean.class,
                    requireMethod(CheckBox.class, "isSelected").getReturnType());
            requireMethod(CheckBox.class, "setSelected", boolean.class);
            requireMethod(CheckBox.class, "addSelectHandler", DuiEventHandler.class);
            requireMethod(CheckBox.class, "addCheckHandler", DuiEventHandler.class);
            checkEquals(String.class, requireMethod(CheckBox.class, "getText").getReturnType());

            checkEquals(long.class,
                    requireMethod(Combo.class, "addTextItem", String.class).getReturnType());
            checkEquals(long.class, requireMethod(Combo.class, "getCount").getReturnType());
            checkEquals(String.class,
                    requireMethod(Combo.class, "getItemText", long.class).getReturnType());
            requireMethod(Combo.class, "setCurSel", long.class);
            requireMethod(Combo.class, "deleteItem", long.class);

            requireMethod(VListBox.class, "setScrollPosY", long.class);
            checkEquals(Control.class,
                    requireMethod(TreeView.class, "getRootNode").getReturnType());
            checkEquals(boolean.class,
                    requireMethod(TreeNode.class, "addChildNode", Control.class).getReturnType());
            requireMethod(TreeNode.class, "addChildNodeAt", Control.class, long.class);
            requireMethod(TreeNode.class, "setExpand", boolean.class, boolean.class);
            checkEquals(Control.class, requireMethod(TreeNode.class, "findChildNodeByText",
                    String.class, boolean.class).getReturnType());

            requireMethod(Slider.class, "setMinValue", int.class);
            requireMethod(Slider.class, "setValue", double.class);
            checkEquals(double.class, requireMethod(Slider.class, "getValue").getReturnType());
            requireMethod(Slider.class, "addValueChangedHandler", DuiEventHandler.class);
            requireMethod(Progress.class, "setValue", double.class);
            requireMethod(Progress.class, "setText", String.class);
            requireMethod(CircleProgress.class, "setText", String.class);
            requireMethod(RichText.class, "setText", String.class, boolean.class);
            checkEquals(String.class,
                    requireMethod(HyperLink.class, "getText").getReturnType());
            requireMethod(DateTime.class, "initLocalTime");
            checkEquals(long.class,
                    requireMethod(ListBoxItem.class, "getListBoxIndex").getReturnType());
            requireMethod(Label.class, "setTextId", String.class);
        });

        test("EventType matches dui's enum", () -> {
            check(EventType.class.isEnum());
            checkEquals(0, EventType.None.value);
            checkEquals(1, EventType.All.value);
            checkEquals(40, EventType.Click.value);
            checkEquals(41, EventType.RClick.value);
            checkEquals(68, EventType.LinkClick.value);
            check(EventType.values().length >= 150);

            Set<Integer> seen = new HashSet<>();
            for (EventType member : EventType.values()) {
                check(seen.add(member.value));
                checkEquals(member, EventType.fromValue(member.value));
            }

            // ui::kEventClick -> EventType.Click; generated names drop dui's prefix.
            check(EventType.valueOf("Select") != null);
            check(EventType.valueOf("WindowClose") != null);
            for (EventType member : EventType.values()) {
                String name = member.name();
                check(!(name.startsWith("k") && name.length() > 1
                        && Character.isUpperCase(name.charAt(1))));
            }
        });

        test("generated registration is present", () -> {
            Class<?> registration = requireType("duijava.GeneratedRegistration");
            // Both the class and its entry point are package-private by design: the registry
            // calls it from its static initialiser and nothing else needs to.
            Method registerAll = declaredMethod(registration, "registerAll");
            check(Modifier.isStatic(registerAll.getModifiers()));
            checkEquals(void.class, registerAll.getReturnType());
        });
    }

    // ---------------------------------------------------------------------
    // Argument and lifecycle guards
    // ---------------------------------------------------------------------

    private static void argumentValidation() {
        test("calls that need a running dui are refused when it is not started", () -> {
            check(!DuiRuntime.isStarted());

            IllegalStateException run = expectThrows(IllegalStateException.class,
                    DuiRuntime::run);
            check(run.getMessage() != null
                    && run.getMessage().toLowerCase().contains("startup"));

            // run/quit/getOpenWindows need dui's global state; the native shim reports that as
            // a state error, which the Java layer surfaces as IllegalStateException.
            expectThrows(IllegalStateException.class, DuiRuntime::quit);
            expectThrows(IllegalStateException.class, DuiRuntime::getOpenWindows);

            // shutdown before startup is a no-op, not an error: it is the cleanup path.
            DuiRuntime.shutdown();
            check(!DuiRuntime.isStarted());
        });

        test("timer and posted-task arguments are validated", () -> {
            expectThrows(NullPointerException.class, () -> DuiRuntime.setTimer(null, 100));
            expectThrows(IllegalArgumentException.class,
                    () -> DuiRuntime.setTimer(() -> {
                    }, 0));
            expectThrows(IllegalArgumentException.class,
                    () -> DuiRuntime.setTimer(() -> {
                    }, -1));
            expectThrows(NullPointerException.class, () -> DuiRuntime.postToUI(null));
        });

        test("control constructors require a parent", () -> {
            expectThrows(NullPointerException.class, () -> new Control((DuiObject) null));
            expectThrows(NullPointerException.class, () -> new Label((DuiObject) null));
            expectThrows(NullPointerException.class, () -> new Button((DuiObject) null));
            expectThrows(NullPointerException.class, () -> new VBox((DuiObject) null));
            expectThrows(NullPointerException.class, () -> new HBox((DuiObject) null));
            expectThrows(NullPointerException.class, () -> new CheckBox((DuiObject) null));
        });

        test("service arguments are validated", () -> {
            expectThrows(NullPointerException.class, () -> Clipboard.setText(null));
            expectThrows(NullPointerException.class, () -> Colors.get(null));
            expectThrows(NullPointerException.class, () -> Colors.parse(null));
            expectThrows(NullPointerException.class, () -> Colors.add(null, new UiColor(1)));
            expectThrows(NullPointerException.class, () -> Language.load(null));
            expectThrows(NullPointerException.class, () -> Language.translate(null));
            expectThrows(NullPointerException.class, () -> Fonts.has(null));
            expectThrows(NullPointerException.class, () -> Icons.add(null));
            expectThrows(NullPointerException.class, () -> new FilePath(null));
        });

        test("bitmap decoding rejects empty input before touching the decoder", () -> {
            expectThrows(NullPointerException.class, () -> IBitmap.decode((String) null));
            expectThrows(IllegalArgumentException.class, () -> IBitmap.decode(new byte[0]));
        });

        test("layout creation needs a started dui", () -> {
            // Layouts belong to a window's DPI context, so dui refuses to create one before
            // startup; the guard fires before any layout object exists.
            expectThrows(IllegalStateException.class, () -> Layout.create(LayoutType.Grid));
        });
    }

    // ---------------------------------------------------------------------
    // Enums
    // ---------------------------------------------------------------------

    private static void enumValues() {
        test("value enums have dui's numeric values", () -> {
            checkEquals(0, VerAlignType.Top.value);
            checkEquals(1, VerAlignType.Center.value);
            checkEquals(2, VerAlignType.Bottom.value);

            checkEquals(0, UiFixedIntType.Int32.value);
            checkEquals(1, UiFixedIntType.Stretch.value);
            checkEquals(2, UiFixedIntType.Auto.value);

            checkEquals(0, UiEstIntType.Int32.value);
            checkEquals(1, UiEstIntType.Stretch.value);

            checkEquals(0, ComboType.DropList.value);
            checkEquals(1, ComboType.DropDown.value);

            checkEquals(0, CursorType.Arrow.value);
            checkEquals(2, CursorType.Hand.value);
        });

        test("ModifierKey is a flags enum", () -> {
            checkEquals(0, ModifierKey.NoModifier.value);
            checkEquals(1, ModifierKey.Shift.value);
            checkEquals(1 << 1, ModifierKey.Control.value);
            checkEquals(1 << 2, ModifierKey.Alt.value);
            checkEquals(1 << 3, ModifierKey.Win.value);

            int shiftAndControl = ModifierKey.Shift.value | ModifierKey.Control.value;
            check((shiftAndControl & ModifierKey.Shift.value) != 0);
            check((shiftAndControl & ModifierKey.Control.value) != 0);
            check((shiftAndControl & ModifierKey.Alt.value) == 0);
        });

        test("every enum round-trips through fromValue", () -> {
            for (Class<?> type : new Class<?>[] {
                    VerAlignType.class, HorAlignType.class, LayoutType.class,
                    UiFixedIntType.class, UiEstIntType.class, ComboType.class,
                    CursorType.class, ModifierKey.class, ShowWindowCommands.class,
                    ShadowType.class, EventType.class,
            }) {
                Object[] members = type.getEnumConstants();
                check(members.length > 0);
                Method fromValue = requireMethod(type, "fromValue", int.class);
                Set<Integer> seen = new HashSet<>();
                for (Object member : members) {
                    Field valueField = type.getField("value");
                    int value = valueField.getInt(member);
                    check(seen.add(value));
                    checkEquals(member, fromValue.invoke(null, value));
                }
            }
        });
    }

    // ---------------------------------------------------------------------
    // Value types
    // ---------------------------------------------------------------------

    private static void valueTypeBehaviour() {
        test("UiRect helpers mutate as documented", () -> {
            UiRect rect = new UiRect(10, 10, 20, 20);
            checkEquals(new UiPoint(15, 15), rect.center());
            rect.offset(5, -5);
            checkEquals(new UiRect(15, 5, 25, 15), rect);
            rect.offset(new UiPoint(1, 1));
            checkEquals(new UiRect(16, 6, 26, 16), rect);

            UiRect inverted = new UiRect(10, 10, 5, 5);
            check(inverted.isEmpty());
            inverted.validate();
            checkEquals(new UiRect(10, 10, 10, 10), inverted);

            rect.clear();
            check(rect.isZero());

            UiRect zero = UiRect.zero();
            check(zero.isZero());
            check(zero.isEmpty());
        });

        test("Margin and padding round-trip", () -> {
            UiMargin margin = new UiMargin(5, 6, 7, 8);
            checkEquals(new UiMargin(5, 6, 7, 8), margin);
            check(!margin.isEmpty());
            check(UiMargin.zero().isEmpty());
            check(margin.toString().contains("UiMargin"));

            UiMargin fromParts = UiMargin.of(2, 3);
            checkEquals(new UiMargin(3, 2, 3, 2), fromParts);

            UiPadding padding = new UiPadding(9, 10, 11, 12);
            checkEquals(12, padding.bottom);
            checkEquals(new UiPadding(3, 3, 3, 3), new UiPadding(3));
            checkEquals(new UiPadding(3, 3, 3, 3), UiPadding.of(3));
        });

        test("Size and point round-trip", () -> {
            UiSize size = new UiSize(640, 480);
            checkEquals(640, size.width());
            checkEquals(480, size.height());
            check(!size.isEmpty());
            check(size.isValid());
            check(new UiSize(7).equals(new UiSize(7, 7)));
            check(UiSize.of(7).equals(new UiSize(7, 7)));

            UiPoint point = new UiPoint(12, 34);
            check(!point.isZero());
            point.offset(-2, 1);
            checkEquals(new UiPoint(10, 35), point);

            UiPointF pointF = new UiPointF(1.5f, -2.25f);
            checkEquals(1.5f, pointF.x);
            checkEquals(-2.25f, pointF.y);
            check(new UiPointF(point).equals(new UiPointF(10f, 35f)));

            UiSize64 size64 = new UiSize64(1L << 40, -3L);
            checkEquals(1L << 40, size64.cx);
            check(!size64.isEmpty());
            checkEquals(new UiSize64(640, 480), new UiSize64(size));
        });

        test("FixedInt understands its three kinds", () -> {
            UiFixedInt literal = new UiFixedInt(100);
            checkEquals(UiFixedIntType.Int32, literal.type);
            check(literal.isInt32());
            check(!literal.isStretch());
            checkEquals(100, literal.getInt32());
            check(literal.isValid());

            checkEquals(100, UiFixedInt.makeStretch().getStretchPercentValue());
            checkEquals(25, UiFixedInt.makeStretch(25).getStretchPercentValue());
            checkEquals(UiFixedInt.makeStretch(100), UiFixedInt.makeStretch(150));

            UiFixedInt auto = UiFixedInt.makeAuto();
            check(auto.isAuto());
            check(auto.toString().contains("auto"));
            checkEquals(UiFixedInt.makeAuto(), new UiFixedInt(UiFixedIntType.Auto, 42));

            UiFixedInt negative = new UiFixedInt(-1);
            check(!negative.isValid());
            negative.setInt32(-5);
            checkEquals(0, negative.getInt32());

            UiFixedInt mutated = new UiFixedInt(1);
            mutated.setStretch(30);
            check(mutated.isStretch());
            checkEquals(30, mutated.getStretchPercentValue());
            mutated.setAuto();
            check(mutated.isAuto());
        });

        test("EstInt understands literal and stretch", () -> {
            UiEstInt literal = new UiEstInt(50);
            check(literal.isInt32());
            checkEquals(50, literal.getInt32());
            UiEstInt stretch = UiEstInt.makeStretch(75);
            check(stretch.isStretch());
            checkEquals(75, stretch.getStretchPercentValue());
            checkEquals(UiEstInt.makeStretch(100), UiEstInt.makeStretch(150));
        });

        test("Color round-trips argb", () -> {
            UiColor color = new UiColor(0x00FF6B35);
            checkEquals(0x00, color.a());
            checkEquals(0xFF, color.r());
            checkEquals(0x6B, color.g());
            checkEquals(0x35, color.b());
            check(!color.isEmpty());
            check(color.toString().contains("UiColor"));

            checkEquals(0xFF112233, UiColor.fromRgb(0x11, 0x22, 0x33).argb);
            checkEquals(0x80112233, UiColor.fromArgb(0x80, 0x11, 0x22, 0x33).argb);
            checkEquals(0xFF6B35L, new UiColor(0xFF6B35).unsignedArgb());
            check(UiColor.empty().isEmpty());
            checkEquals(new UiColor(0xFF6B35), new UiColor(0xFF6B35));
            check(!new UiColor(0xFF6B35).equals(new UiColor(0xFF6B36)));
        });

        test("Font descriptions compare by every field", () -> {
            check(UiFont.empty().isEmpty());
            UiFont font = new UiFont("DuiJava", 13, true, false, true, false);
            checkEquals("DuiJava", font.name);
            checkEquals(13, font.size);
            check(font.bold);
            check(font.italic);
            check(!font.underline);
            check(!font.isEmpty());
            checkEquals(font, new UiFont("DuiJava", 13, true, false, true, false));
            check(!font.equals(new UiFont("DuiJava", 13, true, false, false, false)));
            check(font.toString().contains("DuiJava"));
        });
    }

    // ---------------------------------------------------------------------
    // Reflection helpers
    // ---------------------------------------------------------------------

    private static List<Class<?>> valueTypeClasses() {
        return List.of(UiRect.class, UiMargin.class, UiPadding.class, UiSize.class,
                UiPoint.class, UiPointF.class, UiSize64.class, UiFixedInt.class,
                UiEstInt.class, UiColor.class, UiFont.class);
    }

    private static Method requireMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            return type.getMethod(name, parameterTypes);
        } catch (NoSuchMethodException absent) {
            StringBuilder signature = new StringBuilder();
            for (Class<?> parameterType : parameterTypes) {
                if (signature.length() > 0) {
                    signature.append(", ");
                }
                signature.append(parameterType.getSimpleName());
            }
            throw new AssertionError(
                    type.getSimpleName() + "." + name + "(" + signature + ") is missing");
        }
    }

    private static Method declaredMethod(Class<?> type, String name, Class<?>... parameterTypes) {
        try {
            return type.getDeclaredMethod(name, parameterTypes);
        } catch (NoSuchMethodException absent) {
            throw new AssertionError(type.getSimpleName() + "." + name + " is missing");
        }
    }

    private static Class<?> requireType(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException absent) {
            throw new AssertionError(name + " is missing");
        }
    }

    private static boolean isSubclass(Class<?> type, Class<?> expectedBase) {
        return expectedBase.isAssignableFrom(type) && type != expectedBase;
    }

    /** The standard generated constructor {@code (DuiObject parent, String... attributes)}. */
    private static Constructor<?> standardConstructor(Class<?> type) {
        try {
            return type.getConstructor(DuiObject.class, String[].class);
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    /**
     * The public, concrete {@link Control} subclasses. Java has no assembly-level type
     * enumeration, so the class path entry the library was loaded from is listed instead; a
     * class path that cannot be listed makes the generated-surface test fail with a clear
     * message rather than pass vacuously.
     */
    private static List<Class<?>> controlClasses() {
        List<Class<?>> result = new ArrayList<>();
        for (String name : packageClassNames()) {
            try {
                Class<?> type = Class.forName(name);
                if (Control.class.isAssignableFrom(type) && type != Control.class
                        && !type.isInterface()
                        && !Modifier.isAbstract(type.getModifiers())
                        && Modifier.isPublic(type.getModifiers())) {
                    result.add(type);
                }
            } catch (ClassNotFoundException | LinkageError ignored) {
                // Not a loadable control class; the surface test reports what it can see.
            }
        }
        result.sort(Comparator.comparing(Class::getSimpleName));
        return result;
    }

    private static List<String> packageClassNames() {
        List<String> names = new ArrayList<>();
        CodeSource source = Control.class.getProtectionDomain().getCodeSource();
        if (source == null || source.getLocation() == null) {
            return names;
        }
        try {
            Path location = Path.of(source.getLocation().toURI());
            if (Files.isDirectory(location)) {
                Path directory = location.resolve("duijava");
                if (!Files.isDirectory(directory)) {
                    return names;
                }
                try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, "*.class")) {
                    for (Path entry : entries) {
                        addClassName(names, entry.getFileName().toString());
                    }
                }
            } else {
                try (JarFile jar = new JarFile(location.toFile())) {
                    Enumeration<JarEntry> entries = jar.entries();
                    while (entries.hasMoreElements()) {
                        String entry = entries.nextElement().getName();
                        if (entry.startsWith("duijava/") && entry.endsWith(".class")) {
                            addClassName(names, entry.substring("duijava/".length()));
                        }
                    }
                }
            }
        } catch (Exception error) {
            throw new AssertionError("cannot list the duijava package classes: " + error);
        }
        return names;
    }

    private static void addClassName(List<String> names, String fileName) {
        if (!fileName.endsWith(".class") || fileName.contains("$")) {
            return;
        }
        names.add("duijava." + fileName.substring(0, fileName.length() - ".class".length()));
    }

    // ---------------------------------------------------------------------
    // A tiny dependency-free test harness
    // ---------------------------------------------------------------------

    interface TestBody {
        void run() throws Exception;
    }

    private static void test(String name, TestBody body) {
        try {
            body.run();
            s_passed++;
            System.out.println("PASS " + name);
        } catch (Throwable error) {
            s_failed++;
            System.out.println("FAIL " + name + ": " + error);
            error.printStackTrace(System.out);
        }
    }

    private static void check(boolean condition) {
        if (!condition) {
            throw new AssertionError("condition was false");
        }
    }

    private static void checkEquals(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static <T extends Throwable> T expectThrows(Class<T> expected, TestBody body) {
        try {
            body.run();
        } catch (Throwable error) {
            if (expected.isInstance(error)) {
                return expected.cast(error);
            }
            throw new AssertionError("expected " + expected.getSimpleName() + " but got " + error,
                    error);
        }
        throw new AssertionError("expected " + expected.getSimpleName()
                + " but nothing was thrown");
    }
}
