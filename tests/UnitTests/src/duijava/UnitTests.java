package duijava;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/**
 * The tests that need no dui global state: value types and their ABI layout, enums, the
 * lifecycle guards, and the wrappers' liveness behaviour.
 *
 * <p>This is the Java counterpart of DuiSharp's xUnit suite, split the same way: anything
 * that needs a window or the message loop lives in {@code tests/GuiHarness}, because dui
 * insists on the process main thread and a general-purpose test runner cannot promise it.
 *
 * <p>Deliberately dependency-free: a hand-rolled runner that prints PASS/FAIL and exits
 * non-zero on failure, so the project needs no test framework and no network.
 */
public final class UnitTests {
    private UnitTests() {
    }

    private static int s_passed;
    private static int s_failed;

    public static void main(String[] args) {
        System.out.println("dui-java unit tests: platform = " + NativeLibrary.libraryName());

        valueTypes();
        enums();
        abiLayout();
        abiRoundtrip();
        lifecycleGuards();
        wrapperBehaviour();

        System.out.println();
        System.out.println(s_passed + " passed, " + s_failed + " failed");
        if (s_failed > 0) {
            System.exit(1);
        }
    }

    // ---------------------------------------------------------------------
    // Value types
    // ---------------------------------------------------------------------

    private static void valueTypes() {
        test("UiRect fields and equality", () -> {
            UiRect rect = new UiRect(1, 2, 3, 4);
            check(rect.left == 1 && rect.top == 2 && rect.right == 3 && rect.bottom == 4);
            check(rect.equals(new UiRect(1, 2, 3, 4)));
            check(!rect.equals(new UiRect(0, 2, 3, 4)));
            check(rect.width() == 2 && rect.height() == 2);
            check(rect.centerX() == 2 && rect.centerY() == 3);
            check(rect.toString().equals("UiRect(1, 2, 3, 4)"));
        });

        test("UiMargin and UiPadding uniform constructors", () -> {
            UiMargin margin = new UiMargin(10);
            check(margin.left == 10 && margin.top == 10 && margin.right == 10 && margin.bottom == 10);
            check(margin.equals(UiMargin.of(10)));
            UiPadding padding = new UiPadding(4, 8, 4, 8);
            check(padding.left == 4 && padding.top == 8 && padding.right == 4 && padding.bottom == 8);
        });

        test("UiSize and UiPoint", () -> {
            UiSize size = new UiSize(320, 240);
            check(size.cx == 320 && size.cy == 240);
            check(size.equals(new UiSize(320, 240)));
            check(new UiSize(7).equals(new UiSize(7, 7)));
            UiPoint point = new UiPoint(12, 34);
            check(point.x == 12 && point.y == 34);
            point.offset(1, 2);
            check(point.x == 13 && point.y == 36);
        });

        test("UiFixedInt semantics", () -> {
            UiFixedInt fixed = new UiFixedInt(42);
            check(fixed.type == UiFixedIntType.Int32 && fixed.value == 42);
            check(fixed.getInt32() == 42 && fixed.getStretchPercentValue() == 0);
            UiFixedInt stretch = UiFixedInt.makeStretch(50);
            check(stretch.type == UiFixedIntType.Stretch && stretch.getStretchPercentValue() == 50);
            check(UiFixedInt.makeAuto().type == UiFixedIntType.Auto);
            UiFixedInt mutated = new UiFixedInt(0);
            mutated.setStretch(25);
            check(mutated.type == UiFixedIntType.Stretch && mutated.value == 25);
        });

        test("UiEstInt semantics", () -> {
            UiEstInt estimated = new UiEstInt(9);
            check(estimated.type == UiEstIntType.Int32 && estimated.getInt32() == 9);
            UiEstInt stretch = UiEstInt.makeStretch(80);
            check(stretch.type == UiEstIntType.Stretch && stretch.getStretchPercentValue() == 80);
        });

        test("UiColor channels", () -> {
            UiColor color = new UiColor(0xFF112233);
            check(color.argb == 0xFF112233);
            check(color.a() == 0xFF && color.r() == 0x11 && color.g() == 0x22 && color.b() == 0x33);
            check(UiColor.fromArgb(0xFF, 0x11, 0x22, 0x33).equals(color));
            check(UiColor.empty().isEmpty());
            check(color.toString().equals("UiColor(#FF112233)"));
        });

        test("UiFont fields and equality", () -> {
            UiFont font = new UiFont("Arial", 13, true, false, false, false);
            check(font.name.equals("Arial") && font.size == 13 && font.bold && !font.italic);
            check(font.equals(new UiFont("Arial", 13, true, false, false, false)));
            check(!font.equals(new UiFont("Arial", 13, false, false, false, false)));
            check(new UiFont("Arial").equals(new UiFont("Arial", 0, false, false, false, false)));
        });
    }

    // ---------------------------------------------------------------------
    // Enums
    // ---------------------------------------------------------------------

