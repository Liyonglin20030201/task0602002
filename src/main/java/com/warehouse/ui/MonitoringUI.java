package com.warehouse.ui;

import com.warehouse.model.*;
import javafx.animation.AnimationTimer;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.*;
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

        // Right panel: robot info + task input form
        VBox rightPanel = new VBox(10);
        rightPanel.setPrefWidth(300);

        robotInfoPanel = new VBox(5);
        robotInfoPanel.setPadding(new Insets(10));
        Label robotTitle = new Label("机器人状态");
        robotTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
        robotInfoPanel.getChildren().add(robotTitle);

        ScrollPane robotScroll = new ScrollPane(robotInfoPanel);
        robotScroll.setFitToWidth(true);
        robotScroll.setPrefHeight(300);

        VBox taskInputForm = createTaskInputForm();

        rightPanel.getChildren().addAll(robotScroll, taskInputForm);
        root.setRight(rightPanel);

        // Bottom panel: task info
        taskInfoPanel = new VBox(3);
        taskInfoPanel.setPadding(new Insets(10));
        Label taskTitle = new Label("任务队列");
        taskTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
        taskInfoPanel.getChildren().add(taskTitle);
        ScrollPane taskScroll = new ScrollPane(taskInfoPanel);
        taskScroll.setFitToWidth(true);
        taskScroll.setPrefHeight(160);
        root.setBottom(taskScroll);

        // Top bar
        root.setTop(createTopBar());

        Scene scene = new Scene(root, 1280, 800);
        primaryStage.setTitle("仓库多智能体调度系统 - 实时监控");
        primaryStage.setScene(scene);
        primaryStage.setOnCloseRequest(e -> {
            Platform.exit();
            System.exit(0);
        });
        primaryStage.show();

        AnimationTimer timer = new AnimationTimer() {
            private long lastUpdate = 0;

            @Override
            public void handle(long now) {
                if (now - lastUpdate >= 100_000_000L) {
                    render();
                    updateInfoPanels();
                    lastUpdate = now;
                }
            }
        };
        timer.start();
    }

    private VBox createTaskInputForm() {
        VBox form = new VBox(8);
        form.setPadding(new Insets(10));
        form.setStyle("-fx-border-color: #999; -fx-border-width: 1; -fx-background-color: #f9f9f9;");

        Label formTitle = new Label("手动录入任务");
        formTitle.setFont(Font.font("System", FontWeight.BOLD, 13));

        // Task type
        HBox typeRow = new HBox(5);
        typeRow.setAlignment(Pos.CENTER_LEFT);
        Label typeLabel = new Label("类型:");
        typeLabel.setPrefWidth(50);
        ComboBox<String> typeCombo = new ComboBox<>(
                FXCollections.observableArrayList("拣货 (PICKING)", "上架 (SHELVING)"));
        typeCombo.setValue("拣货 (PICKING)");
        typeCombo.setPrefWidth(150);
        typeRow.getChildren().addAll(typeLabel, typeCombo);

        // Priority
        HBox priorityRow = new HBox(5);
        priorityRow.setAlignment(Pos.CENTER_LEFT);
        Label priorityLabel = new Label("优先级:");
        priorityLabel.setPrefWidth(50);
        ComboBox<String> priorityCombo = new ComboBox<>(
                FXCollections.observableArrayList("紧急", "高", "普通", "低"));
        priorityCombo.setValue("普通");
        priorityCombo.setPrefWidth(150);
        priorityRow.getChildren().addAll(priorityLabel, priorityCombo);

        // Pickup position
        HBox pickupRow = new HBox(5);
        pickupRow.setAlignment(Pos.CENTER_LEFT);
        Label pickupLabel = new Label("起点:");
        pickupLabel.setPrefWidth(50);
        Spinner<Integer> pickupX = new Spinner<>(0, 19, 0);
        pickupX.setPrefWidth(70);
        pickupX.setEditable(true);
        Label commaLabel1 = new Label(",");
        Spinner<Integer> pickupY = new Spinner<>(0, 14, 1);
        pickupY.setPrefWidth(70);
        pickupY.setEditable(true);
        pickupRow.getChildren().addAll(pickupLabel, pickupX, commaLabel1, pickupY);

        // Delivery position
        HBox deliveryRow = new HBox(5);
        deliveryRow.setAlignment(Pos.CENTER_LEFT);
        Label deliveryLabel = new Label("终点:");
        deliveryLabel.setPrefWidth(50);
        Spinner<Integer> deliveryX = new Spinner<>(0, 19, 19);
        deliveryX.setPrefWidth(70);
        deliveryX.setEditable(true);
        Label commaLabel2 = new Label(",");
        Spinner<Integer> deliveryY = new Spinner<>(0, 14, 1);
        deliveryY.setPrefWidth(70);
        deliveryY.setEditable(true);
        deliveryRow.getChildren().addAll(deliveryLabel, deliveryX, commaLabel2, deliveryY);

        // Submit button
        Button submitBtn = new Button("提交任务");
        submitBtn.setStyle("-fx-background-color: #4CAF50; -fx-text-fill: white; -fx-font-weight: bold;");
        submitBtn.setPrefWidth(200);

        Label resultLabel = new Label("");
        resultLabel.setFont(Font.font("System", 11));

        submitBtn.setOnAction(e -> {
            TaskType type = typeCombo.getValue().contains("PICKING") ? TaskType.PICKING : TaskType.SHELVING;
            TaskPriority priority = switch (priorityCombo.getValue()) {
                case "紧急" -> TaskPriority.URGENT;
                case "高" -> TaskPriority.HIGH;
                case "低" -> TaskPriority.LOW;
                default -> TaskPriority.NORMAL;
            };

            Position pickup = new Position(pickupX.getValue(), pickupY.getValue());
            Position delivery = new Position(deliveryX.getValue(), deliveryY.getValue());

            // Validate positions are walkable
            WarehouseMap map = state.getMap();
            if (!map.isWalkable(pickup.getX(), pickup.getY())) {
                resultLabel.setText("起点位置不可通行!");
                resultLabel.setTextFill(Color.RED);
                return;
            }
            if (!map.isWalkable(delivery.getX(), delivery.getY())) {
                resultLabel.setText("终点位置不可通行!");
                resultLabel.setTextFill(Color.RED);
                return;
            }

            WarehouseTask task = new WarehouseTask(type, pickup, delivery, priority);
            state.addTask(task);
            // Notify via external order mechanism
            ExternalOrderService.getInstance().submitTask(task);

            resultLabel.setText("任务#" + task.getId() + " 已提交 [" + priority.getLabel() + "]");
            resultLabel.setTextFill(Color.GREEN);
        });

        // Quick-add buttons for common operations
        Label quickLabel = new Label("快捷操作:");
        quickLabel.setFont(Font.font("System", FontWeight.BOLD, 11));

        HBox quickBtns = new HBox(5);
        Button urgentPickBtn = new Button("紧急拣货");
        urgentPickBtn.setStyle("-fx-background-color: #f44336; -fx-text-fill: white; -fx-font-size: 10;");
        urgentPickBtn.setOnAction(e -> {
            WarehouseMap map = state.getMap();
            List<Position> shelves = map.getShelfPositions();
            List<Position> deliveries = map.getDeliveryPoints();
            Position shelf = shelves.get((int) (Math.random() * shelves.size()));
            Position shelfAccess = map.getAdjacentWalkable(shelf);
            Position delivery = deliveries.get((int) (Math.random() * deliveries.size()));
            WarehouseTask task = new WarehouseTask(TaskType.PICKING, shelfAccess, delivery, TaskPriority.URGENT);
            state.addTask(task);
            ExternalOrderService.getInstance().submitTask(task);
            resultLabel.setText("紧急拣货#" + task.getId() + " 已提交");
            resultLabel.setTextFill(Color.ORANGERED);
        });

        Button batchBtn = new Button("批量3单");
        batchBtn.setStyle("-fx-background-color: #2196F3; -fx-text-fill: white; -fx-font-size: 10;");
        batchBtn.setOnAction(e -> {
            WarehouseMap map = state.getMap();
            List<Position> shelves = map.getShelfPositions();
            List<Position> deliveries = map.getDeliveryPoints();
            int count = 0;
            for (int i = 0; i < 3; i++) {
                Position shelf = shelves.get((int) (Math.random() * shelves.size()));
                Position shelfAccess = map.getAdjacentWalkable(shelf);
                Position delivery = deliveries.get((int) (Math.random() * deliveries.size()));
                WarehouseTask task = new WarehouseTask(TaskType.PICKING, shelfAccess, delivery, TaskPriority.HIGH);
                state.addTask(task);
                ExternalOrderService.getInstance().submitTask(task);
                count++;
            }
            resultLabel.setText("已批量提交 " + count + " 个高优先级任务");
            resultLabel.setTextFill(Color.BLUE);
        });
        quickBtns.getChildren().addAll(urgentPickBtn, batchBtn);

        form.getChildren().addAll(formTitle, typeRow, priorityRow, pickupRow, deliveryRow,
                submitBtn, resultLabel, new Separator(), quickLabel, quickBtns);
        return form;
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

        gc.setFill(Color.web("#f8f8f8"));
        gc.fillRect(0, 0, mapCanvas.getWidth(), mapCanvas.getHeight());

        for (int x = 0; x < map.getWidth(); x++) {
            for (int y = 0; y < map.getHeight(); y++) {
                drawCell(gc, x, y, map.getCell(x, y));
            }
        }

        gc.setStroke(Color.LIGHTGRAY);
        gc.setLineWidth(0.5);
        for (int x = 0; x <= map.getWidth(); x++) {
            gc.strokeLine(x * CELL_SIZE, 0, x * CELL_SIZE, map.getHeight() * CELL_SIZE);
        }
        for (int y = 0; y <= map.getHeight(); y++) {
            gc.strokeLine(0, y * CELL_SIZE, map.getWidth() * CELL_SIZE, y * CELL_SIZE);
        }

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

        Color robotColor = switch (robot.getStatus()) {
            case IDLE -> Color.DODGERBLUE;
            case MOVING -> Color.RED;
            case LOADING, UNLOADING -> Color.ORANGE;
            case CHARGING -> Color.GREEN;
            case WAITING -> Color.PURPLE;
        };

        gc.setFill(robotColor);
        gc.fillOval(px, py, size, size);

        gc.setFill(Color.WHITE);
        gc.setFont(Font.font("System", FontWeight.BOLD, 10));
        String id = robot.getId().replace("robot", "R");
        gc.fillText(id, px + 4, py + size / 2 + 4);

        double barX = pos.getX() * CELL_SIZE + PADDING;
        double barY = pos.getY() * CELL_SIZE + CELL_SIZE - PADDING - 4;
        double barWidth = (CELL_SIZE - 2 * PADDING) * (robot.getBattery() / 100.0);
        gc.setFill(robot.getBattery() > 50 ? Color.LIMEGREEN :
                robot.getBattery() > 20 ? Color.YELLOW : Color.RED);
        gc.fillRect(barX, barY, barWidth, 3);
    }

    private void updateInfoPanels() {
        Platform.runLater(() -> {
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

            taskInfoPanel.getChildren().clear();
            Label taskTitle = new Label("任务队列 (最近10条)");
            taskTitle.setFont(Font.font("System", FontWeight.BOLD, 14));
            taskInfoPanel.getChildren().add(taskTitle);

            List<WarehouseTask> tasks = state.getAllTasks();
            int start = Math.max(0, tasks.size() - 10);
            for (int i = tasks.size() - 1; i >= start; i--) {
                WarehouseTask task = tasks.get(i);
                String taskText = String.format("任务#%d [%s|%s] %s → %s  状态: %s",
                        task.getId(),
                        task.getType() == TaskType.PICKING ? "拣货" : "上架",
                        task.getPriority().getLabel(),
                        task.getPickupPosition(), task.getDeliveryPosition(),
                        translateTaskStatus(task.getStatus()));
                if (task.getAssignedRobotId() != null) {
                    taskText += " → " + task.getAssignedRobotId();
                }
                Label taskLabel = new Label(taskText);
                taskLabel.setFont(Font.font("System", 11));
                taskLabel.setTextFill(getTaskColor(task.getStatus()));

                // Highlight by priority
                if (task.getPriority() == TaskPriority.URGENT) {
                    taskLabel.setStyle("-fx-font-weight: bold;");
                }
                taskInfoPanel.getChildren().add(taskLabel);
            }

            long activeRobots = state.getAllRobots().stream()
                    .filter(r -> r.getStatus() != RobotStatus.IDLE).count();
            long completedTasks = tasks.stream()
                    .filter(t -> t.getStatus() == TaskStatus.COMPLETED).count();
            long urgentPending = tasks.stream()
                    .filter(t -> t.getStatus() == TaskStatus.PENDING && t.getPriority() == TaskPriority.URGENT).count();
            String statusText = String.format("机器人: %d台 | 活跃: %d台 | 已完成: %d | 紧急待处理: %d",
                    state.getAllRobots().size(), activeRobots, completedTasks, urgentPending);
            statusLabel.setText(statusText);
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
