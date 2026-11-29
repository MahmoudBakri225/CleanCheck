package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import com.cleancheck.fix.FixEngine;
import com.cleancheck.rules.RuleEducation;
import javafx.scene.control.Separator;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Issues table, filters, and detail pane — extracted from {@link CleanCheckGUI}.
 */
final class IssuesWorkspace {

    static final String SECURITY_ONLY = "Security only";

    final ObservableList<IssueRow> allIssues = FXCollections.observableArrayList();
    final ObservableList<IssueRow> resolvedIssues = FXCollections.observableArrayList();
    FilteredList<IssueRow> filteredIssues;

    ListView<IssueRow> issuesTable;
    ComboBox<String> severityFilter;
    ComboBox<String> statusFilter;
    ComboBox<String> ruleFilter;
    TextField issueSearchField;

    final Label detailFile = new Label("-");
    final Label detailLine = new Label("-");
    final Label detailRule = new Label("-");
    final Label detailSeverity = new Label("-");
    final Label detailRisk = new Label("-");
    final Label detailConfidence = new Label("-");
    final Label educationLabel = new Label("Select a finding to see its learning note.");

    TextArea suggestionArea;
    Button applyFixButton;
    Button rollbackFixButton;
    Label verificationLabel;
    Label impactLabel;

    private final IssueExplanationPanel explanation;
    private final CodeReviewPanel codeReview;
    private final Runnable onApplyFix;
    private final Runnable onRollback;
    private final Supplier<Path> projectPath;
    private final StatusSink status;
    private final Supplier<Boolean> busy;

    IssuesWorkspace(
            IssueExplanationPanel explanation,
            CodeReviewPanel codeReview,
            Runnable onApplyFix,
            Runnable onRollback,
            Supplier<Path> projectPath,
            StatusSink status,
            Supplier<Boolean> busy) {
        this.explanation = explanation;
        this.codeReview = codeReview;
        this.onApplyFix = onApplyFix;
        this.onRollback = onRollback;
        this.projectPath = projectPath;
        this.status = status;
        this.busy = busy;
    }

    private static final String[] CHIP_KEYS = {"All", "CRITICAL", "WARNING", "INFO"};
    private final Button[] chips = new Button[4];
    final Label detailTitle = new Label("Select a finding");
    final Label detailSevPill = new Label();
    final Label detailCat = new Label();
    final Label detailWhere = new Label();

    VBox createPage() {

        severityFilter = new ComboBox<>();
        severityFilter.getItems().addAll("All", "CRITICAL", "WARNING", "INFO");
        severityFilter.setValue("All");
        severityFilter.setOnAction(e -> applyIssuesFilter());

        statusFilter = new ComboBox<>();
        statusFilter.getItems().addAll("Open", "Fixed", "All");
        statusFilter.setValue("Open");
        statusFilter.setPrefWidth(118); statusFilter.setMinWidth(118);
        statusFilter.setStyle(GuiTheme.filterFieldStyle());
        statusFilter.setOnAction(e -> applyIssuesFilter());

        ruleFilter = new ComboBox<>();
        ruleFilter.getItems().add("All Rules");
        ruleFilter.setValue("All Rules");
        ruleFilter.setPrefWidth(140);
        ruleFilter.setStyle(GuiTheme.filterFieldStyle());
        ruleFilter.setOnAction(e -> applyIssuesFilter());

        issueSearchField = new TextField();
        issueSearchField.setPromptText("Search issues, files, rules...");
        issueSearchField.setPrefWidth(300);
        issueSearchField.setStyle(GuiTheme.filterFieldStyle());
        issueSearchField.textProperty().addListener((obs, o, n) -> applyIssuesFilter());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox header = new HBox(
                16,
                titleBlock("Issues", "Select a finding to review the code and how to fix it."),
                spacer,
                issueSearchField);
        header.setAlignment(Pos.CENTER_LEFT);

        // ---- left: inbox
        HBox chipRow = new HBox(8);
        chipRow.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            chips[i] = new Button();
            chips[i].setOnAction(e -> {
                severityFilter.setValue(CHIP_KEYS[idx]);
                applyIssuesFilter();
            });
            chipRow.getChildren().add(chips[i]);
        }
        Label statusLabel = new Label("Status");
        statusLabel.setMinWidth(Region.USE_PREF_SIZE);
        statusLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        Label ruleLabel = new Label("Rule");
        ruleLabel.setMinWidth(Region.USE_PREF_SIZE);
        ruleLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        HBox combos = new HBox(8, statusLabel, statusFilter, ruleLabel, ruleFilter);
        combos.setAlignment(Pos.CENTER_LEFT);

