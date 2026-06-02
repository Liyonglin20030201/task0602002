package com.warehouse.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class WarehouseState {
    private static final WarehouseState INSTANCE = new WarehouseState();

    private final WarehouseMap map;
    private final Map<String, RobotInfo> robots;
    private final List<WarehouseTask> tasks;
    private final List<StateListener> listeners;

    private WarehouseState() {
        this.map = WarehouseMap.createDefault();
        this.robots = new ConcurrentHashMap<>();
        this.tasks = new CopyOnWriteArrayList<>();
        this.listeners = new CopyOnWriteArrayList<>();
    }

    public static WarehouseState getInstance() {
        return INSTANCE;
    }

    public WarehouseMap getMap() { return map; }

    public void registerRobot(RobotInfo robot) {
        robots.put(robot.getId(), robot);
        map.updateRobotPosition(robot.getId(), robot.getPosition());
        notifyListeners();
    }

    public void updateRobotPosition(String robotId, Position newPos) {
        RobotInfo robot = robots.get(robotId);
        if (robot != null) {
            robot.setPosition(newPos);
            map.updateRobotPosition(robotId, newPos);
            notifyListeners();
        }
    }

    public void updateRobotStatus(String robotId, RobotStatus status) {
        RobotInfo robot = robots.get(robotId);
        if (robot != null) {
            robot.setStatus(status);
            notifyListeners();
        }
    }

    public RobotInfo getRobot(String robotId) {
        return robots.get(robotId);
    }

    public Collection<RobotInfo> getAllRobots() {
        return Collections.unmodifiableCollection(robots.values());
    }

    public void addTask(WarehouseTask task) {
        tasks.add(task);
        notifyListeners();
    }

    public void updateTaskStatus(int taskId, TaskStatus status) {
        for (WarehouseTask task : tasks) {
            if (task.getId() == taskId) {
                task.setStatus(status);
                notifyListeners();
                return;
            }
        }
    }

    public List<WarehouseTask> getAllTasks() {
        return Collections.unmodifiableList(tasks);
    }

    public WarehouseTask getTask(int taskId) {
        return tasks.stream().filter(t -> t.getId() == taskId).findFirst().orElse(null);
    }

    public void addListener(StateListener listener) {
        listeners.add(listener);
    }

    private void notifyListeners() {
        for (StateListener listener : listeners) {
            listener.onStateChanged();
        }
    }

    public interface StateListener {
        void onStateChanged();
    }
}
