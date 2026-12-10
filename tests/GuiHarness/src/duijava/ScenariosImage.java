package duijava;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Image decoding: a real png from dui's staged theme resources is decoded by path and by
 * bytes, and the dimensions and pixel buffer are checked against each other.
 */
final class ScenariosImage {
    private ScenariosImage() {
    }

    static void register(List<Scenario> scenarios) {
        scenarios.add(new Scenario("image.decode_by_path", ScenariosImage::decodeByPath));
        scenarios.add(new Scenario("image.decode_by_bytes_matches_path",
                ScenariosImage::decodeByBytesMatchesPath));
        scenarios.add(new Scenario("image.clone_and_dispose", ScenariosImage::cloneAndDispose));
        scenarios.add(new Scenario("image.bad_input_is_rejected",
                ScenariosImage::badInputIsRejected));
    }

    /** A png that ships with dui's theme resources; any would do. */
    private static String sampleImage() {
        Path preferred = Win.resourceFile("themes/windows11/chat/logo.png");
        if (Files.exists(preferred)) {
            return preferred.toAbsolutePath().toString();
        }

        Path resources = Win.resourcesDir();
        Skip.unless(Files.isDirectory(resources),
                "dui's staged resources are not next to the harness (build the CMake resource target)");
        Path png;
        try (Stream<Path> files = Files.walk(resources)) {
            Optional<Path> found = files
                    .filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith(".png"))
                    .min(Comparator.comparingInt(path -> path.toString().length()));
            png = found.orElse(null);
        } catch (IOException error) {
            png = null;
        }
        Skip.unless(png != null, "dui's staged resources contain no png");
        return png.toAbsolutePath().toString();
    }

    private static void decodeByPath() {
        String path = sampleImage();
        try (IBitmap bitmap = IBitmap.decode(path)) {
            Check.alive(bitmap, "the decoded bitmap");
            Check.isTrue(bitmap.width() > 0, "bitmap.width() > 0 (got " + bitmap.width() + ")");
            Check.isTrue(bitmap.height() > 0, "bitmap.height() > 0 (got " + bitmap.height() + ")");
            UiSize size = bitmap.size();
            Check.equal(bitmap.width(), size.cx, "size.cx matches width()");
            Check.equal(bitmap.height(), size.cy, "size.cy matches height()");
        }
    }

    private static void decodeByBytesMatchesPath() {
        String path = sampleImage();
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(Path.of(path));
        } catch (IOException error) {
            throw new ScenarioSkippedException("cannot read the sample image " + path
                    + ": " + error.getMessage());
        }
        Check.isTrue(bytes.length > 8, "the sample image has content");

        try (IBitmap fromPath = IBitmap.decode(path);
             IBitmap fromBytes = IBitmap.decode(bytes)) {
            Check.equal(fromPath.width(), fromBytes.width(), "the byte-decoded width");
            Check.equal(fromPath.height(), fromBytes.height(), "the byte-decoded height");

            byte[] pixels = fromPath.pixels();
            Check.equal(fromPath.width() * fromPath.height() * 4, pixels.length,
                    "pixels() is width * height * 4 bytes");
        }
    }

    private static void cloneAndDispose() {
        String path = sampleImage();
        IBitmap bitmap = IBitmap.decode(path);
        IBitmap clone = bitmap.clone();
        try {
            Check.equal(bitmap.width(), clone.width(), "the clone's width");
            Check.equal(bitmap.height(), clone.height(), "the clone's height");
            Check.equal(bitmap.pixels().length, clone.pixels().length, "the clone's pixel length");
        } finally {
            clone.close();
            bitmap.close();
        }

        // A released bitmap wrapper is dead, like every other wrapper that outlives its dui
        // object.
        Check.dead(bitmap, "the released bitmap");
        Check.throwsException(DeadObjectException.class, () -> bitmap.width(),
                "reading the width of a released bitmap");
        // close() is idempotent.
        bitmap.close();
    }

    private static void badInputIsRejected() {
        Check.throwsException(IllegalArgumentException.class,
                () -> IBitmap.decode(new byte[0]),
                "decoding an empty byte array");
        Check.throwsException(DuiException.class,
                () -> IBitmap.decode(new byte[] {1, 2, 3, 4, 5, 6, 7, 8}),
                "decoding bytes that are not an image");
        Skip.unless(!Files.exists(Path.of("/definitely/not/a/dui/image.png")),
                "the not-an-image path unexpectedly exists");
        Check.throwsException(DuiException.class,
                () -> IBitmap.decode("/definitely/not/a/dui/image.png"),
                "decoding a path that does not exist");
    }
}
