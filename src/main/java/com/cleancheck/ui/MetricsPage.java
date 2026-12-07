package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import com.cleancheck.quality.QualityScore;
import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/**
 * Metrics: how many open findings there are, which files and rules carry the most risk, and where to start.
 * Risk uses the same weights as the quality score (critical 5, warning 3, info 1).
 */
public final class MetricsPage {

    private static final int TOP = 8;

    private final VBox content = new VBox(22);

    public VBox create() {
        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Metrics", "Overview of code quality risk — where problems concentrate and what to fix first."),
                content);
        clear();
        return page;
    }

    public void clear() {
        content.getChildren().setAll(sectionCard("No data yet", null,
                emptyState("\u25A5", "Nothing to measure",
                        "Run an analysis. The metrics appear here as soon as the scan finishes.")));
    }

    /** Rebuilds every card from the current findings. Fixed findings are ignored. */
    public void show(List<IssueRow> issues) {
        show(issues, -1);
    }

    /** @param reportedScore the real score of the last scan, or -1 to estimate it */
    public void show(List<IssueRow> issues, int reportedScore) {
        int critical = 0;
        int warnings = 0;
        int info = 0;
        for (IssueRow issue : issues) {
            if ("Fixed".equalsIgnoreCase(issue.getStatus())) {
                continue;
            }
            String severity = issue.getSeverity() == null ? "" : issue.getSeverity().toUpperCase(java.util.Locale.ROOT);
            switch (severity) {
                case "CRITICAL" -> critical++;
                case "WARNING" -> warnings++;
                default -> info++;
            }
        }
        int open = critical + warnings + info;
        if (open == 0) {
            content.getChildren().setAll(sectionCard("All clear", null,
                    emptyState("\u2713", "No open findings", "Nothing to improve in the latest scan.")));
            return;
        }

        List<HotspotRow> files = HotspotCalculator.byFile(issues);
        List<HotspotRow> rules = HotspotCalculator.byRule(issues);

        VBox fileCard = sectionCard("Riskiest files",
                "Longer bar = more risk. Start with the top file.", barList(files, true));
        VBox ruleCard = sectionCard("Riskiest rules",
                "Ranked by the worst finding first, then by total risk.", barList(rules, false));
        HBox.setHgrow(fileCard, Priority.ALWAYS);
        HBox.setHgrow(ruleCard, Priority.ALWAYS);
        var lists = cardRow(fileCard, ruleCard);

        GridPane statGrid = new GridPane();
        statGrid.setHgap(14);
        statGrid.setVgap(14);
        for (int i = 0; i < 2; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(50);
            cc.setHgrow(Priority.ALWAYS);
            statGrid.getColumnConstraints().add(cc);
        }
        int k = 0;
        for (var node : cardRow(
                statCard("Open issues", String.valueOf(open), "still to fix", ACCENT),
                statCard("Critical", String.valueOf(critical), "likely bugs, fix first", CRITICAL),
                statCard("Warnings", String.valueOf(warnings), "design and maintenance", WARNING),
                statCard("Info", String.valueOf(info), "polish", INFO)).getChildren().toArray(new javafx.scene.Node[0])) {
            // cardRow lays its cards out in one row; re-add them as a 2x2 grid
            node.setManaged(true);
            statGrid.add(node, k % 2, k / 2);
            GridPane.setFillWidth(node, true);
            k++;
        }
        HBox top = new HBox(18, qualityHero(open, critical, warnings, info, reportedScore), statGrid);
        HBox.setHgrow(statGrid, Priority.ALWAYS);
        top.setAlignment(Pos.TOP_LEFT);

        content.getChildren().setAll(top, distribution(critical, warnings, info), lists, startHere(rules));
    }

    private static VBox distribution(int critical, int warnings, int info) {
        double total = Math.max(1, critical + warnings + info);
        GridPane bar = new GridPane();
        bar.setHgap(4);
        String[] colors = {CRITICAL, WARNING, INFO};
        int[] counts = {critical, warnings, info};
        String[] names = {"Critical", "Warnings", "Info"};
        HBox legend = new HBox(22);
        int col = 0;
        for (int i = 0; i < 3; i++) {
            if (counts[i] == 0) {
                continue;
            }
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(100.0 * counts[i] / total);
            bar.getColumnConstraints().add(cc);
            Region seg = new Region();
            seg.setMinHeight(16);
            seg.setMaxWidth(Double.MAX_VALUE);
            seg.setStyle("-fx-background-color: " + colors[i] + "; -fx-background-radius: 8;");
            bar.add(seg, col++, 0);
            GridPane.setFillWidth(seg, true);
        }
        for (int i = 0; i < 3; i++) {
            Label l = new Label(names[i] + "  " + counts[i] + "  ("
                    + Math.round(100.0 * counts[i] / total) + "%)");
            l.setStyle(strong(12));
            HBox item = new HBox(7, new Circle(5, Color.web(colors[i])), l);
            item.setAlignment(Pos.CENTER_LEFT);
            legend.getChildren().add(item);
        }
        return sectionCard("Severity mix", "How the open findings split by severity.", new VBox(14, bar, legend));
    }

    private static VBox qualityHero(int open, int critical, int warnings, int info, int reportedScore) {
        int score = reportedScore;
        String rating = score < 0 ? "Not scored" : new QualityScore().getRating(score);

        Label title = new Label("QUALITY SCORE");
        title.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        Label big = new Label(score < 0 ? "\u2014" : String.valueOf(score));
        big.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 64px; -fx-font-weight: bold;");
        Label rate = new Label(rating);
        String rateColor = score < 0 ? MUTED : (score >= 75 ? SUCCESS : score >= 50 ? WARNING : CRITICAL);
        rate.setStyle("-fx-text-fill: " + rateColor
                + "; -fx-font-size: 16px; -fx-font-weight: bold;");
        Label hint = new Label(open + " open findings  ·  critical weighted highest");
        hint.setStyle(muted(12));

        VBox left = new VBox(6, title, big, rate, hint);
        left.setAlignment(Pos.CENTER_LEFT);

        ScoreRing ring = new ScoreRing();
        if (score >= 0) {
            ring.setScore(score);
        } else {
            ring.reset();
        }

        HBox row = new HBox(28, left, ring);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(8, 8, 8, 8));

        VBox card = new VBox(row);
        card.setPadding(new Insets(22));
        card.setMinWidth(430);
        card.setStyle(GuiTheme.cardStyle());
        return card;
    }

    private static VBox barList(List<HotspotRow> rows, boolean files) {
        VBox box = new VBox(12);
        int max = 1;
        for (HotspotRow row : rows) {
            max = Math.max(max, parse(row.getRiskScore()));
        }
        int shown = 0;
        for (HotspotRow row : rows) {
            if (shown++ >= TOP) {
                break;
            }
            int risk = parse(row.getRiskScore());
            String color = row.getTopWeight() >= 5 ? CRITICAL : (row.getTopWeight() >= 3 ? WARNING : INFO);
            String issues = row.getIssues() + (row.getIssues().equals("1") ? " issue" : " issues");
            box.getChildren().add(barRow(files ? fileLabel(row.getName()) : row.getName(), risk / (double) max, color,
                    issues + "  \u00B7  risk " + risk, 170));
        }
        return box;
    }

    private static VBox startHere(List<HotspotRow> rules) {
        VBox box = new VBox(12);
        int shown = 0;
        for (HotspotRow row : rules) {
            if (shown++ >= 3) {
                break;
            }
            RuleKnowledge.Entry entry = RuleKnowledge.forRule(row.getName());
            Label title = new Label(shown + ".  " + entry.rule() + "  (" + row.getIssues() + ")");
            title.setStyle(strong(14));
            VBox item = new VBox(4, title,
                    wrapped(entry.problem(), "-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;"));
            if (!entry.steps().isEmpty()) {
                item.getChildren().add(wrapped("First step: " + entry.steps().get(0), muted(12)));
            }
            item.setPadding(new Insets(0, 0, 4, 0));
            box.getChildren().add(item);
        }
        return sectionCard("Where to start", "The three rules with the worst findings, and what to do about them.", box);
    }

    private static int parse(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }
}
