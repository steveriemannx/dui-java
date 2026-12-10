package duijava;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongFunction;

/**
 * Allocation-free factory dispatch for control wrappers.
 *
 * <p>dui reports a C++ type name for each control ({@code Control::GetType}, the same
 * string XML uses for {@code class}). {@code Window.find} and event senders wrap a handle
 * back into the right Java class through this table, so a {@code find("hello_btn")} is a
 * {@code Button}, not a bare {@code Control}.
 *
 * <p>The table is filled from two directions: the generated
 * {@code GeneratedRegistration.registerAll()} installs one factory per generated class
 * (the hand-written core classes are generated too, see {@code docs/PORTING.md}), and a
 * name outside the table falls back to the base {@link Control} rather than being lost.
 */
final class ControlRegistry {
    private ControlRegistry() {
    }

    private static final Map<String, LongFunction<Control>> FACTORIES = new LinkedHashMap<>();

    static {
        GeneratedRegistration.registerAll();
    }

    /** Install the wrapper factory for a generated control class. */
    static void register(String typeName, LongFunction<Control> factory) {
        FACTORIES.put(typeName, factory);
    }

    /** Wrap a control handle as its dynamic Java class, falling back to {@link Control}. */
    static Control wrap(long handle) {
        String typeName = NativeMethods.controlType(handle);
        LongFunction<Control> factory = FACTORIES.get(typeName);
        return factory == null ? new Control(handle) : factory.apply(handle);
    }
}
