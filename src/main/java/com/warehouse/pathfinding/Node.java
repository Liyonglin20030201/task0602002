package com.warehouse.pathfinding;

import com.warehouse.model.Position;
import java.util.Objects;

public class Node implements Comparable<Node> {
    private final Position position;
    private double gCost; // cost from start
    private double hCost; // heuristic cost to end
    private Node parent;

    public Node(Position position) {
        this.position = position;
        this.gCost = Double.MAX_VALUE;
        this.hCost = 0;
    }

    public double getFCost() {
        return gCost + hCost;
    }

    public Position getPosition() { return position; }
    public double getGCost() { return gCost; }
    public void setGCost(double gCost) { this.gCost = gCost; }
    public double getHCost() { return hCost; }
    public void setHCost(double hCost) { this.hCost = hCost; }
    public Node getParent() { return parent; }
    public void setParent(Node parent) { this.parent = parent; }

    @Override
    public int compareTo(Node other) {
        int cmp = Double.compare(this.getFCost(), other.getFCost());
        if (cmp == 0) cmp = Double.compare(this.hCost, other.hCost);
        return cmp;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Node node = (Node) o;
        return Objects.equals(position, node.position);
    }

    @Override
    public int hashCode() {
        return Objects.hash(position);
    }
}
