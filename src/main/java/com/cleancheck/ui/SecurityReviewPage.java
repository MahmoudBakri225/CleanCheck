package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import com.cleancheck.fix.FixEngine;
import com.cleancheck.security.SecurityCatalog;
import com.cleancheck.security.SecurityScore;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.Group;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import javafx.scene.shape.StrokeLineCap;

/**
 * Security Review: the security findings of the latest scan, each with its CWE and OWASP Top 10 category,
 * how it is exploited and the safe fix. It is a preliminary review (single-file pattern analysis), and the
 * page says so instead of promising security.
 */
public final class SecurityReviewPage {

    private final VBox content = new VBox(20);
    private final VBox detail = new VBox(12);

    public VBox create() {
        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Security Review", "Security leads mapped to CWE and OWASP — treat findings as places to check, not as proof."),
                disclaimer(),
                content);
        clear();
        return page;
    }

    public void clear() {
        content.getChildren().setAll(sectionCard("No data yet", null,
                emptyState("\u25C8", "No security review yet",
                        "Run an analysis. The security findings appear here as soon as the scan finishes.")),
                coverageCard());
    }

    /** Rebuilds the page from the current findings. Fixed findings are ignored. */
    public void show(List<IssueRow> issues) {
        List<IssueRow> findings = new ArrayList<>();
        List<String> severities = new ArrayList<>();
        Set<String> rules = new HashSet<>();
        for (IssueRow issue : issues) {
            if ("Fixed".equalsIgnoreCase(issue.getStatus()) || !SecurityCatalog.isSecurity(issue.getRule())) {
                continue;
            }
            findings.add(issue);
            severities.add(issue.getSeverity());
            rules.add(issue.getRule());
        }

        if (findings.isEmpty()) {
            content.getChildren().setAll(sectionCard("No known risky patterns", null,
                    emptyState("\u2713", "Nothing suspicious in the latest scan",
                            "The " + SecurityCatalog.all().size() + " security rules found nothing. This is not a "
                                    + "guarantee: they only look for known patterns inside single files.")),
                    coverageCard());
            return;
        }

        SecurityScore.Result score = SecurityScore.of(severities);
        String gradeColor = score.score() >= 75 ? SUCCESS : score.score() >= 50 ? WARNING : CRITICAL;

        // ---- grade card
        StackPane gauge = gradeGauge(score.grade(), score.score(), gradeColor, 150);
        Label gradeKey = new Label("SECURITY GRADE");
        gradeKey.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        Label gradeNum = new Label(score.score() + " / 100");
        gradeNum.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 28px; -fx-font-weight: bold;");
        VBox gradeText = new VBox(6, gradeKey, gradeNum,
                wrapped(score.critical() + " critical  \u00B7  " + score.warning() + " warnings", muted(13)),
                wrapped(rules.size() + " of " + SecurityCatalog.all().size() + " weakness types found", muted(12)));
        gradeText.setAlignment(Pos.CENTER_LEFT);
        HBox gradeBox = new HBox(22, gauge, gradeText);
        gradeBox.setAlignment(Pos.CENTER_LEFT);
        gradeBox.setPadding(new Insets(22));
        gradeBox.setMinWidth(380);
        gradeBox.setStyle(cardStyle());

        // ---- OWASP Top 10 grid
        GridPane tiles = new GridPane();
        tiles.setHgap(10);
        tiles.setVgap(10);
        for (int i = 0; i < 5; i++) {
            ColumnConstraints cc = new ColumnConstraints();
            cc.setPercentWidth(20);
            cc.setHgrow(Priority.ALWAYS);
            tiles.getColumnConstraints().add(cc);
        }
        for (int i = 0; i < OWASP_NAMES.length; i++) {
            String code = String.format("A%02d", i + 1);
            int count = 0;
            boolean critical = false;
            for (IssueRow f : findings) {
                String o = SecurityCatalog.info(f.getRule()).map(SecurityCatalog.Info::owasp).orElse("");
                if (o.startsWith(code)) {
                    count++;
                    critical |= "CRITICAL".equalsIgnoreCase(f.getSeverity());
                }
            }
            VBox tile = owaspTile(code, OWASP_NAMES[i], count, critical);
            tile.setMaxWidth(Double.MAX_VALUE);
            tiles.add(tile, i % 5, i / 5);
            GridPane.setFillWidth(tile, true);
        }
        Label gridTitle = new Label("OWASP Top 10 coverage");
        gridTitle.setStyle(strong(16));
        Label gridHint = new Label("findings per category");
        gridHint.setStyle(muted(12));
        Region gsp = new Region();
        HBox.setHgrow(gsp, Priority.ALWAYS);
        HBox gridHead = new HBox(gsp, gridHint);
        gridHead.getChildren().add(0, gridTitle);
        gridHead.setAlignment(Pos.CENTER_LEFT);
        VBox owaspCard = new VBox(14, gridHead, tiles);
        owaspCard.setPadding(new Insets(20, 22, 22, 22));
        owaspCard.setStyle(cardStyle());
        HBox.setHgrow(owaspCard, Priority.ALWAYS);

        HBox top = new HBox(18, gradeBox, owaspCard);
        top.setAlignment(Pos.TOP_LEFT);

        // ---- findings list
        VBox list = new VBox(2);
        List<HBox> rowsList = new ArrayList<>();
        for (IssueRow f : findings) {
            HBox row = findingRow(f);
            rowsList.add(row);
            list.getChildren().add(row);
            row.setOnMouseClicked(e -> {
                for (HBox r : rowsList) {
                    r.setStyle(rowStyle(false));
                }
                row.setStyle(rowStyle(true));
                showDetail(f);
            });
        }
        VBox findingsCard = sectionCard("Findings",
                "Select one to see how it is exploited and how to fix it.", list);
        VBox detailCard = sectionCard("Details", null, detail);

        content.getChildren().setAll(top, findingsCard, detailCard, coverageCard());
        rowsList.get(0).setStyle(rowStyle(true));
        showDetail(findings.get(0));
    }

    private static final String[] OWASP_NAMES = {
        "Access Control", "Crypto Failures", "Injection", "Insecure Design",
        "Misconfig", "Old Components", "Auth Failures", "Integrity",
        "Logging", "SSRF"
    };

    private static String rowStyle(boolean selected) {
        return selected
                ? "-fx-background-color: " + PRIMARY_SOFT + "; -fx-background-radius: 12;"
                : "-fx-background-color: transparent; -fx-background-radius: 12;";
    }

    private static HBox findingRow(IssueRow f) {
        String color = severityColor(f.getSeverity());
        Label sev = new Label(f.getSeverity());
        sev.setMinWidth(88);
        sev.setAlignment(Pos.CENTER);
        sev.setStyle("-fx-font-size: 11px; -fx-font-weight: bold; -fx-padding: 4 0 4 0; -fx-background-radius: 99;"
                + "-fx-text-fill: " + color + "; -fx-background-color: " + color + "26;");
        Label rule = new Label(f.getRule());
        rule.setMinWidth(190);
        rule.setStyle(strong(14));
        var info = SecurityCatalog.info(f.getRule());
        Label cwe = new Label(info.map(SecurityCatalog.Info::cwe).orElse(""));
        cwe.setMinWidth(80);
        cwe.setStyle("-fx-text-fill: " + PRIMARY + "; -fx-font-size: 13px;");
        String o = info.map(SecurityCatalog.Info::owasp).orElse("");
        Label owasp = new Label(o.length() >= 3 ? o.substring(0, 3) : o);
        owasp.setMinWidth(50);
        owasp.setStyle(muted(13));
        Label where = new Label(fileLabel(f.getFile()) + ":" + f.getLine());
        where.setStyle(muted(13));
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Label go = new Label("Details \u2192");
        go.setStyle("-fx-text-fill: " + PRIMARY + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        HBox row = new HBox(14, sev, rule, cwe, owasp, where, sp, go);
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(11, 12, 11, 12));
        row.setCursor(javafx.scene.Cursor.HAND);
        row.setStyle(rowStyle(false));
        return row;
    }

    private static VBox owaspTile(String code, String name, int count, boolean critical) {
        String color = count == 0 ? MUTED : critical ? CRITICAL : WARNING;
        Label c = new Label(code + ":2021");
        c.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 10px; -fx-font-weight: bold;");
        Label n = new Label(String.valueOf(count));
        n.setStyle("-fx-text-fill: " + color + "; -fx-font-size: 24px; -fx-font-weight: bold;");
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        HBox head = new HBox(c, sp, n);
        head.setAlignment(Pos.CENTER_LEFT);
        Label t = new Label(name);
        t.setWrapText(true);
        t.setMinHeight(34);
        t.setStyle("-fx-text-fill: " + TEXT + "; -fx-font-size: 12px; -fx-font-weight: bold;");
        VBox tile = new VBox(2, head, t);
        tile.setPadding(new Insets(10, 12, 10, 12));
        tile.setStyle(count == 0
                ? "-fx-background-color: rgba(127,127,160,0.08); -fx-background-radius: 14;"
                + "-fx-border-color: rgba(127,127,160,0.22); -fx-border-radius: 14;"
                : "-fx-background-color: " + color + "26; -fx-background-radius: 14;"
                + "-fx-border-color: " + color + "88; -fx-border-radius: 14;");
        return tile;
    }

    private static StackPane gradeGauge(String grade, int score, String color, double size) {
        double r = size / 2 - 9;
        Circle track = new Circle(r);
        track.setFill(Color.TRANSPARENT);
        track.setStroke(Color.web("#7F7FA0", 0.22));
        track.setStrokeWidth(13);
        Arc arc = new Arc(0, 0, r, r, 90, -360.0 * Math.max(1, Math.min(100, score)) / 100.0);
        arc.setType(ArcType.OPEN);
        arc.setFill(Color.TRANSPARENT);
        arc.setStroke(Color.web(color));
        arc.setStrokeWidth(13);
        arc.setStrokeLineCap(StrokeLineCap.ROUND);
        Label g = new Label(grade);
        g.setStyle("-fx-text-fill: " + color + "; -fx-font-size: 54px; -fx-font-weight: bold;");
        StackPane pane = new StackPane(new Group(track, arc), g);
        pane.setMinSize(size, size);
        pane.setPrefSize(size, size);
        pane.setMaxSize(size, size);
        return pane;
    }

    // ---------------------------------------------------------------------

    private void showDetail(IssueRow row) {
        detail.getChildren().clear();
        if (row == null) {
            detail.getChildren().add(wrapped("Select a finding in the table.", muted(13)));
            return;
        }
        var found = SecurityCatalog.info(row.getRule());
        if (found.isEmpty()) {
            detail.getChildren().add(wrapped(row.getMessage(), strong(13)));
            return;
        }
        SecurityCatalog.Info info = found.get();

        Label name = new Label(info.rule());
        name.setStyle(strong(16));
        HBox title = new HBox(8, severityBadge(row.getSeverity()), name,
                badge(info.cwe(), PRIMARY, PRIMARY_SOFT), badge(info.owasp(), PRIMARY, PRIMARY_SOFT));
        title.setAlignment(Pos.CENTER_LEFT);

        Label where = new Label(shortPath(row.getFile(), 90) + "  \u00B7  line " + row.getLine());
        where.setStyle(muted(12));

        detail.getChildren().addAll(
                title,
                where,
                wrapped(row.getMessage(), strong(13)),
                block("What the weakness is", info.cwe() + ": " + info.cweTitle() + ". " + info.problem()),
                block("How it can be exploited", info.attack()),
                block("How to fix it", numbered(info.steps())),
                block("Before", code(info.bad())),
                block("After", code(info.good())));
        if (row.isAutoFixable()) {
            detail.getChildren().add(wrapped(
                    "A verified automatic fix exists for this finding. Open it in Issues and press Apply Fix.",
                    "-fx-text-fill: " + SUCCESS + "; -fx-font-size: 13px; -fx-font-weight: bold;"));
        } else {
            detail.getChildren().add(wrapped(
                    "No automatic fix: this change needs a decision from you.", muted(12)));
        }
    }

    private static VBox block(String heading, String text) {
        Label h = new Label(heading.toUpperCase(java.util.Locale.ROOT));
        h.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        return new VBox(4, h, wrapped(text, "-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;"));
    }

    private static VBox block(String heading, javafx.scene.Node body) {
        Label h = new Label(heading.toUpperCase(java.util.Locale.ROOT));
        h.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11px; -fx-font-weight: bold;");
        return new VBox(4, h, body);
    }

    private static String numbered(List<String> steps) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < steps.size(); i++) {
            text.append(i + 1).append(".  ").append(steps.get(i));
            if (i < steps.size() - 1) {
                text.append('\n');
            }
        }
        return text.toString();
    }

    private static Label code(String text) {
        Label label = new Label(text);
        label.setWrapText(true);
        label.setMaxWidth(Double.MAX_VALUE);
        label.setStyle("-fx-font-family: 'Consolas', 'Menlo', 'Monospaced'; -fx-font-size: 12px;"
                + "-fx-text-fill: " + TEXT + "; -fx-background-color: " + PRIMARY_SOFT + ";"
                + "-fx-background-radius: 10; -fx-padding: 10 12 10 12;");
        return label;
    }

    /** Plain statement of what this review is, so nobody reads a good grade as a promise. */
    private static VBox disclaimer() {
        Label text = wrapped(
                "Preliminary security review. CleanCheck analyzes one file at a time, so it can raise false "
                        + "alarms and can miss flaws that cross classes. Treat a finding as a place to check, and a "
                        + "clean result as \"nothing known found\", not as proof the code is secure.",
                "-fx-text-fill: " + TEXT + "; -fx-font-size: 13px;");
        VBox box = new VBox(text);
        box.setPadding(new Insets(12, 16, 12, 16));
        box.setStyle("-fx-background-color: " + TINT_WARNING + ";"
                + "-fx-border-color: " + TINT_WARNING_BORDER + ";"
                + "-fx-background-radius: 12; -fx-border-radius: 12;");
        return box;
    }

    private static VBox coverageCard() {
        FlowPane checks = new FlowPane(10, 10);
        for (SecurityCatalog.Info info : SecurityCatalog.all()) {
            checks.getChildren().add(badge(info.rule() + "  \u00B7  " + info.cwe(), PRIMARY, PRIMARY_SOFT));
        }
        VBox limits = new VBox(6,
                wrapped("\u2022  Looks at one file at a time. Data that travels between classes or files is not followed.", muted(13)),
                wrapped("\u2022  Pattern checks can raise false alarms. Read each finding before you act.", muted(13)),
                wrapped("\u2022  Does not check the libraries you depend on for known vulnerable versions.", muted(13)),
                wrapped("\u2022  Secret values are never printed in findings or reports.", muted(13)));
        VBox box = new VBox(14, checks, limits);
        return sectionCard("What this review checks",
                SecurityCatalog.all().size() + " weakness types, based on the OWASP Top 10 (2021).", box);
    }
}
