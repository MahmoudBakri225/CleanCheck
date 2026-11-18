package com.cleancheck.ui;

import java.util.List;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Polyline;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

/**
 * Small line chart of the quality score (0-100) over the scans, oldest on the left. Drawn by hand so it
 * follows the dark and light theme through the -cc-* style variables.
 */
final class TrendChart extends Region {

    private static final double LEFT = 38;
    private static final double RIGHT = 18;
    private static final double TOP = 14;
    private static final double BOTTOM = 30;

    private final List<Integer> scores;
    private final List<String> labels;

    /** @param scores oldest first, values 0..100 */
    TrendChart(List<Integer> scores, List<String> labels) {
        this.scores = scores;
        this.labels = labels;
        setMinHeight(210);
        setPrefHeight(210);
        setMaxHeight(210);
    }

    private static String colorFor(int score) {
        return score >= 80 ? GuiTheme.SUCCESS : score >= 50 ? GuiTheme.WARNING : GuiTheme.CRITICAL;
    }

    private static Text axisText(String value) {
        Text t = new Text(value);
        t.setFont(Font.font(11));
        t.setFill(Color.web("#8E98B8"));
        return t;
    }

    @Override
    protected void layoutChildren() {
        getChildren().clear();
        double w = getWidth();
        double h = getHeight();
        if (w <= LEFT + RIGHT || scores.isEmpty()) {
            return;
        }
        double plotW = w - LEFT - RIGHT;
        double plotH = h - TOP - BOTTOM;

        for (int v = 0; v <= 100; v += 25) {
            double y = TOP + plotH * (1 - v / 100.0);
            Line grid = new Line(LEFT, y, w - RIGHT, y);
            grid.setStroke(Color.web("#7F7FA0", 0.22));
            grid.getStrokeDashArray().addAll(4.0, 5.0);
            Text tick = axisText(String.valueOf(v));
            tick.setX(LEFT - 8 - tick.getLayoutBounds().getWidth());
            tick.setY(y + 4);
            getChildren().addAll(grid, tick);
        }

        int n = scores.size();
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            xs[i] = n == 1 ? LEFT + plotW / 2 : LEFT + plotW * i / (n - 1);
            ys[i] = TOP + plotH * (1 - Math.max(0, Math.min(100, scores.get(i))) / 100.0);
        }
        String lineColor = colorFor(scores.get(n - 1));

        if (n > 1) {
            Polygon area = new Polygon();
            area.getPoints().addAll(xs[0], TOP + plotH);
            for (int i = 0; i < n; i++) {
                area.getPoints().addAll(xs[i], ys[i]);
            }
            area.getPoints().addAll(xs[n - 1], TOP + plotH);
            area.setFill(Color.web(lineColor, 0.14));
            Polyline line = new Polyline();
            for (int i = 0; i < n; i++) {
                line.getPoints().addAll(xs[i], ys[i]);
            }
            line.setStroke(Color.web(lineColor));
            line.setStrokeWidth(3);
            line.setStrokeLineCap(StrokeLineCap.ROUND);
            line.setStrokeLineJoin(StrokeLineJoin.ROUND);
            getChildren().addAll(area, line);
        }

        int step = Math.max(1, (int) Math.ceil(n / 8.0));
        for (int i = 0; i < n; i++) {
            Circle dot = new Circle(xs[i], ys[i], 5.5, Color.web(colorFor(scores.get(i))));
            dot.setStroke(Color.web("#0B1020"));
            dot.setStrokeWidth(2);
            Tooltip.install(dot, new Tooltip(labels.get(i) + ": " + scores.get(i) + " / 100"));
            getChildren().add(dot);
            if (i % step == 0 || i == n - 1) {
                Text x = axisText(labels.get(i));
                x.setX(xs[i] - x.getLayoutBounds().getWidth() / 2);
                x.setY(h - BOTTOM + 20);
                getChildren().add(x);
            }
        }
    }
}
