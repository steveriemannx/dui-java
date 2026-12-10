# Porting notes: DuiSharp to DuiJava

DuiJava is the Java sibling of [DuiSharp](../DuiSharp) (C#), [pydui](../pydui)
(pybind11) and [ruby_dui](../ruby_dui) (Rice): same architecture, same generated control
table, same choices about liveness and callbacks. DuiSharp is the direct reference,
because Java -- like C# -- has no pybind11/Rice equivalent, so the binding layer itself
has to be designed and generated. This note records the differences, because they are the
parts a future change is most likely to get wrong.

## The binding layer

| | pydui | ruby_dui | DuiSharp | DuiJava |
|---|---|---|---|---|
| Binding library | pybind11 | Rice 4.x | none, P/Invoke over a C ABI | none, **FFM over the same C ABI** |
| Native side | C++ extension | C++ extension | `libdui_sharp` | `libdui_java` (same C ABI, same rules) |
| Toolchain | Python | Ruby | C# | Java 22+ |
| Build | CMake + setuptools | CMake + rake-compiler | CMake + MSBuild | **CMake + `javac`** |

The C ABI itself is language-neutral and is shared: `native/include/dui_java/abi.h` is
DuiSharp's `abi.h` with the prefixes renamed, and `native/src/` is the same hand-written
shim. That is not a copy-paste shortcut; it is the point of the design the sibling made
("the shim is pure C++, no language runtime"). Java consumes it with the Foreign Function
& Memory API, which is the closest Java analogue of P/Invoke:

* no JNI glue, no `System.loadLibrary` registration, no generated headers;
* every export is one `MethodHandle` built from a `FunctionDescriptor`;
* reverse calls (dui's events/window virtuals into Java) are `Linker.upcallStub`s kept
  alive in a process-wide `Arena`.

The C# side stores the `[UnmanagedCallersOnly]` function pointer once at load; Java stores
the upcall stub's `MemorySegment` the same way, in `NativeBootstrap`.

### Java 22 is required, and macOS needs one extra JVM flag

FFM is final from Java 22, so the build refuses older JDKs. Two launch details matter:

* `--enable-native-access=ALL-UNNAMED` silences (and in future releases is required by)
  the restricted-method check for FFM;
* on macOS, **`-XstartOnFirstThread` is mandatory**. AppKit requires the process's real
  main thread, and the JVM's `main` thread is not it unless the flag is passed -- the same
  trick SWT uses. Without it `dui.startup()` fails with "must be called from the main
  thread"; `DuiRuntime.startup` augments that error with the hint. Every launcher in the
  CMake build passes the flag; a user embedding the library must do the same.

## Handles, kinds and liveness

Identical to DuiSharp: a handle is the object's address, the shim records
`(weak flag, kind)` per address, and every method resolves its receiver through
`RequireLive<T>(handle, kind)`. A control handle can never be read as a window pointer, and
a stale wrapper raises `DeadObjectException` instead of crashing.

The Java wrapper is a pure handle (`DuiObject`) with `isAlive()`; there is no `Closeable`
on controls and windows, because dui owns them and destroys them itself. The few objects
the shim does own (`IBitmap`, `TrayIcon`, detached `Layout`s) are `AutoCloseable` where
DuiSharp was `IDisposable`.

## Events: add/remove handler methods

C# has `event`; Java has neither events nor delegates, so a generated event becomes two
methods on the wrapper:

```csharp
check.Select += args => { ... };      // DuiSharp
```
```java
check.addSelectHandler(args -> { ...; return true; });   // DuiJava
check.removeSelectHandler(handler);
```

The mechanism underneath is exactly DuiSharp's: the C++ lambda captures an integer id only,
the `DuiEventHandler` lives in `DuiRuntime`'s registry, and one upcall dispatcher carries
it. `Control` also keeps the escape hatch -- `attachEvent(name, handler)` /
`detachEvent(callbackId)` / `sendEvent(name)` -- so the long tail of events without a
dedicated binding is still reachable.

A throwing handler is caught at the dispatcher, reported through
`DuiRuntime.setCallbackExceptionHandler`, and the event is reported unhandled: a Java
exception must never unwind through dui's C++ frames.

## Window subclassing

pybind11/Rice use trampoline/director classes, C# dispatches through a function-pointer
table with a `GCHandle` as the managed identity. Java keeps the table and replaces the
`GCHandle` with a `long` token from a process map (`WindowRegistry`), passed as the
`user_data` `void*` of `DuiJavaWindowCallbacks`. The eight upcall stubs are created once
and shared by every window; `on_final_message` drops the token.

Two inherited rules, unchanged:

* `onInitWindow` runs the Java override first and then dui's C++ base always chains -- the
  base binds the caption buttons, which need the control tree the Java body just built.
* `onFinalMessage` is not user-overridable: the Java side is told once so it can release the
  token, then dui's teardown runs.

## Constructors, and why the six core classes are generated

DuiSharp's generated classes have two constructors (public `(parent, attributes)` and
internal `(handle)`), and its hand-written core classes are `partial` so the generator can
add members to them. Java has no partial classes, so the six core controls (`Control`,
`Box`, `HBox`, `VBox`, `Label`, `Button`) are emitted **end-to-end** by the generator: the
members DuiSharp hand-writes for them (the `Type`/`Name` accessors, click event, box item
and layout operations, label/button text) are a fixed template table in the Java emitter,
and everything dui declares is generated as usual. Everything else hand-written in Java
(the runtime, windows, layouts, menus, image, utilities, managers) is outside the generated
classes, exactly as in DuiSharp.

Consequences a reader will notice:

* `Control`/`Box` constructors are generated too, so the package-private
  `(long handle)` one the registry uses exists in every platform's output;
* the generator's skip list (`HandWrittenMembers`) still describes the same members, so
  dui declarations that would collide with the template are still skipped and reported;
* `ControlRegistry` is filled by `GeneratedRegistration.registerAll()`, called from its
  static initialiser -- Java has no `[ModuleInitializer]`.

## Dynamic Java classes

dui reports the C++ type name (`Control::GetType`) and `ControlRegistry` maps it to the
generated wrapper factory, so `window.find("hello_btn")` is a `Button`. An unknown type
falls back to the base `Control` rather than being lost.

## Value types and enums

C# mirrors dui's value classes as mutable structs with implicit conversions and tuple
syntax. Java has no structs, operator overloading or tuple conversions, so:

* `UiRect`, `UiSize`, `UiFont`, ... are plain final classes with **public mutable fields**
  in dui's member order, a full constructor, `zero()`, `equals`/`hashCode`/`toString`;
  the uniform conversions become extra constructors/`of(...)` factories;
* marshalling lives in `NativeAbi` (`writeUiRect`/`readUiRect`, `MemoryLayout` constants),
  and the unit tests verify every struct's size against the shim's own
  `dui_java_value_size` and round-trip it through `dui_java_value_roundtrip`;
* `UiFont` keeps dui's ownership rule: input names are borrowed for the call, output names
  are shim-allocated and released through `dui_java_free`;
* an enum is a Java `enum` with `public final int value` and `fromValue(int)`; it crosses
  the ABI as the `int32_t` the C++ side takes.

## Out-parameters: nested result records

C# generated bindings turn non-const reference parameters into `out` parameters. Java has
no `out`, and arrays-as-out are unidiomatic, so a method with out-parameters returns a
nested record, primary result first:

```csharp
public bool GetBorderRound(out float fRoundWidth, out float fRoundHeight);
```
```java
public record GetBorderRoundResult(boolean result, float fRoundWidth, float fRoundHeight) {}
public GetBorderRoundResult getBorderRound();
```

There are only a few dozen such methods, so the records stay readable. Methods without
out-parameters return their value directly, as in C#.

## Generator and drift check

`tools/duijavagen` is the Java port of `tools/DuiSharpGen`: same dui text parser, same
template/hierarchy resolution, same member aggregation and skip rules, same per-platform
output directories. The C++ emitter is byte-for-byte the C# one (modulo the `dui_java`
prefix and the notice), which is how the port was verified: regenerating all six platforms
had to reproduce DuiSharp's already-printed C++ exactly. The Java emitter replaces the C#
emitter.

