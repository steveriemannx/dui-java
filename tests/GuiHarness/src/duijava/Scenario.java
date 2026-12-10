package duijava;

/**
 * One named GUI scenario. The body runs on the main (UI) thread, and its name is the
 * compatibility contract with the C# harness: ctest output and {@code --filter} both use
 * it, so it must not be renamed on a whim.
 */
record Scenario(String name, Runnable body) {
}

/**
 * A failure that a scenario reported through {@link Check}. Distinguishable from an
 * unexpected exception so the harness can print an assertion message without a stack
 * trace.
 */
final class ScenarioAssertionException extends RuntimeException {
    ScenarioAssertionException(String message) {
        super(message);
    }
}

/**
 * A scenario that cannot run in this build (a generated binding that has not landed yet, a
 * platform feature dui refuses, ...). Reported as {@code SKIP} with the reason, and counted
 * separately from failures so the suite can be green before every binding exists.
 */
final class ScenarioSkippedException extends RuntimeException {
    ScenarioSkippedException(String reason) {
        super(reason);
    }
}
