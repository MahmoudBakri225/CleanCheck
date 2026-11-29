package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;

import com.cleancheck.application.ProjectAnalyzer;
import com.cleancheck.fix.FixEngine;
import com.cleancheck.fix.VerifiedFix;
import com.cleancheck.fix.FixVerificationService;
import javafx.concurrent.Task;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;

import java.io.IOException;
import java.nio.file.Path;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Verified fix + rollback workflow extracted from {@link CleanCheckGUI}.
 */
final class FixCoordinator {

    record FixExecution(Path javaFile, int issueLine, VerifiedFix.Outcome outcome) {
    }

    interface Host {
        Path projectPath();
        boolean analysisRunning();
        boolean fixRunning();
        void setFixRunning(boolean value);
        void setStatus(String text, String color);
        void showAlert(String title, Alert.AlertType type, String message);
        Button startButton();
        IssuesWorkspace issues();
        void requestAnalysis();
        boolean analysisRunningOrFix();
        DashboardController dashboard();
        javafx.scene.layout.Pane rootPane();
    }

    private final Host host;

    // ---- multi-level undo history (newest first) ----
    private final java.util.ArrayDeque<FixSnapshot> fixHistory = new java.util.ArrayDeque<>();
    private static final int MAX_HISTORY = 10;

    // kept for rollback-button availability checks (always the most-recent entry)
    private Path lastFixBackup;
    private Path lastFixProjectRoot;
    private Path lastFixedSource;
    private String lastFixedFile;
    private String lastFixedRule;
    private int lastFixedLine = -1;

    /** One entry in the undo stack. */
    private record FixSnapshot(
            Path backup, Path projectRoot, Path source,
            String file, String rule, int line) {
    }

    FixCoordinator(Host host) {
        this.host = host;
    }

    String lastFixedFile() { return lastFixedFile; }
    String lastFixedRule() { return lastFixedRule; }
    int lastFixedLine() { return lastFixedLine; }
    Path lastFixBackup() { return lastFixBackup; }
    Path lastFixedSource() { return lastFixedSource; }
    Path lastFixProjectRoot() { return lastFixProjectRoot; }

    void clearLastFix() {
        lastFixBackup = null;
        lastFixProjectRoot = null;
        lastFixedSource = null;
        lastFixedFile = null;
        lastFixedRule = null;
        lastFixedLine = -1;
        fixHistory.clear();
    }

    void applySelectedFix() {

        IssueRow issue
                = host.issues().issuesTable
                        .getSelectionModel()
                        .getSelectedItem();

        if (issue == null) {

            host.showAlert(
                    "No Issue Selected",
                    Alert.AlertType.INFORMATION,
                    "Please select an issue first."
            );

            return;
        }

        if (!issue.isAutoFixable()) {
            host.setStatus("This issue needs a manual code change.", WARNING);
            return;
        }

        if (host.projectPath() == null) {

            host.showAlert(
                    "No Project",
                    Alert.AlertType.WARNING,
                    "Please select a project first."
            );

            return;
        }

        if (host.analysisRunning() || host.fixRunning()) {
            host.setStatus("Wait for the current project operation to finish.", WARNING);
            return;
        }

        // --- Confirmation dialog before touching any source file ---
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.setTitle("Apply Auto-Fix");
        confirm.setHeaderText("Modify source file?");
        confirm.setContentText(
                "Rule  : " + issue.getRule() + "\n"
                + "File  : " + issue.getFile() + "\n"
                + "Line  : " + issue.getLine() + "\n\n"
                + "CleanCheck will back up the file, apply the fix,\n"
                + "re-analyse, and roll back automatically if anything\n"
                + "gets worse or breaks compilation.\n\n"
                + "Continue?"
        );
        java.util.Optional<javafx.scene.control.ButtonType> answer = confirm.showAndWait();
        if (answer.isEmpty() || answer.get() != javafx.scene.control.ButtonType.OK) {
            host.setStatus("Fix cancelled.", MUTED);
            return;
        }

        Path analysisRoot = host.projectPath();
        String fileName = issue.getFile();
        String rule = issue.getRule();
        int parsedLine;
        try {
            parsedLine = Integer.parseInt(issue.getLine().trim());
        } catch (NumberFormatException ignored) {
            parsedLine = -1;
        }
        final int issueLine = parsedLine;

        host.setFixRunning(true);
        host.issues().applyFixButton.setDisable(true);
        host.startButton().setDisable(true);
        updateRollbackAvailability();
        host.setStatus("Applying and verifying the fix...", MUTED);

        Task<FixExecution> task = new Task<>() {
            @Override
            protected FixExecution call() throws Exception {
                Path javaFile = CodePreview.findJavaFile(analysisRoot, fileName);
                if (javaFile == null) {
                    throw new IOException("Could not find source file: " + fileName);
                }
                VerifiedFix.Outcome outcome = VerifiedFix.apply(
                        new ProjectAnalyzer(), analysisRoot, javaFile, rule, issueLine);
                return new FixExecution(javaFile, issueLine, outcome);
            }
        };

        task.setOnSucceeded(event -> {
            host.setFixRunning(false);
            host.startButton().setDisable(false);
            updateRollbackAvailability();
            if (!analysisRoot.equals(host.projectPath())) {
                host.setStatus("The fix completed for the earlier project selection. Select it again to review the result.", WARNING);
                return;
            }
            finishVerifiedFix(issue, fileName, rule, task.getValue());
        });

        task.setOnFailed(event -> {
            host.setFixRunning(false);
            host.startButton().setDisable(false);
            host.issues().applyFixButton.setDisable(false);
            updateRollbackAvailability();
            host.showAlert("Fix Error", Alert.AlertType.ERROR,
                    task.getException() == null ? "Fix failed." : task.getException().getMessage());
            host.setStatus("Fix failed. The original source was restored when possible.", CRITICAL);
        });

        Thread worker = new Thread(task, "cleancheck-verified-fix");
        worker.setDaemon(true);
        worker.start();
    }

