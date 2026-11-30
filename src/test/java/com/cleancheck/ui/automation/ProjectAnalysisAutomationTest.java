package com.cleancheck.ui.automation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.function.Function;
import javafx.stage.Stage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** One visible JUnit case per confirmed scan result or page-level analysis check. */
@ExtendWith(JavaFxRuntimeExtension.class)
class ProjectAnalysisAutomationTest extends GuiAutomationSupport {

    private Path project;
    private Path source;
    private String originalSource;

    @BeforeEach
    void startWithTheSameJavaProjectFixture() throws Exception {
        // Purpose: prepares a small deterministic Java project and a fresh app/database for every case.
        project = Files.createDirectories(temporaryDirectory.resolve("analysis-project"));
        source = project.resolve("Sample.java");
        originalSource = "public class Sample {\n"
                + "    private static final String apiToken = \"testToken123\";\n"
                + "    public boolean same(String left, String right) {\n"
                + "        return left == \"admin\";\n"
                + "    }\n"
                + "}\n";
        Files.writeString(source, originalSource);
        launchGui(project, false);
        Function<Stage, File> picker = ignored -> project.toFile();
        setPrivateField(application, "projectFolderPicker", picker);
    }

    @Test
    @DisplayName("Project - choose a project folder from Analyze")
    void chooseProjectFolderFromAnalyzePage() throws Exception {
        // Purpose: reproduces the manual project selection step using the same visible Choose project action.
        clickButton("Analyze");
        clickButton("Choose project");
        assertTrue(hasVisibleText(project.getFileName().toString()),
                "The selected project name should be displayed in the application header.");
    }

    @Test
    @DisplayName("Analyze - page explains the scan is read-only")
    void analyzePageExplainsReadOnlyScan() throws Exception {
        // Purpose: matches the manual check that the Analyze page says a scan does not rewrite project files.
        clickButton("Analyze");
        assertTrue(hasLabelMatching(text -> text.startsWith("READ-ONLY SCAN")),
                "The Analyze page should explain that a scan is read-only.");
    }

    @Test
    @DisplayName("Analyze - scan completes and leaves source unchanged")
    void scanCompletesWithoutChangingSource() throws Exception {
        // Purpose: reproduces choosing a project, starting analysis, and confirming Analysis completed.
        runAnalysis();
        assertEquals(originalSource, Files.readString(source), "Analysis must not modify project files.");
    }

    @Test
    @DisplayName("Dashboard - shows the project quality score and fix summary")
    void dashboardShowsScoreAndFixSummary() throws Exception {
        // Purpose: verifies the Dashboard presents the score and automatic-fix summary after analysis.
        runAnalysis();
        clickButton("Dashboard");
        assertTrue(hasLabelMatching(text -> text.matches("Score \\d+ / 100")),
                "The dashboard should display the project's quality score.");
        assertTrue(hasLabelMatching(text -> text.contains("findings can be fixed automatically")),
                "The dashboard should summarize findings that support automatic fixes.");
    }

    @Test
    @DisplayName("Issues - shows the String Comparison finding")
    void issuesShowDetectedStringComparison() throws Exception {
        // Purpose: verifies the issue found in the sample project appears in the real Issues table.
        runAnalysis();
        clickButton("Issues");
        assertTrue(hasIssueInVisibleTable("String Comparison"),
                "The Issues page should show the String Comparison finding from the fixture.");
    }

    @Test
    @DisplayName("Issues - search filters findings to String Comparison")
    void issuesSearchFiltersByRuleName() throws Exception {
        // Purpose: reproduces searching for String Comparison and verifies unrelated findings are filtered out.
        runAnalysis();
        clickButton("Issues");
        enterSearchText("Search issues, files, rules...", "String Comparison");
        assertTrue(hasIssueInVisibleTable("String Comparison"),
                "The search should retain the matching String Comparison finding.");
        assertFalse(hasIssueInVisibleTable("Hardcoded Secret"),
                "The search should filter out the unrelated dummy-token finding.");
    }

