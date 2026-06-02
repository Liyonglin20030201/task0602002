package com.warehouse.model;

public class RobotInfo {
    private final String id;
    private volatile Position position;
    private volatile RobotStatus status;
    private volatile double battery;
    private volatile Integer currentTaskId;
    private volatile Position targetPosition;

    public RobotInfo(String id, Position position) {
        this.id = id;
        this.position = position;
        this.status = RobotStatus.IDLE;
        this.battery = 100.0;
    }

    public String getId() { return id; }
    public Position getPosition() { return position; }
    public void setPosition(Position position) { this.position = position; }
    public RobotStatus getStatus() { return status; }
    public void setStatus(RobotStatus status) { this.status = status; }
    public double getBattery() { return battery; }
    public void setBattery(double battery) { this.battery = battery; }
    public Integer getCurrentTaskId() { return currentTaskId; }
    public void setCurrentTaskId(Integer currentTaskId) { this.currentTaskId = currentTaskId; }
    public Position getTargetPosition() { return targetPosition; }
    public void setTargetPosition(Position targetPosition) { this.targetPosition = targetPosition; }

    public void consumeBattery(double amount) {
        this.battery = Math.max(0, this.battery - amount);
    }

    public boolean needsCharging() {
        return battery < 20.0;
    }

    @Override
    public String toString() {
        return "Robot[" + id + " at=" + position + " status=" + status + " battery=" + String.format("%.1f", battery) + "%]";
    }
}
