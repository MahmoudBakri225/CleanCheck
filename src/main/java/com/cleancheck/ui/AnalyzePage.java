package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import java.nio.file.Path;
import java.util.function.Supplier;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Analysis entry screen: shows the selected project, explains the three steps and the safety model. */
public final class AnalyzePage {

    private final Runnable onAnalyze;
    private final Runnable onChoose;
    private final Supplier<Path> project;
    private final Label projectName = new Label();
    private final Label projectPath = new Label();
    private final Button start = new Button("Start Analysis");

    public AnalyzePage(Runnable onAnalyze, Runnable onChoose, Supplier<Path> project) {
        this.onAnalyze = onAnalyze;
        this.onChoose = onChoose;
        this.project = project;
    }

    public VBox create() {
        // ---- hero with the selected project
        Label key = new Label("SELECTED PROJECT");
        key.setStyle("-fx-text-fill: rgba(255,255,255,0.72); -fx-font-size: 11px; -fx-font-weight: bold;");
        projectName.setStyle("-fx-text-fill: white; -fx-font-size: 30px; -fx-font-weight: bold;");
        projectPath.setStyle("-fx-text-fill: rgba(255,255,255,0.78); -fx-font-size: 13px;");
        Label mode = new Label("READ-ONLY SCAN  \u00B7  NO FILE IS MODIFIED");
        mode.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 999; -fx-padding: 5 12 5 12;");
        VBox who = new VBox(8, mode, key, projectName, projectPath);

        Button change = new Button("Choose project");
        change.setStyle("-fx-background-color: rgba(255,255,255,0.14); -fx-border-color: rgba(255,255,255,0.35);"
                + "-fx-border-radius: 12; -fx-background-radius: 12; -fx-text-fill: white; -fx-font-weight: bold;"
                + "-fx-font-size: 13px; -fx-padding: 12 22 12 22; -fx-cursor: hand;");
        change.setOnAction(e -> onChoose.run());
        start.setStyle("-fx-background-color: white; -fx-text-fill: #4338CA; -fx-font-weight: bold;"
                + "-fx-font-size: 14px; -fx-background-radius: 12; -fx-padding: 13 28 13 28; -fx-cursor: hand;"
                + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.28), 16, 0, 0, 6);");
        start.setOnAction(e -> onAnalyze.run());

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(12, change, start);
        buttons.setAlignment(Pos.CENTER_RIGHT);
        HBox hero = new HBox(20, who, spacer, buttons);
        hero.setAlignment(Pos.CENTER_LEFT);
        hero.setPadding(new Insets(30, 34, 30, 34));
        hero.setStyle("-fx-background-color: linear-gradient(to bottom right, #312E81 0%, #4F46E5 55%, #0E7490 100%);"
                + "-fx-background-radius: 26; -fx-border-color: rgba(255,255,255,0.16); -fx-border-radius: 26;"
                + "-fx-effect: dropshadow(gaussian, rgba(79,70,229,0.35), 34, 0, 0, 14);");

        // ---- three-step pipeline
        HBox pipeline = new HBox(12,
                step("1", "Scan", "Reads every .java file in the project. No file is modified."),
                arrow(),
                step("2", "Understand", "Each finding is explained: the reason, the fix and an example."),
                arrow(),
                step("3", "Fix and track", "Apply safe fixes, then compare with the previous scan in Regression."));
        pipeline.setAlignment(Pos.CENTER);

