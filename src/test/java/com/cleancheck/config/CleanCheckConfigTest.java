package com.cleancheck.config;

import com.cleancheck.analysis.Severity;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CleanCheckConfigTest {
    @Test
    // Purpose: confirms default thresholds match the built-in analysis settings.
    void defaultsProvideExpectedThresholds() {
        CleanCheckConfig config = CleanCheckConfig.defaults();
        assertEquals(40, config.threshold(CleanCheckConfig.METHOD_MAX_LINES));
        assertEquals(4, config.threshold(CleanCheckConfig.METHOD_MAX_PARAMETERS));
        assertEquals(10, config.threshold(CleanCheckConfig.METHOD_MAX_COMPLEXITY));
        assertEquals(5, config.threshold(CleanCheckConfig.DUPLICATE_MIN_STATEMENTS));
    }

    @Test
    // Purpose: verifies one configured threshold overrides its default while others remain unchanged.
    void configuredThresholdOverridesDefault() {
        CleanCheckConfig config = new CleanCheckConfig(Set.of(),
                Map.of(CleanCheckConfig.METHOD_MAX_LINES, 25), Map.of(), List.of());
        assertEquals(25, config.threshold(CleanCheckConfig.METHOD_MAX_LINES));
        assertEquals(4, config.threshold(CleanCheckConfig.METHOD_MAX_PARAMETERS));
    }

    @Test
    // Purpose: verifies severity overrides match rule names without depending on letter case.
    void severityOverrideUsesNormalizedRuleName() {
        CleanCheckConfig config = new CleanCheckConfig(Set.of(), Map.of(),
                Map.of("system out", Severity.WARNING), List.of());
        assertEquals(Severity.WARNING, config.severityFor("System Out", Severity.INFO));
    }

    @Test
    // Purpose: prevents callers from changing configuration collections after construction.
    void configCollectionsAreDefensivelyCopied() {
        CleanCheckConfig config = new CleanCheckConfig(Set.of("system out"), Map.of(), Map.of(), List.of("**/gen/**"));
        assertThrows(UnsupportedOperationException.class, () -> config.disabled().add("unused import"));
        assertThrows(UnsupportedOperationException.class, () -> config.excludeGlobs().add("**/tmp/**"));
    }
}