        createInbox();
        filteredIssues = new FilteredList<>(allIssues, i -> true);
        issuesTable.setItems(filteredIssues);
        issuesTable.getSelectionModel().setSelectionMode(SelectionMode.SINGLE);
        issuesTable.getSelectionModel().selectedItemProperty()
                .addListener((obs, oldValue, newValue) -> showIssueDetails(newValue));
        allIssues.addListener((javafx.collections.ListChangeListener<IssueRow>) c -> updateChips());
        updateChips();

        VBox.setVgrow(issuesTable, Priority.ALWAYS);
        VBox left = new VBox(12, chipRow, combos, issuesTable);
        left.setPadding(new Insets(16));
        left.setPrefWidth(430);
        left.setMinWidth(380);
        left.setMaxWidth(470);
        left.setStyle(GuiTheme.cardStyle());

        // ---- right: detail
        // The details card is taller than many screens (code view, explanation,
        // impact, stepper, Apply Fix / Rollback buttons), so it scrolls on its own.
        ScrollPane right = new ScrollPane(createDetailsPanel());
        right.setFitToWidth(true);
        right.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        right.setStyle("-fx-background-color: transparent; -fx-background: transparent;");
        HBox.setHgrow(right, Priority.ALWAYS);

        HBox body = new HBox(18, left, right);
        body.setAlignment(Pos.TOP_LEFT);
        left.setMinHeight(420);
        HBox.setHgrow(right, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);
        VBox.setVgrow(left, Priority.ALWAYS);