        // ---- categories as tiles
        GridPane tiles = new GridPane();
        tiles.setHgap(12);
        tiles.setVgap(12);
        for (int i = 0; i < 4; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(25);
            cc.setHgrow(Priority.ALWAYS);
            tiles.getColumnConstraints().add(cc);
        }
        String[] colors = {"#6366F1", "#06B6D4", "#10B981", "#8B5CF6", "#F59E0B", "#EC4899", "#3B82F6", "#EF4444"};
        double total = Math.max(1, RuleKnowledge.ruleCount());
        int idx = 0;
        for (String category : RuleKnowledge.categories()) {
            int count = (int) RuleKnowledge.countInCategory(category);
            String color = colors[idx % colors.length];
            Label n = new Label(String.valueOf(count));
            n.setStyle("-fx-text-fill: " + color + "; -fx-font-size: 26px; -fx-font-weight: bold;");
            Label c = new Label(category);
            c.setStyle(strong(13));
            Region track = new Region();
            track.setPrefHeight(5);
            track.setMaxHeight(5);
            track.setStyle("-fx-background-color: " + color + "; -fx-background-radius: 5;");
            StackPane bar = new StackPane(track);
            bar.setMaxHeight(5);
            StackPane.setAlignment(track, Pos.CENTER_LEFT);
            track.maxWidthProperty().bind(bar.widthProperty().multiply(Math.max(0.08, count / total * 2.5)));
            VBox tile = new VBox(6, n, c, bar);
            tile.setPadding(new Insets(14, 16, 14, 16));
            tile.setStyle("-fx-background-color: " + color + "1F; -fx-background-radius: 16;"
                    + "-fx-border-color: " + color + "55; -fx-border-radius: 16;");
            tile.setMaxWidth(Double.MAX_VALUE);
            tiles.add(tile, idx % 4, idx / 4);
            idx++;
        }
        VBox checksCard = sectionCard("What CleanCheck checks",
                RuleKnowledge.ruleCount() + " rules across these areas. See the Rules page for the full list.", tiles);

        // ---- safety model (2 x 2)
        GridPane safety = new GridPane();
        safety.setHgap(24);
        safety.setVgap(12);
        for (int i = 0; i < 2; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(50);
            cc.setHgrow(Priority.ALWAYS);
            safety.getColumnConstraints().add(cc);
        }
        String[] lines = {
            "Analyze is read-only: it never changes your source files.",
            "Every fix makes a local backup first and is verified by analyzing again.",
            "Automatic fixes exist only for: " + String.join(", ", RuleKnowledge.autoFixRules()) + ".",
            "Anything that needs a design decision stays manual."
        };
        for (int i = 0; i < lines.length; i++) {
            safety.add(safetyLine(lines[i]), i % 2, i / 2);
        }
        VBox safetyCard = sectionCard("Safety model", null, safety);

        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Analyze", "Select a project, run a read-only scan, then move to Issues to triage and fix."),
                hero, pipeline, checksCard, safetyCard);
        refresh();
        return page;
    }

    private static Label arrow() {
        Label a = new Label("\u2192");
        a.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 22px;");
        a.setMinWidth(Region.USE_PREF_SIZE);
        return a;
    }

    /** Call whenever the page is shown: the selected project may have changed. */
    public void refresh() {
        Path path = project.get();
        if (path == null) {
            projectName.setText("No project selected");
            projectPath.setText("Choose a project folder to enable the scan.");
            start.setDisable(true);
        } else {
            Path fileName = path.getFileName();
            projectName.setText(fileName == null ? path.toString() : fileName.toString());
            projectPath.setText(shortPath(path.toAbsolutePath().toString(), 90));
            start.setDisable(false);
        }
    }

    private static VBox step(String number, String title, String text) {
        Label n = circle(number, PRIMARY_SOFT, PRIMARY, 34);

        Label t = new Label(title);
        t.setStyle(strong(15));
        HBox head = new HBox(10, n, t);
        head.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(10, head, wrapped(text, muted(13)));
        box.setPadding(new Insets(18));
        box.setStyle(GuiTheme.cardStyle());
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setMaxWidth(Double.MAX_VALUE);
        box.setPrefWidth(10);
        return box;
    }

    private static HBox safetyLine(String text) {
        Label tick = new Label("\u2713");
        tick.setStyle("-fx-text-fill: #16A34A; -fx-font-weight: bold; -fx-font-size: 14px;");
        tick.setMinWidth(Region.USE_PREF_SIZE);
        Label body = wrapped(text, "-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;");
        body.setMinHeight(Region.USE_PREF_SIZE);
        HBox.setHgrow(body, Priority.ALWAYS);
        HBox row = new HBox(10, tick, body);
        row.setAlignment(Pos.TOP_LEFT);
        return row;
    }
}
