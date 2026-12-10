package duijavagen;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * Detects which optional hand-written ABI helpers already exist.
 *
 * <p>The native side of this project is built in parallel with the generator, and a few
 * helpers are "pending": the generator must not emit a call to a symbol that does not exist
 * yet, or the generated C++ fails to link on a platform where the pending header has not
 * landed. Instead of guessing or version-locking, the generator reads the repo's own native
 * headers and emits what is actually available, reporting the rest as pending in the skip
 * report.
 */
final class NativeHelpers {
    private NativeHelpers() {
    }

    /**
     * Whether {@code dui_java_string_array_free(char**, int32_t)} exists (it is the release
     * helper for a returned {@code std::vector<std::string>}).
     */
    static boolean stringArrayFreeAvailable(Path repositoryRoot) throws IOException {
        Path include = repositoryRoot.resolve("native").resolve("include").resolve("dui_java");
        if (!Files.isDirectory(include)) {
            return false;
        }

        List<Path> headers = new ArrayList<>();
        try (Stream<Path> stream = Files.list(include)) {
            for (Path path : stream.toList()) {
                if (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".h")) {
                    headers.add(path);
                }
            }
        }

        headers.sort(Comparator.comparing(Path::toString));
        for (Path header : headers) {
            if (DuiSource.readText(header).contains("dui_java_string_array_free")) {
                return true;
            }
        }

        return false;
    }
}