        VBox page = pageBox();
        page.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        VBox.setVgrow(page, Priority.ALWAYS);
        page.getChildren().addAll(header, body);
        return page;
    }

    private static String chipStyle(boolean on, String color) {
        return on
                ? "-fx-background-color: " + color + "; -fx-text-fill: white; -fx-font-weight: bold;"
                + "-fx-font-size: 12px; -fx-background-radius: 99; -fx-padding: 6 14 6 14; -fx-cursor: hand;"
                : "-fx-background-color: " + color + "26; -fx-text-fill: " + color + "; -fx-font-weight: bold;"
                + "-fx-font-size: 12px; -fx-background-radius: 99; -fx-padding: 6 14 6 14; -fx-cursor: hand;";
    }

    void updateChips() {
        if (chips[0] == null) {
            return;
        }
        String[] labels = {"All", "Critical", "Warning", "Info"};
        String[] colors = {"#6366F1", CRITICAL, WARNING, INFO};
        String cur = severityFilter == null || severityFilter.getValue() == null ? "All" : severityFilter.getValue();
        for (int i = 0; i < chips.length; i++) {
            final int idx = i;
            long n = allIssues.stream()
                    .filter(r -> !"Fixed".equalsIgnoreCase(r.getStatus()))
                    .filter(r -> idx == 0 || r.getSeverity().equalsIgnoreCase(CHIP_KEYS[idx]))
                    .count();
            chips[i].setText(labels[i] + " " + n);
            chips[i].setStyle(chipStyle(CHIP_KEYS[i].equalsIgnoreCase(cur), colors[i]));
        }
    }

    void createInbox() {

        issuesTable = new ListView<>();
        issuesTable.setStyle("-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0;");
        issuesTable.setPlaceholder(emptyState("\u2713", "No findings to show",
                "Run a scan from the top bar, or change the filters."));

        issuesTable.setCellFactory(lv -> new ListCell<IssueRow>() {
            @Override
            protected void updateItem(IssueRow item, boolean emptyCell) {
                super.updateItem(item, emptyCell);
                if (emptyCell || item == null) {
                    setText(null);
                    setGraphic(null);
                    setStyle("-fx-background-color: transparent;");
                    return;
                }
                Region bar = new Region();
                bar.setMinWidth(4);
                bar.setPrefWidth(4);
                bar.setMaxWidth(4);
                bar.setStyle("-fx-background-color: " + severityColor(item.getSeverity())
                        + "; -fx-background-radius: 4;");

                boolean fixed = "Fixed".equalsIgnoreCase(item.getStatus());
                Label rule = new Label(item.getRule());
                rule.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 14px; -fx-font-weight: bold;");
                Label where = new Label(fileLabel(item.getFile()) + ":" + item.getLine());
                where.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
                VBox text = new VBox(3, rule, where);
                text.setMinWidth(0);

                String tagText;
                String tagColor;
                if (fixed) {
                    tagText = "Fixed";
                    tagColor = SUCCESS;
                } else if (item.isAutoFixable()) {
                    tagText = "Auto-fix";
                    tagColor = SUCCESS;
                } else {
                    tagText = "Manual";
                    tagColor = MUTED;
                }
                Label tag = new Label(tagText);
                tag.setMinWidth(Region.USE_PREF_SIZE);
                tag.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 3 10 3 10;"
                        + "-fx-background-radius: 99; -fx-text-fill: " + tagColor + ";"
                        + "-fx-background-color: "
                        + (tagColor.equals(MUTED) ? "rgba(127,127,160,0.16)" : tagColor + "26") + ";");

                Region sp = new Region();
                HBox.setHgrow(sp, Priority.ALWAYS);
                HBox row = new HBox(12, bar, text, sp, tag);
                row.setAlignment(Pos.CENTER_LEFT);
                row.setPadding(new Insets(10, 12, 10, 12));
                setGraphic(row);
                setText(null);
                restyle();
                selectedProperty().addListener((o, was, is) -> restyle());
            }

            private void restyle() {
                setStyle(isSelected()
                        ? "-fx-background-color: linear-gradient(to right, rgba(99,102,241,0.34), rgba(99,102,241,0.08));"
                        + "-fx-background-radius: 14; -fx-border-color: rgba(129,140,248,0.55);"
                        + "-fx-border-radius: 14; -fx-padding: 0; -fx-background-insets: 2 0 2 0;"
                        : "-fx-background-color: transparent; -fx-padding: 0; -fx-background-insets: 2 0 2 0;");
            }
        });
    }

    private static void pill(Label l, String text, String color) {
        l.setText(text);
        l.setMinWidth(Region.USE_PREF_SIZE);
        l.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-padding: 4 12 4 12; -fx-background-radius: 99;"
                + "-fx-text-fill: " + color + "; -fx-background-color: " + color + "26;");
    }

    private HBox stepper() {
        String[] names = {"Backup", "Apply", "Re-analyze", "Compile", "Keep / rollback"};
        HBox row = new HBox(6);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12, 14, 12, 14));
        row.setStyle("-fx-background-color: rgba(127,127,160,0.10); -fx-background-radius: 14;");
        for (int i = 0; i < names.length; i++) {
            Label n = new Label(String.valueOf(i + 1));
            n.setMinSize(26, 26);
            n.setAlignment(Pos.CENTER);
            n.setStyle("-fx-background-radius: 13; -fx-background-color: " + PRIMARY_SOFT
                    + "; -fx-text-fill: " + PRIMARY + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            Label t = new Label(names[i]);
            t.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            HBox step = new HBox(8, n, t);
            step.setAlignment(Pos.CENTER_LEFT);
            HBox.setHgrow(step, Priority.ALWAYS);
            row.getChildren().add(step);
        }
        return row;
    }

    VBox createDetailsPanel() {

        detailTitle.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 22px; -fx-font-weight: bold;");
        detailWhere.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12.5px;");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        HBox head = new HBox(10, detailSevPill, detailTitle, detailCat, sp, detailWhere);
        head.setAlignment(Pos.CENTER_LEFT);
        detailSevPill.setVisible(false);
        detailSevPill.setManaged(false);
        detailCat.setVisible(false);
        detailCat.setManaged(false);

        for (Label l : new Label[]{detailFile, detailLine, detailRule, detailSeverity, detailRisk, detailConfidence}) {
            l.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 12.5px; -fx-font-weight: bold;");
        }
        HBox meta = new HBox(8, mutedKey("Risk"), detailRisk, mutedKey("  Confidence"), detailConfidence);
        meta.setAlignment(Pos.CENTER_LEFT);

        educationLabel.setWrapText(true);
        educationLabel.setMinHeight(Region.USE_PREF_SIZE);
        educationLabel.setMaxWidth(Double.MAX_VALUE);
        educationLabel.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 12px;");

        suggestionArea = new TextArea();
        suggestionArea.setEditable(false);

        applyFixButton = button("\u2714  Apply Fix", SUCCESS);
        applyFixButton.setPrefHeight(44);
        applyFixButton.setDisable(true);
        applyFixButton.setOnAction(e -> onApplyFix.run());

        rollbackFixButton = button("\u21B6  Rollback Last Fix", "#334155");
        rollbackFixButton.setPrefHeight(44);
        rollbackFixButton.setDisable(true);
        rollbackFixButton.setOnAction(e -> onRollback.run());

        impactLabel = new Label("Impact: Select an issue to calculate the expected change.");
        impactLabel.setWrapText(true);
        impactLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");

        verificationLabel = new Label("Verification: Waiting for a fix.");
        verificationLabel.setWrapText(true);
        verificationLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");

        Button fixAllButton = button("⚡  Fix All Auto-Fixable", "#7C3AED");
        fixAllButton.setPrefHeight(44);
        fixAllButton.setTooltip(new javafx.scene.control.Tooltip(
                "Apply auto-fixes to all auto-fixable issues in one pass.\n"
                + "A confirmation dialog will appear before any file is changed."));
        fixAllButton.setOnAction(e -> {
            long fixableCount = allIssues.stream()
                    .filter(r -> !"Fixed".equalsIgnoreCase(r.getStatus()) && r.isAutoFixable())
                    .count();
            if (fixableCount == 0) {
                javafx.scene.control.Alert info = new javafx.scene.control.Alert(
                        javafx.scene.control.Alert.AlertType.INFORMATION);
                info.setTitle("Nothing to Fix");
                info.setHeaderText("No auto-fixable issues found.");
                info.setContentText("Either all issues need manual review, or they have already been fixed.");
                info.showAndWait();
                return;
            }
            javafx.scene.control.Alert confirm = new javafx.scene.control.Alert(
                    javafx.scene.control.Alert.AlertType.CONFIRMATION);
            confirm.setTitle("Bulk Auto-Fix");
            confirm.setHeaderText("Apply " + fixableCount + " automatic fix" + (fixableCount == 1 ? "" : "es") + "?");
            confirm.setContentText(
                    "CleanCheck will apply fixes to " + fixableCount + " issue"
                    + (fixableCount == 1 ? "" : "s") + " across your project.\n\n"
                    + "⚠  Each file is backed up before it is changed.\n"
                    + "   Use 'Rollback Last Fix' to undo the most recent change.\n\n"
                    + "Continue?"
            );
            java.util.Optional<javafx.scene.control.ButtonType> answer = confirm.showAndWait();
            if (answer.isEmpty() || answer.get() != javafx.scene.control.ButtonType.OK) {
                return;
            }
            // apply one at a time — reuses the existing single-fix flow
            allIssues.stream()
                    .filter(r -> !"Fixed".equalsIgnoreCase(r.getStatus()) && r.isAutoFixable())
                    .forEach(r -> {
                        issuesTable.getSelectionModel().select(r);
                        onApplyFix.run();
                    });
        });

        Region bsp = new Region();
        HBox.setHgrow(bsp, Priority.ALWAYS);
        HBox actions = new HBox(12, applyFixButton, fixAllButton, bsp, rollbackFixButton);
        actions.setAlignment(Pos.CENTER_LEFT);

        VBox panel = new VBox(
                16,
                head,
                meta,
                codeReview.node(),
                explanation.node(),
                educationLabel,
                impactLabel,
                verificationLabel,
                stepper(),
                actions);
        panel.setPadding(new Insets(24, 26, 24, 26));
        panel.setMinWidth(520);
        panel.setStyle(cardStyle(CARD, BORDER));
        return panel;
    }

    private static Label mutedKey(String t) {
        Label l = new Label(t);
        l.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");
        return l;
    }


    // =========================================================
    // ISSUE DETAILS
    // =========================================================
    void showIssueDetails(
            IssueRow issue
    ) {

        if (issue == null) {

            clearIssueDetails();

            return;
        }

        pill(detailSevPill, issue.getSeverity(), severityColor(issue.getSeverity()));
        detailSevPill.setVisible(true);
        detailSevPill.setManaged(true);
        detailTitle.setText(issue.getRule());
        detailWhere.setText(fileLabel(issue.getFile()) + "  \u00B7  line " + issue.getLine());
        detailCat.setText(RuleKnowledge.forRule(issue.getRule()).category());
        detailCat.setVisible(true);
        detailCat.setManaged(true);
        detailCat.setStyle("-fx-font-size: 11.5px; -fx-font-weight: bold; -fx-padding: 4 10 4 10;"
                + "-fx-background-radius: 99; -fx-text-fill: " + PRIMARY + "; -fx-background-color: " + PRIMARY_SOFT + ";");
        detailFile.setText(
                fileLabel(issue.getFile())
        );
        detailFile.setTooltip(new javafx.scene.control.Tooltip(issue.getFile()));

        detailLine.setText(
                issue.getLine()
        );

        detailRule.setText(
                issue.getRule()
        );

        detailSeverity.setText(
                issue.getSeverity()
        );

        detailSeverity.setStyle(
                "-fx-font-size: 14px;"
                + "-fx-font-weight: bold;"
                + "-fx-text-fill: "
                + severityColor(
                        issue.getSeverity()
                )
                + ";"
        );

        suggestionArea.setText(
                issue.getSuggestion()
        );
        boolean explainFixed = "Fixed".equalsIgnoreCase(issue.getStatus());
        explanation.show(
                issue.getRule(),
                issue.getSeverity(),
                issue.getMessage(),
                issue.getSuggestion(),
                !explainFixed && issue.isAutoFixable(),
                explainFixed
        );

        detailRisk.setText(IssueAdvisor.riskLabel(issue.getSeverity()));
        detailConfidence.setText(IssueAdvisor.confidenceLabel(issue.getRule()));
        String learn = RuleEducation.forRule(issue.getRule());
        educationLabel.setText(learn);
        educationLabel.setStyle(
                "-fx-text-fill: " + TEXT + ";"
                + "-fx-font-size: 13px;"
                + "-fx-padding: 10;"
                + "-fx-background-color: " + GuiTheme.TINT_INFO + ";"
                + "-fx-background-radius: 8;"
                + "-fx-border-color: " + GuiTheme.TINT_INFO_BORDER + ";"
                + "-fx-border-radius: 8;"
        );
        impactLabel.setText(
                "Impact: 1 source file • line " + issue.getLine()
                + " • targeted rule: " + issue.getRule()
                + " • automatic fix may modify this file."
        );

        verificationLabel.setText(
                "Verification: After applying the fix, run Analyze to verify resolution and check for regressions."
        );
        verificationLabel.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px;");

        boolean alreadyFixed = "Fixed".equalsIgnoreCase(issue.getStatus());
        boolean hasAutomaticFix = !alreadyFixed
                && issue.isAutoFixable();
        applyFixButton.setDisable(!hasAutomaticFix || Boolean.TRUE.equals(busy.get()));
        if (alreadyFixed) {
            applyFixButton.setText("Already Fixed");
            impactLabel.setText("This finding was already fixed and verified.");
            status.message("Selected issue is already Fixed.", SUCCESS);
        } else if (hasAutomaticFix) {
            applyFixButton.setText("Apply safe fix");
            status.message("Safe automatic fix available for this issue.", SUCCESS);
        } else {
            applyFixButton.setText("Manual change required");
            impactLabel.setText("This issue needs a behavior decision. CleanCheck will not change the code automatically.");
            status.message("No automatic fix for the selected issue.", WARNING);
        }

        loadCodePreview(
                issue.getFile(),
                issue.getLine()
        );
        updateRollbackAvailability();
    }

    void clearIssueDetails() {

        if (suggestionArea == null) {
            return;
        }

        detailTitle.setText("Select a finding");
        detailWhere.setText("");
        detailSevPill.setVisible(false);
        detailSevPill.setManaged(false);
        detailCat.setVisible(false);
        detailCat.setManaged(false);
        detailFile.setText("-");
        detailFile.setTooltip(null);
        detailLine.setText("-");
        detailRule.setText("-");
        detailSeverity.setText("-");
        detailRisk.setText("-");
        detailConfidence.setText("-");
        educationLabel.setText("Select a finding to see its learning note.");

        detailSeverity.setStyle(
                "-fx-text-fill: " + TEXT + ";"
                + "-fx-font-size: 14px;"
        );

        suggestionArea.clear();
        explanation.clear();
        if (impactLabel != null) impactLabel.setText("Impact: Select an issue to calculate the expected change.");
        if (verificationLabel != null) verificationLabel.setText("Verification: Waiting for a fix.");

        codeReview.clear();

        applyFixButton.setDisable(true);
        applyFixButton.setText("Apply safe fix");
    }

    void loadCodePreview(
            String fileName,
            String lineText
    ) {
        IssueRow focus = issuesTable == null ? null : issuesTable.getSelectionModel().getSelectedItem();
        if (focus != null && !(fileName.equals(focus.getFile()) && lineText.equals(focus.getLine()))) {
            focus = null;
        }
        codeReview.show(projectPath.get(), fileName, lineText, focus, allIssues);
    }

    void applyIssuesFilter() {
        if (filteredIssues == null) {
            return;
        }

        String severity = severityFilter == null ? "All" : severityFilter.getValue();
        String status = statusFilter == null ? "Open" : statusFilter.getValue();

        String rule = ruleFilter == null ? "All Rules" : ruleFilter.getValue();
        String q = issueSearchField == null || issueSearchField.getText() == null
                ? ""
                : issueSearchField.getText().trim().toLowerCase();

        updateChips();
        filteredIssues.setPredicate(issue -> {
            boolean severityOk = severity == null
                    || severity.equals("All")
                    || issue.getSeverity().equalsIgnoreCase(severity);

            boolean statusOk = status == null
                    || status.equals("All")
                    || issue.getStatus().equalsIgnoreCase(status);

            boolean ruleOk = rule == null
                    || rule.equals("All Rules")
                    || (rule.equals(SECURITY_ONLY)
                            ? com.cleancheck.security.SecurityCatalog.isSecurity(issue.getRule())
                            : issue.getRule().equalsIgnoreCase(rule));

            boolean searchOk = q.isEmpty()
                    || issue.getFile().toLowerCase().contains(q)
                    || issue.getRule().toLowerCase().contains(q)
                    || issue.getMessage().toLowerCase().contains(q)
                    || issue.getSuggestion().toLowerCase().contains(q);

            return severityOk && statusOk && ruleOk && searchOk;
        });
    }

    void applySeverityFilter() {
        applyIssuesFilter();
    }


    // =========================================================
    // SMALL UI HELPERS
    // =========================================================
    private String severityColor(
            String severity
    ) {

        if (severity == null) {
            return TEXT;
        }

        switch (severity.toUpperCase()) {

            case "CRITICAL":
                return CRITICAL;

            case "WARNING":
                return WARNING;

            case "INFO":
                return INFO;

            default:
                return TEXT;
        }
    }


    void updateRollbackAvailability() {
        // filled by GUI via setRollbackUpdater
        if (rollbackUpdater != null) rollbackUpdater.run();
    }

    private Runnable rollbackUpdater;
    void setRollbackUpdater(Runnable r) { this.rollbackUpdater = r; }

    @FunctionalInterface
    interface StatusSink {
        void message(String text, String color);
    }
}