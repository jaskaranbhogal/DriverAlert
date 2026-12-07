package com.driveralert.ui;

import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

/** Shared layout for the dashboard workspace pages. */
public final class WorkspaceCards {
    private WorkspaceCards() {}

    public static Label text(String value, String style) {
        var label = new Label(value);
        label.getStyleClass().add(style);
        label.setWrapText(true);
        return label;
    }

    public static VBox header(String title, String description) {
        return new VBox(4, text(title, "app-title"), text(description, "muted"));
    }

    public static VBox card(String title, Node... fields) {
        var card = new VBox(8, text(title, "section-title"));
        card.getStyleClass().add("panel");
        card.setMinWidth(0);
        card.getChildren().addAll(fields);
        return card;
    }

    public static VBox metric(String title, Label value) {
        value.getStyleClass().add("metric-value");
        var metric = new VBox(4, text(title, "metric-label"), value);
        metric.getStyleClass().add("metric");
        metric.setMinWidth(0);
        return metric;
    }

    public static GridPane columns(double firstPercent, Node first, Node second) {
        var columns = new GridPane();
        columns.setHgap(12);
        columns.setMinWidth(0);
        for (double width : new double[] {firstPercent, 100 - firstPercent}) {
            var column = new ColumnConstraints();
            column.setPercentWidth(width);
            columns.getColumnConstraints().add(column);
        }
        columns.addRow(0, first, second);
        GridPane.setFillHeight(first, false);
        GridPane.setFillHeight(second, false);
        GridPane.setValignment(first, javafx.geometry.VPos.TOP);
        GridPane.setValignment(second, javafx.geometry.VPos.TOP);
        return columns;
    }

    public static GridPane metrics(VBox... metrics) {
        var grid = new GridPane();
        grid.setHgap(8);
        grid.setMinWidth(0);
        for (int i = 0; i < metrics.length; i++) {
            var column = new ColumnConstraints();
            column.setPercentWidth(100.0 / metrics.length);
            grid.getColumnConstraints().add(column);
            grid.add(metrics[i], i, 0);
        }
        return grid;
    }

    public static ScrollPane page(Node... children) {
        var content = new VBox(12, children);
        content.getStyleClass().add("workspace-page");
        content.setMinWidth(0);
        var page = new ScrollPane(content);
        page.setFitToWidth(true);
        page.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        page.getStyleClass().add("monitoring-viewport");
        return page;
    }
}
