package com.warehouse.model;

public enum TaskPriority {
    LOW(1, "低"),
    NORMAL(2, "普通"),
    HIGH(3, "高"),
    URGENT(4, "紧急");

    private final int weight;
    private final String label;

    TaskPriority(int weight, String label) {
        this.weight = weight;
        this.label = label;
    }

    public int getWeight() { return weight; }
    public String getLabel() { return label; }
}
