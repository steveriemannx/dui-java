package duijava;

import java.util.ArrayList;
import java.util.List;

/**
 * The ordered list of GUI scenarios. Keeping the list explicit (rather than reflecting
 * over the class path) makes the ctest output stable and lets a failure be re-run by name
 * with {@code --filter}.
 *
 * <p>The scenario names are identical to the C# harness's, because they are the
 * compatibility contract between the two implementations.
 */
final class ScenarioCatalog {
    private ScenarioCatalog() {
    }

    static List<Scenario> all() {
        List<Scenario> scenarios = new ArrayList<>();
        ScenariosCore.register(scenarios);
        ScenariosControl.register(scenarios);
        ScenariosEvent.register(scenarios);
        ScenariosGeneratedApi.register(scenarios);
        ScenariosTimer.register(scenarios);
        ScenariosLayout.register(scenarios);
        ScenariosImage.register(scenarios);
        ScenariosUtil.register(scenarios);
        ScenariosXml.register(scenarios);
        ScenariosConformance.register(scenarios);
        return List.copyOf(scenarios);
    }
}
