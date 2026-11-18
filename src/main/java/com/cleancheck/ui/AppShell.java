package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * Sidebar shell shared by the desktop app. Keeps navigation construction out of {@link CleanCheckGUI}.
 */
final class AppShell {

    private static final String ICON_NORMAL = "#7C8AA8";
    private static final String ICON_SELECTED = "#A5B4FC";

    private AppShell() {
    }

    static final String[] NAV_ITEMS = {
        "Home", "Dashboard", "Analyze", "Scan Results", "Issues", "Security Review", "Metrics",
        "Regression", "Quality History", "Class Mode", "Fix Verification", "Rules", "About"
    };

    static VBox createSidebar(Map<String, Button> navButtons, Consumer<String> onNavigate) {
        VBox bar = new VBox(4);
        bar.setPrefWidth(220);
        bar.setMinWidth(220);
        bar.setPadding(new Insets(22, 14, 20, 14));
        bar.setStyle(GuiTheme.sidebarStyle());

        for (String item : NAV_ITEMS) {
            Button b = new Button(item);
            b.setGraphic(new NavIcon(item, ICON_NORMAL));
            b.setGraphicTextGap(12);
            b.setMaxWidth(Double.MAX_VALUE);
            b.setAlignment(Pos.CENTER_LEFT);
            styleNav(b, false);
            b.setOnAction(e -> onNavigate.accept(item));
            navButtons.put(item, b);
            bar.getChildren().add(b);
        }

        Region spacer = new Region();
        VBox.setVgrow(spacer, Priority.ALWAYS);

        Label version = new Label("CleanCheck  ·  Quality Lab");
        version.setStyle("-fx-text-fill: #E2E8F0; -fx-font-size: 12px; -fx-font-weight: bold;");

        Label powered = new Label("Offline  ·  AST  ·  Mentored Review");
        powered.setStyle("-fx-text-fill: #64748B; -fx-font-size: 11px;");

        bar.getChildren().addAll(spacer, version, powered);
        return bar;
    }

    static void styleNav(Button b, boolean selected) {
        b.setStyle(selected ? GuiTheme.navSelected() : GuiTheme.navNormal());
        if (b.getGraphic() instanceof NavIcon icon) {
            icon.setColor(selected ? ICON_SELECTED : ICON_NORMAL);
        }
    }

    static Map<String, Button> newNavMap() {
        return new LinkedHashMap<>();
    }
}
