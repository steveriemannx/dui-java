# duijavagen

The binding generator for DuiJava. It reads a checkout of the [dui] C++ library and writes

* `native/gen/<platform>/*.cpp`, `generated_controls.inc`, `generated_helpers.h` -- the
  generated half of the C ABI shim (`extern "C"` functions that call into dui);
* `src/main/java/duijava/generated/<platform>/*.java` -- the control wrappers, their
  events, the `MethodHandle` declarations, the `EventType` enum and the dynamic-wrapper
  registration.

The output is checked in. A stale copy would expose the wrong classes, so `--check` is
meant for CI: it byte-compares what would be generated against what is on disk and exits
non-zero on drift.

This is a Java port of `DuiSharpGen` in the sibling project `DuiSharp`, which is itself a
C# port of the Ruby generator in `ruby_dui` (`tools/dui_parse.rb` +
`tools/gen_bindings.rb`), which is a port of `pydui`'s Python one. The parsing rules are
the same; the emitters differ because the ABI is a flat C surface rather than
Rice/pybind11, and because the managed side is Java rather than C#.

## Usage

```sh
J=/path/to/jdk-22+          # e.g. /opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home
$J/bin/javac --release 22 -d build/tools/duijavagen $(find tools/duijavagen/src -name '*.java')

# one platform (writes native/gen/macos and src/main/java/duijava/generated/macos)
$J/bin/java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --platform macos

# every platform, then verify nothing drifted
$J/bin/java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --all
$J/bin/java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --all --check

# what the parser found: classes, methods, events, base choices, skip reasons
$J/bin/java -cp build/tools/duijavagen duijavagen.Main --dui-src ../dui --out . --dump --all
```

`--out` is the repository root, because that is where `CMakeLists.txt` (native) and the
Java source tree (managed) look for the generated directories. The helper detection reads
`<out>/native/include/dui_java`, so a scratch `--out` needs the repository's `native/`
directory to be present for a byte-identical result.

## Control classes and bases

The Java hierarchy is *not* a mirror of dui's C++ hierarchy; it is flat over the
hand-written base classes:

* the six classes the managed core owns -- `Control`, `Box`, `HBox`, `VBox`, `Label`,
  `Button` -- are **generated end-to-end**, because Java has no partial classes: their
  hand-written members are a fixed template inside the Java emitter (the same set DuiSharp
  hand-writes as `partial` members), and everything dui declares is generated as usual;
* every other factory class is a full wrapper deriving from `Box` when its C++ ancestry
  reaches `ui::Box`, and from `Control` otherwise.

dui's controls are CRTP templates, so "which members does a class have" means aggregating
the declarations of the factory class's template body and every template/interface
ancestor up to the managed base, nearest declaration first (C++ name hiding). A generated
class therefore exposes, for example, the text API that `LabelTemplate` and `LabelOwner`
give it even though those are not managed types of their own.

The base decision is recorded by `--dump`; the generated C++ also emits
`static_assert(std::is_base_of_v<ui::Box, ui::X>)` for every Box-derived class, so a
misclassification is a compile error rather than a silently missing API.

## Types across the ABI

| dui C++ type | C ABI | Java |
| --- | --- | --- |
| scalar (`bool`, `int32_t`, ...) | matching fixed-width scalar | matching scalar (`uint32_t` -> `int`) |
| `std::string` in | `const char*` (UTF-8) | `String` (arena-allocated for the call) |
| `std::string` out | `char**`, shim `malloc`, released by `dui_java_free` | `String`, via `NativeCall.takeString` |
| `std::vector<T>` out | `T**` + `int32_t*` count, released by `dui_java_free` | `T[]` |
| enum | `int32_t` | Java enum with `value`/`fromValue(int)` |
| value class (`UiRect`, ...) | `DuiJavaUiXxx` struct, converted by `NativeAbi` | `UiRect`, ... |
| `UiFont` | `DuiJavaUiFont*` (the name is a UTF-8 `char*`) | `UiFont`, via `NativeAbi` |
| control pointer | `uint64_t` handle + `int32_t` kind | `Control` |
| non-const reference | `T*` out-parameter | a nested `<Method>Result` record |
| `ui::Control*` return | `uint64_t*` handle | `Control` |

Signatures that use a type with no converter (rendering interfaces, Windows-only types,
layouts and menus -- which the hand-written managed layer owns) are skipped, and every
skip is counted in `--dump` with a reason.

## Events

Every `Attach*` binder becomes one generated `extern "C"` function
(`dui_java_<class>_attach_<event>`) plus one `add<Event>Handler`/`remove<Event>Handler`
pair on the wrapper. The wiring follows the hand-written `Control` click template: the
handler lives in `DuiRuntime`'s callback table keyed by an integer id, the shim installs a
C++ lambda that captures only that id, and detaching goes through the hand-written
`dui_java_control_detach_event`. Window events are *not* generated: the window hierarchy
and its 36 events are hand-written in the Java layer.

## Determinism

The output depends only on the dui checkout: files are written in sorted order, classes
stay in factory order, every list is ordered, and nothing embeds a timestamp. `--check`
relies on that byte-for-byte comparability. The C++ half is a byte-for-byte reproduction
of DuiSharp's own output (modulo the `dui_java` prefix and the notice), which is how the
parser port was verified.

[dui]: https://github.com/rhett-lee/dui
