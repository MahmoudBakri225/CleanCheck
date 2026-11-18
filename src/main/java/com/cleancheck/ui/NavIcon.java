package com.cleancheck.ui;

import java.util.Map;
import javafx.scene.Group;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;

/**
 * Small outline icon drawn from a vector path. Every icon sits in the same fixed-size box, so the labels
 * next to them always start at the same x position (the old text glyphs had different widths).
 */
final class NavIcon extends StackPane {

    private static final double BOX = 22;
    private static final double SCALE = 0.78;

    /** 24x24 outline paths (Feather-style). */
    private static final Map<String, String> PATHS = Map.ofEntries(
            Map.entry("Home", "M3 9l9-7 9 7v11a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z M9 22V12h6v10"),
            Map.entry("Dashboard", "M3 3h7v7H3z M14 3h7v7h-7z M14 14h7v7h-7z M3 14h7v7H3z"),
            Map.entry("Analyze", "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M10 8l6 4-6 4z"),
            Map.entry("Scan Results", "M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z M14 2v6h6 M16 13H8 M16 17H8"),
            Map.entry("Issues", "M10.29 3.86L1.82 18a2 2 0 0 0 1.71 3h16.94a2 2 0 0 0 1.71-3L13.71 3.86a2 2 0 0 0-3.42 0z M12 9v4 M12 17h.01"),
            Map.entry("Security Review", "M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z M9 12l2 2 4-4"),
            Map.entry("Metrics", "M18 20V10 M12 20V4 M6 20v-6"),
            Map.entry("Regression", "M17 1l4 4-4 4 M3 11V9a4 4 0 0 1 4-4h14 M7 23l-4-4 4-4 M21 13v2a4 4 0 0 1-4 4H3"),
            Map.entry("Quality History", "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 6v6l4 2"),
            Map.entry("Class Mode", "M12 2L2 7l10 5 10-5-10-5z M2 17l10 5 10-5 M2 12l10 5 10-5"),
            Map.entry("Fix Verification", "M22 11.08V12a10 10 0 1 1-5.93-9.14 M22 4L12 14.01l-3-3"),
            Map.entry("Rules", "M8 6h13 M8 12h13 M8 18h13 M3 6h.01 M3 12h.01 M3 18h.01"),
            Map.entry("About", "M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20z M12 16v-4 M12 8h.01")
    );

    private final SVGPath path = new SVGPath();

    NavIcon(String name, String color) {
        path.setContent(PATHS.getOrDefault(name, PATHS.get("About")));
        path.setFill(Color.TRANSPARENT);
        path.setStrokeWidth(2);
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        path.setScaleX(SCALE);
        path.setScaleY(SCALE);
        setColor(color);

        setMinSize(BOX, BOX);
        setPrefSize(BOX, BOX);
        setMaxSize(BOX, BOX);
        getChildren().add(new Group(path));
        setMouseTransparent(true);
    }

    void setColor(String color) {
        path.setStroke(Color.web(color));
    }
}