    void finishVerifiedFix(IssueRow issue, String fileName, String rule, FixExecution execution) {
        VerifiedFix.Outcome fix = execution.outcome();
        int issueLine = execution.issueLine();
        if (fix.rolledBack()) {
            host.issues().applyFixButton.setDisable(false);
            String reason = switch (fix.status()) {
                case ROLLED_BACK_COMPILE_ERRORS -> "The change would break compilation:\n  "
                        + String.join("\n  ", fix.newCompileErrors().stream().limit(5).toList());
                case ROLLED_BACK_NEW_ISSUES -> "The change introduced a new finding.";
                default -> "The target finding did not go away.";
            };
            host.showAlert("Fix Not Verified", Alert.AlertType.WARNING,
                    "The selected change was not safe, so CleanCheck restored the original file.\n\n" + reason);
            host.issues().verificationLabel.setText("Verification: attempted change was rolled back. "
                    + reason.lines().findFirst().orElse(""));
            host.setStatus("Fix was not verified; original file restored.", WARNING);
            return;
        }

        if (fix.applied()) {
            lastFixBackup = fix.backup();
            lastFixProjectRoot = host.projectPath().toAbsolutePath().normalize();
            lastFixedSource = execution.javaFile().toAbsolutePath().normalize();
            lastFixedFile = fileName;
            lastFixedRule = rule;
            lastFixedLine = issueLine;

            // push to multi-level undo history
            FixSnapshot snap = new FixSnapshot(fix.backup(),
                    lastFixProjectRoot, lastFixedSource, fileName, rule, issueLine);
            fixHistory.addFirst(snap);
            if (fixHistory.size() > MAX_HISTORY) {
                FixSnapshot expired = fixHistory.removeLast();
                try {
                    FixVerificationService.discardBackup(expired.projectRoot(), expired.backup());
                } catch (IOException cleanupFailure) {
                    host.setStatus("The oldest rollback snapshot could not be cleaned up: "
                            + cleanupFailure.getMessage(), WARNING);
                }
            }
            updateRollbackAvailability();

            IssueRow fixedRow = issue.asFixed();
            host.issues().resolvedIssues.removeIf(row -> row.getFile().equals(fixedRow.getFile())
                    && row.getLine().equals(fixedRow.getLine())
                    && row.getRule().equals(fixedRow.getRule()));
            host.issues().resolvedIssues.add(0, fixedRow);
            issue.setStatus("Fixed");
            if (host.issues().statusFilter != null) {
                host.issues().statusFilter.setValue("All");
            }
            host.issues().applyIssuesFilter();
            if (host.issues().issuesTable != null) {
                host.issues().issuesTable.refresh();
            }

            host.issues().verificationLabel.setText(fix.compileChecked()
                    ? "Verification: Fix applied, no new findings and no new compile errors. Re-analyze to confirm."
                    : "Verification: Fix applied and marked as Fixed (compile check skipped: no JDK). Re-analyze to confirm.");
            host.issues().loadCodePreview(fileName, issue.getLine());
            host.setStatus("Fix applied. Issue moved to Fixed. Re-analyzing...", SUCCESS);
            host.requestAnalysis();
        } else {
            host.issues().applyFixButton.setDisable(false);
            host.showAlert("No Automatic Fix", Alert.AlertType.INFORMATION,
                    "CleanCheck could not fix this issue automatically.\n\nRule: "
                    + rule + "\n\nReview the Suggested Fix manually.");
            host.setStatus("No automatic fix for the selected issue.", WARNING);
        }
    }