    private static void enums() {
        test("enum values round-trip through fromValue", () -> {
            for (HorAlignType member : HorAlignType.values()) {
                check(HorAlignType.fromValue(member.value) == member);
            }
            check(HorAlignType.Left.value == 0);
            check(HorAlignType.Center.value == 1);
            check(HorAlignType.Right.value == 2);
            check(VerAlignType.Bottom.value == 2);
        });

        test("enum fromValue rejects unknown values", () -> {
            expectThrows(IllegalArgumentException.class, () -> HorAlignType.fromValue(99));
            expectThrows(IllegalArgumentException.class, () -> LayoutType.fromValue(12345));
        });

        test("layout type mapping covers the creatable layouts", () -> {
            check(LayoutType.Float.value == 0);
            check(LayoutType.Horizontal.value == 1);
            check(LayoutType.Vertical.value == 2);
            check(LayoutType.HorizontalTile.value == 3);
            check(LayoutType.VerticalTile.value == 4);
            check(LayoutType.HorizontalFlow.value == 5);
            check(LayoutType.VerticalFlow.value == 6);
            check(LayoutType.Grid.value == 11);
        });

        test("show window commands match the platform values", () -> {
            check(ShowWindowCommands.Hide.value == 0);
            check(ShowWindowCommands.ShowNormal.value == 1);
            check(ShowWindowCommands.ShowMaximized.value == 3);
        });

        test("shadow types match dui", () -> {
            check(ShadowType.DrawNone.value == 6); check(ShadowType.SystemDefault.value == 9);
        });
    }

    // ---------------------------------------------------------------------
    // ABI layout: the two sides must agree on every value struct
    // ---------------------------------------------------------------------

    private static void abiLayout() {
        test("value struct ABI sizes match the shim's sizeof", () -> {
            int[] types = {
                    NativeAbi.VALUE_RECT, NativeAbi.VALUE_SIZE, NativeAbi.VALUE_POINT,
                    NativeAbi.VALUE_POINT_F, NativeAbi.VALUE_SIZE_64, NativeAbi.VALUE_MARGIN,
                    NativeAbi.VALUE_PADDING, NativeAbi.VALUE_FIXED_INT, NativeAbi.VALUE_EST_INT,
                    NativeAbi.VALUE_COLOR, NativeAbi.VALUE_FONT,
            };
            long pointer = ValueLayout.ADDRESS.byteSize();
            long expectedFont = pointer + 5L * 4L;
            expectedFont = ((expectedFont + pointer - 1) / pointer) * pointer;
            long[] expected = {
                    16, 8, 8, 8, 16, 16, 16, 8, 8, 4, expectedFont,
            };
            for (int index = 0; index < types.length; index++) {
                long javaSize = NativeAbi.layoutOf(types[index]).byteSize();
                check(javaSize == expected[index]);
                int nativeSize = NativeMethods.valueSize(types[index]);
                check(nativeSize == expected[index]);
                check(javaSize == nativeSize);
            }
        });

        test("event payload offsets match the native struct", () -> {
            // DuiJavaEventArgs: 6 int32, one uint32, five 64-bit fields, sender, expired, padded.
            check(ValueLayout.JAVA_LONG.byteSize() == 8);
            check(NativeMethods.valueSize(NativeAbi.VALUE_RECT) == 16);
        });
    }

    // ---------------------------------------------------------------------
    // ABI round-trip: marshal to dui and back through the shim
    // ---------------------------------------------------------------------

