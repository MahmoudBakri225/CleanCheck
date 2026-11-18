package com.cleancheck.ui;

import static com.cleancheck.ui.UiKit.*;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Explains the safe-fix product story in plain language for demos and the committee.
 */
final class FixVerificationPage {

    private FixVerificationPage() {
    }

    static VBox create() {
        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Fix Verification",
                        "How every automatic fix is backed up, re-checked, and rolled back if anything fails."),
                whatItIs(),
                howItWorks(),
                exampleCard(),
                whichRules(),
                bottomNotes());
        return page;
    }

    private static VBox whatItIs() {
        Label pill = new Label("THE ONLY PLACE CLEANCHECK REWRITES A FILE");
        pill.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 999; -fx-padding: 5 12 5 12;");
        Label h = new Label("Every fix has an undo button");
        h.setStyle("-fx-font-size: 30px; -fx-font-weight: bold; -fx-text-fill: white;");
        Label p = new Label(
                "On the Issues page, some findings show Apply Fix. That button backs up the file, changes it, "
                        + "checks the result and rolls back if anything gets worse. A normal Scan never modifies "
                        + "your project.");
        p.setWrapText(true);
        p.setMaxWidth(680);
        p.setStyle("-fx-font-size: 14px; -fx-text-fill: rgba(255,255,255,0.90);");
        p.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        VBox box = new VBox(12, pill, h, p);
        box.setPadding(new Insets(28, 32, 28, 32));
        box.setStyle("-fx-background-color: linear-gradient(to bottom right, #064E3B 0%, #059669 50%, #0E7490 100%);"
                + "-fx-background-radius: 26; -fx-border-color: rgba(255,255,255,0.16); -fx-border-radius: 26;"
                + "-fx-effect: dropshadow(gaussian, rgba(5,150,105,0.30), 30, 0, 0, 12);");
        return box;
    }

    private static VBox howItWorks() {
        Label h = new Label("What happens when you apply a fix");
        h.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: -cc-text;");

        javafx.scene.layout.GridPane steps = new javafx.scene.layout.GridPane();
        steps.setHgap(12);
        for (int i = 0; i < 5; i++) {
            javafx.scene.layout.ColumnConstraints cc = new javafx.scene.layout.ColumnConstraints();
            cc.setPercentWidth(20);
            cc.setHgrow(Priority.ALWAYS);
            steps.getColumnConstraints().add(cc);
        }
        String[][] data = {
            {"1", "Backup", "A copy of the file is saved under .cleancheck-backups."},
            {"2", "Apply", "Only the reported rule is rewritten (for example == becomes equals)."},
            {"3", "Re-analyze", "The same rules run again on the project."},
            {"4", "Compile", "If a JDK is available, javac must still succeed."},
            {"5", "Keep or roll back", "Fixed if the issue is gone and nothing worse appears. Otherwise the backup is restored."}
        };
        for (int i = 0; i < data.length; i++) {
            VBox tile = step(data[i][0], data[i][1], data[i][2]);
            tile.setMaxWidth(Double.MAX_VALUE);
            steps.add(tile, i, 0);
        }
        VBox box = new VBox(14, h, steps);
        box.setPadding(new Insets(20));
        box.setStyle("-fx-background-color: -cc-card; -fx-background-radius: 20;"
                + "-fx-border-color: -cc-border; -fx-border-radius: 20;");
        return box;
    }

    private static VBox step(String n, String title, String body) {
        Label num = new Label(n);
        num.setMinSize(32, 32);
        num.setAlignment(Pos.CENTER);
        num.setStyle("-fx-background-color: -cc-primary-soft; -fx-text-fill: -cc-primary; -fx-background-radius: 999;"
                + "-fx-font-weight: bold; -fx-font-size: 14px;");
        Label t = new Label(title);
        t.setStyle("-fx-font-size: 14px; -fx-font-weight: bold; -fx-text-fill: -cc-text;");
        t.setWrapText(true);
        t.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        Label b = new Label(body);
        b.setWrapText(true);
        b.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        b.setStyle("-fx-font-size: 12px; -fx-text-fill: -cc-muted;");
        VBox tile = new VBox(8, num, t, b);
        tile.setPadding(new Insets(14));
        tile.setStyle("-fx-background-color: rgba(127,127,160,0.08); -fx-background-radius: 16;"
                + "-fx-border-color: -cc-border; -fx-border-radius: 16;");
        return tile;
    }

    private static VBox exampleCard() {
        Label h = new Label("Live example used in demos");
        h.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: -cc-text;");
        Label d = new Label("String Comparison on the test project — same transformation Fix Engine applies.");
        d.setStyle("-fx-font-size: 13px; -fx-text-fill: -cc-muted;");
        d.setWrapText(true);

        Label beforeTitle = new Label("Before (bug)");
        beforeTitle.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #F43F5E;");
        Label before = new Label("if (role == \"admin\") { ... }");
        before.setStyle("-fx-font-family: Consolas, 'Courier New', monospace; -fx-font-size: 13px;"
                + "-fx-text-fill: -cc-text; -fx-background-color: rgba(244,63,94,0.12); -fx-border-color: rgba(244,63,94,0.40); -fx-border-radius: 12; -fx-background-radius: 12;"
                + "-fx-padding: 12;");
        before.setMaxWidth(Double.MAX_VALUE);

        Label afterTitle = new Label("After (verified fix)");
        afterTitle.setStyle("-fx-font-size: 12px; -fx-font-weight: bold; -fx-text-fill: #10B981;");
        Label after = new Label("if (\"admin\".equals(role)) { ... }");
        after.setStyle("-fx-font-family: Consolas, 'Courier New', monospace; -fx-font-size: 13px;"
                + "-fx-text-fill: -cc-text; -fx-background-color: rgba(16,185,129,0.12); -fx-border-color: rgba(16,185,129,0.40); -fx-border-radius: 12; -fx-background-radius: 12;"
                + "-fx-padding: 12;");
        after.setMaxWidth(Double.MAX_VALUE);

        HBox pair = new HBox(12, new VBox(6, beforeTitle, before), new VBox(6, afterTitle, after));
        HBox.setHgrow(pair.getChildren().get(0), Priority.ALWAYS);
        HBox.setHgrow(pair.getChildren().get(1), Priority.ALWAYS);

        VBox box = new VBox(12, h, d, pair);
        box.setPadding(new Insets(20));
        box.setStyle("-fx-background-color: -cc-card; -fx-background-radius: 20;"
                + "-fx-border-color: -cc-border; -fx-border-radius: 20;");
        return box;
    }

    private static VBox whichRules() {
        Label h = new Label("Rules allowed to auto-fix");
        h.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: -cc-text;");
        Label d = new Label(
                "Only mechanical, low-risk edits. Security issues (secrets, injection, weak crypto) stay manual "
                        + "because they need a human decision. The one exception is Information Leak: "
                        + "e.printStackTrace() is replaced by a logger call.");
        d.setWrapText(true);
        d.setStyle("-fx-font-size: 13px; -fx-text-fill: -cc-muted;");
        d.setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        FlowPane flow = new FlowPane(8, 8);
        for (String r : new String[]{
                "Data Type", "String Comparison", "Encapsulation", "Unused Variable", "Magic Number",
                "System Out", "Naming Convention", "Missing Package", "Unused Import", "Information Leak"
        }) {
            Label chip = new Label(r);
            chip.setStyle("-fx-background-color: rgba(16,185,129,0.16); -fx-text-fill: #10B981; -fx-font-weight: bold;"
                    + "-fx-font-size: 12px; -fx-background-radius: 999; -fx-padding: 7 14;");
            flow.getChildren().add(chip);
        }
        VBox box = new VBox(12, h, d, flow);
        box.setPadding(new Insets(20));
        box.setStyle("-fx-background-color: -cc-card; -fx-background-radius: 20;"
                + "-fx-border-color: -cc-border; -fx-border-radius: 20;");
        return box;
    }

    private static HBox bottomNotes() {
        VBox a = note("Where you use it", "Issues page → select a finding → Apply Verified Fix.");
        VBox b = note("What you tell the committee",
                "We never auto-edit on scan. Fix is explicit, backed up, re-scanned, and reversible.");
        VBox c = note("Demo tip",
                "Use System Out or String Comparison on CleanCheck-TestProject — fast and visible.");
        HBox row = new HBox(12, a, b, c);
        for (var n : row.getChildren()) {
            HBox.setHgrow(n, Priority.ALWAYS);
            if (n instanceof Region r) {
                r.setMaxWidth(Double.MAX_VALUE);
            }
        }
        return row;
    }

    private static VBox note(String title, String text) {
        Label t = new Label(title);
        t.setStyle("-fx-font-size: 13px; -fx-font-weight: bold; -fx-text-fill: -cc-text;");
        Label d = new Label(text);
        d.setWrapText(true);
        d.setMinHeight(Region.USE_PREF_SIZE);
        d.setStyle("-fx-font-size: 12px; -fx-text-fill: -cc-muted;");
        VBox box = new VBox(6, t, d);
        box.setMinHeight(Region.USE_PREF_SIZE);
        box.setPadding(new Insets(16));
        box.setStyle("-fx-background-color: -cc-primary-soft; -fx-background-radius: 16;"
                + "-fx-border-color: -cc-border; -fx-border-radius: 16;");
        return box;
    }
}
