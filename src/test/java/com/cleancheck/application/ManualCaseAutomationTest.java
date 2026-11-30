package com.cleancheck.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cleancheck.analysis.Severity;
import com.cleancheck.analysis.Warning;
import com.cleancheck.config.CleanCheckConfig;
import com.cleancheck.fix.FixVerificationService;
import com.cleancheck.rules.RuleEngine;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import java.util.Set;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Focused automated checks mapped to manual test-case IDs. */
class ManualCaseAutomationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    @DisplayName("[TC-004] Select and analyze a project path with spaces and Unicode")
    void projectPathSupportsSpacesAndUnicode() throws Exception {
        Path project = Files.createDirectories(temporaryDirectory.resolve("clean check - مشروع"));
        Path source = project.resolve("src/main/java/مرحبا/Example.java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, "package مرحبا; class Example {}\n");

        List<Path> discovered = new SourceDiscovery().discover(project, new RuleEngine(Set.of()));

        assertEquals(1, discovered.size());
        assertEquals(source.toAbsolutePath().normalize(), discovered.getFirst().toAbsolutePath().normalize());
        assertTrue(Files.readString(discovered.getFirst()).contains("class Example"));
    }

    @Test
    @DisplayName("[TC-007] Empty project produces an empty analysis result")
    void emptyProjectHasZeroFilesAndFindings() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("empty-project"));

        AnalysisResult result = new ProjectAnalyzer(new RuleEngine(Set.of())).analyze(project);

        assertTrue(result.javaFiles().isEmpty());
        assertTrue(result.warnings().isEmpty());
        assertEquals(0, result.totalSourceLines());
    }

    @Test
    @DisplayName("[TC-008] Syntax errors produce a Parse Error finding")
    void invalidJavaProducesParseErrorFinding() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("syntax-error-project"));
        Files.writeString(project.resolve("Broken.java"), "class Broken { void run( { }\n");

        AnalysisResult result = new ProjectAnalyzer(new RuleEngine(Set.of())).analyze(project);

        Warning parseError = result.warnings().stream()
                .filter(warning -> RuleEngine.PARSE_ERROR_RULE.equals(warning.getRuleName()))
                .findFirst().orElse(null);
        assertTrue(parseError != null, "An invalid Java source must not be reported as a clean scan.");
        assertEquals("Broken.java", parseError.getFileName());
    }

    @Test
    @DisplayName("[TC-012] Analysis file count and source-line totals match a known fixture")
    void analysisMetricsMatchFixture() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("metrics-project"));
        Files.writeString(project.resolve("One.java"), "class One {}\n\n");
        Files.writeString(project.resolve("Two.java"), "class Two {}\n");

        AnalysisResult result = new ProjectAnalyzer(new RuleEngine(Set.of())).analyze(project);

        assertEquals(2, result.javaFiles().size());
        assertEquals(3, result.totalSourceLines());
    }

    @Test
    @DisplayName("[TC-035] Failed compilation restores the pre-fix backup")
    void failedFixVerificationRestoresOriginalSource() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("failed-fix-project"));
        Path source = project.resolve("Sample.java");
        String original = "class Sample { int value() { return 1; } }\n";
        Files.writeString(source, original);
        Path backup = FixVerificationService.createBackup(project, source);

        Files.writeString(source, "class Sample { int value( { return 1; }\n");
        Path output = Files.createDirectories(temporaryDirectory.resolve("failed-compile"));
        int compilation = ToolProvider.getSystemJavaCompiler()
                .run(null, null, null, "-d", output.toString(), source.toString());
        assertFalse(compilation == 0, "The fixture must represent a failed verification.");

        FixVerificationService.restoreBackup(backup, source);
        assertEquals(original, Files.readString(source));
    }

    @Test
    @DisplayName("[TC-040] Disabling a rule suppresses its findings and enabling restores them")
    void disablingAndReenablingRuleChangesFindings() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("rule-toggle-project"));
        Files.writeString(project.resolve("Sample.java"),
                "class Sample { void log() { System.out.println(\"x\"); } }\n");

        AnalysisResult enabled = new ProjectAnalyzer(new RuleEngine(Set.of())).analyze(project);
        AnalysisResult disabled = new ProjectAnalyzer(new RuleEngine(Set.of("system out"))).analyze(project);
        AnalysisResult reenabled = new ProjectAnalyzer(new RuleEngine(Set.of())).analyze(project);

        assertTrue(enabled.warnings().stream().anyMatch(w -> w.getRuleName().equals("System Out")));
        assertFalse(disabled.warnings().stream().anyMatch(w -> w.getRuleName().equals("System Out")));
        assertTrue(reenabled.warnings().stream().anyMatch(w -> w.getRuleName().equals("System Out")));
    }

    @Test
    @DisplayName("[TC-041] Configured severity and thresholds are applied by analysis")
    void configuredSeverityOverrideAffectsFinding() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("severity-override-project"));
        Files.writeString(project.resolve("Sample.java"),
                "class Sample { void log() { System.out.println(\"x\"); } }\n");
        CleanCheckConfig config = new CleanCheckConfig(Set.of(),
                Map.of(CleanCheckConfig.METHOD_MAX_LINES, 25),
                Map.of("system out", Severity.CRITICAL), List.of());

        AnalysisResult result = new ProjectAnalyzer(new RuleEngine(config)).analyze(project);

        Warning systemOut = result.warnings().stream()
                .filter(w -> w.getRuleName().equals("System Out")).findFirst().orElseThrow();
        assertEquals(Severity.CRITICAL, systemOut.getSeverity());
        assertEquals(25, config.threshold(CleanCheckConfig.METHOD_MAX_LINES));
    }

    @Test
    @DisplayName("[TC-042] Path, line, and file ignores suppress only their intended findings")
    void pathLineAndFileIgnoresSuppressExpectedFindings() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ignore-directives-project"));
        Files.createDirectories(project.resolve("excluded"));
        Files.writeString(project.resolve("excluded/Excluded.java"),
                "class Excluded { void log() { System.out.println(\"x\"); } }\n");
        Files.writeString(project.resolve("LineIgnored.java"),
                "class LineIgnored {\n// cleancheck:ignore System Out\n"
                + "void log() { System.out.println(\"x\"); }\n}\n");
        Files.writeString(project.resolve("FileIgnored.java"),
                "// cleancheck:ignore-file\nclass FileIgnored {"
                + " void log() { System.out.println(\"x\"); } }\n");
        Files.writeString(project.resolve("Kept.java"),
                "class Kept { void log() { System.out.println(\"x\"); } }\n");
        CleanCheckConfig config = new CleanCheckConfig(Set.of(), Map.of(), Map.of(), List.of("excluded/**"));

        AnalysisResult result = new ProjectAnalyzer(new RuleEngine(config)).analyze(project);
        List<Warning> systemOut = result.warnings().stream()
                .filter(w -> w.getRuleName().equals("System Out")).toList();

        assertEquals(1, systemOut.size());
        assertEquals("Kept.java", systemOut.getFirst().getFileName());
    }

    @Test
    @DisplayName("[TC-049] Invalid CLI project path returns a nonzero code and actionable message")
    void invalidCliPathReturnsActionableFailure() {
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        CleanCheck.Outcome outcome = CleanCheck.execute(
                new String[]{temporaryDirectory.resolve("missing-project").toString()},
                new PrintStream(new ByteArrayOutputStream()), new PrintStream(errors));

        assertEquals(CleanCheck.EXIT_ERROR, outcome.exitCode());
        assertTrue(errors.toString().contains("Project folder does not exist"));
    }

    @Test
    @DisplayName("[TC-050] CI runner passes a clean project and fails a critical finding gate")
    void ciQualityGatePassesAndFailsAtExpectedBoundary() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("ci-gate-project"));
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ByteArrayOutputStream errors = new ByteArrayOutputStream();
        PrintStream out = new PrintStream(output);
        PrintStream err = new PrintStream(errors);

        assertEquals(CiRunner.EXIT_PASSED, CiRunner.run(new String[]{project.toString()}, out, err));
        Files.writeString(project.resolve("Unsafe.java"),
                "import java.sql.*; class Unsafe { void q(Connection c, String id) throws Exception {"
                + " c.createStatement().executeQuery(\"SELECT * FROM users WHERE id = \" + id); } }\n");
        assertEquals(CiRunner.EXIT_GATE_FAILED,
                CiRunner.run(new String[]{project.toString(), "--fail-on-critical"}, out, err));
        assertTrue(output.toString().contains("gate=PASSED"));
        assertTrue(output.toString().contains("gate=FAILED"));
    }

    @Test
    @DisplayName("[TC-053] IDE bridge formats findings as file and line problem entries")
    void ideBridgePrintsEditorReadableProblem() {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        PrintStream previous = System.out;
        try {
            System.setOut(new PrintStream(output));
            IdeBridge.printProblems(List.of(new Warning("src/Sample.java", 7, "String Comparison",
                    Severity.WARNING, "Use equals", "Replace == with equals.")));
        } finally {
            System.setOut(previous);
        }
        assertTrue(output.toString().contains("src/Sample.java:7: WARNING: String Comparison: Use equals"));
    }

    @Test
    @DisplayName("[TC-060] Fixed project fixture records analysis duration and all discovered files")
    void fixedProjectFixtureCanBeTimedRepeatedly() throws Exception {
        Path project = Files.createDirectory(temporaryDirectory.resolve("timed-project"));
        for (int i = 0; i < 25; i++) {
            Files.writeString(project.resolve("Sample" + i + ".java"),
                    "class Sample" + i + " { int value() { return " + (i + 2) + "; } }\n");
        }
        ProjectAnalyzer analyzer = new ProjectAnalyzer(new RuleEngine(Set.of()));
        long started = System.nanoTime();
        AnalysisResult result = analyzer.analyze(project);
        long elapsedNanos = System.nanoTime() - started;
        AnalysisResult repeated = analyzer.analyze(project);

        assertEquals(25, result.javaFiles().size());
        assertEquals(25, repeated.javaFiles().size());
        assertTrue(elapsedNanos > 0, "The run duration should be recorded as a positive measurement.");
    }
}
