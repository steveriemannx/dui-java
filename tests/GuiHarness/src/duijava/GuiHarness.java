package duijava;

import java.util.ArrayList;
import java.util.List;

/**
 * The GUI half of the Java test suite.
 *
 * <p>dui owns a message loop and, on macOS, insists that {@code startup()}, window
 * creation and the loop all happen on the process's main thread. A general-purpose test
 * runner runs test cases on worker threads, so the GUI scenarios live here instead: one
 * process, one {@code startup}/{@code shutdown} pair, scenarios executed in order on the
 * thread {@code main} runs on.
 *
 * <p>The output is line-oriented so both a human and ctest can read it:
 * <pre>
 *   PASS name (12 ms)
 *   FAIL name: expected X, got Y
 *   SKIP name: reason
 *   SUMMARY pass=12 fail=0 skip=1
 * </pre>
 *
 * <p>Exit codes: 0 all scenarios passed (skips allowed), 1 a scenario failed, 2 a usage
 * error, 42 a scenario hung and had to be killed.
 */
public final class GuiHarness {
    private GuiHarness() {
    }

    public static void main(String[] args) {
        String filter = option(args, "--filter");
        boolean verbose = hasArgument(args, "--verbose");
        List<Scenario> scenarios = ScenarioCatalog.all();

        if (hasArgument(args, "--list")) {
            for (Scenario scenario : scenarios) {
                System.out.println(scenario.name());
            }
            return;
        }

        if (filter != null) {
            String needle = filter.toLowerCase();
            List<Scenario> matching = new ArrayList<>();
            for (Scenario scenario : scenarios) {
                if (scenario.name().toLowerCase().contains(needle)) {
                    matching.add(scenario);
                }
            }
            if (matching.isEmpty()) {
                System.err.println("GuiHarness: no scenario name contains '" + filter + "'");
                System.exit(2);
                return;
            }
            scenarios = matching;
        }

        System.exit(Harness.runAll(scenarios, verbose));
    }

    private static boolean hasArgument(String[] args, String expected) {
        for (String argument : args) {
            if (expected.equals(argument)) {
                return true;
            }
        }
        return false;
    }

    private static String option(String[] args, String name) {
        for (int index = 0; index < args.length; index++) {
            if (name.equals(args[index]) && index + 1 < args.length) {
                return args[index + 1];
            }
        }
        return null;
    }
}
