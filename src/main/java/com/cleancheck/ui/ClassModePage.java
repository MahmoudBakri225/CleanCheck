package com.cleancheck.ui;

import static com.cleancheck.ui.GuiTheme.*;
import static com.cleancheck.ui.UiKit.*;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Class Mode layout for a mentor: folder bar, class summary, ranking, repeated mistakes and project details. */
public final class ClassModePage {

    private ClassModePage() {
    }

    public static VBox create(
            Label folderLabel,
            Button choose,
            Button analyze,
            Button export,
            Node summary,
            Node ranking,
            Node common,
            Node detail
    ) {
        folderLabel.setStyle("-fx-text-fill: rgba(255,255,255,0.88); -fx-font-size: 14px; -fx-font-weight: bold;");
        folderLabel.setWrapText(true);
        folderLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(folderLabel, Priority.ALWAYS);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.NEVER);
        Label tag = new Label("MENTOR VIEW  \u00B7  ONE FOLDER OF STUDENT PROJECTS");
        tag.setStyle("-fx-text-fill: white; -fx-font-size: 11px; -fx-font-weight: bold;"
                + "-fx-background-color: rgba(255,255,255,0.16); -fx-background-radius: 999; -fx-padding: 5 12 5 12;");
        VBox who = new VBox(8, tag, folderLabel);
        HBox.setHgrow(who, Priority.ALWAYS);
        HBox bar = new HBox(12, who, choose, analyze, export);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(24, 28, 24, 28));
        bar.setStyle("-fx-background-color: linear-gradient(to bottom right, #312E81 0%, #4F46E5 55%, #0E7490 100%);"
                + "-fx-background-radius: 24; -fx-border-color: rgba(255,255,255,0.16); -fx-border-radius: 24;"
                + "-fx-effect: dropshadow(gaussian, rgba(79,70,229,0.30), 30, 0, 0, 12);");

        VBox rankingCard = sectionCard("Class ranking",
                "Best score first. Click a student to see every finding.", ranking);
        VBox commonCard = sectionCard("Mistakes the class repeats",
                "Teach these first: they appear across the most projects.", common);
        var middle = split(60, 16, rankingCard, commonCard);

        VBox detailCard = new VBox(detail);
        detailCard.setPadding(new Insets(20));
        detailCard.setStyle(GuiTheme.cardStyle());

        VBox page = pageBox();
        page.getChildren().addAll(
                titleBlock("Class Mode", "Rank students by issue density and show the mistakes the class repeats most."),
                bar, summary, middle, detailCard);
        return page;
    }
}
