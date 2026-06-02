package com.warehouse.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class WarehouseMap {
    private final int width;
    private final int height;
    private final CellType[][] grid;
    private final List<Position> shelfPositions;
    private final List<Position> chargingStations;
    private final List<Position> pickupPoints;
    private final List<Position> deliveryPoints;
    private final Map<String, Position> robotPositions;

    public WarehouseMap(int width, int height) {
        this.width = width;
        this.height = height;
        this.grid = new CellType[width][height];
        this.shelfPositions = new ArrayList<>();
        this.chargingStations = new ArrayList<>();
        this.pickupPoints = new ArrayList<>();
        this.deliveryPoints = new ArrayList<>();
        this.robotPositions = new ConcurrentHashMap<>();

        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                grid[x][y] = CellType.EMPTY;
            }
        }
    }

    public static WarehouseMap createDefault() {
        int w = 20, h = 15;
        WarehouseMap map = new WarehouseMap(w, h);

        // Shelves in rows
        for (int row = 2; row <= 12; row += 2) {
            for (int col = 3; col <= 16; col++) {
                if (col == 7 || col == 12) continue; // Leave aisles
                map.setCell(col, row, CellType.SHELF);
                map.shelfPositions.add(new Position(col, row));
            }
        }

        // Charging stations at corners
        map.setCell(0, 0, CellType.CHARGING_STATION);
        map.chargingStations.add(new Position(0, 0));
        map.setCell(19, 0, CellType.CHARGING_STATION);
        map.chargingStations.add(new Position(19, 0));
        map.setCell(0, 14, CellType.CHARGING_STATION);
        map.chargingStations.add(new Position(0, 14));
        map.setCell(19, 14, CellType.CHARGING_STATION);
        map.chargingStations.add(new Position(19, 14));

        // Pickup points (left side)
        for (int y = 1; y <= 13; y += 4) {
            map.setCell(0, y, CellType.PICKUP_POINT);
            map.pickupPoints.add(new Position(0, y));
        }

        // Delivery points (right side)
        for (int y = 1; y <= 13; y += 4) {
            map.setCell(19, y, CellType.DELIVERY_POINT);
            map.deliveryPoints.add(new Position(19, y));
        }

        return map;
    }

    public void setCell(int x, int y, CellType type) {
        grid[x][y] = type;
    }

    public CellType getCell(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) return CellType.OBSTACLE;
        return grid[x][y];
    }

    public boolean isWalkable(int x, int y) {
        if (x < 0 || x >= width || y < 0 || y >= height) return false;
        return grid[x][y] != CellType.OBSTACLE && grid[x][y] != CellType.SHELF;
    }

    public boolean isOccupiedByRobot(int x, int y, String excludeRobotId) {
        for (Map.Entry<String, Position> entry : robotPositions.entrySet()) {
            if (entry.getKey().equals(excludeRobotId)) continue;
            Position pos = entry.getValue();
            if (pos.getX() == x && pos.getY() == y) return true;
        }
        return false;
    }

    public void updateRobotPosition(String robotId, Position position) {
        robotPositions.put(robotId, position);
    }

    public void removeRobot(String robotId) {
        robotPositions.remove(robotId);
    }

    public int getWidth() { return width; }
    public int getHeight() { return height; }
    public CellType[][] getGrid() { return grid; }
    public List<Position> getShelfPositions() { return Collections.unmodifiableList(shelfPositions); }
    public List<Position> getChargingStations() { return Collections.unmodifiableList(chargingStations); }
    public List<Position> getPickupPoints() { return Collections.unmodifiableList(pickupPoints); }
    public List<Position> getDeliveryPoints() { return Collections.unmodifiableList(deliveryPoints); }
    public Map<String, Position> getRobotPositions() { return Collections.unmodifiableMap(robotPositions); }

    public Position findNearestCharging(Position from) {
        return chargingStations.stream()
                .min(Comparator.comparingDouble(cs -> cs.distanceTo(from)))
                .orElse(chargingStations.get(0));
    }

    public Position getAdjacentWalkable(Position shelfPos) {
        int[][] dirs = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};
        for (int[] d : dirs) {
            int nx = shelfPos.getX() + d[0];
            int ny = shelfPos.getY() + d[1];
            if (isWalkable(nx, ny)) return new Position(nx, ny);
        }
        return shelfPos;
    }
}
