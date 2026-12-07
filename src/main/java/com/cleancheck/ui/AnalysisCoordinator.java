package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;

import com.cleancheck.analysis.Warning;
import com.cleancheck.application.AnalysisResult;
import com.cleancheck.application.CleanCheck;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.layout.BorderPane;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Project analysis run + issue list refresh extracted from {@link CleanCheckGUI}.
 */
final class AnalysisCoordinator {

    interface StateAccess {
        Path projectPath();
        boolean analysisRunning();
        boolean fixRunning();
        void setAnalysisRunning(boolean value);
        AnalysisResult lastAnalysis();
        void setLastAnalysis(AnalysisResult result);
    }

    interface ViewsAccess {
        Button startButton();
        IssuesWorkspace issues();
        ScanResultsPage resultsPage();
        DashboardController dashboard();
        MetricsPage metricsPage();
        SecurityReviewPage securityPage();
        RegressionPage regressionPage();
        QualityHistoryPage historyPage();
    }

    interface ShellActions {
        void setStatus(String text, String color);
        BorderPane rootPane();
        RecentProjects recentProjects();
        void clearIssueDetails();
        void updateRollbackAvailability();
        void updateHotspots();
        FixCoordinator fix();
    }

    interface Host extends StateAccess, ViewsAccess, ShellActions {
    }

    private final Host host;

    AnalysisCoordinator(Host host) {
        this.host = host;
    }

