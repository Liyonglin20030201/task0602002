package com.warehouse.ui;

import com.warehouse.model.*;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.Stage;

import java.util.Collection;
import java.util.List;

public class MonitoringUI extends Application {
    private static final int CELL_SIZE = 40;
    private static final int PADDING = 2;

    private Canvas mapCanvas;
    private VBox robotInfoPanel;
    private VBox taskInfoPanel;
    private Label statusLabel;
    private WarehouseState state;

    @Override
    public void start(Stage primaryStage) {
        state = WarehouseState.getInstance();

        BorderPane root = new BorderPane();
        root.setPadding(new Insets(10));

        // Map canvas
        WarehouseMap map = state.getMap();
        mapCanvas = new Canvas(map.getWidth() * CELL_SIZE, map.getHeight() * CELL_SIZE);
        StackPane canvasContainer = new StackPane(mapCanvas);
        canvasContainer.setStyle("-fx-border-color: #333; -fx-border-width: 2;");
        root.setCenter(canvasContainer);

        // Right panel: robot info
        robotInfoPanel = new VBox(5);
        robotInfoPanel.setPadding(new Insets(10));
        robotInfoPanel.setPrefWidth(280);
        Label robotTitle = new Label("机器人状态");
        robotTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
        robotInfoPanel.getChildren().add(robotTitle);
        ScrollPane robotScroll = new ScrollPane(robotInfoPanel);
        robotScroll.setFitToWidth(true);
        robotScroll.setPrefWidth(300);
        root.setRight(robotScroll);

        // Bottom panel: task info
        taskInfoPanel = new VBox(3);
        taskInfoPanel.setPadding(new Insets(10));
        Label taskTitle = new Label("任务队列");
        taskTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
        taskInfoPanel.getChildren().add(taskTitle);
        ScrollPane taskScroll = new ScrollPane(taskInfoPanel);
        taskScroll.setFitToWidth(true);
        taskScroll.setPrefHeight(150);
        root.setBottom(taskScroll);

        // Status bar
        statusLabel = new Label("系统运行中...");
        statusLabel.setFont(Font.font("System", FontWeight.NORMAL, 12));
        HBox statusBar = new HBox(statusLabel);
        statusBar.setPadding(new Insets(5));
        statusBar.setStyle("-fx-background-color: #f0f0f0;");
        root.setTop(createTopBar());

        Scene scene = new Scene(root, 1200, 750);
        primaryStage.setTitle("仓库多智能体调度系统 - 实时监控");
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> {
            Platform.exit();
            System.exit(0);
        });
        primaryStage.show();

