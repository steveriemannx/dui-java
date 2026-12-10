# How the two test layers work, and why they are split

dui is single-threaded in a strict sense: `startup`, window creation and the message loop
must run on the process's main thread. A general-purpose test runner does not promise that
(it schedules cases on worker threads), so the coverage is split in two, exactly as in the
sibling DuiSharp project -- for the same reason, not by convention.

## `tests/UnitTests` — no dui global state

Two dependency-free programs, each a plain `main` with a tiny PASS/FAIL runner (no JUnit,
deliberately: the build stays offline and dependency-free):

* `UnitTests` — value types and their ABI layout/round-trip through the shim, enums, the
  lifecycle guards, wrapper liveness and equality.
* `UnitTestsSurface` — reflection-based API surface (control classes, their bases,
  constructors, methods and events), argument validation, enum values, value-type helpers.

They load the native shim (for `dui_java_value_size` / `dui_java_value_roundtrip` and the
liveness table), but never call `startup`, so they can run in any order and need no main
thread. They are ctest's `java_unit_tests` and `java_unit_surface`.

## `tests/GuiHarness` — real windows on the process main thread

One console program, one `startup`/`shutdown`, 53 scenarios executed in order on the main
thread (window creation, controls, events, timers, layouts, images, utilities, XML mode,
conformance). Each scenario prints `PASS`/`FAIL`/`SKIP`, the process exit code is what
ctest checks, and a watchdog thread turns a hang into exit code 42 instead of a stuck CI
job. This is ctest's `gui_harness`.

## Examples' `--smoke` mode

Every example has a `--smoke` flag: create the window, drive the pieces programmatically
(including `sendEvent` through dui's own dispatcher), close the window from a timer and
return an exit code. These are ctest's `example_*_smoke` entries -- they are what catch a
broken message loop or a dead event bridge in the outermost application shape, which the
unit programs cannot reach.

## Generator drift

The bindings are generated from another repository's sources and checked in, so
`generated_bindings_up_to_date` re-runs the generator with `--all --check` and fails on any
difference. All of the above run through one command:

```sh
ctest --test-dir build --output-on-failure
```