    static String firstErrorLine(String result) {
        if (result == null || result.isBlank()) {
            return null;
        }
        for (String line : result.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("ERROR:") || trimmed.startsWith("Analysis failed:")) {
                return trimmed.length() > 180 ? trimmed.substring(0, 180) + "…" : trimmed;
            }
        }
        for (String line : result.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("=") && !trimmed.startsWith("---")) {
                return trimmed.length() > 180 ? trimmed.substring(0, 180) + "…" : trimmed;
            }
        }
        return null;
    }

    void startAnalysis() {
        startAnalysis(true);
    }

    void startAnalysis(boolean verifyLastFix) {

        if (host.analysisRunning() || host.fixRunning()) {
            return;
        }

        if (host.projectPath() == null) {
            host.setStatus("Please select a project first.", WARNING);
            return;
        }

        final Path analysisRoot = host.projectPath();
        host.setAnalysisRunning(true);
        host.startButton().setDisable(true);
        host.updateRollbackAvailability();
        host.setStatus("Analysis is running...", MUTED);
        host.resultsPage().clear();
        host.issues().allIssues.clear();
        host.dashboard().clear(host.metricsPage());
        host.securityPage().clear();
        host.clearIssueDetails();

        Thread thread = new Thread(() -> {

            long startTime = System.nanoTime();

            ByteArrayOutputStream output
                    = new ByteArrayOutputStream();

            final CleanCheck.Outcome[] outcome = new CleanCheck.Outcome[1];

            PrintStream captureOut
                    = new PrintStream(
                            output,
                            true,
                            StandardCharsets.UTF_8
                    );

            try {

                /*
             * =====================================================
             * ANALYZE ONLY
             * =====================================================
             *
             * Start Analysis must NOT modify source files.
             *
             * Auto Fix is disabled here.
             *
             * A single click on an issue attempts a verified fix only when
             * a narrow, deterministic transformation exists.
             * =====================================================
                 */
                outcome[0] = CleanCheck.execute(
                        new String[]{
                            analysisRoot.toString(),
                            "--analyze-only"
                        },
                        captureOut,
                        captureOut
                );

            } catch (RuntimeException ex) {
                // Avoid Information Leak style stack dumps in UI-captured output.
                String detail = ex.getMessage();
                if (detail == null || detail.isBlank()) {
                    detail = ex.getClass().getSimpleName();
                }
                captureOut.println("Analysis failed: " + detail);

            } finally {

                captureOut.close();
            }

            double seconds
                    = (System.nanoTime() - startTime)
                    / 1_000_000_000.0;

            String result
                    = output.toString(
                            StandardCharsets.UTF_8
                    );

            AnalysisResult finished = outcome[0] == null ? null : outcome[0].analysis();
            host.setLastAnalysis(finished);
            // Heavy work stays off the UI thread: the real score and which findings are really fixable.
            final int realScore = finished == null ? -1
                    : new com.cleancheck.quality.QualityScore()
                            .calculate(finished.warnings(), finished.totalSourceLines());
            final java.util.Map<String, Boolean> fixable = computeFixable(analysisRoot, finished);

            Platform.runLater(() -> {
                try {
                    if (!analysisRoot.equals(host.projectPath())) {
                        host.setStatus("Selected project changed while analysis was running. Run the scan again.", WARNING);
                        return;
                    }

                    host.resultsPage().setText(result);
                    AnalysisResult completedAnalysis = outcome[0] == null ? null : outcome[0].analysis();
                    autoFixCache = fixable;
                    parseIssues(result, completedAnalysis);

                    host.dashboard().update(
                            result,
                            seconds,
                            host.issues().allIssues,
                            host.rootPane(),
                            completedAnalysis == null ? 0 : completedAnalysis.javaFiles().size(),
                            realScore
                    );

                    host.updateHotspots();
                    host.regressionPage().refresh();
                    host.historyPage().refresh();

                    if (!host.issues().allIssues.isEmpty()) {
                        host.issues().issuesTable.getSelectionModel().select(0);
                    }

                    // Selecting the first finding refreshes the detail panel, including its verification text.
                    // Publish the completed fix verification afterward so the result remains visible to the user.
                    if (verifyLastFix) {
                        verifyLastFixAfterAnalysis();
                    }

                    if (outcome[0] == null || outcome[0].exitCode() != 0
                            || result.contains("ANALYSIS_STATUS : FAILED")) {
                        String reason = firstErrorLine(result);
                        if (reason == null || reason.isBlank()) {
                            reason = "Review the Scan Results page for details.";
                        }
                        host.setStatus("Analysis failed: " + reason, CRITICAL);
                    } else {
                        host.setStatus("\u2714  Analysis completed", SUCCESS);
                        host.recentProjects().add(analysisRoot);
                    }
                } finally {
                    host.setAnalysisRunning(false);
                    host.startButton().setDisable(false);
                    host.updateRollbackAvailability();
                }
            });

        });

        thread.setDaemon(true);
        thread.start();
    }

    // =========================================================
    // PARSE OUTPUT
    // =========================================================
    void verifyLastFixAfterAnalysis() {
        if (host.fix().lastFixedFile() == null || host.fix().lastFixedRule() == null) return;

        boolean stillExists = false;
        for (IssueRow issue : host.issues().allIssues) {
            int currentLine = -1;
            try {
                currentLine = Integer.parseInt(issue.getLine().trim());
            } catch (NumberFormatException ignored) {
                // keep unknown line
            }

            boolean sameTarget = host.fix().lastFixedFile().equals(issue.getFile())
                    && host.fix().lastFixedRule().equalsIgnoreCase(issue.getRule())
                    && (host.fix().lastFixedLine() < 0 || currentLine < 0
                        || Math.abs(host.fix().lastFixedLine() - currentLine) <= 3);

            if (sameTarget) {
                stillExists = true;
                break;
            }
        }

        if (stillExists) {
            host.issues().verificationLabel.setText(
                    "Verification: FAILED — the target rule is still reported after re-analysis. Review the suggestion or rollback."
            );
            host.issues().verificationLabel.setStyle("-fx-text-fill: " + CRITICAL + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            host.setStatus("Fix verification failed: target issue remains.", CRITICAL);
        } else {
            host.issues().verificationLabel.setText(
                    "Verification: PASSED — the target issue is no longer reported after re-analysis. Review the issue count for regression safety."
            );
            host.issues().verificationLabel.setStyle("-fx-text-fill: " + SUCCESS + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            host.setStatus("Fix verified successfully after re-analysis.", SUCCESS);
            host.issues().rollbackFixButton.setDisable(false);
        }
    }

    private java.util.Map<String, Boolean> autoFixCache = java.util.Map.of();

    private static String fixKey(String file, String line, String rule, String message) {
        return file + "|" + line + "|" + rule + "|" + message;
    }

    /** Dry-runs every finding that has an automatic fix, so the "Auto-fix" tag is truthful. */
    private static java.util.Map<String, Boolean> computeFixable(java.nio.file.Path root, AnalysisResult analysis) {
        java.util.Map<String, Boolean> map = new java.util.HashMap<>();
        if (root == null || analysis == null) {
            return map;
        }
        com.cleancheck.fix.FixEngine engine = new com.cleancheck.fix.FixEngine();
        for (Warning w : analysis.warnings()) {
            if (!com.cleancheck.fix.FixEngine.supportsAutomaticFix(w.getRuleName(), w.getMessage())) {
                continue;
            }
            boolean can;
            try {
                java.nio.file.Path source = CodePreview.findJavaFile(root, w.getFileName());
                can = source != null && engine.canFix(source, w.getRuleName(), w.getLineNumber());
            } catch (java.io.IOException | RuntimeException ex) {
                can = false;
            }
            map.put(fixKey(w.getFileName(), String.valueOf(w.getLineNumber()), w.getRuleName(), w.getMessage()), can);
        }
        return map;
    }

    void parseIssues(
            String output,
            AnalysisResult analysis
    ) {
        host.issues().allIssues.clear();
        // The analysis object is authoritative; parsing the printed text is only a fallback.
        List<IssueRow> parsed = new ArrayList<>();
        if (analysis != null) {
            java.util.Set<String> seen = new java.util.HashSet<>();
            for (Warning w : analysis.warnings()) {
                IssueRow row = IssueRow.from(w);
                if (seen.add(row.getFile() + "|" + row.getLine() + "|" + row.getRule() + "|" + row.getMessage())) {
                    parsed.add(row);
                }
            }
        } else {
            parsed = IssueOutputParser.parse(output);
        }
        for (IssueRow row : parsed) {
            row.setStatus("Open");
            Boolean can = autoFixCache.get(fixKey(row.getFile(), row.getLine(), row.getRule(), row.getMessage()));
            if (can != null) {
                row.setAutoFix(can);
            }
            host.issues().allIssues.add(row);
        }
        for (IssueRow fixed : host.issues().resolvedIssues) {
            host.issues().allIssues.add(fixed);
        }
        if (host.issues().ruleFilter != null) {
            java.util.LinkedHashSet<String> rules = new java.util.LinkedHashSet<>();
            rules.add("All Rules");
            rules.add(IssuesWorkspace.SECURITY_ONLY);
            for (IssueRow row : host.issues().allIssues) {
                rules.add(row.getRule());
            }
            String selectedRule = host.issues().ruleFilter.getValue();
            host.issues().ruleFilter.getItems().setAll(rules);
            if (selectedRule != null && rules.contains(selectedRule)) {
                host.issues().ruleFilter.setValue(selectedRule);
            } else {
                host.issues().ruleFilter.setValue("All Rules");
            }
        }
        host.issues().applyIssuesFilter();
    }


}