        // Animation timer for continuous rendering
        AnimationTimer timer = new AnimationTimer() {
            private long lastUpdate = 0;

            @Override
            public void handle(long now) {
                if (now - lastUpdate >= 100_000_000L) { // 10 FPS
                    render();
                    updateInfoPanels();
                    lastUpdate = now;
                }
            }
        };
        timer.start();
    }

    private HBox createTopBar() {
        HBox topBar = new HBox(20);
        topBar.setPadding(new Insets(5, 10, 10, 10));

        Label title = new Label("仓库多智能体调度系统");
        title.setFont(Font.font("System", FontWeight.BOLD, 18));

        statusLabel = new Label("系统运行中");
        statusLabel.setFont(Font.font("System", FontWeight.NORMAL, 12));
        statusLabel.setTextFill(Color.GREEN);

        HBox legend = createLegend();

        topBar.getChildren().addAll(title, statusLabel, legend);
        return topBar;
    }

    private HBox createLegend() {
        HBox legend = new HBox(10);
        legend.getChildren().addAll(
                createLegendItem("空地", Color.WHITE),
                createLegendItem("货架", Color.SADDLEBROWN),
                createLegendItem("充电桩", Color.GOLD),
                createLegendItem("取货点", Color.LIGHTBLUE),
                createLegendItem("送货点", Color.LIGHTGREEN),
                createLegendItem("机器人", Color.RED)
        );
        return legend;
    }

    private HBox createLegendItem(String text, Color color) {
        HBox item = new HBox(3);
        Label colorBox = new Label("■");
        colorBox.setTextFill(color);
        colorBox.setFont(Font.font("System", FontWeight.BOLD, 14));
        Label label = new Label(text);
        label.setFont(Font.font("System", 11));
        item.getChildren().addAll(colorBox, label);
        return item;
    }

    private void render() {
        GraphicsContext gc = mapCanvas.getGraphicsContext2D();
        WarehouseMap map = state.getMap();

        // Clear canvas
        gc.setFill(Color.web("#f8f8f8"));
        gc.fillRect(0, 0, mapCanvas.getWidth(), mapCanvas.getHeight());

        // Draw grid cells
        for (int x = 0; x < map.getWidth(); x++) {
            for (int y = 0; y < map.getHeight(); y++) {
                drawCell(gc, x, y, map.getCell(x, y));
            }
        }

        // Draw grid lines
        gc.setStroke(Color.LIGHTGRAY);
        gc.setLineWidth(0.5);
        for (int x = 0; x <= map.getWidth(); x++) {
            gc.strokeLine(x * CELL_SIZE, 0, x * CELL_SIZE, map.getHeight() * CELL_SIZE);
        }
        for (int y = 0; y <= map.getHeight(); y++) {
            gc.strokeLine(0, y * CELL_SIZE, map.getWidth() * CELL_SIZE, y * CELL_SIZE);
        }

        // Draw robots
        Collection<RobotInfo> robots = state.getAllRobots();
        for (RobotInfo robot : robots) {
            drawRobot(gc, robot);
        }
    }

    private void drawCell(GraphicsContext gc, int x, int y, CellType type) {
        double px = x * CELL_SIZE + PADDING;
        double py = y * CELL_SIZE + PADDING;
        double size = CELL_SIZE - 2 * PADDING;

        Color color = switch (type) {
            case EMPTY -> Color.WHITE;
            case OBSTACLE -> Color.DARKGRAY;
            case SHELF -> Color.SADDLEBROWN;
            case CHARGING_STATION -> Color.GOLD;
            case PICKUP_POINT -> Color.LIGHTBLUE;
            case DELIVERY_POINT -> Color.LIGHTGREEN;
        };

        gc.setFill(color);
        gc.fillRect(px, py, size, size);

        // Draw symbols
        gc.setFill(Color.BLACK);
        gc.setFont(Font.font("System", 10));
        if (type == CellType.CHARGING_STATION) {
            gc.setFont(Font.font("System", FontWeight.BOLD, 16));
            gc.setFill(Color.DARKGOLDENROD);
            gc.fillText("⚡", px + 10, py + 25);
        } else if (type == CellType.PICKUP_POINT) {
            gc.setFont(Font.font("System", FontWeight.BOLD, 11));
            gc.fillText("P", px + 14, py + 24);
        } else if (type == CellType.DELIVERY_POINT) {
            gc.setFont(Font.font("System", FontWeight.BOLD, 11));
            gc.fillText("D", px + 14, py + 24);
        }
    }

    private void drawRobot(GraphicsContext gc, RobotInfo robot) {
        Position pos = robot.getPosition();
        double px = pos.getX() * CELL_SIZE + PADDING + 4;
        double py = pos.getY() * CELL_SIZE + PADDING + 4;
        double size = CELL_SIZE - 2 * PADDING - 8;

        // Robot color based on status
        Color robotColor = switch (robot.getStatus()) {
            case IDLE -> Color.DODGERBLUE;
            case MOVING -> Color.RED;
            case LOADING, UNLOADING -> Color.ORANGE;
            case CHARGING -> Color.GREEN;
            case WAITING -> Color.PURPLE;
        };

        gc.setFill(robotColor);
        gc.fillOval(px, py, size, size);

        // Robot ID
        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("System", FontWeight.BOLD, 10));
        String id = robot.getId().replace("robot", "R");
        gc.fillText(id, px + 4, py + size / 2 + 4);

        // Battery indicator bar
        double barX = pos.getX() * CELL_SIZE + PADDING;
        double barY = pos.getY() * CELL_SIZE + CELL_SIZE - PADDING - 4;
        double barWidth = (CELL_SIZE - 2 * PADDING) * (robot.getBattery() / 100.0);
        gc.setFill(robot.getBattery() > 50 ? Color.LIMEGREEN :
                robot.getBattery() > 20 ? Color.YELLOW : Color.RED);
        gc.fillRect(barX, barY, barWidth, 3);
    }

    private void updateInfoPanels() {
        Platform.runLater(() -> {
            // Update robot panel
            robotInfoPanel.getChildren().clear();
            Label robotTitle = new Label("机器人状态");
            robotTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
            robotInfoPanel.getChildren().add(robotTitle);

            for (RobotInfo robot : state.getAllRobots()) {
                VBox card = new VBox(2);
                card.setPadding(new Insets(5));
                card.setStyle("-fx-border-color: #ddd; -fx-border-width: 1; -fx-background-color: #fafafa;");

                Label nameLabel = new Label(robot.getId());
                nameLabel.setFont(Font.font("System", FontWeight.BOLD, 12));

                String statusText = String.format("状态: %s | 位置: %s",
                        translateStatus(robot.getStatus()), robot.getPosition());
                Label statusLbl = new Label(statusText);
                statusLbl.setFont(Font.font("System", 11));

                String batteryText = String.format("电量: %.0f%%", robot.getBattery());
                if (robot.getCurrentTaskId() != null) {
                    batteryText += " | 任务#" + robot.getCurrentTaskId();
                }
                Label batteryLbl = new Label(batteryText);
                batteryLbl.setFont(Font.font("System", 11));
                batteryLbl.setTextFill(robot.getBattery() > 20 ? Color.BLACK : Color.RED);

                card.getChildren().addAll(nameLabel, statusLbl, batteryLbl);
                robotInfoPanel.getChildren().add(card);
            }

            // Update task panel
            taskInfoPanel.getChildren().clear();
            Label taskTitle = new Label("任务队列 (最近10条)");
            taskTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
            taskInfoPanel.getChildren().add(taskTitle);

            List<WarehouseTask> tasks = state.getAllTasks();
            int start = Math.max(0, tasks.size() - 10);
            for (int i = tasks.size() - 1; i >= start; i--) {
                WarehouseTask task = tasks.get(i);
                String taskText = String.format("任务#%d [%s] %s → %s  状态: %s",
                        task.getId(),
                        task.getType() == TaskType.PICKING ? "拣货" : "上架",
                        task.getPickupPosition(), task.getDeliveryPosition(),
                        translateTaskStatus(task.getStatus()));
                if (task.getAssignedRobotId() != null) {
                    taskText += " → " + task.getAssignedRobotId();
                }
                Label taskLabel = new Label(taskText);
                taskLabel.setFont(Font.font("System", 11));
                taskLabel.setTextFill(getTaskColor(task.getStatus()));
                taskInfoPanel.getChildren().add(taskLabel);
            }

            // Status bar update
            long activeRobots = state.getAllRobots().stream()
                    .filter(r -> r.getStatus() != RobotStatus.IDLE).count();
            long completedTasks = tasks.stream()
                    .filter(t -> t.getStatus() == TaskStatus.COMPLETED).count();
            statusLabel.setText(String.format("机器人: %d台 | 活跃: %d台 | 已完成任务: %d",
                    state.getAllRobots().size(), activeRobots, completedTasks));
        });
    }

    private String translateStatus(RobotStatus status) {
        return switch (status) {
            case IDLE -> "空闲";
            case MOVING -> "移动中";
            case LOADING -> "装货中";
            case UNLOADING -> "卸货中";
            case CHARGING -> "充电中";
            case WAITING -> "等待中";
        };
    }

    private String translateTaskStatus(TaskStatus status) {
        return switch (status) {
            case PENDING -> "等待中";
            case BIDDING -> "竞标中";
            case ASSIGNED -> "已分配";
            case IN_PROGRESS -> "进行中";
            case COMPLETED -> "已完成";
            case FAILED -> "失败";
        };
    }

    private Color getTaskColor(TaskStatus status) {
        return switch (status) {
            case PENDING -> Color.GRAY;
            case BIDDING -> Color.ORANGE;
            case ASSIGNED -> Color.BLUE;
            case IN_PROGRESS -> Color.DARKGREEN;
            case COMPLETED -> Color.GREEN;
            case FAILED -> Color.RED;
        };
    }
}
