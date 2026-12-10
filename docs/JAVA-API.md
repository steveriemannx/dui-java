# DuiJava internal contract

This file is the contract every part of the port is written against. It is deliberately
explicit: the Java binding is generated and hand-written in parallel, and a mismatch shows
up as a compile error at best and a wrong `FunctionDescriptor` at worst.

DuiSharp at `../DuiSharp` is the reference implementation; `docs/PORTING.md` records the
differences. Read this file before writing a file in `src/main/java` or `tools/duijavagen`.

## Layout

```
native/                         C ABI shim (ported from DuiSharp, prefix dui_java)
src/main/java/duijava/          hand-written library (package duijava)
src/main/java/duijava/generated/<platform>/   generated bindings (package duijava)
tools/duijavagen/               the generator (package duijavagen)
examples/<Name>/src/            example programs
tests/UnitTests/src/            non-GUI tests
tests/GuiHarness/src/           GUI scenarios on the main thread
```

Java 22+ is required (the Foreign Function & Memory API is final from 22). Build and run
with the JDK found by CMake (`DUI_JAVA_JDK`); on macOS the launcher must pass
`-XstartOnFirstThread` (AppKit requires the real main thread) and
`--enable-native-access=ALL-UNNAMED` (FFM restricted methods).

## Binding mechanism: FFM, not JNI

Java's analogue of C# P/Invoke is `java.lang.foreign`. There is no generated JNI glue:
the C ABI is the same flat `dui_java_*` surface DuiSharp designed, and each Java method
builds a `MethodHandle` with `Linker.downcallHandle`.

## Hand-written core classes (package `duijava`)

These are written by hand and are the compile target of generated code:

| Class | Responsibility |
|---|---|
| `NativeLibrary` | locate and load `libdui_java`, `SymbolLookup`, `FunctionDescriptor` helpers, cached downcall handles, `invoke*` helpers used by generated code |
| `NativeCall` | status → exception translation, owned-string and owned-array take, `free` |
| `NativeAbi` | status/kind/value-type constants, `MemoryLayout`s for the `DuiJavaUi*` structs, conversion to/from `MemorySegment`, `UiFont` projection |
| `NativeMethods` | hand-written FFM bindings for abi.h's core exports (diagnostics, lifetime, windows, controls, events, window events, value round-trip) |
| `NativeLayouts`, `NativeMenus`, `NativeMedia`, `NativeManagers`, `NativeUtils` | hand-written FFM bindings for the layout, menu, media, manager and utility exports |
| `DuiObject` | wrapper base: `handle()`, `kind()`, `isAlive()`, equality |
| `DuiEventArgs`, `DuiEventHandler` | event payload (`boolean handleEvent(DuiEventArgs)`) |
| `DuiRuntime` | startup/run/shutdown, callback registry, dispatchers, timers, posted tasks, `wrapControl` |
| `ControlRegistry` | dynamic wrapper table (`type name → factory`) |
| `WindowRegistry` | window handle → managed window object |
| `Exceptions` | `DuiException`, `DeadObjectException` |
| `Value types` | `UiRect`, `UiMargin`, `UiPadding`, `UiSize`, `UiPoint`, `UiPointF`, `UiSize64`, `UiFixedInt`, `UiEstInt`, `UiColor`, `UiFont` |
| `Enums` | one file per dui enum (`HorAlignType`, ..., `ShadowType`, `ShowWindowCommands`, ...) |
| `Layouts` | `Layout`, `FloatLayout`, `VLayout`, `HLayout`, `VFlowLayout`, `HFlowLayout`, `VTileLayout`, `HTileLayout`, `GridLayout` |
| `Menu`, `MenuItem` | menus (they are windows/menu-owned controls, not factory controls) |
| `IBitmap`, `TrayIcon`, `FilePath`, `FileDialog`, `Clipboard`, `SystemUtil`, `Colors`, `Language`, `Fonts`, `Icons`, `Dpi` | media, utilities, managers |
| windows | `WindowBase` (+ its 36 events), `Window`, `WindowImplBase` |

### Java naming rules

* hand-written API: `camelCase` methods (`DuiRuntime.startup()`, `window.createWnd(title)`).
* generated methods come from dui's PascalCase declarations: lower-case the first
  character, keep the rest (`SetBkIconID` → `setBkIconID`, `ReleaseItem` → `releaseItem`).
