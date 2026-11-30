package com.cleancheck.ui.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cleancheck.fix.FixEngine;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.stream.Stream;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** Reports applying a verified fix and restoring it through rollback as separate user-visible cases. */
@ExtendWith(JavaFxRuntimeExtension.class)
class VerifiedFixAutomationTest extends GuiAutomationSupport {

    private Path project;
    private Path source;
    private String originalSource;

    @BeforeEach
    void prepareFixableIssue() throws Exception {
        // Purpose: creates exactly one supported String Comparison finding in a disposable project.
        project = Files.createDirectories(temporaryDirectory.resolve("fix-rollback-project"));
        source = project.resolve("Sample.java");
        originalSource = "public class Sample {\n"
                + "    public boolean same(String role) { return role == \"admin\"; }\n"
                + "    // unrelated sentinel must survive the targeted fix\n"
                + "    public String label() { return \"keep\"; }\n"
                + "}\n";
        Files.writeString(source, originalSource);
        assertTrue(new FixEngine().canFix(source, "String Comparison", 2),
                "The fixture must contain a supported String Comparison fix.");
        launchGui(project);
    }

    @Test
    @DisplayName("[TC-032] Supported fix creates a backup before changing source")
    void supportedFixCreatesBackupBeforeChangingSource() throws Exception {
        analyzeAndOpenIssue();
        applySelectedFix();
        waitForButtonEnabled("Rollback Last Fix", Duration.ofSeconds(45));

        Path backupRoot = project.resolve(".cleancheck-backups");
        assertTrue(Files.isDirectory(backupRoot), "Applying a fix should create a project-local backup.");
        try (Stream<Path> paths = Files.walk(backupRoot)) {
            Path backup = paths.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().equals(source.getFileName().toString()))
                    .findFirst().orElse(null);
            org.junit.jupiter.api.Assertions.assertNotNull(backup, "The original source backup should exist.");
            assertEquals(originalSource, Files.readString(backup),
                    "The backup must preserve the pre-fix source contents.");
        }
    }

    @Test
    @DisplayName("[TC-033] Targeted fix changes only the intended code")
    void targetedFixPreservesUnrelatedSource() throws Exception {
        analyzeAndOpenIssue();
        applySelectedFix();

        String expectedFixedSource = originalSource.replace(
                "role == \"admin\"", "\"admin\".equals(role)");
        assertEquals(expectedFixedSource, Files.readString(source),
                "The fix should change only the reported comparison and preserve unrelated source.");
    }

    @Test
    @DisplayName("[TC-034] Re-analysis removes the target issue and the fixed source compiles")
    void reanalysisRemovesIssueAndFixedSourceCompiles() throws Exception {
        analyzeAndOpenIssue();
        applySelectedFix();
        waitForButtonEnabled("Rollback Last Fix", Duration.ofSeconds(45));

        assertEquals(false, hasOpenIssueInVisibleTable("String Comparison"),
                "The target issue should be absent from the open findings after re-analysis.");
        Path classes = Files.createDirectories(temporaryDirectory.resolve("compiled-classes"));
        var compiler = ToolProvider.getSystemJavaCompiler();
        org.junit.jupiter.api.Assertions.assertNotNull(compiler, "The test runtime must provide a Java compiler.");
        int compileResult = compiler.run(null, null, null, "-d", classes.toString(), source.toString());
        assertEquals(0, compileResult, "The verified fix should leave the fixture compilable.");
    }

    @Test
    @DisplayName("[TC-036] Rollback restores the original source and reopens the finding")
    void rollsBackFixAndRestoresOriginalSource() throws Exception {
        // Purpose: verifies Rollback Last Fix returns the exact original file after the applied fix.
        analyzeAndOpenIssue();
        applySelectedFix();
        assertTrue(Files.readString(source).contains("\"admin\".equals(role)"),
                "The setup must first apply the verified fix before rollback is tested.");

        // The rollback control stays disabled while the post-fix analysis is running.
        waitForButtonEnabled("Rollback Last Fix", Duration.ofSeconds(45));
        clickButton("Rollback Last Fix");
        waitForSourceEquals(source, originalSource, Duration.ofSeconds(45));
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        waitForOpenIssue("String Comparison", true, Duration.ofSeconds(10));
        assertEquals(originalSource, Files.readString(source),
                "Rollback should restore the source file byte-for-byte as text.");
    }

    private void analyzeAndOpenIssue() throws Exception {
        clickButton("Analyze");
        clickButton("Start Analysis");
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
        clickButton("Issues");
        enterSearchText("Search issues, files, rules...", "String Comparison");
        selectIssueByRule("String Comparison");
        waitForButtonEnabled("Apply safe fix", Duration.ofSeconds(10));
    }

    private void applySelectedFix() throws Exception {
        clickButtonAndAcceptConfirmation("Apply safe fix");
        waitForSourceChange(source, originalSource, Duration.ofSeconds(45));
        waitForOpenIssue("String Comparison", false, Duration.ofSeconds(45));
        assertTrue(Files.readString(source).contains("\"admin\".equals(role)"),
                "The applied fix should use value equality in the source file.");
    }

    private void waitForOpenIssue(String rule, boolean expectedOpen, Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            if (hasOpenIssueInVisibleTable(rule) == expectedOpen) {
                return;
            }
            Thread.sleep(100);
        }
        assertEquals(expectedOpen, hasOpenIssueInVisibleTable(rule),
                "The issue status should reflect the applied fix or rollback.");
    }
}