`ctest` runs the generator with `--all --check`, so a dui that moved on cannot silently
leave stale bindings. `--dump` prints the same counters DuiSharp's does (113 factory
classes, 33 control / 36 window / 190 class-specific events, 156 `EventType` values for
the pinned dui revision).

## Tests

Same split as DuiSharp, for the same reason (dui requires the process main thread, and a
general-purpose test runner does not promise it):

* `tests/UnitTests` -- a plain `main` with a tiny assertion harness: value types and their
  ABI layout/round-trip, enums, lifecycle guards, wrapper behaviour, API surface and
  argument validation. No dui global state needed. No JUnit, deliberately: the build stays
  dependency-free and offline.
* `tests/GuiHarness` -- one process, one `startup`/`shutdown`, scenarios on the main
  thread printing `PASS/FAIL`, with a watchdog that turns a hang into exit code 42.
* every example has a `--smoke` mode: create the window, drive it programmatically
  (including `sendEvent` through dui's own dispatcher), close it from a timer, exit 0.

## Known gaps

Same as DuiSharp where the cause is the same (dui, not the managed side): CEF/WebView2
controls are not bound, property-grid rows and list-control sub-objects are not registered,
container-typed parameters are skipped by the generator, the tray icon is a stub on macOS.
Java-specific:

* Java 22+ is a hard requirement (FFM), and macOS needs `-XstartOnFirstThread`;
* generated `event` becomes `add/remove<Name>Handler`, and out-parameters become nested
  records (both documented above);
* `--release 22` is the compile target, so the library runs on 22 and newer.
