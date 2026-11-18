package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

/** About screen: what the tool is, how it differs from the alternatives, and the stack. */
public final class AboutPage {

    private AboutPage() {
    }

    public static VBox create() {
        String body = "-fx-text-fill: " + TEXT + "; -fx-font-size: 14px;";

        Label pill = new Label("OFFLINE  \u00B7  JAVA QUALITY COACH");
        pill.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 999; -fx-padding: 6 14 6 14;");
        Label name = new Label("CleanCheck");
        name.setStyle("-fx-text-fill: white; -fx-font-size: 40px; -fx-font-weight: bold;");
        Label what = wrapped(
                "An offline Java quality tool for students and mentors. It analyzes a whole project with stable "
                        + "rules, explains the principle behind each issue, applies only safe verified fixes and "
                        + "tracks quality over time.",
                "-fx-text-fill: #E2E8F0; -fx-font-size: 15px;");
        what.setMaxWidth(640);
        VBox hero = new VBox(14, pill, name, what);
        hero.setPadding(new Insets(30, 34, 30, 34));
        hero.setStyle("-fx-background-color: linear-gradient(to bottom right, #312E81 0%, #4F46E5 55%, #0E7490 100%);"
                + "-fx-background-radius: 26; -fx-border-color: rgba(255,255,255,0.16); -fx-border-radius: 26;"
                + "-fx-effect: dropshadow(gaussian, rgba(79,70,229,0.35), 34, 0, 0, 14);");

        HBox stats = new HBox(14,
                fact(String.valueOf(RuleKnowledge.ruleCount()), "rules"),
                fact(String.valueOf(RuleKnowledge.autoFixRules().size()), "verified auto-fixes"),
                fact("4", "report formats"),
                fact("0", "bytes sent to a cloud"));
        for (var n : stats.getChildren()) {
            HBox.setHgrow(n, javafx.scene.layout.Priority.ALWAYS);
        }

        GridPane steps = cardRow(
                step("1", "Analyze", "Read every .java file. Nothing is modified."),
                step("2", "Explain", "Each finding says what, why and how."),
                step("3", "Fix", "Backup, apply, re-analyze, compile, keep or roll back."),
                step("4", "Track", "History and regression show real progress."));

        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("About", "Offline Java quality coaching — what it is and how it stays safe."),
                hero,
                stats,
                sectionCard("How it works", null, steps),
                sectionCard("Why not SonarQube or a chatbot?", null, wrapped(
                        "SonarQube is an enterprise platform; CleanCheck is lightweight, local and educational. "
                                + "A chatbot helps once; CleanCheck repeats the same full-project analysis, keeps history and "
                                + "fixes locally without uploading your source code.", body)),
                sectionCard("Under the hood", null, wrapped(
                        "Build target: Java 21  \u00B7  Parser syntax support: Java 26  \u00B7  JavaFX  \u00B7  SQLite\n"
                                + "Workflow: Analyze \u2192 Explain \u2192 Fix \u2192 Track", muted(13))));
        return page;
    }

    private static VBox fact(String value, String label) {
        Label v = new Label(value);
        v.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 28px; -fx-font-weight: bold;");
        Label l = new Label(label);
        l.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox box = new VBox(2, v, l);
        box.setPadding(new Insets(16, 20, 16, 20));
        box.setMaxWidth(Double.MAX_VALUE);
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    private static VBox step(String n, String title, String text) {
        Label num = circle(n, PRIMARY_SOFT, PRIMARY, 30);
        Label t = new Label(title);
        t.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 15px; -fx-font-weight: bold;");
        HBox head = new HBox(10, num, t);
        head.setAlignment(Pos.CENTER_LEFT);
        return new VBox(8, head, wrapped(text, muted(12)));
    }
}
