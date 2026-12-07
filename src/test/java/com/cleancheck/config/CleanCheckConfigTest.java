package com.cleancheck.config;

import com.cleancheck.analysis.Severity;
import com.cleancheck.application.CiRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    // Purpose: verifies CiRunner honors quality.gate.* properties and rejects colliding --pdf/--json outputs.
    void ciRunnerUsesGatePropertiesAndRejectsPdfCollision(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("Bad.java"), "class Bad { void m() { while(true){} } }\n");
        Files.writeString(dir.resolve("cleancheck.properties"),
                "quality.gate.minScore = 100\nquality.gate.failOnCritical = true\n");

        RuleConfig.GateConfig gate = RuleConfig.loadGateConfig(dir);
        assertEquals(100, gate.minScore());
        assertEquals(Boolean.TRUE, gate.failOnCritical());

        ByteArrayOutputStream err = new ByteArrayOutputStream();
        int collisionCode = CiRunner.run(new String[]{
                dir.toString(), "--json", dir.resolve("out.txt").toString(), "--pdf", dir.resolve("out.txt").toString()
        }, new PrintStream(new ByteArrayOutputStream()), new PrintStream(err));
        assertEquals(CiRunner.EXIT_ERROR, collisionCode);
        assertTrue(err.toString().contains("same file"));

        int gateFailCode = CiRunner.run(new String[]{dir.toString()},
                new PrintStream(new ByteArrayOutputStream()), new PrintStream(new ByteArrayOutputStream()));
        assertEquals(CiRunner.EXIT_GATE_FAILED, gateFailCode);
    }

    @Test
    void writeDefaultConfigCreatesStarterAndRespectsForceFlag(@TempDir Path dir) throws Exception {
        Path created = RuleConfig.writeDefaultConfig(dir, false);
        assertTrue(Files.isRegularFile(created));
        String content = Files.readString(created);
        assertTrue(content.contains("method.maxLines"));
        assertTrue(content.contains("quality.gate.minScore"));

        org.junit.jupiter.api.Assertions.assertThrows(java.io.IOException.class,
                () -> RuleConfig.writeDefaultConfig(dir, false));

        Files.writeString(created, "custom = 1\n");
        RuleConfig.writeDefaultConfig(dir, true);
        assertTrue(Files.readString(created).contains("method.maxParameters"));
    }
}
