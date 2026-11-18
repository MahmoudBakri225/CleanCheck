package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import com.cleancheck.fix.FixEngine;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * The Dashboard: overall quality score (ring + severity distribution), three severity cards with accent
 * borders and a plain-language meaning, and a scan speed / performance card.
 * <p>
 * The page owns its widgets. {@link DashboardController} only calls {@link #create()}, {@link #clear()} and
 * {@link #show}; all of them must be called on the JavaFX Application Thread (the GUI already does so from
 * {@code Platform.runLater}). Colours come from {@link GuiTheme} variables, so light and dark mode both work.
 */
final class DashboardPage {

    private static final double SPEED_BUDGET_SECONDS = 15.0;

    private final ScoreRing ring = new ScoreRing();
    private final VBox fixList = new VBox(0);
    private final VBox riskList = new VBox(12);
    private final GridPane heat = new GridPane();
    private final VBox insights = new VBox(12);
    private final Label hint = new Label("Run a scan to see your quality score.");
    private final Label autoFixBadge = badge(RuleKnowledge.autoFixRules().size() + " verified auto-fix rules",
            "white", "#6366F1");

    private final VBox banner = new VBox();
    private final Label bannerPill = new Label();
    private final Label bannerHead = new Label();
    private final Label bannerSub = new Label();
    private final Label potentialValue = new Label("\u2014");
    private final Label potentialText = new Label();
    private final HBox bannerFacts = new HBox(10);

    private final Label criticalValue = new Label("0");
    private final Label warningValue = new Label("0");
    private final Label infoValue = new Label("0");
    private final ProgressBar criticalShare = new ProgressBar(0);
    private final ProgressBar warningShare = new ProgressBar(0);
    private final ProgressBar infoShare = new ProgressBar(0);
    private final Label criticalPercent = new Label();
    private final Label warningPercent = new Label();
    private final Label infoPercent = new Label();

    private final Label totalValue = new Label("0");
    private final Label timeValue = new Label("\u2014");
    private final Label speedVerdict = new Label();
    private final ProgressBar speedBar = new ProgressBar(0);
    private final Label filesValue = new Label("\u2014");
    private final Label filesRate = new Label("\u2014");
    private final Label issueRate = new Label("\u2014");

    VBox create() {
        // transparent ring: it sits inside our own card
        ring.setStyle("-fx-background-color: transparent;");
        ring.setPrefWidth(Region.USE_COMPUTED_SIZE);
        ring.setMinHeight(Region.USE_COMPUTED_SIZE);

        GridPane top = grid(16, 31, 23, 23, 23);
        top.add(scoreCard(), 0, 0);
        top.add(severityCard("Critical", "CRITICAL", criticalValue, criticalShare, criticalPercent,
                CRITICAL, TINT_CRITICAL, TINT_CRITICAL_BORDER, "High Impact"), 1, 0);
        top.add(severityCard("Warning", "WARNING", warningValue, warningShare, warningPercent,
                WARNING, TINT_WARNING, TINT_WARNING_BORDER, "Review Suggested"), 2, 0);
        top.add(severityCard("Info", "INFO", infoValue, infoShare, infoPercent,
                INFO, TINT_INFO, TINT_INFO_BORDER, "Improvement"), 3, 0);
        fill(top);

        GridPane middle = grid(16, 62, 38);
        middle.add(fixCard(), 0, 0);
        middle.add(insightsCard(), 1, 0);
        fill(middle);

        heat.setHgap(6);
        heat.setVgap(6);
        VBox heatCard = new VBox(14, sectionLabel("Risk heatmap"),
                wrapped("Files against rule categories. Darker and redder means more weighted risk.", muted(13)), heat);
        heatCard.setPadding(new Insets(22));
        heatCard.setStyle(GuiTheme.cardStyle());

        GridPane bottom = grid(16, 66, 34);
        bottom.add(speedCard(), 0, 0);
        bottom.add(totalCard(), 1, 0);
        fill(bottom);

        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Dashboard", "Your quality score, what to fix first, and where the risk is."),
                createBanner(),
                top,
                middle,
                heatCard,
                bottom);
        clear();
        return page;
    }

    // ---------------------------------------------------------------------
    // Cards
    // ---------------------------------------------------------------------

    private VBox createBanner() {
        bannerPill.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.18); -fx-background-radius: 999; -fx-padding: 5 12 5 12;");
        bannerHead.setStyle("-fx-text-fill: white; -fx-font-size: 28px; -fx-font-weight: bold;");
        bannerSub.setWrapText(true);
        bannerSub.setMinHeight(Region.USE_PREF_SIZE);
        bannerSub.setMaxWidth(560);
        bannerSub.setStyle("-fx-text-fill: rgba(255,255,255,0.88); -fx-font-size: 14px;");
        bannerFacts.setAlignment(Pos.CENTER_LEFT);
        VBox left = new VBox(10, bannerPill, bannerHead, bannerSub, bannerFacts);
        left.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(left, Priority.ALWAYS);

        Label key = new Label("AUTO-FIXABLE NOW");
        key.setStyle("-fx-text-fill: rgba(255,255,255,0.78); -fx-font-size: 11px; -fx-font-weight: bold;");
        potentialValue.setStyle("-fx-text-fill: white; -fx-font-size: 44px; -fx-font-weight: bold;");
        potentialText.setWrapText(true);
        potentialText.setMinHeight(Region.USE_PREF_SIZE);
        potentialText.setMaxWidth(250);
        potentialText.setStyle("-fx-text-fill: rgba(255,255,255,0.85); -fx-font-size: 12px;");
        VBox right = new VBox(4, key, potentialValue, potentialText);
        right.setAlignment(Pos.CENTER_LEFT);
        right.setPadding(new Insets(14, 20, 14, 20));
        right.setMinWidth(230);
        right.setStyle("-fx-background-color: rgba(255,255,255,0.12); -fx-background-radius: 18;"
                + "-fx-border-color: rgba(255,255,255,0.25); -fx-border-radius: 18;");

        HBox row = new HBox(24, left, right);
        row.setAlignment(Pos.CENTER_LEFT);
        banner.getChildren().setAll(row);
        banner.setPadding(new Insets(24, 30, 24, 30));
        styleBanner(-1);
        return banner;
    }

    private void styleBanner(int score) {
        String gradient = score < 0
                ? "#312E81 0%, #4F46E5 55%, #0E7490 100%"
                : score >= 80 ? "#064E3B 0%, #059669 55%, #0E7490 100%"
                : score >= 50 ? "#78350F 0%, #D97706 55%, #B45309 100%"
                : "#7F1D1D 0%, #DC2626 55%, #9D174D 100%";
        banner.setStyle("-fx-background-color: linear-gradient(to bottom right, " + gradient + ");"
                + "-fx-background-radius: 26; -fx-border-color: rgba(255,255,255,0.16); -fx-border-radius: 26;"
                + "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.30), 30, 0, 0, 12);");
    }

    private static Label fact(String text) {
        Label l = new Label(text);
        l.setMinWidth(Region.USE_PREF_SIZE);
        l.setStyle("-fx-text-fill: white; -fx-font-size: 12px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 999; -fx-padding: 5 12 5 12;");
        return l;
    }

    private static int weight(String severity) {
        return switch (severity == null ? "" : severity.toUpperCase(java.util.Locale.ROOT)) {
            case "CRITICAL" -> 5;
            case "WARNING" -> 3;
            default -> 1;
        };
    }

    private void updateBanner(int score, int total, int critical, double seconds, int files, List<IssueRow> issues) {
        styleBanner(score);
        List<IssueRow> open = issues == null ? List.of() : issues.stream()
                .filter(i -> !"Fixed".equalsIgnoreCase(i.getStatus())).toList();
        int riskAll = 0;
        int riskAuto = 0;
        int autoCount = 0;
        for (IssueRow i : open) {
            int w = weight(i.getSeverity());
            riskAll += w;
            if (i.isAutoFixable()) {
                riskAuto += w;
                autoCount++;
            }
        }
        bannerFacts.getChildren().clear();
        if (score < 0 || issues == null) {
            bannerPill.setText("NO SCAN YET");
            bannerHead.setText("Run a scan to see your quality");
            bannerSub.setText("Choose a project, press Scan, and this page turns into a summary of what to fix first.");
            potentialValue.setText("\u2014");
            potentialText.setText("Shown after the first scan.");
            return;
        }
        bannerPill.setText(score >= 80 ? "HEALTHY" : score >= 50 ? "GETTING THERE" : "NEEDS ATTENTION");
        bannerHead.setText(score >= 80 ? "Your code is in good shape"
                : score >= 50 ? "A few things are holding you back" : "Start with the critical findings");
        long fileCount = open.stream().map(IssueRow::getFile).distinct().count();
        bannerSub.setText(total == 0
                ? "No open findings in the latest scan."
                : total + " open finding" + (total == 1 ? "" : "s") + " in " + fileCount + " file"
                + (fileCount == 1 ? "" : "s") + (critical > 0 ? ", " + critical + " of them critical." : "."));
        bannerFacts.getChildren().addAll(
                fact("Score " + score + " / 100"),
                fact(files > 0 ? files + " files scanned" : "Scan complete"),
                fact(String.format("%.1fs", seconds)));
        int pct = riskAll == 0 ? 0 : (int) Math.round(100.0 * riskAuto / riskAll);
        int share = open.isEmpty() ? 0 : (int) Math.round(100.0 * autoCount / open.size());
        potentialValue.setText(riskAll == 0 ? "\u2014" : autoCount + " / " + open.size());
        potentialText.setText(riskAll == 0 ? "Nothing to fix."
                : "findings can be fixed automatically (" + share + "%), with backup and rollback. "
                + "They carry " + pct + "% of the total risk weight.");
    }

    private VBox scoreCard() {
        Label heading = new Label("OVERALL QUALITY");
        heading.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-letter-spacing: 1.2;");
        hint.setStyle(muted(13) + "-fx-text-alignment: center;");
        hint.setWrapText(true);
        hint.setMinHeight(Region.USE_PREF_SIZE);
        hint.setMaxWidth(Double.MAX_VALUE);
        hint.setAlignment(Pos.CENTER);

        VBox box = new VBox(10, heading, ring, hint);
        box.setAlignment(Pos.TOP_CENTER);
        box.setPadding(new Insets(22));
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    /** "Fix these first": the worst open findings, each marked as auto-fixable or manual review. */
    private VBox fixCard() {
        Label title = sectionLabel("Fix these first");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox head = new HBox(10, title, spacer, autoFixBadge);
        head.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(14, head, fixList);
        box.setPadding(new Insets(22));
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    private VBox insightsCard() {
        VBox box = new VBox(16, sectionLabel("Smart insights"), insights, riskTitle(), riskList);
        box.setPadding(new Insets(22));
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    private static Label riskTitle() {
        Label l = new Label("RISK BY FILE");
        l.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold; -fx-letter-spacing: 1.2;");
        return l;
    }

    private static HBox insightRow(String icon, String color, String title, String body) {
        Label ico = circle(icon, "rgba(255,255,255,0.08)", color, 38);
        Label t = new Label(title);
        t.setStyle(strong(14));
        Label d = wrapped(body, muted(12));
        VBox text = new VBox(3, t, d);
        HBox.setHgrow(text, Priority.ALWAYS);
        HBox row = new HBox(12, ico, text);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(12));
        row.setStyle("-fx-background-color: rgba(127,127,160,0.10); -fx-background-radius: 14;");
        return row;
    }

    /** Top files (rows) against rule categories (columns); each cell is coloured by its weighted risk. */
    private void buildHeatmap(List<IssueRow> open) {
        heat.getChildren().clear();
        heat.getColumnConstraints().clear();
        heat.getRowConstraints().clear();
        List<String> categories = RuleKnowledge.categories().stream()
                .filter(c -> !"Parse Error".equalsIgnoreCase(c)).toList();
        List<String> files = HotspotCalculator.byFile(open).stream().limit(5).map(HotspotRow::getName).toList();
        if (files.isEmpty()) {
            heat.add(wrapped("Nothing to show yet.", muted(12)), 0, 0);
            return;
        }
        ColumnConstraints nameCol = new ColumnConstraints(150);
        heat.getColumnConstraints().add(nameCol);
        for (int c = 0; c < categories.size(); c++) {
            ColumnConstraints col = new ColumnConstraints();
            col.setHgrow(Priority.ALWAYS);
            col.setPercentWidth(-1);
            col.setMinWidth(70);
            heat.getColumnConstraints().add(col);
            Label head = new Label(categories.get(c));
            head.setStyle(muted(11) + "-fx-font-weight: bold;");
            head.setMaxWidth(Double.MAX_VALUE);
            head.setAlignment(Pos.CENTER);
            GridPane.setHgrow(head, Priority.ALWAYS);
            heat.add(head, c + 1, 0);
        }
        for (int r = 0; r < files.size(); r++) {
            String file = files.get(r);
            Label name = new Label(shortPath(fileLabel(file), 22));
            name.setStyle(strong(12));
            heat.add(name, 0, r + 1);
            for (int c = 0; c < categories.size(); c++) {
                int risk = 0;
                for (IssueRow issue : open) {
                    if (issue.getFile().equals(file)
                            && categories.get(c).equals(RuleKnowledge.forRule(issue.getRule()).category())) {
                        risk += IssueAdvisor.riskWeight(issue.getSeverity());
                    }
                }
                Region cell = new Region();
                cell.setMinHeight(30);
                cell.setMaxWidth(Double.MAX_VALUE);
                String fill = risk == 0 ? "rgba(127,127,160,0.10)"
                        : risk <= 2 ? "rgba(56,189,248,0.60)"
                        : risk <= 6 ? "rgba(245,158,11,0.75)" : "rgba(244,63,94,0.85)";
                cell.setStyle("-fx-background-color: " + fill + "; -fx-background-radius: 8;");
                if (risk > 0) {
                    Tooltip.install(cell, new Tooltip(categories.get(c) + ": risk " + risk));
                }
                GridPane.setHgrow(cell, Priority.ALWAYS);
                heat.add(cell, c + 1, r + 1);
            }
        }
    }

    private static int severityRank(String severity) {
        return switch (severity == null ? "" : severity.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "CRITICAL" -> 0;
            case "WARNING" -> 1;
            default -> 2;
        };
    }

    /** Rebuilds the list, the insights and the risk bars from the open findings. */
    private void showIssues(List<IssueRow> all) {
        List<IssueRow> open = all == null ? List.<IssueRow>of() : all.stream()
                .filter(i -> !"Fixed".equalsIgnoreCase(i.getStatus()))
                .sorted(Comparator.comparingInt((IssueRow i) -> severityRank(i.getSeverity())))
                .toList();

        fixList.getChildren().clear();
        if (open.isEmpty()) {
            fixList.getChildren().add(wrapped(all == null
                    ? "Run a scan to see what to fix first."
                    : "Nothing to fix. Nice and clean.", muted(13)));
        }
        for (IssueRow issue : open.stream().limit(7).toList()) {
            boolean auto = issue.isAutoFixable();
            Label rule = new Label(issue.getRule());
            rule.setStyle(strong(13));
            rule.setMinWidth(Region.USE_PREF_SIZE);
            Label where = new Label(fileLabel(issue.getFile()) + ":" + issue.getLine());
            where.setStyle(muted(12));
            Region gap = new Region();
            HBox.setHgrow(gap, Priority.ALWAYS);
            Label action = new Label(auto ? "\u2713 Auto-fix" : "Review \u2192");
            action.setStyle("-fx-text-fill: " + (auto ? SUCCESS : PRIMARY) + "; -fx-font-size: 12px; -fx-font-weight: bold;");
            action.setMinWidth(Region.USE_PREF_SIZE);
            Label sev = severityBadge(issue.getSeverity());
            sev.setMinWidth(78);
            sev.setAlignment(Pos.CENTER);
            HBox row = new HBox(14, sev, rule, where, gap, action);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(11, 0, 11, 0));
            row.setStyle("-fx-border-color: " + BORDER + "; -fx-border-width: 1 0 0 0;");
            fixList.getChildren().add(row);
        }

        insights.getChildren().clear();
        long critical = open.stream().filter(i -> severityRank(i.getSeverity()) == 0).count();
        long auto = open.stream().filter(i -> i.isAutoFixable()).count();
        long files = open.stream().map(IssueRow::getFile).distinct().count();
        if (open.isEmpty()) {
            insights.getChildren().add(insightRow("\u2714", SUCCESS, "All clear",
                    all == null ? "Run a scan to get insights." : "No open findings in this project."));
        } else {
            if (critical > 0) {
                insights.getChildren().add(insightRow("!", CRITICAL, "Fix critical findings first",
                        critical + " critical in " + files + " file" + (files == 1 ? "" : "s")
                                + ". They hold the score back the most."));
            }
            if (auto > 0) {
                insights.getChildren().add(insightRow("\u26A1", SUCCESS, "Quick win",
                        auto + " finding" + (auto == 1 ? "" : "s")
                                + " can be fixed automatically, with backup and rollback."));
            }
            if (critical == 0 && auto == 0) {
                insights.getChildren().add(insightRow("\u2713", INFO, "Polish",
                        "Only low-risk findings are left. Fix them when convenient."));
            }
        }

        buildHeatmap(open);

        riskList.getChildren().clear();
        List<HotspotRow> files4 = HotspotCalculator.byFile(all == null ? List.of() : all).stream().limit(4).toList();
        double max = files4.stream().mapToInt(r -> Integer.parseInt(r.getRiskScore())).max().orElse(1);
        Map<String, Integer> worst = new HashMap<>();
        for (IssueRow issue : open) {
            worst.merge(issue.getFile(), severityRank(issue.getSeverity()), Math::min);
        }
        for (HotspotRow row : files4) {
            int risk = Integer.parseInt(row.getRiskScore());
            int rank = worst.getOrDefault(row.getName(), 2);
            String color = rank == 0 ? CRITICAL : (rank == 1 ? WARNING : INFO);
            riskList.getChildren().add(barRow(shortPath(fileLabel(row.getName()), 22), risk / Math.max(1.0, max),
                    color, "risk " + risk, 150));
        }
        if (files4.isEmpty()) {
            riskList.getChildren().add(wrapped("No files at risk.", muted(12)));
        }
    }

    private VBox severityCard(String title, String severity, Label value, ProgressBar share, Label percent,
            String accent, String tint, String tintBorder, String badgeText) {
        Region strip = new Region();
        strip.setMinHeight(5);
        strip.setPrefHeight(5);
        strip.setStyle("-fx-background-color: " + accent + "; -fx-background-radius: 5;");

        Label name = new Label(title.toUpperCase(java.util.Locale.ROOT));
        name.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        name.setMinWidth(Region.USE_PREF_SIZE);
        Label badge = badge(badgeText, "white", accent);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox head = new HBox(8, name, spacer, badge);
        head.setAlignment(Pos.CENTER_LEFT);

        value.setStyle("-fx-text-fill: " + accent + "; -fx-font-size: 52px; -fx-font-weight: bold;");

        share.setMaxWidth(Double.MAX_VALUE);
        share.setPrefHeight(8);
        share.setStyle("-fx-accent: " + accent + ";");
        percent.setStyle(muted(12));

        Region grow = new Region();
        VBox.setVgrow(grow, Priority.ALWAYS);
        VBox box = new VBox(10, strip, head, value,
                wrapped(RuleKnowledge.severityMeaning(severity), muted(13)), grow, share, percent);
        box.setPadding(new Insets(18));
        box.setMinHeight(190);
        box.setStyle("-fx-background-color: " + tint + ";"
                + "-fx-background-radius: 18;"
                + "-fx-border-color: " + tintBorder + ";"
                + "-fx-border-radius: 18; -fx-border-width: 1.5;"
                + "-fx-effect: dropshadow(gaussian, rgba(15,23,42,0.07), 24, 0, 0, 8);");
        return box;
    }

    private VBox speedCard() {
        Label icon = circle("\u26A1", "rgba(245,158,11,0.16)", "#D97706", 40);
        Label name = new Label("SCAN SPEED & PERFORMANCE");
        name.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox head = new HBox(12, icon, name, spacer, speedVerdict);
        head.setAlignment(Pos.CENTER_LEFT);

        timeValue.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 40px; -fx-font-weight: bold;");
        Label caption = new Label("analysis time");
        caption.setStyle(muted(13));
        HBox big = new HBox(10, timeValue, caption);
        big.setAlignment(Pos.BASELINE_LEFT);

        speedBar.setMaxWidth(Double.MAX_VALUE);
        speedBar.setPrefHeight(10);
        Label barLabel = new Label("Speed rating (scaled by number of files)");
        barLabel.setStyle(muted(12));

        HBox metrics = new HBox(14, metric("Files scanned", filesValue), metric("Throughput", filesRate),
                metric("Findings found", issueRate));
        for (var node : metrics.getChildren()) {
            HBox.setHgrow(node, Priority.ALWAYS);
        }

        VBox box = new VBox(12, head, big, speedBar, barLabel, metrics);
        box.setPadding(new Insets(22));
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    private static VBox metric(String title, Label value) {
        Label t = new Label(title);
        t.setStyle(muted(12));
        value.setStyle(strong(16));
        VBox box = new VBox(2, t, value);
        box.setPadding(new Insets(10, 12, 10, 12));
        box.setMaxWidth(Double.MAX_VALUE);
        box.setStyle("-fx-background-color: " + BG + "; -fx-background-radius: 12;");
        return box;
    }

    private VBox totalCard() {
        Label title = new Label("OPEN ISSUES");
        title.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        totalValue.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 40px; -fx-font-weight: bold;");
        VBox box = new VBox(8, title, totalValue,
                wrapped("Findings that are already fixed are not counted here.", muted(13)));
        box.setPadding(new Insets(22));
        box.setStyle(GuiTheme.cardStyle());
        return box;
    }

    // ---------------------------------------------------------------------
    // State
    // ---------------------------------------------------------------------

    /** Back to the empty state (no scan yet). */
    void clear() {
        ring.reset();
        hint.setText("Run a scan to see your quality score.");
        showIssues(null);
        updateBanner(-1, 0, 0, 0, 0, null);
        setCounts(0, 0, 0, 0);
        timeValue.setText("\u2014");
        filesValue.setText("\u2014");
        filesRate.setText("\u2014");
        issueRate.setText("\u2014");
        speedBar.setProgress(0);
        styleBadge(speedVerdict, "No scan yet", MUTED);
    }

    /**
     * Shows the result of a scan.
     *
     * @param score   quality score 0..100, or a negative number when it is not known
     * @param total   open findings
     * @param files   number of files scanned, 0 when not known
     */
    void show(int score, int total, int critical, int warning, int info, double seconds, int files) {
        show(score, total, critical, warning, info, seconds, files, null);
    }

    void show(int score, int total, int critical, int warning, int info, double seconds, int files,
            List<IssueRow> issues) {
        showIssues(issues == null ? List.of() : issues);
        updateBanner(score, total, critical, seconds, files, issues);
        hint.setText(critical > 0
                ? critical + " critical finding" + (critical == 1 ? "" : "s") + " hold the score back."
                : total > 0 ? "No critical findings. Keep polishing." : "No open findings. Nice and clean.");
        if (score >= 0) {
            ring.setScore(score);
        } else {
            ring.reset();
        }
        setCounts(total, critical, warning, info);

        timeValue.setText(String.format("%.1fs", seconds));
        double budget = Math.max(SPEED_BUDGET_SECONDS, Math.max(1, files) * 4.0);
        double rating = Math.max(0, Math.min(1, 1 - seconds / budget));
        speedBar.setProgress(rating);
        String color = seconds < budget * 0.35 ? SUCCESS
                : (seconds < budget * 0.75 ? WARNING : CRITICAL);
        speedBar.setStyle("-fx-accent: " + color + ";");
        String verdict = seconds < budget * 0.35 ? "Fast"
                : (seconds < budget * 0.75 ? "Normal" : "Slow");
        styleBadge(speedVerdict, verdict, color);

        double safeSeconds = Math.max(seconds, 0.05);
        filesValue.setText(files > 0 ? String.valueOf(files) : "\u2014");
        filesRate.setText(files > 0 ? String.format("%.2f files/s", files / safeSeconds) : "\u2014");
        issueRate.setText(String.valueOf(total));
    }

    private void setCounts(int total, int critical, int warning, int info) {
        totalValue.setText(String.valueOf(total));
        criticalValue.setText(String.valueOf(critical));
        warningValue.setText(String.valueOf(warning));
        infoValue.setText(String.valueOf(info));
        criticalShare.setProgress(fraction(critical, total));
        warningShare.setProgress(fraction(warning, total));
        infoShare.setProgress(fraction(info, total));
        criticalPercent.setText(percent(critical, total));
        warningPercent.setText(percent(warning, total));
        infoPercent.setText(percent(info, total));
    }

    private static double fraction(int part, int total) {
        return total <= 0 ? 0 : (double) part / total;
    }

    private static String percent(int part, int total) {
        return total <= 0 ? "of open issues" : Math.round(100.0 * part / total) + "% of open issues";
    }

    private static void styleBadge(Label label, String text, String color) {
        label.setText(text);
        label.setStyle("-fx-text-fill: white; -fx-background-color: " + color + ";"
                + "-fx-background-radius: 999; -fx-padding: 3 10 3 10;"
                + "-fx-font-size: 11px; -fx-font-weight: bold;");
    }

    // ---------------------------------------------------------------------
    // Layout helpers
    // ---------------------------------------------------------------------

    private static GridPane grid(double gap, double... percents) {
        GridPane grid = new GridPane();
        grid.setHgap(gap);
        for (double percent : percents) {
            ColumnConstraints column = new ColumnConstraints();
            column.setPercentWidth(percent);
            column.setHgrow(Priority.ALWAYS);
            grid.getColumnConstraints().add(column);
        }
        return grid;
    }

    private static void fill(GridPane grid) {
        for (var node : grid.getChildren()) {
            if (node instanceof Region region) {
                region.setMaxWidth(Double.MAX_VALUE);
                region.setMaxHeight(Double.MAX_VALUE);
            }
            GridPane.setFillWidth(node, true);
            GridPane.setFillHeight(node, true);
        }
    }
}
