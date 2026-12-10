# The DuiJava C ABI

This document describes the contract between the Java library (`src/main/java/duijava`)
and the native shim (`libdui_java`). The authoritative declaration is
`native/include/dui_java/abi.h`; this explains it. The contract is the same one the sibling
DuiSharp binding designed for .NET's P/Invoke -- Java's Foreign Function & Memory API has
exactly the same requirements (a flat C surface, opaque handles, status codes) -- so the
shim's design and the reasons behind it carry over unchanged.

## Why a flat C surface

Java cannot call C++ classes either. The shim is therefore *outside* dui: it includes
dui's headers, calls its classes and exports only `extern "C"` symbols. dui is linked
statically into the shim, so the process loads one native library and Java never sees a
mangled C++ symbol. `Linker.nativeLinker()` + `SymbolLookup.libraryLookup` are the only
entry points; there is no JNI glue and no generated header.

## Handles and kinds

Every dui object is a `uint64_t` handle: the object's address, which is also the key of
the liveness table. Handles are opaque to Java and carry no ownership. dui owns every
window and control and destroys them on its own schedule, so a handle can go stale.

The liveness table (`native/src/guard.*`) records, per address, a
`std::weak_ptr<ui::WeakFlag>` taken from dui's `SupportWeakCallback` base, plus the
object's **kind**:

| Kind | Meaning |
|---|---|
| `DUI_JAVA_KIND_WINDOW` | anything in the `WindowBase` chain |
| `DUI_JAVA_KIND_CONTROL` | anything in the `Control` chain (including boxes) |
| `DUI_JAVA_KIND_LAYOUT` | a `ui::Layout` |
| `DUI_JAVA_KIND_MENU` | a `ui::Menu` / menu item |
| `DUI_JAVA_KIND_VALUE` | value-like objects that are copied, not referenced |
| `DUI_JAVA_KIND_BITMAP` | a decoded `ui::IBitmap`, held in a shim-owned box |
| `DUI_JAVA_KIND_TRAY_ICON` | a tray icon, held in a shim-owned box |

`RequireLive<T>(handle, kind)` checks both the weak flag and the kind, so a control handle
can never be reinterpreted as a window pointer (or the reverse), and a handle to a
destroyed object is reported as dead instead of being dereferenced.

## Status codes

Every function that can fail returns an `int32_t`:

| Code | Meaning | Java exception |
|---|---|---|
| `DUI_JAVA_OK` (0) | success | — |
| `DUI_JAVA_ERR_DEAD` (1) | the object has been destroyed | `DeadObjectException` |
| `DUI_JAVA_ERR_ARG` (2) | bad argument / unknown name | `IllegalArgumentException` |
| `DUI_JAVA_ERR_STATE` (3) | wrong lifecycle point or wrong thread | `IllegalStateException` |
| `DUI_JAVA_ERR_NATIVE` (4) | a C++ exception was caught | `DuiException` |

The message comes from `dui_java_last_error()`, a per-thread string the shim sets on the
failing call. `NativeCall.check` is the single place that translates a status into an
exception.

C++ exceptions must never unwind into Java: `Guarded` converts any `std::exception` into
`DUI_JAVA_ERR_NATIVE` and records the message.

## Strings

All strings are UTF-8.

* **In**: `const char*`; Java allocates it in a confined `Arena` for the duration of the
  call (`NativeLibrary.utf8OrNull`), and a Java `null` becomes `NULL`.
* **Out**: `char**`; the shim allocates a copy with `malloc` and Java releases it through
  `dui_java_free`, wrapped by `NativeCall.takeString`. It deliberately does not use
  `malloc`/`free` through FFM directly: the shim's allocator is the one that owns it.

## Value types

`UiRect`, `UiSize`, `UiPoint`, `UiMargin`, `UiPadding`, `UiFixedInt`, `UiEstInt`, `UiColor`
and `UiFont` are classes in dui, so they cannot be passed directly. They are projected as
blittable structures in `abi_types.h` and mirrored in Java by `NativeAbi`'s
`MemoryLayout` constants and `writeX`/`readX` conversions; the source file that includes
the header asserts `sizeof` for each type, and `tests/UnitTests` re-proves the agreement at
run time through `dui_java_value_size` and `dui_java_value_roundtrip`.

Two are projections rather than byte images:

* `UiEstInt` -- dui packs type and value into bit-fields; the ABI carries two int32s and
  the shim rebuilds the packed word.
