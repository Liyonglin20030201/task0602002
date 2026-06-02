package com.warehouse.model;

import java.util.concurrent.atomic.AtomicInteger;

public class WarehouseTask {
    private static final AtomicInteger ID_GENERATOR = new AtomicInteger(0);

    private final int id;
    private final TaskType type;
    private final Position pickupPosition;
    private final Position deliveryPosition;
    private volatile TaskStatus status;
    private volatile String assignedRobotId;
    private final long createdTime;

    public WarehouseTask(TaskType type, Position pickupPosition, Position deliveryPosition) {
        this.id = ID_GENERATOR.incrementAndGet();
        this.type = type;
        this.pickupPosition = pickupPosition;
        this.deliveryPosition = deliveryPosition;
        this.status = TaskStatus.PENDING;
        this.createdTime = System.currentTimeMillis();
    }

    public int getId() { return id; }
    public TaskType getType() { return type; }
    public Position getPickupPosition() { return pickupPosition; }
    public Position getDeliveryPosition() { return deliveryPosition; }
    public TaskStatus getStatus() { return status; }
    public void setStatus(TaskStatus status) { this.status = status; }
    public String getAssignedRobotId() { return assignedRobotId; }
    public void setAssignedRobotId(String assignedRobotId) { this.assignedRobotId = assignedRobotId; }
    public long getCreatedTime() { return createdTime; }

    @Override
    public String toString() {
        return "Task#" + id + "[" + type + " " + status + " from=" + pickupPosition + " to=" + deliveryPosition + "]";
    }
}