* generated events: `add<EventName>Handler(DuiEventHandler)`,
  `remove<EventName>Handler(DuiEventHandler)` — e.g. `addClickHandler`, `addSelectHandler`.
* Java keywords and names illegal in Java get a trailing `_` (`default` → `default_`).
* value classes expose public mutable fields (`rect.left`) plus a constructor
  (`new UiRect(l, t, r, b)`) and `equals`/`hashCode`/`toString`.
* every dui enum is a Java `enum` with `public final int value`,
  `public static X fromValue(int)` and members named after dui's without the `k` prefix.

### Callback dispatcher

`DuiRuntime` owns the handler table. `DuiRuntime.addEventCallback(DuiEventHandler)` returns
a `long` id, `removeEventCallback(long)` drops it. The native side only ever sees the id.
The three dispatchers are installed once in `NativeLibrary.initialize()`:

* events: `int onNativeEvent(long callbackId, MemorySegment args)` — one upcall stub;
* tasks: `int onNativeTask(long taskId)` (timers and posted tasks);
* tray: `void onNativeTrayMessage(long callbackId, int messageType, int x, int y)`.

Malformed handler exceptions are caught in the dispatcher, reported through
`DuiRuntime.setCallbackExceptionHandler(Consumer<Throwable>)`, and the event is reported
unhandled — a Java exception must never unwind through dui's C++ frames.

## Window virtual dispatch

`WindowImplBase` registers a `long` token in a process map (the C# GCHandle analogue) and
passes it as `DuiJavaWindowCallbacks.user_data` through
`dui_java_window_set_managed_token(handle, token)`. The eight upcall stubs are created once
in a global arena and shared by every window; each receives `user_data` as a
`MemorySegment` whose `address()` is the token, which is looked up in
`WindowRegistry`. `on_final_message` unregisters the token and releases the wrapper entry.

`OnInitWindow` runs the Java override first and then dui's C++ base (the shim does the
chaining); `on_final_message` is not user-overridable.

## Generated Java (JavaEmitter)

One directory per platform: `src/main/java/duijava/generated/<platform>/`, all files
declared `package duijava;` (a Java package may span directories). Per platform:

* `EventType.java` — one Java enum, members without the `kEvent`/`kWindow` prefix,
  `value` = index, `fromValue(int)`.
* one file per public control class (`Control.java`, `Box.java`, `Label.java`, ...,
  117 files per platform), in the model's order (members-only core classes first, then the
  full classes). Java allows only one public top-level class per file, and the classes have
  to be public because applications live in other packages.
* `GeneratedRegistration.java` — `static void registerAll()` that calls
  `ControlRegistry.register("TypeName", Control::new... )`:

```java
static void registerAll() {
    ControlRegistry.register("Control", Control::new);
    ...
}
```
`ControlRegistry` calls `GeneratedRegistration.registerAll()` from its static initializer.

### Generated class shape

```java
public class Label extends Control {
    private static final MethodHandle M_SET_TEXT =
        NativeLibrary.handle("dui_java_label_set_text",
            FunctionDescriptor.of(JAVA_INT, JAVA_LONG, ADDRESS));

    public Label(DuiObject parent, String... attributes) {
        super(parent, "Label", attributes);
    }

    Label(long handle) {
        super(handle);
    }

    public void setText(String text) {
        try (Arena arena = Arena.ofConfined()) {
            int status = NativeLibrary.callInt(M_SET_TEXT, handle(),
                NativeLibrary.utf8OrNull(arena, text));
            NativeCall.check(status);
        }
    }
}
```

The six core classes (`Control`, `Box`, `HBox`, `VBox`, `Label`, `Button`) are **generated
end-to-end**: Java has no partial classes, so the generator emits the members DuiSharp
hand-writes as fixed templates (see `docs/PORTING.md`). Everything besides those members
is generated as usual.

### Method body rules (JavaEmitter)

Every call goes through a static handle field:

```java
private static final MethodHandle M_<SYMBOL> =
    NativeLibrary.handle("<symbol>", FunctionDescriptor.of(<return>, <args>...));
```

and one of `NativeLibrary.callInt/callLong/callFloat/callDouble/callSegment/callVoid`.