* `UiFont` -- dui stores the name in an owning `UiString`; the ABI carries a borrowed UTF-8
  C string on input and a shim-allocated one on output (released with `dui_java_free`).

Enums cross as `int32_t`; Java enums carry `value`/`fromValue(int)` so the mapping is
explicit on both sides.

## Callbacks

dui's event API takes `std::function<bool(const ui::EventArgs&)>`. A Java object cannot be
stored in that object: the JVM could move or collect it, and the C++ side would then call
into released memory. The design both sibling bindings use is kept:

1. Java allocates an integer callback id and stores the `DuiEventHandler` in
   `DuiRuntime`'s table.
2. The attach call passes only that id to the shim.
3. The shim stores `MakeEventBridge(id)`, a C++ lambda that captures the id and nothing
   else.
4. When dui dispatches, the bridge projects `ui::EventArgs` into the flat
   `DuiJavaEventArgs` and calls the single event function pointer installed at load time.
5. Java looks the id up, invokes the handler and returns whether it handled the event.

The same shape serves timers and posted tasks (a second function pointer,
`DuiJavaTaskHandler`) and tray-icon messages (a third).

Java installs the three function pointers as FFM upcall stubs in `NativeBootstrap`, kept
alive in the process-wide arena. Exceptions thrown by a handler are caught in the
dispatcher, reported through `DuiRuntime.setCallbackExceptionHandler`, and the event is
reported unhandled.

## Window virtual dispatch

A Java window is a Java subclass of dui's `WindowImplBase` (via the generated/hand-written
Java chain), so dui's virtual calls have to reach Java. The shim defines
`ManagedWindowImplBase`, a C++ subclass that forwards the relevant virtuals through the
function-pointer table passed at construction (`DuiJavaWindowCallbacks`).

* **`OnInitWindow` runs the Java override first and then chains to dui's base
  unconditionally.** The base binds the caption buttons (`closebtn`/`minbtn`/`maxbtn`/...),
  which only exist once the control tree is built -- and for a pure-code window the Java
  body is what builds that tree.
* **`OnFinalMessage` is not a user-overridable virtual.** Java is told once, so it can
  release the identity token, and then dui's own teardown runs.

The Java object identity travels as a `long` token in the callback table's `user_data`
(the JVM analogue of the C# `GCHandle`); `WindowRegistry` maps it to the `WindowImplBase`.
The token cannot be installed by the Java constructor before the native window exists, so
the window is created first and `dui_java_window_set_managed_token` binds the identity
immediately afterwards, before anything can call `CreateWnd` (the first moment a virtual
is dispatched).

## Generated shims

The generator emits one function per bound method or event, about 5,000 per platform,
named `dui_java_<class>_<method>` in lower snake case (`Label::SetText` →
`dui_java_label_set_text`); overloads get a determinism-preserving numeric suffix. Each
body follows one skeleton:

```cpp
extern "C" DUI_JAVA_API int32_t dui_java_label_set_text(uint64_t self_handle, const char* text)
{
    return dui_java::Guarded([&]() -> int32_t
    {
        auto* self = dui_java::RequireLive<ui::Label>(self_handle, DUI_JAVA_KIND_CONTROL);
        self->SetText(dui_java::Utf8(text));
        return DUI_JAVA_OK;
    });
}
```

The Java side holds one `MethodHandle` per symbol (`GeneratedNative`-style static fields
are not needed: each generated class keeps its own `private static final MethodHandle`
fields), checks the status through `NativeCall.check`, and maps values through `NativeAbi`.

## Media, utilities and managers

Image decoding, `FilePath`, the clipboard, file dialogs, the tray icon, colours, language,
the open-window list, fonts/icons and DPI are not control operations and are not generated;
their declarations live in `abi_media.h` (included by `abi.h`) and their Java bindings are
hand-written (`NativeMedia`, `NativeUtils`, `NativeManagers`).

## Threading

dui is single-threaded: the UI thread is the thread that calls `dui_java_run`, and windows
and controls may only be touched from it. Unlike the Python and Ruby bindings there is no
interpreter lock to release, so callbacks simply re-enter Java on the UI thread.
`RequireUIThread` is still enforced on every entry point, because dui asserts the UI thread
in many places and, on macOS, an off-main-thread call surfaces as a deadlock rather than an
error. `dui_java_startup` additionally requires the process's real main thread: on macOS the
JVM must be started with `-XstartOnFirstThread`.

`startup` and `shutdown` are terminal: a process gets one dui application.
