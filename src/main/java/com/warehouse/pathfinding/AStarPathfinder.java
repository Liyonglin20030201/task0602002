package com.warehouse.pathfinding;

import com.warehouse.model.Position;
import com.warehouse.model.WarehouseMap;

import java.util.*;

public class AStarPathfinder {
    private static final int[][] DIRECTIONS = {{0, -1}, {0, 1}, {-1, 0}, {1, 0}};

    private final WarehouseMap map;

    public AStarPathfinder(WarehouseMap map) {
        this.map = map;
    }

    public List<Position> findPath(Position start, Position end, String robotId) {
        if (start.equals(end)) return Collections.singletonList(start);

        PriorityQueue<Node> openSet = new PriorityQueue<>();
        Set<Position> closedSet = new HashSet<>();
        Map<Position, Node> nodeMap = new HashMap<>();

        Node startNode = new Node(start);
        startNode.setGCost(0);
        startNode.setHCost(heuristic(start, end));
        openSet.add(startNode);
        nodeMap.put(start, startNode);

        while (!openSet.isEmpty()) {
            Node current = openSet.poll();

            if (current.getPosition().equals(end)) {
                return reconstructPath(current);
            }

            closedSet.add(current.getPosition());

            for (int[] dir : DIRECTIONS) {
                int nx = current.getPosition().getX() + dir[0];
                int ny = current.getPosition().getY() + dir[1];
                Position neighborPos = new Position(nx, ny);

                if (closedSet.contains(neighborPos)) continue;
                if (!map.isWalkable(nx, ny) && !neighborPos.equals(end)) continue;

                double moveCost = 1.0;
                // Penalize cells near other robots to encourage collision avoidance
                if (map.isOccupiedByRobot(nx, ny, robotId)) {
                    moveCost += 10.0;
                }

                double tentativeG = current.getGCost() + moveCost;

                Node neighborNode = nodeMap.get(neighborPos);
                if (neighborNode == null) {
                    neighborNode = new Node(neighborPos);
                    nodeMap.put(neighborPos, neighborNode);
                }

                if (tentativeG < neighborNode.getGCost()) {
                    neighborNode.setGCost(tentativeG);
                    neighborNode.setHCost(heuristic(neighborPos, end));
                    neighborNode.setParent(current);

                    openSet.remove(neighborNode);
                    openSet.add(neighborNode);
                }
            }
        }

        // No path found - return empty list
        return Collections.emptyList();
    }

    public List<Position> findPathAvoidingPositions(Position start, Position end,
                                                     String robotId, Set<Position> avoid) {
        if (start.equals(end)) return Collections.singletonList(start);

        PriorityQueue<Node> openSet = new PriorityQueue<>();
        Set<Position> closedSet = new HashSet<>();
        Map<Position, Node> nodeMap = new HashMap<>();

        Node startNode = new Node(start);
        startNode.setGCost(0);
        startNode.setHCost(heuristic(start, end));
        openSet.add(startNode);
        nodeMap.put(start, startNode);

        while (!openSet.isEmpty()) {
            Node current = openSet.poll();

            if (current.getPosition().equals(end)) {
                return reconstructPath(current);
            }

            closedSet.add(current.getPosition());

            for (int[] dir : DIRECTIONS) {
                int nx = current.getPosition().getX() + dir[0];
                int ny = current.getPosition().getY() + dir[1];
                Position neighborPos = new Position(nx, ny);

                if (closedSet.contains(neighborPos)) continue;
                if (!map.isWalkable(nx, ny) && !neighborPos.equals(end)) continue;

                double moveCost = 1.0;
                if (avoid.contains(neighborPos)) {
                    moveCost += 20.0;
                }
                if (map.isOccupiedByRobot(nx, ny, robotId)) {
                    moveCost += 10.0;
                }

                double tentativeG = current.getGCost() + moveCost;

                Node neighborNode = nodeMap.get(neighborPos);
                if (neighborNode == null) {
                    neighborNode = new Node(neighborPos);
                    nodeMap.put(neighborPos, neighborNode);
                }

                if (tentativeG < neighborNode.getGCost()) {
                    neighborNode.setGCost(tentativeG);
                    neighborNode.setHCost(heuristic(neighborPos, end));
                    neighborNode.setParent(current);

                    openSet.remove(neighborNode);
                    openSet.add(neighborNode);
                }
            }
        }

        return Collections.emptyList();
    }

    private double heuristic(Position a, Position b) {
        return Math.abs(a.getX() - b.getX()) + Math.abs(a.getY() - b.getY());
    }

    private List<Position> reconstructPath(Node endNode) {
        List<Position> path = new ArrayList<>();
        Node current = endNode;
        while (current != null) {
            path.add(current.getPosition());
            current = current.getParent();
        }
        Collections.reverse(path);
        return path;
    }
}
