package duijava;

/**
 * A path on disk, normalised the way dui normalises it.
 *
 * <p>This is a value-like type rather than a wrapper: dui's {@code FilePath} owns no
 * external resource, and its interesting behaviour is the normalisation and the queries,
 * which the shim performs on demand. Equality therefore compares the normalised form,
 * matching dui's own {@code operator==}.
 *
 * <p>None of these calls touch dui state, so a {@code FilePath} may be used from any
 * thread.
 */
public final class FilePath {

    /** Flags reported by {@code dui_java_filepath_flags}; kept in sync with the ABI. */
    private static final int FLAG_EMPTY = 1 << 0;
    private static final int FLAG_RELATIVE = 1 << 1;
    private static final int FLAG_ABSOLUTE = 1 << 2;
    private static final int FLAG_EXISTS_PATH = 1 << 3;
    private static final int FLAG_EXISTS_FILE = 1 << 4;
    private static final int FLAG_EXISTS_DIRECTORY = 1 << 5;

    private final String raw;
    private String normalized;

    /** Create a path. The string is normalised lazily, when first observed. */
    public FilePath(String path) {
        if (path == null) {
            throw new NullPointerException("path");
        }
        this.raw = path;
    }

    /** An empty path. */
    public FilePath() {
        this("");
    }

    /** A path from a string, for call sites that would otherwise need a constructor. */
    public static FilePath of(String path) {
        return new FilePath(path);
    }

    /** The path exactly as it was given. */
    public String raw() {
        return raw;
    }

    /** Whether the path is empty. */
    public boolean isEmpty() {
        return (queryFlags() & FLAG_EMPTY) != 0;
    }

    /** Whether the path is relative. */
    public boolean isRelativePath() {
        return (queryFlags() & FLAG_RELATIVE) != 0;
    }

    /** Whether the path is absolute. */
    public boolean isAbsolutePath() {
        return (queryFlags() & FLAG_ABSOLUTE) != 0;
    }

    /** Whether anything exists at the path. */
    public boolean exists() {
        return (queryFlags() & FLAG_EXISTS_PATH) != 0;
    }

    /** Whether a regular file exists at the path. */
    public boolean isFile() {
        return (queryFlags() & FLAG_EXISTS_FILE) != 0;
    }

    /** Whether a directory exists at the path. */
    public boolean isDirectory() {
        return (queryFlags() & FLAG_EXISTS_DIRECTORY) != 0;
    }

    /** The file name, including its extension. */
    public String fileName() {
        return NativeUtils.filepathFileName(raw);
    }

    /** The file extension, including the leading dot. */
    public String fileExtension() {
        return NativeUtils.filepathFileExtension(raw);
    }

    /** The parent directory, normalised; empty for a path with no parent. */
    public FilePath parentPath() {
        return new FilePath(NativeUtils.filepathParentPath(raw));
    }

    /** This path made absolute against the process's working directory. */
    public FilePath absolute() {
        return new FilePath(NativeUtils.filepathAbsolute(raw));
    }

    /**
     * Join two paths with dui's own joiner. Either side may be empty; the result is
     * normalised, so {@code combine("a", "b/c")} and {@code combine("a/b", "c")} agree.
     */
    public static FilePath combine(FilePath left, FilePath right) {
        if (left == null) {
            throw new NullPointerException("left");
        }
        if (right == null) {
            throw new NullPointerException("right");
        }
        return new FilePath(NativeUtils.filepathJoin(left.raw, right.raw));
    }

    /**
     * Create this directory and every missing parent.
     *
     * @return whether the directory exists afterwards.
     */
    public boolean createDirectories() {
        return NativeUtils.filepathCreateDirectories(raw);
    }

    /** The path in dui's normalised form. */
    @Override
    public String toString() {
        String result = normalized;
        if (result == null) {
            result = NativeUtils.filepathToString(raw);
            normalized = result;
        }
        return result;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof FilePath path && toString().equals(path.toString());
    }

    @Override
    public int hashCode() {
        return toString().hashCode();
    }

    private int queryFlags() {
        return NativeUtils.filepathFlags(raw);
    }
}