    @Test
    @DisplayName("Scan Results - includes the analyzed Java file")
    void scanResultsIncludeAnalyzedFile() throws Exception {
        // Purpose: matches the manual check that the completed scan displays the analyzed project file.
        runAnalysis();
        clickButton("Scan Results");
        assertTrue(hasVisibleText("Sample.java"),
                "The Scan Results page should show output for the scanned source file.");
    }

    @Test
    @DisplayName("Security Review - opens its security summary")
    void securityReviewOpensItsSummary() throws Exception {
        // Purpose: verifies the Security Review view opens after a completed project scan.
        runAnalysis();
        clickButton("Security Review");
        assertTrue(hasVisibleText("SECURITY GRADE"),
                "The Security Review page should render its security summary.");
        assertTrue(hasVisibleText("Hardcoded Secret"),
                "The security summary should include the test fixture's dummy token finding.");
    }

    @Test
    @DisplayName("Metrics - shows the quality score section")
    void metricsShowQualityScore() throws Exception {
        // Purpose: verifies the Metrics page displays its quality score after analysis.
        runAnalysis();
        clickButton("Metrics");
        assertTrue(hasLabelMatching(text -> text.equals("QUALITY SCORE")),
                "Metrics should render the quality score section after a scan.");
    }

    @Test
    @DisplayName("Quality History - stores the first scan")
    void qualityHistoryStoresFirstScan() throws Exception {
        // Purpose: checks that the first completed analysis is recorded in the isolated project history.
        runAnalysis();
        clickButton("Quality History");
        assertTrue(hasLabelMatching(text -> text.contains("1 scan stored")),
                "The first analysis should be saved in Quality History.");
    }

    @Test
    @DisplayName("Regression - identifies the first scan as the baseline")
    void regressionIdentifiesFirstScan() throws Exception {
        // Purpose: checks the initial regression state before a previous scan exists for comparison.
        runAnalysis();
        clickButton("Regression");
        assertTrue(hasLabelMatching(text -> text.equals("First scan saved")),
                "Regression should identify the first saved scan as the starting point.");
    }

    @Test
    @DisplayName("Quality History - records a second analysis")
    void qualityHistoryRecordsSecondScan() throws Exception {
        // Purpose: confirms a repeat analysis adds a second saved entry, as in the manual history check.
        runAnalysis();
        runAnalysis();
        clickButton("Quality History");
        assertTrue(hasLabelMatching(text -> text.contains("2 scans stored")),
                "A second analysis should be added to the project history.");
    }

    @Test
    @DisplayName("Regression - unchanged project reports no change")
    void regressionReportsNoChangeForUnchangedProject() throws Exception {
        // Purpose: confirms repeated scans of unchanged source produce the manually observed stable result.
        runAnalysis();
        runAnalysis();
        clickButton("Regression");
        assertTrue(hasLabelMatching(text -> text.equals("No change since the previous scan")),
                "Repeated analysis of unchanged source should produce a stable comparison.");
    }

    @Test
    @DisplayName("Rules - catalogue contains the detected String Comparison rule")
    void rulesCatalogueContainsDetectedRule() throws Exception {
        // Purpose: links an observed scan finding to its educational entry in the Rules catalogue.
        runAnalysis();
        clickButton("Rules");
        assertTrue(hasVisibleText("String Comparison"),
                "The Rules catalogue should include the rule found in the sample project.");
    }

    @Test
    @DisplayName("Fix Verification - explains backup, apply, and undo")
    void fixVerificationExplainsSafeFixWorkflow() throws Exception {
        // Purpose: matches the manual check that the Fix Verification page explains reversible fixes.
        clickButton("Fix Verification");
        assertTrue(hasVisibleText("Every fix has an undo button"),
                "The Fix Verification page should explain the safe-fix workflow.");
    }

    @Test
    @DisplayName("About - displays the offline Java quality coaching overview")
    void aboutDisplaysProductOverview() throws Exception {
        // Purpose: verifies the About page states the product's offline Java coaching purpose.
        clickButton("About");
        assertTrue(hasVisibleText("Offline Java quality coaching"),
                "The About page should show the application overview.");
    }

    private void runAnalysis() throws Exception {
        clickButton("Analyze");
        clickButton("Choose project");
        clickButton("Analyze");
        clickButton("Start Analysis");
        waitForLabelText("Analysis completed", Duration.ofSeconds(45));
    }
}
