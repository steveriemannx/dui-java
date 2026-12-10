# DuiJava — Java bindings for dui

[dui](https://github.com/rhett-lee/dui) is a cross-platform C++ UI library rendered with
Skia. dui has three ways to describe a UI — XML, XML compiled to C++ at build time, and
plain C++. These bindings expose the third: build the control tree from Java, and attach
Java handlers as events.

DuiJava is the Java sibling of [DuiSharp](../DuiSharp) (C#), [pydui](../pydui) (pybind11)
and [ruby_dui](../ruby_dui) (Rice): same architecture, same generated control table, same
choices about liveness and callbacks. Java has no pybind11/Rice equivalent, so — like
DuiSharp — the binding layer itself is a designed C ABI consumed with the Foreign Function
&amp; Memory API (FFM). The native shim carries no language runtime; Java 22+ is required.

```java
import duijava.Button;
import duijava.DuiRuntime;
import duijava.Label;
import duijava.VBox;
import duijava.WindowImplBase;

public final class Hello {
    public static void main(String[] args) {
        DuiRuntime.runWindow(MainForm::new, "Hello, DuiJava");
    }

    static final class MainForm extends WindowImplBase {
        private Label label;

        @Override
        protected void onInitWindow() {
            setWindowSize(800, 600);
            setShowCaptionTitle(true);

            VBox root = new VBox(this, "bkcolor", "bk_wnd_darkcolor");
            label = new Label(this, "name", "hello_label", "text", "Hello, dui!");
            Button button = new Button(this, "name", "hello_btn", "text", "Click Me");

            root.addItem(label);
            root.addItem(button);

            button.addClickHandler(args1 -> {
                label.setText("Hello from Java!");
                return true;
            });

            attachBox(root);
        }
    }
}
```

`DuiRuntime.runWindow` is the whole application in one call — it mirrors dui's own
`ui::RunWindow`: initialise, create the window, arrange for closing it to end the loop,
show it, pump, tear down. It also takes a builder callback instead of a class:

```java
DuiRuntime.runWindow("Hello", window -> {
    VBox root = new VBox(window);
    Label label = new Label(window, "text", "Hello, dui!");
    Button button = new Button(window, "text", "Click Me");
    button.addClickHandler(args -> { label.setText("clicked"); return true; });
    root.addItem(label);
    root.addItem(button);
    window.attachBox(root);
});
```

Spell the sequence out only when something has to happen between the steps:
`DuiRuntime.startup()` → `form.createWnd(...)` → `form.postQuitMsgWhenClosed(true)` →
`form.showWindow()` → `DuiRuntime.run()` → `DuiRuntime.shutdown()`.

The control API is generated from dui's own headers and control factory: 113 control
classes, ~5,000 methods and ~300 class-specific events, plus dui's shared control events
and 36 window events. Method names are dui's, lower-camel-cased, so the C++ documentation
and examples carry over directly:

```java
Progress progress = new Progress(root);
progress.setMinValue(0);
progress.setMaxValue(100);
progress.setValue(42.5);

CheckBox check = new CheckBox(root, "name", "options", "text", "Enable");
check.addSelectHandler(args -> { System.out.println("selected"); return true; });
check.sendEvent("select");        // drive it programmatically, no mouse needed
```

## Screenshots

Running on FreeBSD 15.1 with the PolluxOS Wayland desktop (built there with JDK 25,
`DUI_JAVA_PLATFORM=freebsd-wayland`):

![The Hello example](docs/screenshots/polluxos-hello.png)

![The Controls example](docs/screenshots/polluxos-controls.png)

## Build

Java 22 or newer is required (FFM is final from 22), plus a C++20 toolchain and CMake. dui
is consumed as an installed CMake package, not as a source subtree:

```sh
cmake --install <dui>/build --prefix .dui-prefix   # from the dui checkout, on this OS
cmake -S . -B build -DCMAKE_BUILD_TYPE=Release
cmake --build build                                # native shim, Java library, examples, tests
ctest --test-dir build --output-on-failure
```

The build finds a JDK 22+ automatically (Homebrew's `openjdk`, `JAVA_HOME`, or `java` on
PATH); set `-DDUI_JAVA_JDK=/path/to/jdk` to choose one. It writes the native shim to
`artifacts/native/` and stages dui's theme resources into `artifacts/resources/`; the Java
library finds both by walking up from the working directory, or with `DUIJAVA_NATIVE` /
`DUIJAVA_RESOURCES` overrides.

`DUI_JAVA_PLATFORM` selects the target backend (see the platform table below); on
macOS/Windows/Linux the build detects the host and compiles the checked-in generated
bindings for that platform.

**macOS needs one JVM flag.** AppKit requires the process's real main thread, and the JVM's
main thread is not it unless the launcher passes `-XstartOnFirstThread` (the flag SWT uses).
Every launcher the build generates, including ctest's, passes it, as does any command in
this document. Without it `startup()` fails with a message that says so. The other flag,
`--enable-native-access=ALL-UNNAMED`, silences FFM's restricted-method warning and is
required by future JDKs.

`ctest` runs the generator drift check (`--all --check`), the two dependency-free unit test
programs, the GUI harness (real windows on the process's main thread) and a `--smoke` run
of each example.

## How it is put together

| Concern | Where | Why it works the way it does |
|---|---|---|
| Binding layer | `native/include/dui_java/abi.h` | Java cannot bind C++ classes directly, so the shim exposes a flat C surface: one `extern "C"` function per operation, every dui object an opaque `uint64_t` handle, every failure an `int32_t` status. This is the C# (P/Invoke) design reused; Java consumes it with FFM: one `MethodHandle` per export, upcall stubs for reverse calls. |
| Liveness | `native/src/guard.*`, `src/main/java/duijava/DuiObject.java` | dui owns every window and control, so a Java wrapper can outlive its object. Every method resolves its receiver through dui's own `weak_ptr<WeakFlag>` — reading only the control block, so the check stays valid after the object is freed. A stale wrapper raises `DeadObjectException`, never crashes. The recorded object *kind* also refuses cross-type casts. |
| Events | `native/src/events.cpp`, `src/main/java/duijava/DuiRuntime.java` | A handler is never captured across the boundary: the C++ lambda captures an integer id and nothing else, the handler lives in a Java-side table, and one upcall stub dispatches. That keeps a Java object from being destroyed inside dui's message loop, and a detached handler unreachable from C++ immediately. |
| Handlers | `add<Event>Handler` / `remove<Event>Handler` | Java has no `event`, so a generated event is two methods backed by the same registry. `Control.attachEvent(name, handler)` remains the escape hatch for events without a dedicated binding. |
| Managed exceptions | `native/src/common.h`, `DuiRuntime` | An exception that escaped a handler would unwind through dui's frames, which is undefined behaviour. It is caught in the dispatcher, reported through `DuiRuntime.setCallbackExceptionHandler`, and the event is reported as unhandled. |
| Threading | `native/src/runtime.cpp` | The message loop runs on the calling thread, so callbacks re-enter Java on the UI thread with no runtime bookkeeping. Every entry point still checks the UI thread, because dui asserts it. On macOS the calling thread must be the process main thread (`-XstartOnFirstThread`). |
| Window subclassing | `native/src/window.cpp`, `src/main/java/duijava/WindowImplBase.java` | A native `WindowImplBase` subclass dispatches dui's virtuals into Java through a function-pointer table; the Java object identity travels as a `long` token in `user_data`, installed right after construction and released from dui's final message. Each upcall stub contains its own exception. |
| Generated control API | `tools/duijavagen`, `native/gen/<platform>`, `src/main/java/duijava/generated/<platform>` | The Java generator (port of DuiSharp's) reads dui's control factory and headers and emits, per platform, ~5,000 C++ shims and the Java classes/methods/events. One directory per target platform, because dui declares different members behind the backend guards. |
| Dynamic Java classes | `ControlRegistry` | `find` returns a `Control`, but the wrapper must be the dynamic class, so `Control::GetType` (the same string XML uses) selects the Java wrapper factory. `form.find("hello_btn")` is a `Button`, not a bare `Control`. |
| Value types and enums | `native/include/dui_java/abi_types.h`, `NativeAbi`, `src/main/java/duijava/Values` | `UiRect`, `UiSize`, `UiMargin`, `UiPadding`, `UiPoint`, `UiFixedInt`, `UiColor`, `UiFont` and the alignment/state/cursor enums are blittable structs mirrored on both sides, verified with `static_assert`/layout checks and a value round-trip through the shim. Java value classes expose public mutable fields and constructors; enums carry `value`/`fromValue(int)`. |
| Layouts | `native/src/bind_layout.cpp`, `Layout` | Ownership is dui's and mixed: `resetLayout` hands the previous layout back, and the caller releases it with `freeLayout`. A wrapper pointing at a freed layout raises rather than reaching into freed memory. |
| Menus | `native/src/bind_menu.cpp`, `Menu` | `Menu` is a window and `MenuItem` is a menu-owned control — neither is in dui's control factory, so they are bound by hand. |
| Image decoding | `native/src/bind_image.cpp`, `IBitmap` | `DuiRuntime`/`IBitmap.decode(path|bytes)` → `IBitmap`, whose `pixels()` gives width×height×4 bytes. Channel order is the platform's. |
| Utilities | `native/src/bind_utils.cpp`, `FilePath`/`Clipboard`/`SystemUtil` | The clipboard, `openUrl`/`showMessageBox`, the file dialogs and the tray icon. |
| Managers | `native/src/bind_managers.cpp`, `Colors`/`Language`/`Fonts`/`Icons`/`Dpi` | Named colours, language tables, the open-window list, font ids and icons, DPI awareness. |
| XML mode | `WindowImplBase.getSkinFolder/getSkinFile` | A window that overrides those two uses WindowBuilder to parse the layout; the bindings were built for code mode, and this checks that XML mode rides along. |
| Timers | `native/src/runtime.cpp`, `DuiRuntime.setTimer` | The owner is the cancellation token: dui cancels a timer whose weak flag expires. An ownerless timer needs a flag that never expires, which the shim holds. |
| Generator drift | `ctest` | The bindings are generated from another repository's source and checked in, so the generator is re-run in `--check` mode: a dui that has moved on would otherwise leave them describing classes that no longer exist. |

## Layout

```
CMakeLists.txt                 native shim + Java build + ctest
native/include/dui_java/       the C ABI contract (abi.h, abi_types.h, abi_media.h)
native/src/                    hand-written shim: liveness, events, lifecycle,
                               window trampoline, core controls, layouts, menus,
                               image, utilities, managers
native/gen/<platform>/         generated C++ shims + control factory table (checked in)
src/main/java/duijava/         the Java library: runtime, controls/windows base,
                               values, layouts, menus, image, utils, managers
src/main/java/duijava/generated/<platform>/   generated Java controls, methods, events
tools/duijavagen/              the Java generator: dui parser + type vocabulary + emitters
examples/Hello                 the smallest application, with a --smoke mode
examples/Controls              port of pydui/dui's controls showcase (same sections)
examples/HelloXml              XML layout mode
tests/UnitTests                dependency-free unit tests: value types/ABI layout,
                               enums, API surface, argument/lifecycle guards
tests/GuiHarness               every GUI scenario on the process main thread, one
                               startup/shutdown, PASS/FAIL lines for ctest
docs/ABI.md                    the C ABI contract, explained
docs/PORTING.md                how this port differs from DuiSharp
docs/JAVA-API.md               the internal contract every part of the port is written against
tests/README.md                how the two test layers work and why they are split
```

## Platforms

The generated bindings support the six dui backends, each in its own directory:

| Platform | dui backend | `DUI_JAVA_PLATFORM` |
|---|---|---|
| macOS (Cocoa/AppKit) | native | `macos` |
| Windows | native (Win32) | `windows` |
| Linux | X11 | `linux-x11` |
| Linux | Wayland | `linux-wayland` |
| FreeBSD | X11 | `freebsd-x11` |
| FreeBSD | Wayland | `freebsd-wayland` |

`DUI_JAVA_PLATFORM=auto` (the default) detects the host. One checkout generates all six,
because the generator reads dui's sources rather than the host's headers; the generated
output is checked in, and `ctest` verifies it has not drifted.

## Notes on dui behaviour worth knowing

- **Closing the last window with `postQuitMsgWhenClosed(true)` ends the message loop before
  the window is destroyed.** When `run()` returns, the window object may still be alive and
  its wrapper still usable; it is freed by a message processed afterwards.
- **`startup`/`shutdown` are terminal.** A process gets one dui application: `shutdown`
  releases dui's global state, and nothing works afterwards.
- **All strings are UTF-8** on every platform.
- **The backend is queryable, and the backends are not feature-equal.**
  `DuiRuntime.platform()` names the `DUI_JAVA_PLATFORM` the shim was built for. The Wayland
  backends have no clipboard write and no client-side window resize, so a window keeps the
  size the compositor gave it and no size-changed message exists.
- **A wrong argument type is an exception, never a crash.** Generated bindings check
  handles and kinds; using a wrapper whose control has been destroyed raises
  `DeadObjectException`.
- **dui has two spellings per event.** `DuiEventArgs.eventName()` is the display name
  (`"kEventClick"`), while `attachEvent`/`sendEvent`/XML accept the XML spelling (`"click"`,
  `"mouse_enter"`). Both map onto the same `EventType`.
- **A throwing handler stops the dispatch for that event.** The dispatcher catches the
  exception (it must not unwind through dui), reports it through
  `setCallbackExceptionHandler`, and tells dui the event was unhandled; the event's
  remaining handlers do not run for that dispatch. They are unchanged for the next one.
- **`postToUI` requires the message loop to be running** — call it from an event, timer or
  another posted task, not before `run()`.
- **`killTimer` on an unknown id is a no-op** (dui's timer manager cannot report
  "not found").
- **`Box.removeItem` destroys the child** with dui's default `AutoDestroyChild`; a wrapper
  for it goes dead. The generated `releaseItem` detaches without destroying.
- **`sendEvent("kEventMouseEnter")` delivers nothing.** dui routes mouse enter/leave around
  the callback list, because the hover handler fires them itself.
- **A timer's owner is its cancellation token.** `setTimer(callback, ms, repeat, owner)`
  makes dui stop the timer when that control dies.
- **A layout is owned by whoever installed it last.** `resetLayout` hands the previous
  layout back; release it with `freeLayout`.
- **`MenuItem` is not a factory class.** `createByName("MenuItem")` does not exist; a menu
  item is constructed against the menu that owns it.
- **Methods that return another control are typed `Control`.** The wrapper at runtime is the
  dynamic class (a `TreeView.getRootNode()` is a `TreeNode`), but the generated signature
  uses the base type because the dynamic wrapper is resolved at runtime; cast to the
  concrete class when you need its members.
- **Out-parameters become nested result records.** `getBorderRound()` returns a
  `GetBorderRoundResult(boolean result, float fRoundWidth, float fRoundHeight)` rather than
  taking `out` parameters (Java has none); see `docs/PORTING.md`.
- **macOS needs `-XstartOnFirstThread`** (see Build).

## Known gaps

- **CEF and WebView2 controls are not bound.** dui enables them as optional features, and
  they are not part of dui's control factory, so the generator never sees them.
- **The property grid's rows and the list control's sub-objects are not registered.**
  dui builds those itself and hands one back from an `Add*`/`Get*` call; they are not
  entries in its control factory, so the generator does not see them.
- **Container-typed parameters are skipped by the generator.** A method taking
  `std::vector<T>` by reference is not bound (returns of that type are bound as arrays);
  `--dump` lists every skipped signature with its reason.
- **Protected and private declarations are not bound.**
- **The tray icon is a stub on macOS** (dui's own `TrayIcon_MacOS.cpp` returns false): the
  handle lifecycle works, but no status-bar icon appears.

## License

MIT. See [LICENSE](LICENSE).