| C++ side | Java argument expression |
|---|---|
| receiver | `handle()` |
| `bool` | `(b ? 1 : 0)` |
| `int`, `uint32_t` | `x` |
| `int8_t`/`uint8_t` | `(byte) x` |
| `int16_t`/`uint16_t` | `(short) x` |
| `int64_t`/`uint64_t`/`size_t` | `x` |
| `float`/`double` | `x` |
| `const char*` | `NativeLibrary.utf8OrNull(arena, s)` |
| enum | `x.value` |
| struct by value | `NativeAbi.write<Name>(arena, x)` |
| `UiFont` | `NativeAbi.writeFont(arena, x)` |
| `Control` | `x == null ? 0L : x.handle()`, `x == null ? 0 : x.kind()` |
| out scalar | `arena.allocate(JAVA_INT/JAVA_LONG/...)` |
| out string (`char**`) | `arena.allocate(ADDRESS)` then `NativeCall.takeString(holder.get(ADDRESS, 0))` |
| out struct | `arena.allocate(NativeAbi.SIZE_...)`/`NativeAbi.layout(...)` then `NativeAbi.read...(holder)` |
| result out (`out_result`) | as above |
| vector result (`out_items`,`out_count`) | `arena.allocate(ADDRESS)`, `arena.allocate(JAVA_INT)`; then read `count` elements and `NativeCall.free(items)` |

Return values:

| C++ result | Java expression |
|---|---|
| `void` | nothing |
| `bool` (`int32_t` 0/1) | `status == OK && result != 0` |
| int/uint/float/double | `result` |
| enum | `<Enum>.fromValue(result)` |
| struct | `NativeAbi.read<Name>(returnedSegment)` (UiFont: `NativeAbi.readFont(...)`) |
| `char*` | `NativeCall.takeString(pointer)` (null → `null`; use `takeStringOrEmpty` when the C# API did) |
| control handle | `DuiRuntime.wrapControl(result)` |
| `std::vector<T>` | `T[]` from `(items, count)` |

Out-parameters become a nested `public record <MethodNameCamel>Result(...)` on the class:
primary result first (named `result`, absent for `void`), then out parameters in
declaration order by their Java names. Example:
`public record GetBorderRoundResult(boolean result, float fRoundWidth, float fRoundHeight)`.
Methods with no out parameters return their result directly.

### Generated events

```java
private Map<DuiEventHandler, Long> selectHandlers;

public void addSelectHandler(DuiEventHandler handler) {
    if (handler == null) return;
    if (selectHandlers == null) selectHandlers = new LinkedHashMap<>();
    if (selectHandlers.containsKey(handler)) return;
    long callbackId = DuiRuntime.addEventCallback(handler);
    try {
        NativeCall.check(NativeLibrary.callInt(M_SELECT, handle(), callbackId));
    } catch (RuntimeException e) {
        DuiRuntime.removeEventCallback(callbackId);
        throw e;
    }
    selectHandlers.put(handler, callbackId);
}

public void removeSelectHandler(DuiEventHandler handler) {
    if (selectHandlers == null) return;
    Long callbackId = selectHandlers.remove(handler);
    if (callbackId == null) return;
    NativeMethods.controlDetachEvent(handle(), callbackId);
    DuiRuntime.removeEventCallback(callbackId);
}
```

The attach symbol is `dui_java_<class_snake>_attach_<event_snake>`.

## Generator (tools/duijavagen)

Port of `../DuiSharp/tools/DuiSharpGen` (same parser, hierarchy, classification and member
resolution). `CppEmitter` produces the same C++ shims under `native/gen/<platform>/` with
the `dui_java` prefix; the Java emitter produces the files above. CLI:

```
java -cp <classes> duijavagen.Main --dui-src <dui> --out <repo> [--platform <p>] [--all] [--check] [--dump]
```

`--check` is the drift test: regenerate in memory and list stale files without writing.

## Verification rules

* generated C++ must be byte-identical (after `--all`) to the checked-in
  `native/gen/<platform>/` files, which started as DuiSharp's output with the prefix
  renamed — any difference is a generator-port bug;
* `--dump` must report the same counts as DuiSharp (113 factory classes, 33 control /
  36 window / 190 class-specific events, 156 EventType values) for the same dui revision;
* a wrong argument is an exception, never a crash: generated code checks every status;
* all GUI work runs on the process main thread: macOS needs `-XstartOnFirstThread`.