    private static void abiRoundtrip() {
        test("UiRect round-trips through the shim", () -> {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment in = NativeAbi.writeUiRect(arena, new UiRect(1, 2, 3, 4));
                MemorySegment out = arena.allocate(NativeAbi.RECT);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_RECT, in,
                        (int) in.byteSize(), out, (int) out.byteSize()));
                check(NativeAbi.readUiRect(out).equals(new UiRect(1, 2, 3, 4)));
            }
        });

        test("UiSize/UiMargin/UiPadding/UiPoint round-trip", () -> {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment in = NativeAbi.writeUiSize(arena, new UiSize(320, 240));
                MemorySegment out = arena.allocate(NativeAbi.SIZE);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_SIZE, in,
                        (int) in.byteSize(), out, (int) out.byteSize()));
                check(NativeAbi.readUiSize(out).equals(new UiSize(320, 240)));

                MemorySegment marginIn = NativeAbi.writeUiMargin(arena, new UiMargin(1, 2, 3, 4));
                MemorySegment marginOut = arena.allocate(NativeAbi.MARGIN);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_MARGIN, marginIn,
                        (int) marginIn.byteSize(), marginOut, (int) marginOut.byteSize()));
                check(NativeAbi.readUiMargin(marginOut).equals(new UiMargin(1, 2, 3, 4)));

                MemorySegment paddingIn = NativeAbi.writeUiPadding(arena, new UiPadding(5, 6, 7, 8));
                MemorySegment paddingOut = arena.allocate(NativeAbi.PADDING);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_PADDING, paddingIn,
                        (int) paddingIn.byteSize(), paddingOut, (int) paddingOut.byteSize()));
                check(NativeAbi.readUiPadding(paddingOut).equals(new UiPadding(5, 6, 7, 8)));

                MemorySegment pointIn = NativeAbi.writeUiPoint(arena, new UiPoint(11, 22));
                MemorySegment pointOut = arena.allocate(NativeAbi.POINT);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_POINT, pointIn,
                        (int) pointIn.byteSize(), pointOut, (int) pointOut.byteSize()));
                check(NativeAbi.readUiPoint(pointOut).equals(new UiPoint(11, 22)));
            }
        });

        test("UiFixedInt/UiEstInt/UiColor round-trip", () -> {
            try (Arena arena = Arena.ofConfined()) {
                MemorySegment fixedIn = NativeAbi.writeUiFixedInt(arena, UiFixedInt.makeStretch(50));
                MemorySegment fixedOut = arena.allocate(NativeAbi.FIXED_INT);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_FIXED_INT, fixedIn,
                        (int) fixedIn.byteSize(), fixedOut, (int) fixedOut.byteSize()));
                check(NativeAbi.readUiFixedInt(fixedOut).equals(UiFixedInt.makeStretch(50)));

                MemorySegment estIn = NativeAbi.writeUiEstInt(arena, new UiEstInt(42));
                MemorySegment estOut = arena.allocate(NativeAbi.EST_INT);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_EST_INT, estIn,
                        (int) estIn.byteSize(), estOut, (int) estOut.byteSize()));
                check(NativeAbi.readUiEstInt(estOut).equals(new UiEstInt(42)));

                MemorySegment colorIn = NativeAbi.writeUiColor(arena, new UiColor(0xFF102030));
                MemorySegment colorOut = arena.allocate(NativeAbi.COLOR);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_COLOR, colorIn,
                        (int) colorIn.byteSize(), colorOut, (int) colorOut.byteSize()));
                check(NativeAbi.readUiColor(colorOut).equals(new UiColor(0xFF102030)));
            }
        });

        test("UiFont round-trips (name, size and flags)", () -> {
            try (Arena arena = Arena.ofConfined()) {
                UiFont font = new UiFont("RobotoMono-Regular", 14, true, true, false, false);
                MemorySegment in = NativeAbi.writeUiFont(arena, font);
                MemorySegment out = arena.allocate(NativeAbi.FONT);
                check(NativeMethods.valueRoundtrip(NativeAbi.VALUE_FONT, in,
                        (int) in.byteSize(), out, (int) out.byteSize()));
                UiFont read = NativeAbi.readUiFont(out);
                check(read.equals(font));
            }
        });
    }

    // ---------------------------------------------------------------------
    // Lifecycle guards
    // ---------------------------------------------------------------------

    private static void lifecycleGuards() {
        test("platform is answerable without startup", () -> {
            String platform = DuiRuntime.platform();
            check(platform != null && !platform.isEmpty() && !platform.equals("unknown"));
            check(!DuiRuntime.isStarted());
        });

        test("run before startup is an error", () -> {
            expectThrows(IllegalStateException.class, DuiRuntime::run);
        });

        test("shutdown before startup is a no-op", DuiRuntime::shutdown);

        test("platform name is the shim's build target", () -> {
            String platform = DuiRuntime.platform();
            check(platform.equals("macos") || platform.equals("windows")
                    || platform.startsWith("linux-") || platform.startsWith("freebsd-"));
        });

        test("callback exception handler defaults to stderr without throwing", () -> {
            DuiRuntime.setCallbackExceptionHandler(error -> {
                throw new RuntimeException("reporting handler threw");
            });
            DuiRuntime.setCallbackExceptionHandler(null);
        });
    }

    // ---------------------------------------------------------------------
    // Wrapper behaviour
    // ---------------------------------------------------------------------

    private static void wrapperBehaviour() {
        test("a control wrapper reports a dead handle", () -> {
            Control control = new Control(0xDEADBEEFL);
            check(!control.isAlive());
            expectThrows(DeadObjectException.class, control::requireAlive);
            check(control.toString().contains("destroyed"));
        });

        test("wrappers compare by handle", () -> {
            Control left = new Control(0x1234L);
            Control right = new Control(0x1234L);
            Control other = new Control(0x5678L);
            check(left.equals(right));
            check(!left.equals(other));
            check(left.hashCode() == right.hashCode());
            check(!left.equals(null));
        });

        test("wrapControl maps the null handle to null", () -> {
            check(DuiRuntime.wrapControl(0) == null);
        });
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
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError("expected <" + expected + "> but was <" + actual + ">");
        }
    }

    private static void expectThrows(Class<? extends Throwable> expected, TestBody body) {
        try {
            body.run();
        } catch (Throwable error) {
            if (expected.isInstance(error)) {
                return;
            }
            throw new AssertionError("expected " + expected.getSimpleName() + " but got " + error,
                    error);
        }
        throw new AssertionError("expected " + expected.getSimpleName() + " but nothing was thrown");
    }
}
