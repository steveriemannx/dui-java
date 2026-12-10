package duijava;

import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;

/**
 * Status translation and owned-memory rules for the native shim.
 *
 * <p>Every native call that can fail returns an {@code int32_t} status; {@link #check} is
 * the one place that turns a status into a Java exception, so the rule "a wrong call
 * raises, it never crashes" is enforced consistently.
 */
public final class NativeCall {
    private NativeCall() {
    }

    private static final MethodHandle LAST_ERROR = NativeLibrary.handle(
            "dui_java_last_error", FunctionDescriptor.of(ValueLayout.ADDRESS));
    private static final MethodHandle FREE = NativeLibrary.handle(
            "dui_java_free", FunctionDescriptor.ofVoid(ValueLayout.ADDRESS));

    /** Throw unless the native call succeeded. */
    public static void check(int status) {
        if (status != NativeAbi.OK) {
            throw createException(status);
        }
    }

    /** Read the calling thread's last error message. */
    public static String lastError() {
        MemorySegment pointer = NativeLibrary.callSegment(LAST_ERROR);
        if (NativeLibrary.isNull(pointer)) {
            return "unknown native error";
        }
        try {
            String message = NativeLibrary.utf8(pointer);
            return message == null ? "" : message;
        } finally {
            NativeLibrary.callVoid(FREE, pointer);
        }
    }

    /** Take ownership of a string the shim allocated with malloc, or null for a null pointer. */
    public static String takeString(MemorySegment pointer) {
        if (NativeLibrary.isNull(pointer)) {
            return null;
        }
        try {
            return NativeLibrary.utf8(pointer);
        } finally {
            NativeLibrary.callVoid(FREE, pointer);
        }
    }

    /** Take ownership of a string the shim allocated, treating null as empty. */
    public static String takeStringOrEmpty(MemorySegment pointer) {
        String value = takeString(pointer);
        return value == null ? "" : value;
    }

    /**
     * Take ownership of a UTF-8 string array the shim allocated ({@code char** plus count}).
     *
     * <p>Both the individual strings and the array itself were allocated on the shim side
     * and are released with the shim's single array-free export.
     */
    public static String[] takeStringArray(MemorySegment array, int count) {
        if (NativeLibrary.isNull(array) || count <= 0) {
            if (!NativeLibrary.isNull(array)) {
                NativeMethods.freeStringArray(array, 0);
            }
            return new String[0];
        }
        try {
            MemorySegment elements = array.reinterpret((long) count * ValueLayout.ADDRESS.byteSize());
            String[] result = new String[count];
            for (int index = 0; index < count; index++) {
                MemorySegment element = elements.get(ValueLayout.ADDRESS, (long) index * ValueLayout.ADDRESS.byteSize());
                String value = NativeLibrary.utf8(element);
                result[index] = value == null ? "" : value;
            }
            return result;
        } finally {
            NativeMethods.freeStringArray(array, count);
        }
    }

    /** Release a block allocated by the shim. */
    public static void free(MemorySegment memory) {
        if (!NativeLibrary.isNull(memory)) {
            NativeLibrary.callVoid(FREE, memory);
        }
    }

    /** Release a block allocated by the shim, by raw address. */
    public static void free(long address) {
        if (address != 0) {
            NativeLibrary.callVoid(FREE, MemorySegment.ofAddress(address));
        }
    }

    private static RuntimeException createException(int status) {
        String message = lastError();
        return switch (status) {
            case NativeAbi.ERR_DEAD -> new DeadObjectException(message);
            case NativeAbi.ERR_ARG -> new IllegalArgumentException(message);
            case NativeAbi.ERR_STATE -> new IllegalStateException(message);
            default -> new DuiException(message);
        };
    }
}