    void rollbackLastFix() {
        if (host.analysisRunning() || host.fixRunning()) {
            host.setStatus("Wait for the current operation to finish before rolling back.", WARNING);
            return;
        }
        FixSnapshot currentFix = fixHistory.peekFirst();
        if (currentFix == null || host.projectPath() == null) {
            host.showAlert("Rollback", Alert.AlertType.WARNING, "No rollback point is available.");
            return;
        }
        if (!host.projectPath().toAbsolutePath().normalize().equals(currentFix.projectRoot())) {
            host.setStatus("Select the project where the last fix was applied before rolling it back.", WARNING);
            return;
        }

        try {
            if (!java.nio.file.Files.isRegularFile(currentFix.source())) {
                host.showAlert("Rollback", Alert.AlertType.ERROR, "Original source file could not be found.");
                return;
            }

            FixVerificationService.restoreBackup(currentFix.backup(), currentFix.source());
            fixHistory.removeFirst();

            // Restore the issue status back to Open so the filter shows it again
            String rolledBackFile = currentFix.file();
            String rolledBackRule = currentFix.rule();
            int    rolledBackLine = currentFix.line();
            host.issues().resolvedIssues.removeIf(row ->
                    row.getFile().equals(rolledBackFile)
                    && row.getRule().equals(rolledBackRule)
                    && row.getLine().equals(String.valueOf(rolledBackLine)));
            // Find the original row in the full list and flip it back to Open
            if (host.issues().allIssues != null) {
                for (IssueRow row : host.issues().allIssues) {
                    if (row.getFile().equals(rolledBackFile)
                            && row.getRule().equals(rolledBackRule)
                            && row.getLine().equals(String.valueOf(rolledBackLine))) {
                        row.setStatus("Open");
                        break;
                    }
                }
            }
            host.issues().applyIssuesFilter();
            if (host.issues().issuesTable != null) {
                host.issues().issuesTable.refresh();
            }

            host.issues().verificationLabel.setText(
                    "Verification: Rollback completed. Re-analyzing to refresh the dashboard."
            );
            host.setStatus("Rollback completed. Re-analyzing the project...", SUCCESS);
            host.issues().loadCodePreview(rolledBackFile, String.valueOf(Math.max(1, rolledBackLine)));

            // Point the button at the next older snapshot, if one remains.
            FixSnapshot nextFix = fixHistory.peekFirst();
            if (nextFix == null) {
                lastFixBackup = null;
                lastFixProjectRoot = null;
                lastFixedSource = null;
                lastFixedFile = null;
                lastFixedRule = null;
                lastFixedLine = -1;
            } else {
                lastFixBackup = nextFix.backup();
                lastFixProjectRoot = nextFix.projectRoot();
                lastFixedSource = nextFix.source();
                lastFixedFile = nextFix.file();
                lastFixedRule = nextFix.rule();
                lastFixedLine = nextFix.line();
            }
            updateRollbackAvailability();
            try {
                FixVerificationService.discardBackup(currentFix.projectRoot(), currentFix.backup());
            } catch (IOException cleanupFailure) {
                host.setStatus("Rollback completed, but its temporary backup could not be removed: "
                        + cleanupFailure.getMessage(), WARNING);
            }
            host.requestAnalysis();
        } catch (Exception ex) {
            host.showAlert("Rollback Error", Alert.AlertType.ERROR, ex.getMessage());
            host.setStatus("Rollback failed.", CRITICAL);
        }
    }

    void updateRollbackAvailability() {
        if (host.issues().rollbackFixButton == null) {
            return;
        }
        host.issues().rollbackFixButton.setDisable(!FixRollbackPolicy.canRollback(host.projectPath(), lastFixProjectRoot,
                lastFixedSource, lastFixBackup, host.analysisRunning() || host.fixRunning()));
    }


}
